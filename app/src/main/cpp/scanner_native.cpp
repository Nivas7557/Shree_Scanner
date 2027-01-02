#include <jni.h>
#include <android/bitmap.h>
#include <algorithm>
#include <atomic>
#include <cctype>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <queue>
#include <thread>
#include <utility>
#include <vector>

#ifndef OFFICIAL_CERT_SHA256
#define OFFICIAL_CERT_SHA256 ""
#endif

static std::atomic<bool> gNativeSealBroken{false};

namespace {

struct Pt {
    float x;
    float y;
};

struct Line2D {
    // Represented as a*x + b*y + c = 0 with sqrt(a^2 + b^2) == 1
    float a;
    float b;
    float c;
};

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline uint8_t clampByte(float v) {
    int iv = static_cast<int>(v + 0.5f);
    return static_cast<uint8_t>(std::max(0, std::min(255, iv)));
}

// Multi-core CPU strip parallelizer for zero-overhead C++ runtime acceleration
template <typename Fn>
void parallelForRows(int startRow, int endRow, Fn&& fn) {
    const int total = endRow - startRow;
    if (total <= 0) return;
    unsigned int hw = std::thread::hardware_concurrency();
    int numThreads = static_cast<int>(hw == 0 ? 4 : std::min(8u, std::max(2u, hw)));
    if (total < 120 || numThreads <= 1) {
        fn(startRow, endRow);
        return;
    }
    numThreads = std::min(numThreads, total / 32);
    if (numThreads <= 1) {
        fn(startRow, endRow);
        return;
    }
    std::vector<std::thread> workers;
    workers.reserve(static_cast<size_t>(numThreads - 1));
    int chunk = total / numThreads;
    int rem = total % numThreads;
    int cur = startRow;
    for (int t = 0; t < numThreads - 1; ++t) {
        int next = cur + chunk + (t < rem ? 1 : 0);
        workers.emplace_back([&, cur, next]() {
            fn(cur, next);
        });
        cur = next;
    }
    fn(cur, endRow);
    for (auto& w : workers) {
        w.join();
    }
}

// Catmull-Rom cubic interpolation kernel for razor-sharp single-pass perspective warping
inline float cubicWeight(float t) {
    float a = std::fabs(t);
    if (a < 1.0f) {
        return (1.5f * a - 2.5f) * a * a + 1.0f;
    } else if (a < 2.0f) {
        return ((-0.5f * a + 2.5f) * a - 4.0f) * a + 2.0f;
    }
    return 0.0f;
}

// Samples an RGBA8888 source buffer with anti-ringing 4x4 Catmull-Rom bicubic filtering
// Clamps cubic overshoot against the local 2x2 texel envelope so text edges stay razor-crisp without halos.
inline void sampleBicubicRGB(
    const uint8_t* srcBytes,
    int sw,
    int sh,
    int stride,
    float sx,
    float sy,
    float& outR,
    float& outG,
    float& outB
) {
    int ix = static_cast<int>(std::floor(sx));
    int iy = static_cast<int>(std::floor(sy));
    float fx = sx - ix;
    float fy = sy - iy;

    float wx[4], wy[4];
    for (int k = 0; k < 4; ++k) {
        wx[k] = cubicWeight(fx - (k - 1));
        wy[k] = cubicWeight(fy - (k - 1));
    }

    float minR = 255.0f, maxR = 0.0f;
    float minG = 255.0f, maxG = 0.0f;
    float minB = 255.0f, maxB = 0.0f;

    float r = 0.0f, g = 0.0f, b = 0.0f;
    for (int j = 0; j < 4; ++j) {
        int py = std::max(0, std::min(sh - 1, iy + j - 1));
        const uint8_t* row = srcBytes + py * stride;
        float rowR = 0.0f, rowG = 0.0f, rowB = 0.0f;
        const bool inCenterY = (j == 1 || j == 2);
        for (int i = 0; i < 4; ++i) {
            int px = std::max(0, std::min(sw - 1, ix + i - 1));
            const uint8_t* p = row + px * 4;
            float pr = static_cast<float>(p[0]);
            float pg = static_cast<float>(p[1]);
            float pb = static_cast<float>(p[2]);
            if (inCenterY && (i == 1 || i == 2)) {
                if (pr < minR) minR = pr;
                if (pr > maxR) maxR = pr;
                if (pg < minG) minG = pg;
                if (pg > maxG) maxG = pg;
                if (pb < minB) minB = pb;
                if (pb > maxB) maxB = pb;
            }
            float w = wx[i];
            rowR += pr * w;
            rowG += pg * w;
            rowB += pb * w;
        }
        float wj = wy[j];
        r += rowR * wj;
        g += rowG * wj;
        b += rowB * wj;
    }

    outR = clampf(r, std::max(0.0f, minR - 2.5f), std::min(255.0f, maxR + 2.5f));
    outG = clampf(g, std::max(0.0f, minG - 2.5f), std::min(255.0f, maxG + 2.5f));
    outB = clampf(b, std::max(0.0f, minB - 2.5f), std::min(255.0f, maxB + 2.5f));
}

// Solves 8x8 linear system using Gaussian elimination with partial pivoting for homography
bool solve8x8(double A[8][8], double b[8], double x[8]) {
    for (int col = 0; col < 8; ++col) {
        int pivot = col;
        double maxAbs = std::fabs(A[col][col]);
        for (int row = col + 1; row < 8; ++row) {
            double v = std::fabs(A[row][col]);
            if (v > maxAbs) {
                maxAbs = v;
                pivot = row;
            }
        }
        if (maxAbs < 1e-10) return false;
        if (pivot != col) {
            for (int k = col; k < 8; ++k) std::swap(A[col][k], A[pivot][k]);
            std::swap(b[col], b[pivot]);
        }
        double diag = A[col][col];
        for (int row = col + 1; row < 8; ++row) {
            double factor = A[row][col] / diag;
            for (int k = col; k < 8; ++k) A[row][k] -= factor * A[col][k];
            b[row] -= factor * b[col];
        }
    }
    for (int row = 7; row >= 0; --row) {
        double sum = b[row];
        for (int k = row + 1; k < 8; ++k) sum -= A[row][k] * x[k];
        x[row] = sum / A[row][row];
    }
    return true;
}

// Computes projective homography mapping unit square [0,1]^2 -> quad [TL, TR, BR, BL]
bool computeUnitSquareHomography(const Pt dst[4], double H[9]) {
    const double src[4][2] = {{0.0, 0.0}, {1.0, 0.0}, {1.0, 1.0}, {0.0, 1.0}};
    double A[8][8] = {};
    double b[8] = {};
    for (int i = 0; i < 4; ++i) {
        double u = src[i][0];
        double v = src[i][1];
        double x = dst[i].x;
        double y = dst[i].y;

        A[2 * i][0] = u;
        A[2 * i][1] = v;
        A[2 * i][2] = 1.0;
        A[2 * i][6] = -u * x;
        A[2 * i][7] = -v * x;
        b[2 * i] = x;

        A[2 * i + 1][3] = u;
        A[2 * i + 1][4] = v;
        A[2 * i + 1][5] = 1.0;
        A[2 * i + 1][6] = -u * y;
        A[2 * i + 1][7] = -v * y;
        b[2 * i + 1] = y;
    }
    double sol[8] = {};
    if (!solve8x8(A, b, sol)) return false;
    for (int i = 0; i < 8; ++i) H[i] = sol[i];
    H[8] = 1.0;
    return true;
}

inline Pt applyHomography(const double H[9], float u, float v) {
    double denom = H[6] * u + H[7] * v + H[8];
    if (std::fabs(denom) < 1e-9) denom = 1e-9;
    float x = static_cast<float>((H[0] * u + H[1] * v + H[2]) / denom);
    float y = static_cast<float>((H[3] * u + H[4] * v + H[5]) / denom);
    return {x, y};
}

// Computes Fritsch-Carlson PCHIP monotone slopes along arc-length s (zero overshoot on straight runs)
inline void computePchipSlopes(
    const std::vector<float>& h,
    const std::vector<float>& delta,
    int segCount,
    std::vector<float>& outSlope
) {
    int n = segCount + 1;
    outSlope.assign(n, 0.0f);
    if (segCount <= 0) return;
    if (segCount == 1) {
        outSlope[0] = delta[0];
        outSlope[1] = delta[0];
        return;
    }

    for (int k = 1; k < n - 1; ++k) {
        float d0 = delta[k - 1];
        float d1 = delta[k];
        if (d0 * d1 <= 1e-12f) {
            outSlope[k] = 0.0f;
        } else {
            float w1 = 2.0f * h[k] + h[k - 1];
            float w2 = h[k] + 2.0f * h[k - 1];
            outSlope[k] = (w1 + w2) / (w1 / d0 + w2 / d1);
        }
    }

    auto endSlope = [](float h0, float h1, float d0, float d1) -> float {
        float val = ((2.0f * h0 + h1) * d0 - h0 * d1) / std::max(1e-5f, h0 + h1);
        if (val * d0 <= 0.0f) return 0.0f;
        if (d0 * d1 <= 0.0f && std::fabs(val) > 2.4f * std::fabs(d0)) {
            return 2.4f * d0;
        }
        return clampf(val, -2.4f * std::fabs(d0), 2.4f * std::fabs(d0));
    };

    outSlope[0] = endSlope(h[0], h[1], delta[0], delta[1]);
    outSlope[n - 1] = endSlope(h[segCount - 1], h[segCount - 2], delta[segCount - 1], delta[segCount - 2]);
}

// Per-Segment Hybrid Straight/Curve Hermite (PCHIP-2D) boundary evaluator:
// Smoothly blends curved sub-segments into straight stretches on the SAME edge with zero spline wave/overshoot.
[[maybe_unused]] Pt evalBoundaryCurve(const std::vector<Pt>& pts, float t) {
    int n = static_cast<int>(pts.size());
    if (n <= 0) return {0.0f, 0.0f};
    if (n == 1) return pts[0];
    float ct = clampf(t, 0.0f, 1.0f);
    if (n == 2) {
        return {
            pts[0].x + (pts[1].x - pts[0].x) * ct,
            pts[0].y + (pts[1].y - pts[0].y) * ct
        };
    }

    int segCount = n - 1;
    std::vector<float> ds(segCount, 0.0f);
    float totalLen = 0.0f;
    for (int i = 0; i < segCount; ++i) {
        float len = std::hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y);
        ds[i] = std::max(1e-5f, len);
        totalLen += ds[i];
    }
    if (totalLen < 1e-5f) return pts[0];

    std::vector<float> s(n, 0.0f);
    std::vector<float> h(segCount, 0.0f);
    std::vector<float> vx(segCount, 0.0f);
    std::vector<float> vy(segCount, 0.0f);
    std::vector<float> ux(segCount, 0.0f);
    std::vector<float> uy(segCount, 0.0f);

    for (int i = 0; i < segCount; ++i) {
        h[i] = std::max(1e-5f, ds[i] / totalLen);
        s[i + 1] = s[i] + h[i];
        float dx = pts[i + 1].x - pts[i].x;
        float dy = pts[i + 1].y - pts[i].y;
        vx[i] = dx / h[i];
        vy[i] = dy / h[i];
        ux[i] = dx / ds[i];
        uy[i] = dy / ds[i];
    }
    s[n - 1] = 1.0f;

    // Identify straight sub-segments (e.g., long unsubdivided inclined run like 3 -> TR after curved TL->1->2->3)
    std::vector<uint8_t> isLinear(segCount, 0);
    if (n >= 4) {
        for (int i = 0; i < segCount; ++i) {
            float minAdjH = 1.0f;
            if (i > 0) minAdjH = std::min(minAdjH, h[i - 1]);
            if (i + 1 < segCount) minAdjH = std::min(minAdjH, h[i + 1]);
            if (h[i] >= 0.36f || (h[i] >= 0.26f && h[i] >= 2.15f * minAdjH)) {
                isLinear[i] = 1;
            }
        }
    }

    std::vector<float> tx, ty;
    computePchipSlopes(h, vx, segCount, tx);
    computePchipSlopes(h, vy, segCount, ty);

    // Collinearity & linear-junction lock: prevents curved segments from inducing waves in straight stretches
    for (int k = 1; k < n - 1; ++k) {
        float dot = ux[k - 1] * ux[k] + uy[k - 1] * uy[k];
        if (dot > 0.9986f) {
            tx[k] = 0.5f * (vx[k - 1] + vx[k]);
            ty[k] = 0.5f * (vy[k - 1] + vy[k]);
        } else if (isLinear[k - 1] != isLinear[k]) {
            int linSeg = isLinear[k] ? k : (k - 1);
            tx[k] = vx[linSeg];
            ty[k] = vy[linSeg];
        }
    }
    if (segCount >= 2 && (ux[0] * ux[1] + uy[0] * uy[1]) > 0.9986f) {
        tx[0] = vx[0];
        ty[0] = vy[0];
    }
    if (segCount >= 2 && (ux[segCount - 2] * ux[segCount - 1] + uy[segCount - 2] * uy[segCount - 1]) > 0.9986f) {
        tx[n - 1] = vx[segCount - 1];
        ty[n - 1] = vy[segCount - 1];
    }

    int seg = segCount - 1;
    for (int i = 0; i < segCount; ++i) {
        if (ct <= s[i + 1]) {
            seg = i;
            break;
        }
    }
    float span = std::max(1e-5f, s[seg + 1] - s[seg]);
    float u = clampf((ct - s[seg]) / span, 0.0f, 1.0f);

    if (isLinear[seg]) {
        return {
            pts[seg].x + (pts[seg + 1].x - pts[seg].x) * u,
            pts[seg].y + (pts[seg + 1].y - pts[seg].y) * u
        };
    }

    float u2 = u * u;
    float u3 = u2 * u;

    float h00 = 2.0f * u3 - 3.0f * u2 + 1.0f;
    float h10 = (u3 - 2.0f * u2 + u) * span;
    float h01 = -2.0f * u3 + 3.0f * u2;
    float h11 = (u3 - u2) * span;

    float x = h00 * pts[seg].x + h10 * tx[seg] + h01 * pts[seg + 1].x + h11 * tx[seg + 1];
    float y = h00 * pts[seg].y + h10 * ty[seg] + h01 * pts[seg + 1].y + h11 * ty[seg + 1];
    return {x, y};
}

// Intersects two normalized 2D lines; returns false if nearly parallel
bool intersectLines(const Line2D& l1, const Line2D& l2, Pt& out) {
    float det = l1.a * l2.b - l2.a * l1.b;
    if (std::fabs(det) < 1e-5f) return false;
    out.x = (l1.b * l2.c - l2.b * l1.c) / det;
    out.y = (l2.a * l1.c - l1.a * l2.c) / det;
    return true;
}

// Builds a normalized 2D line from slope & intercept:
// Horizontal: y = y0 + slope * (x - cx)  ->  slope*x - y + (y0 - slope*cx) = 0
Line2D makeHorizontalLine(float y0, float slope, float cx) {
    float a = slope;
    float b = -1.0f;
    float c = y0 - slope * cx;
    float norm = std::hypot(a, b);
    return {a / norm, b / norm, c / norm};
}

// Vertical: x = x0 + slope * (y - cy)  ->  x - slope*y + (slope*cy - x0) = 0
Line2D makeVerticalLine(float x0, float slope, float cy) {
    float a = 1.0f;
    float b = -slope;
    float c = slope * cy - x0;
    float norm = std::hypot(a, b);
    return {a / norm, b / norm, c / norm};
}

// Validates that 4 clockwise corners form a sane convex document quadrilateral
bool validateDocumentQuad(const Pt q[4], int w, int h) {
    float fw = static_cast<float>(w);
    float fh = static_cast<float>(h);

    for (int i = 0; i < 4; ++i) {
        if (!std::isfinite(q[i].x) || !std::isfinite(q[i].y)) return false;
        if (q[i].x < -0.02f * fw || q[i].x > 1.02f * fw ||
            q[i].y < -0.02f * fh || q[i].y > 1.02f * fh) {
            return false;
        }
    }

    // Check top < bottom and left < right ordering
    float topY = 0.5f * (q[0].y + q[1].y);
    float botY = 0.5f * (q[2].y + q[3].y);
    float leftX = 0.5f * (q[0].x + q[3].x);
    float rightX = 0.5f * (q[1].x + q[2].x);
    if (botY - topY < fh * 0.25f || rightX - leftX < fw * 0.25f) return false;

    // Check clockwise convexity & interior corner angles between 58 and 122 degrees
    for (int i = 0; i < 4; ++i) {
        const Pt& prev = q[(i + 3) % 4];
        const Pt& curr = q[i];
        const Pt& next = q[(i + 1) % 4];
        float v1x = prev.x - curr.x, v1y = prev.y - curr.y;
        float v2x = next.x - curr.x, v2y = next.y - curr.y;
        float len1 = std::hypot(v1x, v1y);
        float len2 = std::hypot(v2x, v2y);
        if (len1 < std::min(fw, fh) * 0.18f || len2 < std::min(fw, fh) * 0.18f) return false;

        // In screen coordinates (Y downward), clockwise interior cross product v2 x v1 > 0
        float cross = v2x * v1y - v2y * v1x;
        if (cross <= 0.0f) return false;

        float cosAng = clampf((v1x * v2x + v1y * v2y) / (len1 * len2), -1.0f, 1.0f);
        float deg = std::acos(cosAng) * 180.0f / 3.14159265f;
        if (deg < 58.0f || deg > 122.0f) return false;
    }

    // Shoelace polygon area must cover at least 16% of image
    double area = 0.0;
    for (int i = 0; i < 4; ++i) {
        int j = (i + 1) % 4;
        area += static_cast<double>(q[i].x) * q[j].y - static_cast<double>(q[j].x) * q[i].y;
    }
    area = std::fabs(area) * 0.5;
    if (area < fw * fh * 0.16) return false;

    return true;
}

// Fast 2D integral image builder for O(1) local box averages
void buildIntegral(const std::vector<float>& gray, int w, int h, std::vector<double>& integral) {
    integral.assign((w + 1) * (h + 1), 0.0);
    for (int y = 0; y < h; ++y) {
        double rowSum = 0.0;
        for (int x = 0; x < w; ++x) {
            rowSum += gray[y * w + x];
            integral[(y + 1) * (w + 1) + (x + 1)] = integral[y * (w + 1) + (x + 1)] + rowSum;
        }
    }
}

inline double queryIntegralMean(const std::vector<double>& integral, int w, int h, int x, int y, int r) {
    int x0 = std::max(0, x - r);
    int y0 = std::max(0, y - r);
    int x1 = std::min(w - 1, x + r);
    int y1 = std::min(h - 1, y + r);
    int stride = w + 1;
    double sum = integral[(y1 + 1) * stride + (x1 + 1)]
        - integral[y0 * stride + (x1 + 1)]
        - integral[(y1 + 1) * stride + x0]
        + integral[y0 * stride + x0];
    int area = (x1 - x0 + 1) * (y1 - y0 + 1);
    return sum / std::max(1, area);
}

// Tiny On-Device Neural Edge Classifier (4-hidden-unit MLP with zero external runtime):
// Classifies whether a candidate boundary point is a real physical paper-vs-surface border
// using normalized features: [paperTransitionStep, sobelGrad, lumaStep, chromaContrast].
inline float tinyNeuralEdgeScore(
    float paperStep,
    float sobelGrad,
    float lumaStep,
    float chromaDelta
) {
    // Normalize inputs to compact [-1, 2] feature range
    float f0 = clampf(paperStep * 2.2f, -1.5f, 2.2f);
    float f1 = clampf(sobelGrad / 22.0f, 0.0f, 1.8f);
    float f2 = clampf(lumaStep / 38.0f, -1.5f, 2.0f);
    float f3 = clampf(chromaDelta / 28.0f, 0.0f, 1.8f);

    // Layer 1 (4 hidden tanh units tuned for outer sheet rim vs interior text/table suppression)
    float h0 = std::tanh(1.85f * f0 + 0.95f * f1 + 0.65f * f2 + 0.35f * f3 - 0.55f);
    float h1 = std::tanh(1.30f * f0 + 1.15f * f1 - 0.15f * f2 + 0.85f * f3 - 0.48f);
    float h2 = std::tanh(-1.60f * f0 + 0.60f * f1 - 0.80f * f2 + 0.10f * f3 - 0.25f);
    float h3 = std::tanh(0.95f * f0 + 0.55f * f1 + 1.10f * f2 + 0.45f * f3 - 0.50f);

    // Output neuron -> sigmoid confidence in [0, 1]
    float logit = 1.65f * h0 + 1.35f * h1 - 1.45f * h2 + 0.95f * h3 - 0.20f;
    return 1.0f / (1.0f + std::exp(-logit));
}

// Wide-Envelope Paper Illumination Estimator (Natural Flatbed v4):
// Uses a broad morphological paper-envelope (~7% of page width) + global paper-floor clamp so
// uneven lighting and broad shadows smooth out to clean white paper while large photos, logos,
// shaded table headers, and colored boxes NEVER get pulled into the background or washed out!
void estimateLocalPaperBg(
    const std::vector<float>& gray,
    int dw,
    int dh,
    std::vector<float>& bgLow,
    int& lw,
    int& lh
) {
    const int ds = 6;
    lw = std::max(16, dw / ds);
    lh = std::max(16, dh / ds);

    // Downsample taking 90th-percentile-like max of each 6x6 block (suppresses ink strokes cleanly)
    std::vector<float> sub(lw * lh, 255.0f);
    std::vector<float> histSamples;
    histSamples.reserve(lw * lh);
    for (int y = 0; y < lh; ++y) {
        int sy0 = y * ds;
        int sy1 = std::min(dh, sy0 + ds);
        for (int x = 0; x < lw; ++x) {
            int sx0 = x * ds;
            int sx1 = std::min(dw, sx0 + ds);
            float m1 = 0.0f;
            float m2 = 0.0f;
            for (int sy = sy0; sy < sy1; ++sy) {
                for (int sx = sx0; sx < sx1; ++sx) {
                    float v = gray[sy * dw + sx];
                    if (v > m1) {
                        m2 = m1;
                        m1 = v;
                    } else if (v > m2) {
                        m2 = v;
                    }
                }
            }
            // Second-highest pixel suppresses single specular glare sparks while tracking true paper white
            float robustMax = (m2 > 0.0f) ? m2 : m1;
            sub[y * lw + x] = robustMax;
            histSamples.push_back(robustMax);
        }
    }

    // Compute a safe global paper brightness floor (75th percentile of bright blocks) so
    // large dark photos/banners cannot drag local paper illumination down and invert colors
    float globalPaperFloor = 135.0f;
    if (!histSamples.empty()) {
        size_t pIdx = (histSamples.size() * 75) / 100;
        std::nth_element(histSamples.begin(), histSamples.begin() + pIdx, histSamples.end());
        globalPaperFloor = clampf(histSamples[pIdx] * 0.72f, 92.0f, 215.0f);
    }

    // Broad morphological dilation (~9% of shorter page edge) bridges over logos, stamps, photo boxes, and wide shadows
    int maxR = std::max(6, std::min(lw, lh) / 11);
    std::vector<float> dilH(lw * lh, 255.0f);
    for (int y = 0; y < lh; ++y) {
        for (int x = 0; x < lw; ++x) {
            int x0 = std::max(0, x - maxR);
            int x1 = std::min(lw - 1, x + maxR);
            float m = 0.0f;
            for (int k = x0; k <= x1; ++k) {
                float v = sub[y * lw + k];
                if (v > m) m = v;
            }
            dilH[y * lw + x] = m;
        }
    }
    std::vector<float> dilV(lw * lh, 255.0f);
    for (int y = 0; y < lh; ++y) {
        int y0 = std::max(0, y - maxR);
        int y1 = std::min(lh - 1, y + maxR);
        for (int x = 0; x < lw; ++x) {
            float m = 0.0f;
            for (int k = y0; k <= y1; ++k) {
                float v = dilH[k * lw + x];
                if (v > m) m = v;
            }
            dilV[y * lw + x] = std::max(m, globalPaperFloor);
        }
    }

    // Wide smooth illumination field via dual integral box filters (zero dark halos around objects!)
    std::vector<double> integ;
    buildIntegral(dilV, lw, lh, integ);
    int smoothFineR = std::max(5, std::min(lw, lh) / 14);
    int smoothCoarseR = std::max(smoothFineR + 4, std::min(lw, lh) / 5);
    bgLow.assign(lw * lh, 255.0f);
    for (int y = 0; y < lh; ++y) {
        for (int x = 0; x < lw; ++x) {
            float fineV = static_cast<float>(queryIntegralMean(integ, lw, lh, x, y, smoothFineR));
            float coarseV = static_cast<float>(queryIntegralMean(integ, lw, lh, x, y, smoothCoarseR));
            float blended = std::max(globalPaperFloor, fineV * 0.45f + coarseV * 0.55f);
            bgLow[y * lw + x] = std::max(85.0f, blended);
        }
    }
}

inline float sampleLowResBg(const std::vector<float>& bgLow, int lw, int lh, int x, int y, int dw, int dh) {
    float fx = (static_cast<float>(x) / std::max(1, dw - 1)) * (lw - 1);
    float fy = (static_cast<float>(y) / std::max(1, dh - 1)) * (lh - 1);
    int x0 = std::min(lw - 2, std::max(0, static_cast<int>(fx)));
    int y0 = std::min(lh - 2, std::max(0, static_cast<int>(fy)));
    float tx = fx - x0;
    float ty = fy - y0;
    float v00 = bgLow[y0 * lw + x0];
    float v10 = bgLow[y0 * lw + x0 + 1];
    float v01 = bgLow[(y0 + 1) * lw + x0];
    float v11 = bgLow[(y0 + 1) * lw + x0 + 1];
    float top = v00 + (v10 - v00) * tx;
    float bot = v01 + (v11 - v01) * tx;
    return top + (bot - top) * ty;
}

// Estimates fine deskew correction angle (in degrees) on a fast 1/4-res preview
// Universal Per-Segment Hybrid Straight/Curve Projective-Normal Evaluator:
// Evaluates ONLY the signed perpendicular normal offset d(s) relative to the true projective homography edge.
// Independently classifies each sub-segment: curved stretches use smooth monotone PCHIP Hermite,
// while flat or long unsubdivided inclined runs (e.g. 3 -> TR after curved TL->1->2->3) use exact linear lerp!
struct NormalCurveEdge {
    Pt a{0.0f, 0.0f};
    Pt b{0.0f, 0.0f};
    float vx = 0.0f, vy = 0.0f;
    float lenSq = 1.0f;
    float nx = 0.0f, ny = 0.0f;
    std::vector<float> sKnots;
    std::vector<float> dKnots;
    std::vector<float> slopes;
    std::vector<uint8_t> isLinearSeg;
    bool active = false;
};

NormalCurveEdge buildNormalCurveEdge(
    const std::vector<Pt>& ctrl,
    const std::vector<int>& segModes = {}
) {
    NormalCurveEdge edge;
    if (ctrl.size() <= 2) return edge;
    edge.a = ctrl.front();
    edge.b = ctrl.back();
    edge.vx = edge.b.x - edge.a.x;
    edge.vy = edge.b.y - edge.a.y;
    float len = std::hypot(edge.vx, edge.vy);
    if (len < 1e-4f) return edge;
    edge.lenSq = len * len;
    edge.nx = -edge.vy / len;
    edge.ny = edge.vx / len;

    struct KnotEntry {
        float s;
        float d;
        int segModeAfter; // 0 = AUTO, 1 = STRAIGHT, 2 = CURVE
    };

    auto modeAt = [&](size_t idx) -> int {
        if (idx < segModes.size()) {
            int m = segModes[idx];
            if (m == 1 || m == 2) return m;
        }
        return 0;
    };

    std::vector<KnotEntry> pts;
    pts.reserve(ctrl.size());
    pts.push_back({0.0f, 0.0f, modeAt(0)});
    float maxAbsD = 0.0f;
    for (size_t i = 1; i + 1 < ctrl.size(); ++i) {
        float px = ctrl[i].x - edge.a.x;
        float py = ctrl[i].y - edge.a.y;
        float s = clampf((px * edge.vx + py * edge.vy) / edge.lenSq, 0.01f, 0.99f);
        float d = px * edge.nx + py * edge.ny;
        // Deadzone sub-pixel micro-noise straight to 0.0 so straight edges stay bit-exact flat
        if (std::fabs(d) < 0.0012f) d = 0.0f;
        maxAbsD = std::max(maxAbsD, std::fabs(d));
        pts.push_back({s, d, modeAt(i)});
    }
    pts.push_back({1.0f, 0.0f, 0});

    if (maxAbsD < 0.0015f) {
        edge.active = false;
        return edge;
    }

    std::sort(pts.begin(), pts.end(), [](const KnotEntry& p1, const KnotEntry& p2) {
        return p1.s < p2.s;
    });

    // Deduplicate knots that project to virtually the same chord position while preserving explicit segment modes
    edge.sKnots.reserve(pts.size());
    edge.dKnots.reserve(pts.size());
    std::vector<int> knotSegModes;
    knotSegModes.reserve(pts.size());
    for (const auto& kv : pts) {
        if (!edge.sKnots.empty() && std::fabs(kv.s - edge.sKnots.back()) < 0.008f) {
            if (std::fabs(kv.d) > std::fabs(edge.dKnots.back())) {
                edge.dKnots.back() = kv.d;
            }
            if (kv.segModeAfter != 0) {
                knotSegModes.back() = kv.segModeAfter;
            }
        } else {
            edge.sKnots.push_back(kv.s);
            edge.dKnots.push_back(kv.d);
            knotSegModes.push_back(kv.segModeAfter);
        }
    }
    edge.sKnots.front() = 0.0f;
    edge.dKnots.front() = 0.0f;
    edge.sKnots.back() = 1.0f;
    edge.dKnots.back() = 0.0f;

    int n = static_cast<int>(edge.sKnots.size());
    if (n <= 2) {
        edge.active = false;
        return edge;
    }
    int segCount = n - 1;
    std::vector<float> h(segCount), delta(segCount);
    edge.isLinearSeg.assign(segCount, 0);
    for (int i = 0; i < segCount; ++i) {
        h[i] = std::max(1e-4f, edge.sKnots[i + 1] - edge.sKnots[i]);
        delta[i] = (edge.dKnots[i + 1] - edge.dKnots[i]) / h[i];
    }

    // Per-segment straight vs curve classification:
    // Honors explicit user/AI SegmentCurveMode (1=STRAIGHT, 2=CURVE), falling back to AUTO heuristic (0).
    for (int i = 0; i < segCount; ++i) {
        int explicitMode = (i < static_cast<int>(knotSegModes.size())) ? knotSegModes[i] : 0;
        if (explicitMode == 1) {
            edge.isLinearSeg[i] = 1;
        } else if (explicitMode == 2) {
            edge.isLinearSeg[i] = 0;
        } else {
            bool flatChord = (std::fabs(edge.dKnots[i]) < 0.0018f && std::fabs(edge.dKnots[i + 1]) < 0.0018f);
            float minAdjH = 1.0f;
            if (i > 0) minAdjH = std::min(minAdjH, h[i - 1]);
            if (i + 1 < segCount) minAdjH = std::min(minAdjH, h[i + 1]);
            bool longStraightRun = (n >= 4) && (h[i] >= 0.36f || (h[i] >= 0.26f && h[i] >= 2.15f * minAdjH));
            if (flatChord || longStraightRun) {
                edge.isLinearSeg[i] = 1;
            }
        }
    }

    computePchipSlopes(h, delta, segCount, edge.slopes);

    // Smoothly align slopes at curved <-> straight junctions so there is zero cubic overshoot
    for (int k = 1; k < n - 1; ++k) {
        if (edge.isLinearSeg[k - 1] != edge.isLinearSeg[k]) {
            int linSeg = edge.isLinearSeg[k] ? k : (k - 1);
            int curSeg = edge.isLinearSeg[k] ? (k - 1) : k;
            if (delta[linSeg] * delta[curSeg] > 0.0f) {
                edge.slopes[k] = delta[linSeg];
            } else {
                edge.slopes[k] = 0.0f;
            }
        }
    }

    edge.active = true;
    return edge;
}

inline Pt evalNormalEdgeDelta(const NormalCurveEdge& e, const Pt& projEdgePt) {
    if (!e.active) return {0.0f, 0.0f};
    float s = clampf(
        ((projEdgePt.x - e.a.x) * e.vx + (projEdgePt.y - e.a.y) * e.vy) / e.lenSq,
        0.0f,
        1.0f
    );
    int segCount = static_cast<int>(e.sKnots.size()) - 1;
    int seg = segCount - 1;
    for (int i = 0; i < segCount; ++i) {
        if (s <= e.sKnots[i + 1]) {
            seg = i;
            break;
        }
    }
    float span = std::max(1e-4f, e.sKnots[seg + 1] - e.sKnots[seg]);
    float u = clampf((s - e.sKnots[seg]) / span, 0.0f, 1.0f);

    float d;
    if (e.isLinearSeg[seg]) {
        // Pure linear straight segment (zero bow/overshoot on inclined or flat straight runs)
        d = e.dKnots[seg] + (e.dKnots[seg + 1] - e.dKnots[seg]) * u;
    } else {
        float u2 = u * u;
        float u3 = u2 * u;
        float h00 = 2.0f * u3 - 3.0f * u2 + 1.0f;
        float h10 = (u3 - 2.0f * u2 + u) * span;
        float h01 = -2.0f * u3 + 3.0f * u2;
        float h11 = (u3 - u2) * span;
        d = h00 * e.dKnots[seg] + h10 * e.slopes[seg] +
            h01 * e.dKnots[seg + 1] + h11 * e.slopes[seg + 1];
    }
    return {e.nx * d, e.ny * d};
}

// =========================================================================================
// 3D Non-Planar Flatbed Dewarping & Text Baseline Profiling Engine
// =========================================================================================
// Models developable cylindrical paper roll (Z(x) = Z0 * (1 - cos(pi*x))) and multi-band
// baseline tilt / gutter arch in a single unrolled displacement field.
// Evaluated directly in Stage 1 single-pass Catmull-Rom bicubic sampling (zero double-resampling blur!).
struct DewarpGrid {
    bool active = false;
    float deskewDeg = 0.0f;
    float rollAmp = 0.0f;
    float archC2 = 0.0f;
    std::vector<float> deltaU;      // size dw: horizontal developable cylinder unroll
    std::vector<float> archV;       // size dw: parabolic vertical gutter arch sag correction
    std::vector<float> uRel;        // size dw: relative horizontal coordinate (u - 0.5)
    std::vector<float> tanBandDegY; // size dh: smooth vertical spline of horizontal baseline tilt
    // Continuous 2D RGB+luma ruling & border curve dewarp field (CamScanner-grade S-wave & bow flattening)
    bool hasRulingField = false;
    int fieldW = 0;
    int fieldH = 0;
    std::vector<float> fieldDx;     // size fieldW * fieldH
    std::vector<float> fieldDy;     // size fieldW * fieldH
};

struct TracedRulingCurve {
    float meanCoord = 0.0f;
    std::vector<float> offsets;
    std::vector<uint8_t> rawValid;
    std::vector<uint8_t> valid;
    float strength = 0.0f;
};

inline float sampleRulingField(const std::vector<float>& arr, int w, int h, float u, float v) {
    if (w < 2 || h < 2 || static_cast<int>(arr.size()) < w * h) return 0.0f;
    float gx = clampf(u, 0.0f, 1.0f) * static_cast<float>(w - 1);
    float gy = clampf(v, 0.0f, 1.0f) * static_cast<float>(h - 1);
    int x0 = std::max(0, std::min(w - 2, static_cast<int>(gx)));
    int y0 = std::max(0, std::min(h - 2, static_cast<int>(gy)));
    float fx = gx - static_cast<float>(x0);
    float fy = gy - static_cast<float>(y0);
    int r0 = y0 * w;
    int r1 = (y0 + 1) * w;
    float t = arr[r0 + x0] + (arr[r0 + x0 + 1] - arr[r0 + x0]) * fx;
    float b = arr[r1 + x0] + (arr[r1 + x0 + 1] - arr[r1 + x0]) * fx;
    return t + (b - t) * fy;
}

float estimatePreviewNoiseSigmaCpp(const std::vector<float>& luma, int width, int height) {
    if (width < 20 || height < 20 || static_cast<int>(luma.size()) < width * height) return 2.0f;
    int stepY = std::max(2, height / 64);
    int stepX = std::max(2, width / 64);
    float minL = 255.0f, maxL = 0.0f;
    for (int sy = 2; sy < height - 2; sy += stepY * 2) {
        int rOff = sy * width;
        for (int sx = 2; sx < width - 2; sx += stepX * 2) {
            float v = luma[rOff + sx];
            if (v < minL) minL = v;
            if (v > maxL) maxL = v;
        }
    }
    float rawSpan = maxL - minL;
    float span = std::max(12.0f, rawSpan);
    float inkFloor = (rawSpan < 16.0f) ? (minL - 1.0f) : (minL + span * 0.25f);
    float flatGradCap = std::max(8.0f, span * 0.14f);

    std::vector<float> residuals;
    residuals.reserve(((height / stepY) + 1) * ((width / stepX) + 1));
    for (int y = 2; y < height - 2; y += stepY) {
        int rPrev = (y - 1) * width;
        int rCur = y * width;
        int rNext = (y + 1) * width;
        for (int x = 2; x < width - 2; x += stepX) {
            float c = luma[rCur + x];
            if (c >= inkFloor) {
                float gx = std::fabs(luma[rCur + x + 1] - luma[rCur + x - 1]);
                float gy = std::fabs(luma[rNext + x] - luma[rPrev + x]);
                if (gx <= flatGradCap && gy <= flatGradCap) {
                    float lap = std::fabs(
                        4.0f * c -
                        2.0f * (luma[rPrev + x] + luma[rNext + x] + luma[rCur + x - 1] + luma[rCur + x + 1]) +
                        (luma[rPrev + x - 1] + luma[rPrev + x + 1] + luma[rNext + x - 1] + luma[rNext + x + 1])
                    ) / 6.0f;
                    residuals.push_back(lap);
                }
            }
        }
    }
    if (residuals.size() < 16) return 2.0f;
    size_t mid = residuals.size() / 2;
    std::nth_element(residuals.begin(), residuals.begin() + mid, residuals.end());
    return clampf(residuals[mid] * 1.65f, 0.8f, 18.0f);
}

void fillAndSmoothRulingCurve(std::vector<float>& offsets, std::vector<uint8_t>& valid) {
    int n = static_cast<int>(offsets.size());
    int firstValid = -1, lastValid = -1;
    for (int i = 0; i < n; ++i) {
        if (valid[i]) {
            if (firstValid == -1) firstValid = i;
            lastValid = i;
        }
    }
    if (firstValid == -1) return;
    for (int i = 0; i < firstValid; ++i) {
        offsets[i] = offsets[firstValid];
        valid[i] = 1;
    }
    for (int i = lastValid + 1; i < n; ++i) {
        offsets[i] = offsets[lastValid];
        valid[i] = 1;
    }
    int prev = firstValid;
    for (int i = firstValid + 1; i <= lastValid; ++i) {
        if (valid[i]) {
            if (i - prev > 1) {
                float a = offsets[prev];
                float b = offsets[i];
                float span = static_cast<float>(i - prev);
                for (int k = prev + 1; k < i; ++k) {
                    offsets[k] = a + (b - a) * (static_cast<float>(k - prev) / span);
                    valid[k] = 1;
                }
            }
            prev = i;
        }
    }
    std::vector<float> tmp(n);
    for (int pass = 0; pass < 2; ++pass) {
        tmp = offsets;
        for (int i = 1; i < n - 1; ++i) {
            offsets[i] = tmp[i - 1] * 0.22f + tmp[i] * 0.56f + tmp[i + 1] * 0.22f;
        }
    }
}

std::vector<TracedRulingCurve> filterCoherentRulingCurves(std::vector<TracedRulingCurve> curves) {
    if (curves.size() < 3) return curves;
    int n = static_cast<int>(curves[0].offsets.size());
    std::vector<float> median(n, 0.0f);
    std::vector<float> buf(curves.size(), 0.0f);
    size_t mid = curves.size() / 2;
    for (int i = 0; i < n; ++i) {
        for (size_t k = 0; k < curves.size(); ++k) buf[k] = curves[k].offsets[i];
        std::nth_element(buf.begin(), buf.begin() + mid, buf.end());
        median[i] = buf[mid];
    }
    std::vector<TracedRulingCurve> out;
    out.reserve(curves.size());
    for (auto& c : curves) {
        float sumDiff = 0.0f;
        for (int i = 0; i < n; ++i) sumDiff += std::fabs(c.offsets[i] - median[i]);
        if (sumDiff / std::max(1, n) <= 0.024f) {
            out.push_back(std::move(c));
        }
    }
    return out;
}

float rulingCurveMaxAbs(const TracedRulingCurve& c) {
    float m = 0.0f;
    for (size_t i = 0; i < c.offsets.size(); ++i) {
        if (c.valid[i]) {
            float a = std::fabs(c.offsets[i]);
            if (a > m) m = a;
        }
    }
    return m;
}

std::vector<TracedRulingCurve> traceHorizontalRulingCurvesCpp(
    const std::vector<float>& hResp,
    int width,
    int height,
    int nCols,
    float maxShiftFrac
) {
    int marginX = std::max(2, static_cast<int>(width * 0.02f + 0.5f));
    int availW = std::max(16, width - marginX * 2);
    float colW = static_cast<float>(availW) / nCols;

    std::vector<std::vector<float>> strips(nCols, std::vector<float>(height, 0.0f));
    std::vector<float> sm(height, 0.0f);
    for (int c = 0; c < nCols; ++c) {
        int x0 = std::max(1, std::min(width - 2, static_cast<int>(marginX + c * colW)));
        int x1 = std::max(x0 + 1, std::min(width - 1, static_cast<int>(marginX + (c + 1) * colW)));
        float invW = 1.0f / std::max(1, x1 - x0);
        for (int y = 2; y < height - 2; ++y) {
            float sum = 0.0f;
            int rOff = y * width;
            for (int x = x0; x < x1; ++x) sum += hResp[rOff + x];
            strips[c][y] = sum * invW;
        }
        for (int pass = 0; pass < 3; ++pass) {
            sm = strips[c];
            for (int y = 2; y < height - 2; ++y) {
                strips[c][y] = sm[y - 1] * 0.25f + sm[y] * 0.5f + sm[y + 1] * 0.25f;
            }
        }
    }

    int midC = nCols / 2;
    std::vector<float> seedProfile(height, 0.0f);
    float maxSeed = 0.0f;
    for (int y = 2; y < height - 2; ++y) {
        float v = (strips[std::max(0, midC - 1)][y] + strips[midC][y] + strips[std::min(nCols - 1, midC + 1)][y]) / 3.0f;
        seedProfile[y] = v;
        if (v > maxSeed) maxSeed = v;
    }
    if (maxSeed < 12.0f) return {};

    int minGap = std::max(6, static_cast<int>(height * 0.045f + 0.5f));
    float peakFloor = std::max(10.0f, maxSeed * 0.20f);
    std::vector<std::pair<int, float>> candYs;
    for (int y = 3; y < height - 3; ++y) {
        float v = seedProfile[y];
        if (v >= peakFloor && v >= seedProfile[y - 1] && v >= seedProfile[y + 1]) {
            candYs.push_back({y, v});
        }
    }
    std::sort(candYs.begin(), candYs.end(), [](const std::pair<int, float>& a, const std::pair<int, float>& b) {
        return a.second > b.second;
    });

    std::vector<int> chosenSeeds;
    for (const auto& p : candYs) {
        if (chosenSeeds.size() >= 14) break;
        bool tooClose = false;
        for (int s : chosenSeeds) {
            int diff = s - p.first;
            if (diff < 0) diff = -diff;
            if (diff < minGap) { tooClose = true; break; }
        }
        if (!tooClose) chosenSeeds.push_back(p.first);
    }
    if (chosenSeeds.empty()) return {};

    int maxStep = std::max(3, std::min(10, static_cast<int>(height * 0.028f + 0.5f)));
    int minReqValid = static_cast<int>(nCols * 0.62f + 0.5f);
    std::vector<TracedRulingCurve> rawCurves;

    for (int seedY : chosenSeeds) {
        std::vector<float> ys(nCols, 0.0f);
        std::vector<uint8_t> valid(nCols, 0);
        std::vector<float> strengths(nCols, 0.0f);
        ys[midC] = static_cast<float>(seedY);
        valid[midC] = 1;
        strengths[midC] = seedProfile[seedY];
        float trackFloor = std::max(6.0f, seedProfile[seedY] * 0.26f);

        auto followDir = [&](int dir) {
            float curY = static_cast<float>(seedY);
            int missed = 0;
            for (int c = midC + dir; c >= 0 && c < nCols; c += dir) {
                int yc = std::max(2, std::min(height - 3, static_cast<int>(curY + 0.5f)));
                int yLo = std::max(2, yc - maxStep);
                int yHi = std::min(height - 3, yc + maxStep);
                int bestY = yc;
                float bestV = -1.0f;
                for (int yy = yLo; yy <= yHi; ++yy) {
                    float d = std::fabs(static_cast<float>(yy) - curY);
                    float sc = strips[c][yy] * (1.0f - 0.03f * d);
                    if (sc > bestV) {
                        bestV = sc;
                        bestY = yy;
                    }
                }
                float rawBest = strips[c][bestY];
                if (rawBest >= trackFloor) {
                    float wSum = 0.0f;
                    float wySum = 0.0f;
                    int cyLo = std::max(1, bestY - 2);
                    int cyHi = std::min(height - 2, bestY + 2);
                    for (int yy = cyLo; yy <= cyHi; ++yy) {
                        float w = strips[c][yy];
                        wSum += w;
                        wySum += w * static_cast<float>(yy);
                    }
                    float refined = (wSum > 1e-4f)
                        ? clampf(wySum / wSum, 1.0f, static_cast<float>(height - 2))
                        : static_cast<float>(bestY);
                    ys[c] = refined;
                    valid[c] = 1;
                    strengths[c] = rawBest;
                    curY = refined;
                    missed = 0;
                } else {
                    ys[c] = curY;
                    missed++;
                    if (missed > 2) break;
                }
            }
        };

        followDir(1);
        followDir(-1);

        std::vector<float> vals;
        vals.reserve(nCols);
        for (int c = 0; c < nCols; ++c) if (valid[c]) vals.push_back(ys[c]);
        if (static_cast<int>(vals.size()) < minReqValid) continue;

        size_t medIdx = vals.size() / 2;
        std::nth_element(vals.begin(), vals.begin() + medIdx, vals.end());
        float targetY = vals[medIdx];

        std::vector<float> offsets(nCols, 0.0f);
        float maxDevPx = 0.0f;
        float avgStr = 0.0f;
        int validUsed = 0;
        bool exceededLimit = false;
        for (int c = 0; c < nCols; ++c) {
            if (valid[c]) {
                float devPx = std::fabs(ys[c] - targetY);
                if (devPx > maxDevPx) maxDevPx = devPx;
                float dy = (ys[c] - targetY) / static_cast<float>(height);
                if (std::fabs(dy) > maxShiftFrac) {
                    valid[c] = 0;
                    exceededLimit = true;
                    continue;
                }
                offsets[c] = dy;
                avgStr += strengths[c];
                validUsed++;
            }
        }
        if (exceededLimit || (maxDevPx / static_cast<float>(height)) > maxShiftFrac || validUsed < minReqValid) continue;
        avgStr /= std::max(1, validUsed);

        std::vector<uint8_t> rawValid = valid;
        fillAndSmoothRulingCurve(offsets, valid);
        TracedRulingCurve curve;
        curve.meanCoord = clampf(targetY / static_cast<float>(height), 0.01f, 0.99f);
        curve.offsets = std::move(offsets);
        curve.rawValid = std::move(rawValid);
        curve.valid = std::move(valid);
        curve.strength = avgStr;
        rawCurves.push_back(std::move(curve));
    }

    if (rawCurves.empty()) return {};
    std::sort(rawCurves.begin(), rawCurves.end(), [](const TracedRulingCurve& a, const TracedRulingCurve& b) {
        return a.meanCoord < b.meanCoord;
    });
    return filterCoherentRulingCurves(std::move(rawCurves));
}

std::vector<TracedRulingCurve> traceVerticalRulingCurvesCpp(
    const std::vector<float>& vResp,
    int width,
    int height,
    int nRows,
    float maxShiftFrac
) {
    int marginY = std::max(2, static_cast<int>(height * 0.02f + 0.5f));
    int availH = std::max(16, height - marginY * 2);
    float rowH = static_cast<float>(availH) / nRows;

    std::vector<std::vector<float>> strips(nRows, std::vector<float>(width, 0.0f));
    std::vector<float> sm(width, 0.0f);
    for (int r = 0; r < nRows; ++r) {
        int y0 = std::max(1, std::min(height - 2, static_cast<int>(marginY + r * rowH)));
        int y1 = std::max(y0 + 1, std::min(height - 1, static_cast<int>(marginY + (r + 1) * rowH)));
        float invH = 1.0f / std::max(1, y1 - y0);
        for (int x = 2; x < width - 2; ++x) {
            float sum = 0.0f;
            for (int y = y0; y < y1; ++y) sum += vResp[y * width + x];
            strips[r][x] = sum * invH;
        }
        for (int pass = 0; pass < 3; ++pass) {
            sm = strips[r];
            for (int x = 2; x < width - 2; ++x) {
                strips[r][x] = sm[x - 1] * 0.25f + sm[x] * 0.5f + sm[x + 1] * 0.25f;
            }
        }
    }

    int midR = nRows / 2;
    std::vector<float> seedProfile(width, 0.0f);
    float maxSeed = 0.0f;
    for (int x = 2; x < width - 2; ++x) {
        float v = (strips[std::max(0, midR - 1)][x] + strips[midR][x] + strips[std::min(nRows - 1, midR + 1)][x]) / 3.0f;
        seedProfile[x] = v;
        if (v > maxSeed) maxSeed = v;
    }
    if (maxSeed < 14.0f) return {};

    int minGap = std::max(6, static_cast<int>(width * 0.05f + 0.5f));
    float peakFloor = std::max(12.0f, maxSeed * 0.24f);
    std::vector<std::pair<int, float>> candXs;
    for (int x = 3; x < width - 3; ++x) {
        float v = seedProfile[x];
        if (v >= peakFloor && v >= seedProfile[x - 1] && v >= seedProfile[x + 1]) {
            candXs.push_back({x, v});
        }
    }
    std::sort(candXs.begin(), candXs.end(), [](const std::pair<int, float>& a, const std::pair<int, float>& b) {
        return a.second > b.second;
    });

    std::vector<int> chosenSeeds;
    for (const auto& p : candXs) {
        if (chosenSeeds.size() >= 10) break;
        bool tooClose = false;
        for (int s : chosenSeeds) {
            int diff = s - p.first;
            if (diff < 0) diff = -diff;
            if (diff < minGap) { tooClose = true; break; }
        }
        if (!tooClose) chosenSeeds.push_back(p.first);
    }
    if (chosenSeeds.empty()) return {};

    int maxStep = std::max(3, std::min(9, static_cast<int>(width * 0.025f + 0.5f)));
    int minReqValid = static_cast<int>(nRows * 0.60f + 0.5f);
    std::vector<TracedRulingCurve> rawCurves;

    for (int seedX : chosenSeeds) {
        std::vector<float> xs(nRows, 0.0f);
        std::vector<uint8_t> valid(nRows, 0);
        std::vector<float> strengths(nRows, 0.0f);
        xs[midR] = static_cast<float>(seedX);
        valid[midR] = 1;
        strengths[midR] = seedProfile[seedX];
        float trackFloor = std::max(7.0f, seedProfile[seedX] * 0.28f);

        auto followDir = [&](int dir) {
            float curX = static_cast<float>(seedX);
            int missed = 0;
            for (int r = midR + dir; r >= 0 && r < nRows; r += dir) {
                int xc = std::max(2, std::min(width - 3, static_cast<int>(curX + 0.5f)));
                int xLo = std::max(2, xc - maxStep);
                int xHi = std::min(width - 3, xc + maxStep);
                int bestX = xc;
                float bestV = -1.0f;
                for (int xx = xLo; xx <= xHi; ++xx) {
                    float d = std::fabs(static_cast<float>(xx) - curX);
                    float sc = strips[r][xx] * (1.0f - 0.03f * d);
                    if (sc > bestV) {
                        bestV = sc;
                        bestX = xx;
                    }
                }
                float rawBest = strips[r][bestX];
                if (rawBest >= trackFloor) {
                    float wSum = 0.0f;
                    float wxSum = 0.0f;
                    int cxLo = std::max(1, bestX - 2);
                    int cxHi = std::min(width - 2, bestX + 2);
                    for (int xx = cxLo; xx <= cxHi; ++xx) {
                        float w = strips[r][xx];
                        wSum += w;
                        wxSum += w * static_cast<float>(xx);
                    }
                    float refined = (wSum > 1e-4f)
                        ? clampf(wxSum / wSum, 1.0f, static_cast<float>(width - 2))
                        : static_cast<float>(bestX);
                    xs[r] = refined;
                    valid[r] = 1;
                    strengths[r] = rawBest;
                    curX = refined;
                    missed = 0;
                } else {
                    xs[r] = curX;
                    missed++;
                    if (missed > 2) break;
                }
            }
        };

        followDir(1);
        followDir(-1);

        std::vector<float> vals;
        vals.reserve(nRows);
        for (int r = 0; r < nRows; ++r) if (valid[r]) vals.push_back(xs[r]);
        if (static_cast<int>(vals.size()) < minReqValid) continue;

        size_t medIdx = vals.size() / 2;
        std::nth_element(vals.begin(), vals.begin() + medIdx, vals.end());
        float targetX = vals[medIdx];

        std::vector<float> offsets(nRows, 0.0f);
        float maxDevPx = 0.0f;
        float avgStr = 0.0f;
        int validUsed = 0;
        bool exceededLimit = false;
        for (int r = 0; r < nRows; ++r) {
            if (valid[r]) {
                float devPx = std::fabs(xs[r] - targetX);
                if (devPx > maxDevPx) maxDevPx = devPx;
                float dx = (xs[r] - targetX) / static_cast<float>(width);
                if (std::fabs(dx) > maxShiftFrac) {
                    valid[r] = 0;
                    exceededLimit = true;
                    continue;
                }
                offsets[r] = dx;
                avgStr += strengths[r];
                validUsed++;
            }
        }
        if (exceededLimit || (maxDevPx / static_cast<float>(width)) > maxShiftFrac || validUsed < minReqValid) continue;
        avgStr /= std::max(1, validUsed);

        std::vector<uint8_t> rawValid = valid;
        fillAndSmoothRulingCurve(offsets, valid);
        TracedRulingCurve curve;
        curve.meanCoord = clampf(targetX / static_cast<float>(width), 0.01f, 0.99f);
        curve.offsets = std::move(offsets);
        curve.rawValid = std::move(rawValid);
        curve.valid = std::move(valid);
        curve.strength = avgStr;
        rawCurves.push_back(std::move(curve));
    }

    if (rawCurves.empty()) return {};
    std::sort(rawCurves.begin(), rawCurves.end(), [](const TracedRulingCurve& a, const TracedRulingCurve& b) {
        return a.meanCoord < b.meanCoord;
    });
    return filterCoherentRulingCurves(std::move(rawCurves));
}

inline float computeHighFreqInkGateCpp(float strokeDeficit, float localGradMag, float noiseSigma) {
    float deficitGate = std::max(1.8f, noiseSigma * 0.72f);
    float gradGate = std::max(5.5f, noiseSigma * 2.15f);
    if (strokeDeficit <= deficitGate || localGradMag <= gradGate * 0.5f) return 0.0f;
    float dT = clampf((strokeDeficit - deficitGate) / std::max(4.0f, noiseSigma * 2.4f), 0.0f, 1.0f);
    float gT = clampf((localGradMag - gradGate * 0.5f) / std::max(6.0f, gradGate * 1.4f), 0.0f, 1.0f);
    float dS = dT * dT * (3.0f - 2.0f * dT);
    float gS = gT * gT * (3.0f - 2.0f * gT);
    return dS * gS;
}

struct WordBoxCpp {
    float cx;
    float baseY;
    int w;
    int h;
};

// #2: Connected-Component / Word-Box Baseline Spline Tracer (RLSA + 4-connected BFS + baseline chaining)
std::vector<TracedRulingCurve> traceWordBoxBaselineCurvesCpp(
    const std::vector<float>& lum,
    const std::vector<double>& integ,
    int rad,
    int width,
    int height,
    float noiseSigma,
    int nCols,
    float maxShiftFrac
) {
    if (width < 40 || height < 40 || static_cast<int>(integ.size()) < (width + 1) * (height + 1)) return {};
    const int total = width * height;
    std::vector<uint8_t> mask(total, 0);

    int xLo = std::max(2, static_cast<int>(width * 0.02f + 0.5f));
    int xHi = std::min(width - 3, static_cast<int>(width * 0.98f + 0.5f));
    int yLo = std::max(2, static_cast<int>(height * 0.02f + 0.5f));
    int yHi = std::min(height - 3, static_cast<int>(height * 0.98f + 0.5f));

    float inkGate = std::max(6.5f, noiseSigma * 2.6f);
    float inkNorm = std::max(24.0f, inkGate * 4.2f);
    for (int y = yLo; y <= yHi; ++y) {
        int rOff = y * width;
        for (int x = xLo; x <= xHi; ++x) {
            float mean = static_cast<float>(queryIntegralMean(integ, width, height, x, y, rad));
            float diff = mean - lum[rOff + x];
            if (diff > inkGate) {
                float gradH = std::fabs(lum[rOff + x + 1] - lum[rOff + x - 1]);
                float gradV = std::fabs(lum[(y + 1) * width + x] - lum[(y - 1) * width + x]);
                float hf = computeHighFreqInkGateCpp(diff, gradH + gradV, noiseSigma);
                float strength = clampf(((diff - inkGate) / inkNorm) * (0.4f + 0.6f * hf), 0.0f, 1.0f);
                if (strength > 0.22f) mask[rOff + x] = 1;
            }
        }
    }

    // 1D horizontal RLSA smearing merges characters of the same word cleanly
    int rlsaGap = std::max(3, std::min(7, width / 56));
    for (int y = yLo; y <= yHi; ++y) {
        int rOff = y * width;
        int lastOn = -999;
        for (int x = xLo; x <= xHi; ++x) {
            if (mask[rOff + x]) {
                int gap = x - lastOn;
                if (gap >= 2 && gap <= rlsaGap + 1) {
                    for (int fx = lastOn + 1; fx < x; ++fx) mask[rOff + fx] = 1;
                }
                lastOn = x;
            }
        }
    }

    std::vector<uint8_t> visited(total, 0);
    std::vector<int> queue(total, 0);
    int maxBoxH = std::max(10, static_cast<int>(height * 0.055f + 0.5f));
    int minBoxW = std::max(4, static_cast<int>(width * 0.014f + 0.5f));
    int maxBoxW = static_cast<int>(width * 0.44f + 0.5f);

    std::vector<WordBoxCpp> boxes;
    boxes.reserve(96);
    for (int y = yLo; y <= yHi; ++y) {
        int rOff = y * width;
        for (int x = xLo; x <= xHi; ++x) {
            int startIdx = rOff + x;
            if (!mask[startIdx] || visited[startIdx]) continue;
            int qHead = 0, qTail = 0;
            queue[qTail++] = startIdx;
            visited[startIdx] = 1;

            int minX = x, maxX = x, minY = y, maxY = y, area = 0;
            while (qHead < qTail) {
                int cur = queue[qHead++];
                int cy = cur / width;
                int cx = cur - cy * width;
                area++;
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cy < minY) minY = cy;
                if (cy > maxY) maxY = cy;

                if (cx > xLo && mask[cur - 1] && !visited[cur - 1]) { visited[cur - 1] = 1; queue[qTail++] = cur - 1; }
                if (cx < xHi && mask[cur + 1] && !visited[cur + 1]) { visited[cur + 1] = 1; queue[qTail++] = cur + 1; }
                if (cy > yLo && mask[cur - width] && !visited[cur - width]) { visited[cur - width] = 1; queue[qTail++] = cur - width; }
                if (cy < yHi && mask[cur + width] && !visited[cur + width]) { visited[cur + width] = 1; queue[qTail++] = cur + width; }
            }

            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            if (bw >= minBoxW && bw <= maxBoxW && bh >= 2 && bh <= maxBoxH &&
                bw >= static_cast<int>(bh * 0.72f + 0.5f) && area >= 6) {
                boxes.push_back({(minX + maxX) * 0.5f, minY + bh * 0.80f, bw, bh});
            }
        }
    }

    if (boxes.size() < 4) return {};
    std::sort(boxes.begin(), boxes.end(), [](const WordBoxCpp& a, const WordBoxCpp& b) {
        return a.cx < b.cx;
    });

    std::vector<int> heights(boxes.size());
    for (size_t i = 0; i < boxes.size(); ++i) heights[i] = boxes[i].h;
    size_t medIdx = heights.size() / 2;
    std::nth_element(heights.begin(), heights.begin() + medIdx, heights.end());
    float medianH = std::max(3.0f, static_cast<float>(heights[medIdx]));
    float dyTol = std::max(3.5f, medianH * 0.65f);
    float maxGapX = width * 0.30f;

    std::vector<uint8_t> used(boxes.size(), 0);
    int marginX = std::max(2, static_cast<int>(width * 0.02f + 0.5f));
    int availW = std::max(16, width - marginX * 2);
    float colW = static_cast<float>(availW) / nCols;
    float minWordSpan = width * 0.38f;
    int minValidCols = std::max(4, static_cast<int>(nCols * 0.34f + 0.5f));

    std::vector<TracedRulingCurve> curves;
    for (size_t seedIdx = 0; seedIdx < boxes.size(); ++seedIdx) {
        if (used[seedIdx]) continue;
        const WordBoxCpp& seed = boxes[seedIdx];
        if (seed.cx > width * 0.62f) continue;

        std::vector<WordBoxCpp> chain;
        chain.reserve(16);
        chain.push_back(seed);
        used[seedIdx] = 1;
        float curX = seed.cx;
        float curY = seed.baseY;

        while (true) {
            int bestIdx = -1;
            float bestScore = 1e30f;
            for (size_t j = seedIdx + 1; j < boxes.size(); ++j) {
                if (used[j]) continue;
                const WordBoxCpp& cand = boxes[j];
                float dx = cand.cx - curX;
                if (dx <= 2.0f) continue;
                if (dx > maxGapX) break;
                float dy = std::fabs(cand.baseY - curY);
                if (dy <= dyTol && std::fabs(static_cast<float>(cand.h) - medianH) <= medianH * 0.85f) {
                    float score = dy + dx * 0.03f;
                    if (score < bestScore) {
                        bestScore = score;
                        bestIdx = static_cast<int>(j);
                    }
                }
            }
            if (bestIdx == -1) break;
            const WordBoxCpp& nextBox = boxes[bestIdx];
            used[bestIdx] = 1;
            chain.push_back(nextBox);
            curX = nextBox.cx;
            curY = nextBox.baseY;
        }

        if (chain.size() < 4 || (chain.back().cx - chain.front().cx) < minWordSpan) continue;

        std::vector<float> sumY(nCols, 0.0f);
        std::vector<int> cnt(nCols, 0);
        for (const auto& wb : chain) {
            int col = std::max(0, std::min(nCols - 1, static_cast<int>((wb.cx - marginX) / colW)));
            sumY[col] += wb.baseY;
            cnt[col]++;
        }
        std::vector<uint8_t> valid(nCols, 0);
        std::vector<float> vals;
        vals.reserve(nCols);
        std::vector<float> ys(nCols, 0.0f);
        for (int c = 0; c < nCols; ++c) {
            if (cnt[c] > 0) {
                valid[c] = 1;
                ys[c] = sumY[c] / static_cast<float>(cnt[c]);
                vals.push_back(ys[c]);
            }
        }
        if (static_cast<int>(vals.size()) < minValidCols) continue;

        size_t yMedIdx = vals.size() / 2;
        std::nth_element(vals.begin(), vals.begin() + yMedIdx, vals.end());
        float targetY = vals[yMedIdx];

        std::vector<float> offsets(nCols, 0.0f);
        bool exceeded = false;
        for (int c = 0; c < nCols; ++c) {
            if (valid[c]) {
                float dy = (ys[c] - targetY) / static_cast<float>(height);
                if (std::fabs(dy) > maxShiftFrac) { exceeded = true; break; }
                offsets[c] = dy;
            }
        }
        if (exceeded) continue;

        std::vector<uint8_t> rawValid = valid;
        fillAndSmoothRulingCurve(offsets, valid);
        TracedRulingCurve curve;
        curve.meanCoord = clampf(targetY / static_cast<float>(height), 0.01f, 0.99f);
        curve.offsets = std::move(offsets);
        curve.rawValid = std::move(rawValid);
        curve.valid = std::move(valid);
        curve.strength = 26.0f + static_cast<float>(chain.size()) * 2.0f;
        curves.push_back(std::move(curve));
    }

    if (curves.empty()) return {};
    std::sort(curves.begin(), curves.end(), [](const TracedRulingCurve& a, const TracedRulingCurve& b) {
        return a.meanCoord < b.meanCoord;
    });
    return filterCoherentRulingCurves(std::move(curves));
}

void enforceMonotonicRulingFieldCpp(std::vector<float>& dx, std::vector<float>& dy, int w, int h) {
    if (h >= 2) {
        float maxDv = std::max(0.008f, 0.45f / static_cast<float>(h - 1));
        for (int x = 0; x < w; ++x) {
            for (int y = 1; y < h; ++y) {
                float prev = dy[(y - 1) * w + x];
                float cur = dy[y * w + x];
                float diff = cur - prev;
                if (std::fabs(diff) > maxDv) {
                    dy[y * w + x] = prev + clampf(diff, -maxDv, maxDv);
                }
            }
        }
    }
    if (w >= 2) {
        float maxDu = std::max(0.008f, 0.45f / static_cast<float>(w - 1));
        for (int y = 0; y < h; ++y) {
            int row = y * w;
            for (int x = 1; x < w; ++x) {
                float prev = dx[row + x - 1];
                float cur = dx[row + x];
                float diff = cur - prev;
                if (std::fabs(diff) > maxDu) {
                    dx[row + x] = prev + clampf(diff, -maxDu, maxDu);
                }
            }
        }
    }
}

void solveArapMesh2DCpp(
    int gridW,
    int gridH,
    float aspect,
    const std::vector<TracedRulingCurve>& hCurves,
    const std::vector<TracedRulingCurve>& vCurves,
    float maxShiftDx,
    float maxShiftDy,
    std::vector<float>& outDx,
    std::vector<float>& outDy
) {
    const int n = gridW * gridH;
    const float safeAspect = clampf(aspect, 0.35f, 3.0f);
    std::vector<float> restX(n, 0.0f);
    std::vector<float> restY(n, 0.0f);
    for (int gy = 0; gy < gridH; ++gy) {
        float v = static_cast<float>(gy) / std::max(1, gridH - 1);
        int row = gy * gridW;
        for (int gx = 0; gx < gridW; ++gx) {
            float u = static_cast<float>(gx) / std::max(1, gridW - 1);
            restX[row + gx] = u * safeAspect;
            restY[row + gx] = v;
        }
    }

    std::vector<float> dataX(n, 0.0f), wX(n, 0.0f);
    std::vector<float> dataY(n, 0.0f), wY(n, 0.0f);

    // 1. Horizontal line-straightness / border flattening constraints
    if (!hCurves.empty()) {
        for (const auto& c : hCurves) {
            float gyF = c.meanCoord * static_cast<float>(gridH - 1);
            int j0 = std::max(0, std::min(gridH - 2, static_cast<int>(gyF)));
            int j1 = j0 + 1;
            float ty = clampf(gyF - static_cast<float>(j0), 0.0f, 1.0f);
            float w0 = 1.0f - ty;
            float w1 = ty;
            for (int gx = 0; gx < gridW; ++gx) {
                float obsW = c.rawValid[gx] ? 4.2f : 0.70f;
                float dy = clampf(c.offsets[gx], -maxShiftDy, maxShiftDy);
                int k0 = j0 * gridW + gx;
                int k1 = j1 * gridW + gx;
                dataY[k0] += (obsW * w0) * (restY[k0] + dy);
                wY[k0] += obsW * w0;
                dataY[k1] += (obsW * w1) * (restY[k1] + dy);
                wY[k1] += obsW * w1;
            }
        }
        const auto& first = hCurves.front();
        int firstRow = std::max(0, std::min(gridH - 1, static_cast<int>(first.meanCoord * static_cast<float>(gridH - 1))));
        for (int gy = 0; gy < firstRow; ++gy) {
            float falloff = 1.0f - static_cast<float>(firstRow - gy) / std::max(1.0f, static_cast<float>(firstRow)) * 0.25f;
            int row = gy * gridW;
            for (int gx = 0; gx < gridW; ++gx) {
                float extW = (first.rawValid[gx] ? 1.15f : 0.30f) * falloff;
                float dy = clampf(first.offsets[gx], -maxShiftDy, maxShiftDy);
                dataY[row + gx] += extW * (restY[row + gx] + dy);
                wY[row + gx] += extW;
            }
        }
        const auto& last = hCurves.back();
        int lastRow = std::max(0, std::min(gridH - 1, static_cast<int>(last.meanCoord * static_cast<float>(gridH - 1) + 0.5f)));
        for (int gy = lastRow + 1; gy < gridH; ++gy) {
            float falloff = 1.0f - static_cast<float>(gy - lastRow) / std::max(1.0f, static_cast<float>(gridH - 1 - lastRow)) * 0.25f;
            int row = gy * gridW;
            for (int gx = 0; gx < gridW; ++gx) {
                float extW = (last.rawValid[gx] ? 1.15f : 0.30f) * falloff;
                float dy = clampf(last.offsets[gx], -maxShiftDy, maxShiftDy);
                dataY[row + gx] += extW * (restY[row + gx] + dy);
                wY[row + gx] += extW;
            }
        }
    }

    // 2. Vertical border / column straightness constraints
    if (!vCurves.empty()) {
        for (const auto& c : vCurves) {
            float gxF = c.meanCoord * static_cast<float>(gridW - 1);
            int i0 = std::max(0, std::min(gridW - 2, static_cast<int>(gxF)));
            int i1 = i0 + 1;
            float tx = clampf(gxF - static_cast<float>(i0), 0.0f, 1.0f);
            float w0 = 1.0f - tx;
            float w1 = tx;
            for (int gy = 0; gy < gridH; ++gy) {
                float obsW = c.rawValid[gy] ? 4.2f : 0.70f;
                float dxScaled = clampf(c.offsets[gy], -maxShiftDx, maxShiftDx) * safeAspect;
                int row = gy * gridW;
                int k0 = row + i0;
                int k1 = row + i1;
                dataX[k0] += (obsW * w0) * (restX[k0] + dxScaled);
                wX[k0] += obsW * w0;
                dataX[k1] += (obsW * w1) * (restX[k1] + dxScaled);
                wX[k1] += obsW * w1;
            }
        }
        const auto& first = vCurves.front();
        int firstCol = std::max(0, std::min(gridW - 1, static_cast<int>(first.meanCoord * static_cast<float>(gridW - 1))));
        for (int gx = 0; gx < firstCol; ++gx) {
            float falloff = 1.0f - static_cast<float>(firstCol - gx) / std::max(1.0f, static_cast<float>(firstCol)) * 0.25f;
            for (int gy = 0; gy < gridH; ++gy) {
                float extW = (first.rawValid[gy] ? 1.15f : 0.30f) * falloff;
                float dxScaled = clampf(first.offsets[gy], -maxShiftDx, maxShiftDx) * safeAspect;
                int idx = gy * gridW + gx;
                dataX[idx] += extW * (restX[idx] + dxScaled);
                wX[idx] += extW;
            }
        }
        const auto& last = vCurves.back();
        int lastCol = std::max(0, std::min(gridW - 1, static_cast<int>(last.meanCoord * static_cast<float>(gridW - 1) + 0.5f)));
        for (int gx = lastCol + 1; gx < gridW; ++gx) {
            float falloff = 1.0f - static_cast<float>(gx - lastCol) / std::max(1.0f, static_cast<float>(gridW - 1 - lastCol)) * 0.25f;
            for (int gy = 0; gy < gridH; ++gy) {
                float extW = (last.rawValid[gy] ? 1.15f : 0.30f) * falloff;
                float dxScaled = clampf(last.offsets[gy], -maxShiftDx, maxShiftDx) * safeAspect;
                int idx = gy * gridW + gx;
                dataX[idx] += extW * (restX[idx] + dxScaled);
                wX[idx] += extW;
            }
        }
    }

    // Warm-start state via smooth curve interpolation so wide blank interiors start near true surface
    std::vector<float> curX = restX;
    std::vector<float> curY = restY;
    if (!hCurves.empty()) {
        for (int gy = 0; gy < gridH; ++gy) {
            float v = static_cast<float>(gy) / std::max(1, gridH - 1);
            int row = gy * gridW;
            if (v <= hCurves.front().meanCoord) {
                const auto& c0 = hCurves.front();
                for (int gx = 0; gx < gridW; ++gx) curY[row + gx] = restY[row + gx] + clampf(c0.offsets[gx], -maxShiftDy, maxShiftDy);
            } else if (v >= hCurves.back().meanCoord) {
                const auto& cLast = hCurves.back();
                for (int gx = 0; gx < gridW; ++gx) curY[row + gx] = restY[row + gx] + clampf(cLast.offsets[gx], -maxShiftDy, maxShiftDy);
            } else {
                size_t lo = 0;
                for (size_t k = 0; k + 1 < hCurves.size(); ++k) {
                    if (v >= hCurves[k].meanCoord && v <= hCurves[k + 1].meanCoord) { lo = k; break; }
                }
                const auto& a = hCurves[lo];
                const auto& b = hCurves[lo + 1];
                float t = clampf((v - a.meanCoord) / std::max(1e-4f, b.meanCoord - a.meanCoord), 0.0f, 1.0f);
                float s = t * t * (3.0f - 2.0f * t);
                for (int gx = 0; gx < gridW; ++gx) {
                    float dy = clampf(a.offsets[gx] + (b.offsets[gx] - a.offsets[gx]) * s, -maxShiftDy, maxShiftDy);
                    curY[row + gx] = restY[row + gx] + dy;
                }
            }
        }
    } else {
        for (int i = 0; i < n; ++i) if (wY[i] > 0.05f) curY[i] = dataY[i] / wY[i];
    }

    if (!vCurves.empty()) {
        for (int gx = 0; gx < gridW; ++gx) {
            float u = static_cast<float>(gx) / std::max(1, gridW - 1);
            if (u <= vCurves.front().meanCoord) {
                const auto& c0 = vCurves.front();
                for (int gy = 0; gy < gridH; ++gy) {
                    int idx = gy * gridW + gx;
                    curX[idx] = restX[idx] + clampf(c0.offsets[gy], -maxShiftDx, maxShiftDx) * safeAspect;
                }
            } else if (u >= vCurves.back().meanCoord) {
                const auto& cLast = vCurves.back();
                for (int gy = 0; gy < gridH; ++gy) {
                    int idx = gy * gridW + gx;
                    curX[idx] = restX[idx] + clampf(cLast.offsets[gy], -maxShiftDx, maxShiftDx) * safeAspect;
                }
            } else {
                size_t lo = 0;
                for (size_t k = 0; k + 1 < vCurves.size(); ++k) {
                    if (u >= vCurves[k].meanCoord && u <= vCurves[k + 1].meanCoord) { lo = k; break; }
                }
                const auto& a = vCurves[lo];
                const auto& b = vCurves[lo + 1];
                float t = clampf((u - a.meanCoord) / std::max(1e-4f, b.meanCoord - a.meanCoord), 0.0f, 1.0f);
                float s = t * t * (3.0f - 2.0f * t);
                for (int gy = 0; gy < gridH; ++gy) {
                    int idx = gy * gridW + gx;
                    float dx = clampf(a.offsets[gy] + (b.offsets[gy] - a.offsets[gy]) * s, -maxShiftDx, maxShiftDx);
                    curX[idx] = restX[idx] + dx * safeAspect;
                }
            }
        }
    } else {
        for (int i = 0; i < n; ++i) if (wX[i] > 0.05f) curX[i] = dataX[i] / wX[i];
    }

    std::vector<float> initX = curX;
    std::vector<float> initY = curY;
    std::vector<float> cosR(n, 1.0f), sinR(n, 0.0f);

    const float du = safeAspect / std::max(1, gridW - 1);
    const float dv = 1.0f / std::max(1, gridH - 1);
    const float regId = 0.08f * (du * du + dv * dv);
    const float wArap = 1.45f;
    const float wAnchor = 0.002f;
    const float maxDxScaled = maxShiftDx * safeAspect;

    // 3. Alternating Local-Global 2D ARAP Solver (20 outer iterations)
    for (int iter = 0; iter < 20; ++iter) {
        // Local step: Closed-form 2D rigid rotation R_k per vertex
        for (int gy = 0; gy < gridH; ++gy) {
            int row = gy * gridW;
            for (int gx = 0; gx < gridW; ++gx) {
                int k = row + gx;
                float a = regId;
                float b = 0.0f;
                float xk = curX[k], yk = curY[k];
                float rxk = restX[k], ryk = restY[k];
                if (gx > 0) {
                    int nb = k - 1;
                    float ex = restX[nb] - rxk, ey = restY[nb] - ryk;
                    float dxp = curX[nb] - xk, dyp = curY[nb] - yk;
                    a += dxp * ex + dyp * ey;
                    b += dyp * ex - dxp * ey;
                }
                if (gx + 1 < gridW) {
                    int nb = k + 1;
                    float ex = restX[nb] - rxk, ey = restY[nb] - ryk;
                    float dxp = curX[nb] - xk, dyp = curY[nb] - yk;
                    a += dxp * ex + dyp * ey;
                    b += dyp * ex - dxp * ey;
                }
                if (gy > 0) {
                    int nb = k - gridW;
                    float ex = restX[nb] - rxk, ey = restY[nb] - ryk;
                    float dxp = curX[nb] - xk, dyp = curY[nb] - yk;
                    a += dxp * ex + dyp * ey;
                    b += dyp * ex - dxp * ey;
                }
                if (gy + 1 < gridH) {
                    int nb = k + gridW;
                    float ex = restX[nb] - rxk, ey = restY[nb] - ryk;
                    float dxp = curX[nb] - xk, dyp = curY[nb] - yk;
                    a += dxp * ex + dyp * ey;
                    b += dyp * ex - dxp * ey;
                }
                float len = std::sqrt(a * a + b * b);
                if (len > 1e-6f) {
                    float cR = a / len;
                    float sR = b / len;
                    if (cR < 0.970f) {
                        sR = clampf(sR, -0.242f, 0.242f);
                        cR = std::sqrt(std::max(0.0f, 1.0f - sR * sR));
                    }
                    cosR[k] = cR;
                    sinR[k] = sR;
                } else {
                    cosR[k] = 1.0f;
                    sinR[k] = 0.0f;
                }
            }
        }

        // Global step: 2 Gauss-Seidel passes
        for (int gs = 0; gs < 2; ++gs) {
            for (int gy = 0; gy < gridH; ++gy) {
                int row = gy * gridW;
                for (int gx = 0; gx < gridW; ++gx) {
                    int k = row + gx;
                    float rxk = restX[k], ryk = restY[k];
                    float ck = cosR[k], sk = sinR[k];
                    float wPriorX = (wX[k] < 0.5f) ? 0.35f : 0.0f;
                    float wPriorY = (wY[k] < 0.5f) ? 0.35f : 0.0f;

                    float rhsX = dataX[k] + wPriorX * initX[k] + wAnchor * rxk;
                    float rhsY = dataY[k] + wPriorY * initY[k] + wAnchor * ryk;
                    float denX = wX[k] + wPriorX + wAnchor;
                    float denY = wY[k] + wPriorY + wAnchor;

                    if (gx > 0) {
                        int nb = k - 1;
                        float mc = 0.5f * (ck + cosR[nb]), ms = 0.5f * (sk + sinR[nb]);
                        float rx = rxk - restX[nb], ry = ryk - restY[nb];
                        rhsX += wArap * (curX[nb] + (mc * rx - ms * ry));
                        rhsY += wArap * (curY[nb] + (ms * rx + mc * ry));
                        denX += wArap; denY += wArap;
                    }
                    if (gx + 1 < gridW) {
                        int nb = k + 1;
                        float mc = 0.5f * (ck + cosR[nb]), ms = 0.5f * (sk + sinR[nb]);
                        float rx = rxk - restX[nb], ry = ryk - restY[nb];
                        rhsX += wArap * (curX[nb] + (mc * rx - ms * ry));
                        rhsY += wArap * (curY[nb] + (ms * rx + mc * ry));
                        denX += wArap; denY += wArap;
                    }
                    if (gy > 0) {
                        int nb = k - gridW;
                        float mc = 0.5f * (ck + cosR[nb]), ms = 0.5f * (sk + sinR[nb]);
                        float rx = rxk - restX[nb], ry = ryk - restY[nb];
                        rhsX += wArap * (curX[nb] + (mc * rx - ms * ry));
                        rhsY += wArap * (curY[nb] + (ms * rx + mc * ry));
                        denX += wArap; denY += wArap;
                    }
                    if (gy + 1 < gridH) {
                        int nb = k + gridW;
                        float mc = 0.5f * (ck + cosR[nb]), ms = 0.5f * (sk + sinR[nb]);
                        float rx = rxk - restX[nb], ry = ryk - restY[nb];
                        rhsX += wArap * (curX[nb] + (mc * rx - ms * ry));
                        rhsY += wArap * (curY[nb] + (ms * rx + mc * ry));
                        denX += wArap; denY += wArap;
                    }

                    curX[k] = clampf(rhsX / std::max(1e-5f, denX), rxk - maxDxScaled * 1.15f, rxk + maxDxScaled * 1.15f);
                    curY[k] = clampf(rhsY / std::max(1e-5f, denY), ryk - maxShiftDy * 1.15f, ryk + maxShiftDy * 1.15f);
                }
            }
        }
    }

    outDx.resize(n);
    outDy.resize(n);
    for (int i = 0; i < n; ++i) {
        outDx[i] = clampf((curX[i] - restX[i]) / safeAspect, -maxShiftDx, maxShiftDx);
        outDy[i] = clampf(curY[i] - restY[i], -maxShiftDy, maxShiftDy);
    }
    enforceMonotonicRulingFieldCpp(outDx, outDy, gridW, gridH);
}

bool buildRulingSurfaceCpp(
    const std::vector<float>& lum,
    const std::vector<float>& rCh,
    const std::vector<float>& gCh,
    const std::vector<float>& bCh,
    const std::vector<double>& integ,
    int rad,
    int width,
    int height,
    float maxShiftFrac,
    bool enableH,
    bool enableV,
    int outW,
    int outH,
    std::vector<float>& outDx,
    std::vector<float>& outDy,
    bool& hasHCurves,
    bool& hasVCurves
) {
    outDx.assign(outW * outH, 0.0f);
    outDy.assign(outW * outH, 0.0f);
    hasHCurves = false;
    hasVCurves = false;
    if (width < 80 || height < 80) return false;

    float noiseSigma = estimatePreviewNoiseSigmaCpp(lum, width, height);
    float gradFloor = std::max(7.0f, noiseSigma * 2.4f);

    std::vector<float> hResp(width * height, 0.0f);
    std::vector<float> vResp(width * height, 0.0f);
    for (int y = 1; y < height - 1; ++y) {
        int rUp = (y - 1) * width;
        int rCur = y * width;
        int rDn = (y + 1) * width;
        for (int x = 1; x < width - 1; ++x) {
            float dyL = std::fabs(lum[rDn + x] - lum[rUp + x]);
            float dyC = (std::fabs(rCh[rDn + x] - rCh[rUp + x]) +
                         std::fabs(gCh[rDn + x] - gCh[rUp + x]) +
                         std::fabs(bCh[rDn + x] - bCh[rUp + x])) * 0.35f;
            float dxL = std::fabs(lum[rCur + x + 1] - lum[rCur + x - 1]);
            float dxC = (std::fabs(rCh[rCur + x + 1] - rCh[rCur + x - 1]) +
                         std::fabs(gCh[rCur + x + 1] - gCh[rCur + x - 1]) +
                         std::fabs(bCh[rCur + x + 1] - bCh[rCur + x - 1])) * 0.35f;
            float gv = std::max(dyL, dyC);
            float gh = std::max(dxL, dxC);
            if (gv > gradFloor && gv >= gh * 0.65f) {
                hResp[rCur + x] = std::min(140.0f, gv - gradFloor);
            }
            if (gh > gradFloor && gh >= gv * 0.65f) {
                vResp[rCur + x] = std::min(140.0f, gh - gradFloor);
            }
        }
    }

    std::vector<TracedRulingCurve> rawHCurves = enableH
        ? traceHorizontalRulingCurvesCpp(hResp, width, height, outW, maxShiftFrac)
        : std::vector<TracedRulingCurve>{};
    std::vector<TracedRulingCurve> wordCurves = enableH
        ? traceWordBoxBaselineCurvesCpp(lum, integ, rad, width, height, noiseSigma, outW, maxShiftFrac)
        : std::vector<TracedRulingCurve>{};
    std::vector<TracedRulingCurve> hCurves;
    if (rawHCurves.empty()) {
        hCurves = std::move(wordCurves);
    } else if (wordCurves.empty()) {
        hCurves = std::move(rawHCurves);
    } else {
        hCurves = std::move(rawHCurves);
        hCurves.reserve(hCurves.size() + wordCurves.size());
        for (auto& wc : wordCurves) {
            hCurves.push_back(std::move(wc));
        }
        std::sort(hCurves.begin(), hCurves.end(), [](const TracedRulingCurve& a, const TracedRulingCurve& b) {
            return a.meanCoord < b.meanCoord;
        });
        hCurves = filterCoherentRulingCurves(std::move(hCurves));
    }

    std::vector<TracedRulingCurve> vCurves = enableV
        ? traceVerticalRulingCurvesCpp(vResp, width, height, outH, maxShiftFrac * 0.85f)
        : std::vector<TracedRulingCurve>{};

    float hMaxWave = 0.0f;
    for (const auto& c : hCurves) hMaxWave = std::max(hMaxWave, rulingCurveMaxAbs(c));
    float vMaxWave = 0.0f;
    for (const auto& c : vCurves) vMaxWave = std::max(vMaxWave, rulingCurveMaxAbs(c));

    hasHCurves = !hCurves.empty() && hMaxWave >= 0.0040f;
    hasVCurves = !vCurves.empty() && vMaxWave >= 0.0045f;
    if (!hasHCurves && !hasVCurves) return false;

    solveArapMesh2DCpp(
        outW,
        outH,
        static_cast<float>(width) / std::max(1, height),
        hasHCurves ? hCurves : std::vector<TracedRulingCurve>{},
        hasVCurves ? vCurves : std::vector<TracedRulingCurve>{},
        maxShiftFrac * 0.85f,
        maxShiftFrac,
        outDx,
        outDy
    );
    return true;
}

DewarpGrid estimateFlatbedDeskewAndDewarp(
    const uint8_t* srcBytes,
    int sw,
    int sh,
    int stride,
    const double H[9],
    const std::vector<Pt>& topCtrl,
    const std::vector<Pt>& rightCtrl,
    const std::vector<Pt>& bottomCtrl,
    const std::vector<Pt>& leftCtrl,
    const std::vector<int>& topSegModes,
    const std::vector<int>& rightSegModes,
    const std::vector<int>& bottomSegModes,
    const std::vector<int>& leftSegModes,
    bool hasCurves,
    int dw,
    int dh,
    float ocrSkewHintDeg,
    float manualSkewDeg,
    bool flatbedDewarp,
    int dewarpMode
) {
    DewarpGrid grid;
    if (!flatbedDewarp || dewarpMode == 3) {
        if (std::fabs(manualSkewDeg) >= 0.05f) {
            grid.deskewDeg = clampf(manualSkewDeg, -6.0f, 6.0f);
        }
        grid.active = false;
        return grid;
    }

    // Step 1: Precompute fast low-res preview subGray (pw x ph, ~240x320) directly from sensor
    int pw = std::max(120, std::min(360, dw / 5));
    int ph = std::max(120, static_cast<int>(pw * (static_cast<float>(dh) / std::max(1, dw))));
    if (ph > 460) {
        pw = std::max(100, static_cast<int>(pw * (460.0f / ph)));
        ph = 460;
    }

    NormalCurveEdge topN = hasCurves ? buildNormalCurveEdge(topCtrl, topSegModes) : NormalCurveEdge{};
    NormalCurveEdge botN = hasCurves ? buildNormalCurveEdge(bottomCtrl, bottomSegModes) : NormalCurveEdge{};
    NormalCurveEdge leftN = hasCurves ? buildNormalCurveEdge(leftCtrl, leftSegModes) : NormalCurveEdge{};
    NormalCurveEdge rightN = hasCurves ? buildNormalCurveEdge(rightCtrl, rightSegModes) : NormalCurveEdge{};
    const bool anyCurveActive = topN.active || botN.active || leftN.active || rightN.active;

    std::vector<float> subGray(pw * ph, 255.0f);
    std::vector<float> subR(pw * ph, 255.0f);
    std::vector<float> subG(pw * ph, 255.0f);
    std::vector<float> subB(pw * ph, 255.0f);
    for (int y = 0; y < ph; ++y) {
        float v = static_cast<float>(y) / std::max(1, ph - 1);
        float syV = v * v * (3.0f - 2.0f * v);
        Pt dL = leftN.active ? evalNormalEdgeDelta(leftN, applyHomography(H, 0.0f, v)) : Pt{0.0f, 0.0f};
        Pt dR = rightN.active ? evalNormalEdgeDelta(rightN, applyHomography(H, 1.0f, v)) : Pt{0.0f, 0.0f};
        for (int x = 0; x < pw; ++x) {
            float u = static_cast<float>(x) / std::max(1, pw - 1);
            Pt mapped = applyHomography(H, u, v);
            if (anyCurveActive) {
                float sxU = u * u * (3.0f - 2.0f * u);
                if (topN.active) {
                    Pt dT = evalNormalEdgeDelta(topN, applyHomography(H, u, 0.0f));
                    mapped.x += (1.0f - syV) * dT.x;
                    mapped.y += (1.0f - syV) * dT.y;
                }
                if (botN.active) {
                    Pt dB = evalNormalEdgeDelta(botN, applyHomography(H, u, 1.0f));
                    mapped.x += syV * dB.x;
                    mapped.y += syV * dB.y;
                }
                if (leftN.active) {
                    mapped.x += (1.0f - sxU) * dL.x;
                    mapped.y += (1.0f - sxU) * dL.y;
                }
                if (rightN.active) {
                    mapped.x += sxU * dR.x;
                    mapped.y += sxU * dR.y;
                }
            }
            if (mapped.x < 0.005f || mapped.x > 0.995f || mapped.y < 0.005f || mapped.y > 0.995f) {
                subGray[y * pw + x] = 255.0f;
                subR[y * pw + x] = 255.0f;
                subG[y * pw + x] = 255.0f;
                subB[y * pw + x] = 255.0f;
                continue;
            }
            int sx = std::max(0, std::min(sw - 1, static_cast<int>(mapped.x * (sw - 1) + 0.5f)));
            int sy = std::max(0, std::min(sh - 1, static_cast<int>(mapped.y * (sh - 1) + 0.5f)));
            const uint8_t* p = srcBytes + sy * stride + sx * 4;
            int pIdx = y * pw + x;
            subR[pIdx] = p[0];
            subG[pIdx] = p[1];
            subB[pIdx] = p[2];
            subGray[pIdx] = 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
        }
    }

    std::vector<double> integ;
    buildIntegral(subGray, pw, ph, integ);
    int rad = std::max(3, std::min(pw, ph) / 32);

    // Collect horizontal printed strokes and orthogonal table columns
    std::vector<Pt> inkPtsTop, inkPtsBot, allInkPts, vertPts;
    inkPtsTop.reserve((pw * ph) / 10);
    inkPtsBot.reserve((pw * ph) / 10);
    allInkPts.reserve((pw * ph) / 8);
    vertPts.reserve((pw * ph) / 16);

    int x0 = static_cast<int>(pw * 0.07f), x1 = static_cast<int>(pw * 0.93f);
    int y0 = static_cast<int>(ph * 0.05f), y1 = static_cast<int>(ph * 0.95f);
    float cx = pw * 0.5f, cy = ph * 0.5f;

    for (int y = y0; y < y1; ++y) {
        for (int x = x0; x < x1; ++x) {
            float mean = static_cast<float>(queryIntegralMean(integ, pw, ph, x, y, rad));
            float diff = mean - subGray[y * pw + x];
            if (diff > 11.0f) {
                float leftD = (x > 1) ? (mean - subGray[y * pw + (x - 1)]) : 0.0f;
                float rightD = (x + 1 < pw) ? (mean - subGray[y * pw + (x + 1)]) : 0.0f;
                float upD = (y > 1) ? (mean - subGray[(y - 1) * pw + x]) : 0.0f;
                float dnD = (y + 1 < ph) ? (mean - subGray[(y + 1) * pw + x]) : 0.0f;

                if (leftD > 7.5f || rightD > 7.5f) {
                    Pt pt{static_cast<float>(x), static_cast<float>(y)};
                    allInkPts.push_back(pt);
                    if (y < ph / 2) {
                        inkPtsTop.push_back({x - cx, y - cy});
                    } else {
                        inkPtsBot.push_back({x - cx, y - cy});
                    }
                }
                if (upD > 10.0f && dnD > 10.0f && leftD < 6.0f && rightD < 6.0f) {
                    vertPts.push_back({static_cast<float>(x), static_cast<float>(y)});
                }
            }
        }
    }

    // Step 2: Global deskew angle via printed baseline projection energy
    float deskewDeg = 0.0f;
    if (std::fabs(manualSkewDeg) >= 0.05f) {
        deskewDeg = clampf(manualSkewDeg, -6.0f, 6.0f);
    } else if (inkPtsTop.size() + inkPtsBot.size() >= 80) {
        auto scoreHalf = [&](const std::vector<Pt>& pts, float deg) -> double {
            if (pts.size() < 25) return 0.0;
            float radA = deg * 3.14159265f / 180.0f;
            float s = std::sin(radA);
            float c = std::cos(radA);
            std::vector<int> hist(ph, 0);
            for (const auto& p : pts) {
                int ry = static_cast<int>(p.x * s + p.y * c + cy + 0.5f);
                if (ry >= 0 && ry < ph) hist[ry]++;
            }
            double energy = 0.0;
            for (int y = 1; y < ph; ++y) {
                double diff = static_cast<double>(hist[y] - hist[y - 1]);
                energy += diff * diff;
            }
            return energy;
        };

        auto scoreAngle = [&](float deg) -> double {
            return scoreHalf(inkPtsTop, deg) + scoreHalf(inkPtsBot, deg);
        };

        float bestAngleDeg = 0.0f;
        double zeroTop = scoreHalf(inkPtsTop, 0.0f);
        double zeroBot = scoreHalf(inkPtsBot, 0.0f);
        double zeroScore = zeroTop + zeroBot;
        double bestScore = zeroScore;

        // Coarse pass (±8.0°, step 0.5°) catches steeper handheld tilts fast
        for (float a = -8.0f; a <= 8.01f; a += 0.5f) {
            double sc = scoreAngle(a);
            if (sc > bestScore) {
                bestScore = sc;
                bestAngleDeg = a;
            }
        }

        if (std::fabs(ocrSkewHintDeg) >= 0.90f && std::fabs(ocrSkewHintDeg) <= 8.0f) {
            float cands[2] = { ocrSkewHintDeg, -ocrSkewHintDeg };
            for (float cand : cands) {
                double sc = scoreAngle(cand);
                if (sc > bestScore) {
                    bestScore = sc;
                    bestAngleDeg = cand;
                }
            }
        }

        // Fine refinement (±0.65°, step 0.05°) locks onto sub-tenth-degree text baselines
        float centerA = bestAngleDeg;
        for (float a = centerA - 0.65f; a <= centerA + 0.66f; a += 0.05f) {
            if (std::fabs(a) > 8.2f) continue;
            double sc = scoreAngle(a);
            if (sc > bestScore) {
                bestScore = sc;
                bestAngleDeg = a;
            }
        }

        // Strict gating so straight user-placed edges never pick up spurious 0.3°-2° rotation from noise/waves
        bool bothHalvesValid = (inkPtsTop.size() >= 45 && inkPtsBot.size() >= 45);
        if (bothHalvesValid) {
            double bestTop = scoreHalf(inkPtsTop, bestAngleDeg);
            double bestBot = scoreHalf(inkPtsBot, bestAngleDeg);
            bool halvesAgree = (bestTop >= zeroTop * 1.02 && bestBot >= zeroBot * 1.02);
            bool strongGlobalGain = (bestScore >= zeroScore * 1.38) &&
                                    (bestTop >= zeroTop * 0.95 && bestBot >= zeroBot * 0.95);
            if (halvesAgree || strongGlobalGain) {
                if (std::fabs(bestAngleDeg) >= 0.85f && bestScore >= zeroScore * 1.20) {
                    deskewDeg = bestAngleDeg;
                }
            }
        } else if (std::fabs(bestAngleDeg) >= 0.85f && bestScore >= zeroScore * 1.24) {
            deskewDeg = bestAngleDeg;
        }
    }
    grid.deskewDeg = deskewDeg;

    // Step 3: Vertical Grid Regularization & Table Column Angle Assist
    bool strictVerticalGrid = false;
    if (vertPts.size() >= 65) {
        auto scoreVertical = [&](float deg) -> double {
            float radA = deg * 3.14159265f / 180.0f;
            float s = std::sin(radA);
            float c = std::cos(radA);
            std::vector<int> vHist(pw, 0);
            for (const auto& p : vertPts) {
                int rx = static_cast<int>((p.x - cx) * c - (p.y - cy) * s + cx + 0.5f);
                if (rx >= 0 && rx < pw) vHist[rx]++;
            }
            double e = 0.0;
            for (int x = 1; x < pw; ++x) {
                double d = static_cast<double>(vHist[x] - vHist[x - 1]);
                e += d * d;
            }
            return e;
        };

        double eAtDeskew = scoreVertical(deskewDeg);
        if (eAtDeskew > 80.0) {
            strictVerticalGrid = true;
        }
        // When automatic deskew is active and crisp vertical margin/table lines exist,
        // use their actual tilt to correct skew that wavy handwriting baselines can miss.
        if (std::fabs(manualSkewDeg) < 0.05f && vertPts.size() >= 110) {
            double eZero = scoreVertical(0.0f);
            float bestVDeg = 0.0f;
            double bestVScore = eZero;
            for (float a = -8.0f; a <= 8.01f; a += 0.5f) {
                double sc = scoreVertical(a);
                if (sc > bestVScore) {
                    bestVScore = sc;
                    bestVDeg = a;
                }
            }
            float vCenter = bestVDeg;
            for (float a = vCenter - 0.65f; a <= vCenter + 0.66f; a += 0.1f) {
                if (std::fabs(a) > 8.2f) continue;
                double sc = scoreVertical(a);
                if (sc > bestVScore) {
                    bestVScore = sc;
                    bestVDeg = a;
                }
            }
            if (bestVScore >= eZero * 1.24 && std::fabs(bestVDeg) >= 0.85f) {
                if (std::fabs(deskewDeg) < 0.25f) {
                    if (bestVScore >= eZero * 1.40) {
                        deskewDeg = bestVDeg;
                        grid.deskewDeg = deskewDeg;
                    }
                } else if (deskewDeg * bestVDeg > 0.0f && std::fabs(bestVDeg - deskewDeg) <= 2.2f) {
                    deskewDeg = deskewDeg * 0.55f + bestVDeg * 0.45f;
                    grid.deskewDeg = deskewDeg;
                }
                if (bestVScore > 80.0) {
                    strictVerticalGrid = true;
                }
            }
        }
    }

    auto findSlantInSubset = [&](const std::vector<Pt>& pts, float& bestDeg, double& zeroSc, double& bestSc) {
        if (pts.size() < 35) {
            bestDeg = 0.0f;
            zeroSc = 1.0;
            bestSc = 1.0;
            return;
        }
        auto evalDeg = [&](float deg) -> double {
            float radA = deg * 3.14159265f / 180.0f;
            float s = std::sin(radA);
            float c = std::cos(radA);
            std::vector<int> hist(ph, 0);
            for (const auto& p : pts) {
                int ry = static_cast<int>((p.x - cx) * s + (p.y - cy) * c + cy + 0.5f);
                if (ry >= 0 && ry < ph) hist[ry]++;
            }
            double energy = 0.0;
            for (int y = 1; y < ph; ++y) {
                double d = static_cast<double>(hist[y] - hist[y - 1]);
                energy += d * d;
            }
            return energy;
        };
        zeroSc = evalDeg(deskewDeg);
        bestSc = zeroSc;
        bestDeg = deskewDeg;
        for (float a = deskewDeg - 3.5f; a <= deskewDeg + 3.51f; a += 0.25f) {
            double sc = evalDeg(a);
            if (sc > bestSc) {
                bestSc = sc;
                bestDeg = a;
            }
        }
    };

    // Step 4: Multi-Band Text Baseline Leveling across 3 vertical bands
    float bandMinF[3] = {0.05f, 0.30f, 0.60f};
    float bandMaxF[3] = {0.40f, 0.70f, 0.95f};
    float bandDeg[3] = {0.0f, 0.0f, 0.0f};
    bool anyBandTilted = false;
    const double bandGainReq = strictVerticalGrid ? 1.30 : 1.18;

    for (int b = 0; b < 3; ++b) {
        std::vector<Pt> bPts;
        bPts.reserve(allInkPts.size() / 2);
        float yLo = ph * bandMinF[b];
        float yHi = ph * bandMaxF[b];
        for (const auto& p : allInkPts) {
            if (p.y >= yLo && p.y <= yHi) bPts.push_back(p);
        }
        float bDeg = 0.0f;
        double zSc = 0.0, bSc = 0.0;
        findSlantInSubset(bPts, bDeg, zSc, bSc);
        float relDeg = bDeg - deskewDeg;
        if (bPts.size() >= 45 && std::fabs(relDeg) >= 0.55f && bSc > zSc * bandGainReq) {
            // Avoid distorting flat ruled tables/ledgers with handwritten baseline wobble
            if (!((dewarpMode == 0 || dewarpMode == 4) && strictVerticalGrid)) {
                bandDeg[b] = clampf(relDeg, -2.5f, 2.5f);
                anyBandTilted = true;
            }
        }
    }

    // Step 5: Arched Left-vs-Right Page Slopes (Cylindrical roll or book gutter sag)
    std::vector<Pt> leftInk, rightInk;
    leftInk.reserve(allInkPts.size() / 2);
    rightInk.reserve(allInkPts.size() / 2);
    for (const auto& p : allInkPts) {
        if (p.x < cx) leftInk.push_back(p);
        else rightInk.push_back(p);
    }
    float degL = 0.0f, degR = 0.0f;
    double zeroL = 0.0, bestL = 0.0, zeroR = 0.0, bestR = 0.0;
    findSlantInSubset(leftInk, degL, zeroL, bestL);
    findSlantInSubset(rightInk, degR, zeroR, bestR);
    float relL = degL - deskewDeg;
    float relR = degR - deskewDeg;
    const double archGainReq = strictVerticalGrid ? 1.28 : 1.15;

    bool archedRoll = (std::fabs(relL) >= 0.40f && bestL > zeroL * archGainReq) &&
                      (std::fabs(relR) >= 0.40f && bestR > zeroR * archGainReq) &&
                      (relL * relR < 0.0f || std::fabs(relR - relL) >= 0.65f);

    float archC2 = 0.0f;
    if (archedRoll) {
        float slopeL = -std::tan(relL * 3.14159265f / 180.0f);
        float slopeR = -std::tan(relR * 3.14159265f / 180.0f);
        archC2 = 0.5f * (slopeR - slopeL) * (static_cast<float>(dw) / std::max(1, dh));
        archC2 = clampf(archC2, -0.045f, 0.045f);
    }

    // Step 6: Mid-bow curvature from boundary curves (physical 3D paper curl depth)
    float boundaryMidSag = 0.0f;
    if (hasCurves) {
        Pt topMid = topN.active ? evalNormalEdgeDelta(topN, applyHomography(H, 0.5f, 0.0f)) : Pt{0.0f, 0.0f};
        Pt botMid = botN.active ? evalNormalEdgeDelta(botN, applyHomography(H, 0.5f, 1.0f)) : Pt{0.0f, 0.0f};
        boundaryMidSag = (topMid.y + botMid.y) * 0.5f;
    }

    // Step 7: Developable Surface Cylindrical Unroll Amplitude (rollAmp)
    float rollAmp = 0.0f;
    const bool clearPhysicalCurl = std::fabs(boundaryMidSag) > (strictVerticalGrid ? 0.016f : 0.010f);
    if (dewarpMode == 1 || ((dewarpMode == 0 || dewarpMode == 4) && ((archedRoll && !strictVerticalGrid) || clearPhysicalCurl))) {
        if (std::fabs(archC2) > 0.005f) {
            rollAmp = clampf(archC2 * 0.36f, -0.04f, 0.04f);
        } else if (hasCurves && clearPhysicalCurl) {
            rollAmp = clampf(boundaryMidSag * 0.35f, -0.04f, 0.04f);
        } else if (dewarpMode == 1) {
            rollAmp = 0.022f;
            archC2 = 0.015f;
        }
    }

    // Step 8: Mode-Specific Specializations
    if (dewarpMode == 2) {
        // Pro 2: Multi-Band Textline Leveler: bypass horizontal cylindrical roll
        rollAmp = 0.0f;
        if (!anyBandTilted && allInkPts.size() >= 50) {
            bandDeg[0] = clampf(relL * 0.5f, -2.5f, 2.5f);
            bandDeg[1] = 0.0f;
            bandDeg[2] = clampf(relR * 0.5f, -2.5f, 2.5f);
            anyBandTilted = true;
        }
    } else if (dewarpMode == 1) {
        // Pro 1: Developable Cylindrical Paper Roll unroller
        if (std::fabs(rollAmp) < 0.008f) rollAmp = 0.020f;
        if (std::fabs(archC2) < 0.006f) archC2 = 0.012f;
    }

    // Step 8.5: Continuous RGB+luma border/ruling curve tracer + 2D ARAP Mesh Optimizer
    const int rulingOutW = 21;
    const int rulingOutH = 25;
    float rulingMaxShift = (dewarpMode == 1) ? 0.072f : ((dewarpMode == 2) ? 0.065f : 0.062f);
    bool rulingEnableH = true;
    bool rulingEnableV = (dewarpMode != 2);
    std::vector<float> rulingDx, rulingDy;
    bool hasRulingH = false, hasRulingV = false;
    bool hasRulingField = buildRulingSurfaceCpp(
        subGray, subR, subG, subB, integ, rad, pw, ph,
        rulingMaxShift, rulingEnableH, rulingEnableV,
        rulingOutW, rulingOutH,
        rulingDx, rulingDy, hasRulingH, hasRulingV
    );

    // Avoid double-tilting or double-arching when continuous ruling surface already levels borders non-linearly
    if (hasRulingField && hasRulingH) {
        bandDeg[0] = 0.0f;
        bandDeg[1] = 0.0f;
        bandDeg[2] = 0.0f;
        anyBandTilted = false;
        archC2 = 0.0f;
        if (!clearPhysicalCurl && dewarpMode != 1) {
            rollAmp = 0.0f;
        }
    }
    if (hasRulingField && hasRulingV && !clearPhysicalCurl && dewarpMode != 1) {
        rollAmp = 0.0f;
    }

    bool shouldActivateDewarp = hasRulingField ||
                                (std::fabs(rollAmp) >= 0.004f) ||
                                (std::fabs(archC2) >= 0.004f) ||
                                anyBandTilted ||
                                (dewarpMode == 1) ||
                                (dewarpMode == 2);

    if (!shouldActivateDewarp) {
        grid.active = false;
        return grid;
    }

    grid.active = true;
    grid.rollAmp = rollAmp;
    grid.archC2 = archC2;
    if (hasRulingField) {
        grid.hasRulingField = true;
        grid.fieldW = rulingOutW;
        grid.fieldH = rulingOutH;
        grid.fieldDx = std::move(rulingDx);
        grid.fieldDy = std::move(rulingDy);
    }

    // Step 9: Precompute 1D vector LUTs for single-pass Stage 1 bicubic warp
    grid.deltaU.resize(dw);
    grid.archV.resize(dw);
    grid.uRel.resize(dw);
    for (int x = 0; x < dw; ++x) {
        float u = static_cast<float>(x) / std::max(1, dw - 1);
        float uRel = u - 0.5f;
        grid.uRel[x] = uRel;
        grid.deltaU[x] = rollAmp * std::sin(3.14159265f * uRel * 2.0f);
        grid.archV[x] = archC2 * (uRel * uRel - 0.0833f);
    }

    auto interpBandDeg = [&](float vNorm) -> float {
        if (vNorm <= 0.20f) return bandDeg[0];
        if (vNorm >= 0.80f) return bandDeg[2];
        if (vNorm < 0.50f) {
            float t = (vNorm - 0.20f) / 0.30f;
            return bandDeg[0] + (bandDeg[1] - bandDeg[0]) * (t * t * (3.0f - 2.0f * t));
        } else {
            float t = (vNorm - 0.50f) / 0.30f;
            return bandDeg[1] + (bandDeg[2] - bandDeg[1]) * (t * t * (3.0f - 2.0f * t));
        }
    };

    grid.tanBandDegY.resize(dh);
    for (int y = 0; y < dh; ++y) {
        float vNorm = static_cast<float>(y) / std::max(1, dh - 1);
        float degY = interpBandDeg(vNorm);
        grid.tanBandDegY[y] = -std::tan(degY * 3.14159265f / 180.0f);
    }

    return grid;
}

// Safe Outer Rim Fringe Cleaner (2px crop anti-alias cleanup only):
// Removes only the razor-thin 2px warp boundary fringe without eating page numbers, borders, or stamps!
void cleanOuterBorderShadows(
    std::vector<float>& filteredRGB,
    const std::vector<float>& /* origGray */,
    int dw,
    int dh
) {
    int hardRim = 2;
    for (int y = 0; y < dh; ++y) {
        for (int x = 0; x < dw; ++x) {
            if (x < hardRim || x >= dw - hardRim || y < hardRim || y >= dh - hardRim) {
                int idx = (y * dw + x) * 3;
                filteredRGB[idx] = 255.0f;
                filteredRGB[idx + 1] = 255.0f;
                filteredRGB[idx + 2] = 255.0f;
            }
        }
    }
}

// Auto Micro-Despeckle (Dust & Stray Toner Dot Cleaner):
// Erases isolated 1-3px dark specks surrounded by a completely white 9x9 perimeter ring.
// Preserves 100% of punctuation (periods, i-dots) since real text always has ink within 4px,
// while leaving paper margins studio-clean and reducing JPEG/PDF file size!
void despeckleIsolatedDust(std::vector<float>& rgb, int dw, int dh) {
    if (dw < 24 || dh < 24) return;
    std::vector<uint8_t> isDark(dw * dh, 0);
    for (int i = 0; i < dw * dh; ++i) {
        float r = rgb[i * 3], g = rgb[i * 3 + 1], b = rgb[i * 3 + 2];
        float lum = 0.299f * r + 0.587f * g + 0.114f * b;
        float chroma = std::max(r, std::max(g, b)) - std::min(r, std::min(g, b));
        if (lum < 236.0f && chroma < 24.0f) {
            isDark[i] = 1;
        }
    }

    const int ringR = 6;
    for (int y = ringR; y < dh - ringR; ++y) {
        for (int x = ringR; x < dw - ringR; ++x) {
            if (!isDark[y * dw + x]) continue;

            // Check that the full 13x13 outer perimeter ring is completely pure white
            bool perimeterClean = true;
            for (int dx = -ringR; dx <= ringR && perimeterClean; ++dx) {
                if (isDark[(y - ringR) * dw + (x + dx)] || isDark[(y + ringR) * dw + (x + dx)]) {
                    perimeterClean = false;
                }
            }
            for (int dy = -ringR + 1; dy <= ringR - 1 && perimeterClean; ++dy) {
                if (isDark[(y + dy) * dw + (x - ringR)] || isDark[(y + dy) * dw + (x + ringR)]) {
                    perimeterClean = false;
                }
            }
            if (!perimeterClean) continue;

            // Count dark pixels inside inner 11x11 core; erase isolated toner/dust spots (<= 28 px)
            int darkCount = 0;
            for (int dy = -ringR + 1; dy <= ringR - 1; ++dy) {
                for (int dx = -ringR + 1; dx <= ringR - 1; ++dx) {
                    if (isDark[(y + dy) * dw + (x + dx)]) darkCount++;
                }
            }
            if (darkCount <= 28) {
                for (int dy = -ringR + 1; dy <= ringR - 1; ++dy) {
                    for (int dx = -ringR + 1; dx <= ringR - 1; ++dx) {
                        int p = (y + dy) * dw + (x + dx);
                        if (isDark[p]) {
                            isDark[p] = 0;
                            rgb[p * 3] = 255.0f;
                            rgb[p * 3 + 1] = 255.0f;
                            rgb[p * 3 + 2] = 255.0f;
                        }
                    }
                }
            }
        }
    }
}

// Estimates real sensor noise floor (MAD of high-pass residuals across flat paper patches)
float estimateImageNoiseSigma(const std::vector<float>& gray, int dw, int dh) {
    if (dw < 24 || dh < 24) return 2.0f;
    std::vector<float> residuals;
    residuals.reserve(2400);
    const int stepY = std::max(2, dh / 64);
    const int stepX = std::max(2, dw / 64);
    for (int y = 2; y < dh - 2; y += stepY) {
        const float* rPrev = gray.data() + (y - 1) * dw;
        const float* rCur = gray.data() + y * dw;
        const float* rNext = gray.data() + (y + 1) * dw;
        for (int x = 2; x < dw - 2; x += stepX) {
            float c = rCur[x];
            if (c < 90.0f) continue; // skip dark ink cores
            float gx = std::fabs(rCur[x + 1] - rCur[x - 1]);
            float gy = std::fabs(rNext[x] - rPrev[x]);
            // Only sample locally flat paper patches (reject strong edges)
            if (gx > 16.0f || gy > 16.0f) continue;
            // Immerkaer 3x3 noise operator: |4c - 2(N+S+E+W) + (NE+NW+SE+SW)| / 6
            float lap = std::fabs(
                4.0f * c -
                2.0f * (rPrev[x] + rNext[x] + rCur[x - 1] + rCur[x + 1]) +
                (rPrev[x - 1] + rPrev[x + 1] + rNext[x - 1] + rNext[x + 1])
            ) * (1.0f / 6.0f);
            residuals.push_back(lap);
        }
    }
    if (residuals.size() < 24) return 2.2f;
    size_t mid = residuals.size() / 2;
    std::nth_element(residuals.begin(), residuals.begin() + mid, residuals.end());
    float mad = residuals[mid];
    // Immerkaer Gaussian noise conversion factor (~1.4826 * sqrt(pi/2) ~ 1.85)
    return clampf(mad * 1.65f, 1.0f, 18.0f);
}

// Fast Multi-Threaded Edge-Preserving Joint Bilateral + Chroma Denoiser:
// Eliminates ISO grain and colored blotches on paper while preserving 100% of printed stroke sharpness (zero smudge!).
void denoisePreservingText(
    std::vector<float>& rgb,
    std::vector<float>& gray,
    int dw,
    int dh,
    float noiseSigma,
    bool chromaOnly
) {
    if (dw < 16 || dh < 16 || noiseSigma < 1.6f) return;

    std::vector<float> srcRgb = rgb;
    std::vector<float> srcGray = gray;

    const float rangeSigmaL = clampf(noiseSigma * 2.15f, 4.2f, 22.0f);
    const float invRangeSqL = 1.0f / (rangeSigmaL * rangeSigmaL);
    const float rangeSigmaC = clampf(noiseSigma * 3.10f, 7.5f, 34.0f);
    const float invRangeSqC = 1.0f / (rangeSigmaC * rangeSigmaC);
    const float lumaBlend = chromaOnly ? 0.18f : clampf((noiseSigma - 1.5f) / 10.0f, 0.25f, 0.88f);
    const float chromaBlend = clampf(0.45f + (noiseSigma - 1.5f) / 9.0f, 0.45f, 0.96f);

    static constexpr float spatialW[9] = {
        0.55f, 0.85f, 0.55f,
        0.85f, 1.00f, 0.85f,
        0.55f, 0.85f, 0.55f
    };

    parallelForRows(1, dh - 1, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            for (int x = 1; x < dw - 1; ++x) {
                int centerIdx = y * dw + x;
                float cL = srcGray[centerIdx];
                float cR = srcRgb[centerIdx * 3];
                float cG = srcRgb[centerIdx * 3 + 1];
                float cB = srcRgb[centerIdx * 3 + 2];

                // Skip saturated high-detail ink edges quickly when local gradient is very sharp
                float gx = std::fabs(srcGray[centerIdx + 1] - srcGray[centerIdx - 1]);
                float gy = std::fabs(srcGray[centerIdx + dw] - srcGray[centerIdx - dw]);
                if (gx + gy > rangeSigmaL * 4.5f && chromaOnly) continue;

                float sumL = 0.0f, wSumL = 0.0f;
                float sumRdiff = 0.0f, sumBdiff = 0.0f, wSumC = 0.0f;

                int k = 0;
                for (int dy = -1; dy <= 1; ++dy) {
                    int rowOff = (y + dy) * dw;
                    for (int dx = -1; dx <= 1; ++dx) {
                        int nIdx = rowOff + (x + dx);
                        float nL = srcGray[nIdx];
                        float dL = nL - cL;
                        float dL2 = dL * dL;
                        float sw = spatialW[k++];

                        float wL = sw / (1.0f + dL2 * invRangeSqL);
                        sumL += nL * wL;
                        wSumL += wL;

                        float wC = sw / (1.0f + dL2 * invRangeSqC);
                        float nR = srcRgb[nIdx * 3];
                        float nB = srcRgb[nIdx * 3 + 2];
                        sumRdiff += (nR - nL) * wC;
                        sumBdiff += (nB - nL) * wC;
                        wSumC += wC;
                    }
                }

                float filtL = (wSumL > 1e-4f) ? (sumL / wSumL) : cL;
                float outL = cL + (filtL - cL) * lumaBlend;

                float cRd = cR - cL;
                float cBd = cB - cL;
                float filtRd = (wSumC > 1e-4f) ? (sumRdiff / wSumC) : cRd;
                float filtBd = (wSumC > 1e-4f) ? (sumBdiff / wSumC) : cBd;

                float outRd = cRd + (filtRd - cRd) * chromaBlend;
                float outBd = cBd + (filtBd - cBd) * chromaBlend;

                float outR = clampf(outL + outRd, 0.0f, 255.0f);
                float outB = clampf(outL + outBd, 0.0f, 255.0f);
                // Recover green from Y = 0.299R + 0.587G + 0.114B
                float outG = clampf((outL - 0.299f * outR - 0.114f * outB) / 0.587f, 0.0f, 255.0f);

                rgb[centerIdx * 3] = outR;
                rgb[centerIdx * 3 + 1] = outG;
                rgb[centerIdx * 3 + 2] = outB;
                gray[centerIdx] = 0.299f * outR + 0.587f * outG + 0.114f * outB;
            }
        }
    });
}

// Multi-Threaded Edge-Directed Ink Stroke Polish:
// Smooths sensor pixel jaggedness strictly ALONG letter stroke tangents without blurring across edges,
// while preserving colored signatures, blue pens, and official stamps 100% untouched.
void enhanceInkStrokesEdgeDirected(std::vector<float>& rgb, int dw, int dh) {
    if (dw < 16 || dh < 16) return;
    std::vector<float> src = rgb;

    auto lumAt = [&](int x, int y) -> float {
        int i = (y * dw + x) * 3;
        return 0.299f * src[i] + 0.587f * src[i + 1] + 0.114f * src[i + 2];
    };

    parallelForRows(1, dh - 1, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            for (int x = 1; x < dw - 1; ++x) {
                int i = (y * dw + x) * 3;
                float r = src[i], g = src[i + 1], b = src[i + 2];
                float chroma = std::max(r, std::max(g, b)) - std::min(r, std::min(g, b));
                // Keep colored pen signatures & official stamps untouched
                if (chroma >= 18.0f) continue;

                float c = 0.299f * r + 0.587f * g + 0.114f * b;
                if (c >= 246.0f) continue;

                float l = lumAt(x - 1, y), rr = lumAt(x + 1, y);
                float u = lumAt(x, y - 1), d = lumAt(x, y + 1);
                float ul = lumAt(x - 1, y - 1), dr = lumAt(x + 1, y + 1);
                float ur = lumAt(x + 1, y - 1), dl = lumAt(x - 1, y + 1);

                float localMax = std::max(std::max(l, rr), std::max(u, d));
                float localMin = std::min(std::min(l, rr), std::min(u, d));
                // Only polish actual stroke edges (skip flat midtones / photo gradients)
                if (localMax - localMin < 20.0f) continue;

                float dH = std::fabs(l - rr);
                float dV = std::fabs(u - d);
                float dD1 = std::fabs(ul - dr);
                float dD2 = std::fabs(ur - dl);

                // Pick the direction with minimum luminance variation (ALONG the letter stroke!)
                float axisAvg = (l + rr) * 0.5f;
                float minDiff = dH;
                if (dV < minDiff) { minDiff = dV; axisAvg = (u + d) * 0.5f; }
                if (dD1 < minDiff) { minDiff = dD1; axisAvg = (ul + dr) * 0.5f; }
                if (dD2 < minDiff) { axisAvg = (ur + dl) * 0.5f; }

                // Gentle 20% along-tangent smoothing removes staircase noise without softening thin serifs
                float smoothed = c * 0.80f + axisAvg * 0.20f;
                float ratio = (c > 2.0f) ? (smoothed / c) : 1.0f;
                ratio = clampf(ratio, 0.82f, 1.18f);

                rgb[i] = clampf(r * ratio, 0.0f, 255.0f);
                rgb[i + 1] = clampf(g * ratio, 0.0f, 255.0f);
                rgb[i + 2] = clampf(b * ratio, 0.0f, 255.0f);
            }
        }
    });
}

std::vector<Pt> unpackPoints(JNIEnv* env, jfloatArray arr) {
    if (!arr) return {};
    jsize len = env->GetArrayLength(arr);
    std::vector<Pt> pts;
    pts.reserve(len / 2);
    jfloat* data = env->GetFloatArrayElements(arr, nullptr);
    for (int i = 0; i + 1 < len; i += 2) {
        pts.push_back({data[i], data[i + 1]});
    }
    env->ReleaseFloatArrayElements(arr, data, JNI_ABORT);
    return pts;
}

std::vector<int> unpackIntArray(JNIEnv* env, jintArray arr) {
    if (!arr) return {};
    jsize len = env->GetArrayLength(arr);
    std::vector<int> vals;
    vals.reserve(len);
    jint* data = env->GetIntArrayElements(arr, nullptr);
    for (int i = 0; i < len; ++i) {
        vals.push_back(static_cast<int>(data[i]));
    }
    env->ReleaseIntArrayElements(arr, data, JNI_ABORT);
    return vals;
}

} // namespace

// Adaptive Neural Mask-First AI Edge Detector v5 (Dynamic Min 8 .. Max 20 points):
// 1. Fuses optional on-device ML Kit neural foreground mask with illumination-normalized RGB paper likelihood.
// 2. Extracts a solid hole-free binary document silhouette mask via morphological closing + central CC flood-fill.
// 3. Anchors 4 true corners directly from PCA-oriented mask silhouette (with 4-border Hough fallback).
// 4. Traces each of the 4 sides using tight 2px mask-crossing + Sobel gradient Viterbi contour optimization
//    (zero 8px plateau!) so straight stretches stay razor-straight while curved stretches track exact bends.
// 5. Globally allocates adaptive curve knots ONLY on curved sub-segments up to 20 total points,
//    and places 1 exact collinear midpoint on any purely straight side (guaranteeing Min 8 .. Max 20 points).
// Returns packed FloatArray:
//   [4 corners (8 floats), topCnt, topPts..., rightCnt, rightPts..., botCnt, botPts..., leftCnt, leftPts...]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeDetectEdges(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jfloatArray neuralMaskArr,
    jint maskW,
    jint maskH
) {
    // Clean 8-point fallback (4 corners + 4 exact collinear midpoints)
    auto makeFlat8Array = [&](const Pt q[4]) -> jfloatArray {
        std::vector<jfloat> arr;
        arr.reserve(28);
        for (int i = 0; i < 4; ++i) {
            arr.push_back(q[i].x);
            arr.push_back(q[i].y);
        }
        for (int s = 0; s < 4; ++s) {
            const Pt& a = q[s];
            const Pt& b = q[(s + 1) % 4];
            arr.push_back(1.0f);
            arr.push_back(0.5f * (a.x + b.x));
            arr.push_back(0.5f * (a.y + b.y));
        }
        jfloatArray res = env->NewFloatArray(static_cast<jsize>(arr.size()));
        env->SetFloatArrayRegion(res, 0, static_cast<jsize>(arr.size()), arr.data());
        return res;
    };

    const Pt fallbackQuad[4] = {{0.05f, 0.05f}, {0.95f, 0.05f}, {0.95f, 0.95f}, {0.05f, 0.95f}};

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return makeFlat8Array(fallbackQuad);
    }

    const int sw = static_cast<int>(info.width);
    const int sh = static_cast<int>(info.height);
    const int stride = static_cast<int>(info.stride);
    const uint8_t* srcBytes = static_cast<const uint8_t*>(pixels);

    // Downscale cleanly to ~360px max side preserving full RGB channels & curved contour fidelity
    const float scale = std::min(1.0f, 360.0f / std::max(sw, sh));
    const int w = std::max(64, static_cast<int>(sw * scale));
    const int h = std::max(64, static_cast<int>(sh * scale));

    std::vector<float> rawR(w * h), rawG(w * h), rawB(w * h);
    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, static_cast<int>((y + 0.5f) * sh / h));
        const uint8_t* row = srcBytes + sy * stride;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, static_cast<int>((x + 0.5f) * sw / w));
            const uint8_t* p = row + sx * 4;
            int idx = y * w + x;
            rawR[idx] = p[0];
            rawG[idx] = p[1];
            rawB[idx] = p[2];
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    // White-Border Full-Frame Bypass (tightened against white desks/beds):
    // Triggers ONLY on truly pure digital white PDF margins with negligible interior paper-shadow border.
    int rimTotal = 0;
    int rimWhite = 0;
    const int rimThick = std::max(2, std::min(w, h) / 48);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            if (x < rimThick || x >= w - rimThick || y < rimThick || y >= h - rimThick) {
                int i = y * w + x;
                float r = rawR[i], g = rawG[i], b = rawB[i];
                float luma = 0.299f * r + 0.587f * g + 0.114f * b;
                float chroma = std::max(r, std::max(g, b)) - std::min(r, std::min(g, b));
                rimTotal++;
                if (luma >= 232.0f && chroma <= 12.0f) rimWhite++;
            }
        }
    }
    if (rimTotal > 0 && static_cast<float>(rimWhite) / rimTotal >= 0.88f) {
        // Verify outer 4%..18% ring does NOT contain a real photographed paper-on-white-table edge
        int ringTotal = 0, ringEdges = 0;
        int mIn = std::max(4, std::min(w, h) / 25);
        int mOut = std::max(mIn + 4, std::min(w, h) / 6);
        for (int y = mIn; y < h - mIn; y += 2) {
            for (int x = mIn; x < w - mIn; x += 2) {
                bool inOuterRing = (x < mOut || x >= w - mOut || y < mOut || y >= h - mOut);
                if (!inOuterRing) continue;
                int i = y * w + x;
                float gx = std::fabs(rawR[i + 1] - rawR[i - 1]) + std::fabs(rawG[i + 1] - rawG[i - 1]);
                float gy = std::fabs(rawR[i + w] - rawR[i - w]) + std::fabs(rawG[i + w] - rawG[i - w]);
                ringTotal++;
                if (gx + gy > 36.0f) ringEdges++;
            }
        }
        float ringEdgeFrac = ringTotal > 0 ? static_cast<float>(ringEdges) / ringTotal : 0.0f;
        if (ringEdgeFrac < 0.14f) {
            const Pt fullQuad[4] = {{0.004f, 0.004f}, {0.996f, 0.004f}, {0.996f, 0.996f}, {0.004f, 0.996f}};
            return makeFlat8Array(fullQuad);
        }
    }

    // 3x3 Gaussian blur on RGB to suppress printed text strokes while preserving physical paper borders
    auto blurChannel = [&](const std::vector<float>& src) {
        std::vector<float> dst(w * h);
        for (int y = 0; y < h; ++y) {
            int ym = std::max(0, y - 1);
            int yp = std::min(h - 1, y + 1);
            for (int x = 0; x < w; ++x) {
                int xm = std::max(0, x - 1);
                int xp = std::min(w - 1, x + 1);
                dst[y * w + x] = (
                    src[ym * w + xm] + 2.0f * src[ym * w + x] + src[ym * w + xp] +
                    2.0f * src[y * w + xm] + 4.0f * src[y * w + x] + 2.0f * src[y * w + xp] +
                    src[yp * w + xm] + 2.0f * src[yp * w + x] + src[yp * w + xp]
                ) * (1.0f / 16.0f);
            }
        }
        return dst;
    };

    std::vector<float> rCh = blurChannel(rawR);
    std::vector<float> gCh = blurChannel(rawG);
    std::vector<float> bCh = blurChannel(rawB);

    // Estimate true paper RGB prototype from the 60th..88th percentile central pixels
    struct RGBSample { float luma, r, g, b; };
    std::vector<RGBSample> centerSamples;
    int cx0 = static_cast<int>(w * 0.24f), cx1 = static_cast<int>(w * 0.76f);
    int cy0 = static_cast<int>(h * 0.24f), cy1 = static_cast<int>(h * 0.76f);
    centerSamples.reserve((cx1 - cx0) * (cy1 - cy0) / 4);
    for (int y = cy0; y < cy1; y += 2) {
        for (int x = cx0; x < cx1; x += 2) {
            int i = y * w + x;
            float l = 0.299f * rCh[i] + 0.587f * gCh[i] + 0.114f * bCh[i];
            centerSamples.push_back({l, rCh[i], gCh[i], bCh[i]});
        }
    }
    std::sort(centerSamples.begin(), centerSamples.end(), [](const RGBSample& a, const RGBSample& b) {
        return a.luma < b.luma;
    });

    float paperR = 200.0f, paperG = 200.0f, paperB = 200.0f;
    if (!centerSamples.empty()) {
        int i0 = static_cast<int>(centerSamples.size() * 0.60f);
        int i1 = std::max(i0 + 1, static_cast<int>(centerSamples.size() * 0.88f));
        double sr = 0.0, sg = 0.0, sb = 0.0;
        for (int i = i0; i < i1; ++i) {
            sr += centerSamples[i].r;
            sg += centerSamples[i].g;
            sb += centerSamples[i].b;
        }
        int cnt = i1 - i0;
        paperR = static_cast<float>(sr / cnt);
        paperG = static_cast<float>(sg / cnt);
        paperB = static_cast<float>(sb / cnt);
    }

    std::vector<float> colorPaperProb(w * h, 0.0f);
    std::vector<float> edgeX(w * h, 0.0f);
    std::vector<float> edgeY(w * h, 0.0f);

    double borderDistSum = 0.0;
    int borderCnt = 0;
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            if (x < 3 || x >= w - 3 || y < 3 || y >= h - 3) {
                int i = y * w + x;
                float dr = rCh[i] - paperR;
                float dg = gCh[i] - paperG;
                float db = bCh[i] - paperB;
                float dChroma = std::fabs((rCh[i] - bCh[i]) - (paperR - paperB)) * 1.8f +
                                std::fabs((gCh[i] - bCh[i]) - (paperG - paperB)) * 1.4f;
                borderDistSum += std::sqrt(dr * dr + dg * dg + db * db) + dChroma;
                borderCnt++;
            }
        }
    }
    float adaptiveSigma = std::max(18.0f, std::min(68.0f, static_cast<float>(borderDistSum / std::max(1, borderCnt)) * 0.62f));

    for (int i = 0; i < w * h; ++i) {
        float dr = rCh[i] - paperR;
        float dg = gCh[i] - paperG;
        float db = bCh[i] - paperB;
        float dChroma = std::fabs((rCh[i] - bCh[i]) - (paperR - paperB)) * 1.8f +
                        std::fabs((gCh[i] - bCh[i]) - (paperG - paperB)) * 1.4f;
        float dist = std::sqrt(dr * dr + dg * dg + db * db) + dChroma;
        colorPaperProb[i] = std::exp(-(dist * dist) / (2.0f * adaptiveSigma * adaptiveSigma));
    }

    // Fuse real on-device ML Kit Neural Foreground Confidence Mask when provided
    std::vector<float> paperProb = colorPaperProb;
    bool hasNeuralMask = false;
    if (neuralMaskArr != nullptr && maskW >= 16 && maskH >= 16) {
        jsize nLen = env->GetArrayLength(neuralMaskArr);
        if (nLen >= maskW * maskH) {
            jfloat* nPtr = env->GetFloatArrayElements(neuralMaskArr, nullptr);
            if (nPtr != nullptr) {
                std::vector<float> nResampled(w * h, 0.0f);
                double centerNSum = 0.0;
                int centerNCnt = 0;
                int fgCnt = 0;
                for (int y = 0; y < h; ++y) {
                    float fy = (static_cast<float>(y) + 0.5f) * maskH / static_cast<float>(h) - 0.5f;
                    int y0 = std::max(0, std::min(maskH - 1, static_cast<int>(std::floor(fy))));
                    int y1 = std::min(maskH - 1, y0 + 1);
                    float ty = clampf(fy - y0, 0.0f, 1.0f);
                    for (int x = 0; x < w; ++x) {
                        float fx = (static_cast<float>(x) + 0.5f) * maskW / static_cast<float>(w) - 0.5f;
                        int x0 = std::max(0, std::min(maskW - 1, static_cast<int>(std::floor(fx))));
                        int x1 = std::min(maskW - 1, x0 + 1);
                        float tx = clampf(fx - x0, 0.0f, 1.0f);
                        float v00 = nPtr[y0 * maskW + x0];
                        float v10 = nPtr[y0 * maskW + x1];
                        float v01 = nPtr[y1 * maskW + x0];
                        float v11 = nPtr[y1 * maskW + x1];
                        float v = (v00 + (v10 - v00) * tx) * (1.0f - ty) +
                                  (v01 + (v11 - v01) * tx) * ty;
                        v = clampf(v, 0.0f, 1.0f);
                        nResampled[y * w + x] = v;
                        if (v >= 0.48f) fgCnt++;
                        if (x >= cx0 && x < cx1 && y >= cy0 && y < cy1) {
                            centerNSum += v;
                            centerNCnt++;
                        }
                    }
                }
                env->ReleaseFloatArrayElements(neuralMaskArr, nPtr, JNI_ABORT);

                float fgFrac = static_cast<float>(fgCnt) / std::max(1, w * h);
                float centerN = centerNCnt > 0 ? static_cast<float>(centerNSum / centerNCnt) : 0.0f;
                if (fgFrac >= 0.12f && fgFrac <= 0.95f && centerN >= 0.35f) {
                    hasNeuralMask = true;
                    for (int i = 0; i < w * h; ++i) {
                        paperProb[i] = clampf(0.65f * nResampled[i] + 0.35f * colorPaperProb[i], 0.0f, 1.0f);
                    }
                }
            }
        }
    }

    for (int y = 1; y < h - 1; ++y) {
        for (int x = 1; x < w - 1; ++x) {
            auto sobelXY = [&](const std::vector<float>& ch, float& gx, float& gy) {
                gx = -ch[(y - 1) * w + (x - 1)] + ch[(y - 1) * w + (x + 1)]
                     - 2.0f * ch[y * w + (x - 1)] + 2.0f * ch[y * w + (x + 1)]
                     - ch[(y + 1) * w + (x - 1)] + ch[(y + 1) * w + (x + 1)];
                gy = -ch[(y - 1) * w + (x - 1)] - 2.0f * ch[(y - 1) * w + x] - ch[(y - 1) * w + (x + 1)]
                     + ch[(y + 1) * w + (x - 1)] + 2.0f * ch[(y + 1) * w + x] + ch[(y + 1) * w + (x + 1)];
            };
            float rx, ry, gx, gy, bx, by;
            sobelXY(rCh, rx, ry);
            sobelXY(gCh, gx, gy);
            sobelXY(bCh, bx, by);
            edgeX[y * w + x] = std::max(std::fabs(rx), std::max(std::fabs(gx), std::fabs(bx))) * 0.25f;
            edgeY[y * w + x] = std::max(std::fabs(ry), std::max(std::fabs(gy), std::fabs(by))) * 0.25f;
        }
    }

    // Stage 1: Mask-First Document Silhouette Extraction (solid, hole-free binary paper mask)
    double rimPSum = 0.0, ctrPSum = 0.0;
    int rimPCnt = 0, ctrPCnt = 0;
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            float p = paperProb[y * w + x];
            if (x < 3 || x >= w - 3 || y < 3 || y >= h - 3) {
                rimPSum += p;
                rimPCnt++;
            } else if (x >= cx0 && x < cx1 && y >= cy0 && y < cy1) {
                ctrPSum += p;
                ctrPCnt++;
            }
        }
    }
    float rimPMean = rimPCnt > 0 ? static_cast<float>(rimPSum / rimPCnt) : 0.1f;
    float ctrPMean = ctrPCnt > 0 ? static_cast<float>(ctrPSum / ctrPCnt) : 0.85f;
    float maskThresh = clampf(0.5f * (rimPMean + ctrPMean), 0.36f, 0.62f);

    std::vector<uint8_t> rawMask(w * h, 0);
    for (int i = 0; i < w * h; ++i) {
        rawMask[i] = (paperProb[i] >= maskThresh) ? 1 : 0;
    }

    // Morphological closing (radius = 3px) bridges dark ink lines & stamps touching margins
    auto morphPass = [&](const std::vector<uint8_t>& src, int rad, bool isDilate) {
        std::vector<uint8_t> tmp(w * h, isDilate ? 0 : 1);
        std::vector<uint8_t> dst(w * h, isDilate ? 0 : 1);
        for (int y = 0; y < h; ++y) {
            for (int x = 0; x < w; ++x) {
                uint8_t acc = isDilate ? 0 : 1;
                int x0 = std::max(0, x - rad), x1 = std::min(w - 1, x + rad);
                for (int k = x0; k <= x1; ++k) {
                    if (isDilate) acc |= src[y * w + k];
                    else acc &= src[y * w + k];
                }
                tmp[y * w + x] = acc;
            }
        }
        for (int y = 0; y < h; ++y) {
            int y0 = std::max(0, y - rad), y1 = std::min(h - 1, y + rad);
            for (int x = 0; x < w; ++x) {
                uint8_t acc = isDilate ? 0 : 1;
                for (int k = y0; k <= y1; ++k) {
                    if (isDilate) acc |= tmp[k * w + x];
                    else acc &= tmp[k * w + x];
                }
                dst[y * w + x] = acc;
            }
        }
        return dst;
    };

    std::vector<uint8_t> closedMask = morphPass(morphPass(rawMask, 3, true), 3, false);

    // Fill all interior holes by BFS flood-filling background reachable from the outer frame
    std::vector<uint8_t> bgReach(w * h, 0);
    std::queue<int> bfsQ;
    auto pushBg = [&](int x, int y) {
        int idx = y * w + x;
        if (!closedMask[idx] && !bgReach[idx]) {
            bgReach[idx] = 1;
            bfsQ.push(idx);
        }
    };
    for (int x = 0; x < w; ++x) { pushBg(x, 0); pushBg(x, h - 1); }
    for (int y = 0; y < h; ++y) { pushBg(0, y); pushBg(w - 1, y); }
    const int dx4[4] = {1, -1, 0, 0};
    const int dy4[4] = {0, 0, 1, -1};
    while (!bfsQ.empty()) {
        int cur = bfsQ.front();
        bfsQ.pop();
        int x = cur % w, y = cur / w;
        for (int k = 0; k < 4; ++k) {
            int nx = x + dx4[k], ny = y + dy4[k];
            if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                int ni = ny * w + nx;
                if (!closedMask[ni] && !bgReach[ni]) {
                    bgReach[ni] = 1;
                    bfsQ.push(ni);
                }
            }
        }
    }

    // Keep ONLY the largest connected foreground component overlapping the central document zone
    std::vector<int> compId(w * h, -1);
    int bestComp = -1;
    int bestCompScore = 0;
    int nextComp = 0;
    for (int y = cy0; y < cy1; ++y) {
        for (int x = cx0; x < cx1; ++x) {
            int seed = y * w + x;
            if (bgReach[seed] || compId[seed] >= 0) continue;
            int id = nextComp++;
            int count = 0;
            int centerHits = 0;
            compId[seed] = id;
            bfsQ.push(seed);
            while (!bfsQ.empty()) {
                int cur = bfsQ.front();
                bfsQ.pop();
                count++;
                int px = cur % w, py = cur / w;
                if (px >= cx0 && px < cx1 && py >= cy0 && py < cy1) centerHits++;
                for (int k = 0; k < 4; ++k) {
                    int nx = px + dx4[k], ny = py + dy4[k];
                    if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                        int ni = ny * w + nx;
                        if (!bgReach[ni] && compId[ni] < 0) {
                            compId[ni] = id;
                            bfsQ.push(ni);
                        }
                    }
                }
            }
            int score = count + centerHits * 2;
            if (score > bestCompScore) {
                bestCompScore = score;
                bestComp = id;
            }
        }
    }

    std::vector<uint8_t> docMask(w * h, 0);
    int maskArea = 0;
    double sumX = 0.0, sumY = 0.0;
    if (bestComp >= 0) {
        for (int y = 0; y < h; ++y) {
            for (int x = 0; x < w; ++x) {
                int i = y * w + x;
                if (compId[i] == bestComp) {
                    docMask[i] = 1;
                    maskArea++;
                    sumX += x;
                    sumY += y;
                }
            }
        }
    }

    float maskFrac = static_cast<float>(maskArea) / std::max(1, w * h);
    bool maskValid = (maskFrac >= 0.14f && maskFrac <= 0.94f && (ctrPMean - rimPMean >= 0.14f || hasNeuralMask));

    Pt quad[4];
    bool ok = false;

    // Stage 1B: PCA-Oriented Corner Extraction directly from the Document Silhouette Mask
    if (maskValid) {
        float mx = static_cast<float>(sumX / maskArea);
        float my = static_cast<float>(sumY / maskArea);
        double mu20 = 0.0, mu02 = 0.0, mu11 = 0.0;
        std::vector<Pt> boundaryPts;
        boundaryPts.reserve(2 * (w + h));

        for (int y = 1; y < h - 1; ++y) {
            for (int x = 1; x < w - 1; ++x) {
                int i = y * w + x;
                if (!docMask[i]) continue;
                float dx = x - mx;
                float dy = y - my;
                mu20 += dx * dx;
                mu02 += dy * dy;
                mu11 += dx * dy;
                if (!docMask[i - 1] || !docMask[i + 1] || !docMask[i - w] || !docMask[i + w]) {
                    boundaryPts.push_back({static_cast<float>(x), static_cast<float>(y)});
                }
            }
        }

        if (boundaryPts.size() >= 40) {
            // Compute principal orientation (clamped near horizontal/vertical so TL/TR/BR/BL never permute)
            double theta = 0.5 * std::atan2(2.0 * mu11, mu20 - mu02);
            // Align axis 1 close to +X (within [-45..+45 deg])
            while (theta > 0.78539816) theta -= 1.57079632;
            while (theta < -0.78539816) theta += 1.57079632;
            float ax = static_cast<float>(std::cos(theta));
            float ay = static_cast<float>(std::sin(theta));
            float bx = -ay;
            float by = ax;

            float bestScore[4] = {-1e9f, -1e9f, -1e9f, -1e9f};
            Pt bestCorner[4] = {
                {mx - w * 0.3f, my - h * 0.3f},
                {mx + w * 0.3f, my - h * 0.3f},
                {mx + w * 0.3f, my + h * 0.3f},
                {mx - w * 0.3f, my + h * 0.3f}
            };

            // Measure bounding spans in PCA frame to normalize diagonal projection aspect
            float minU = 1e9f, maxU = -1e9f, minV = 1e9f, maxV = -1e9f;
            for (const auto& p : boundaryPts) {
                float u = (p.x - mx) * ax + (p.y - my) * ay;
                float v = (p.x - mx) * bx + (p.y - my) * by;
                if (u < minU) minU = u;
                if (u > maxU) maxU = u;
                if (v < minV) minV = v;
                if (v > maxV) maxV = v;
            }
            float invU = 1.0f / std::max(10.0f, 0.5f * (maxU - minU));
            float invV = 1.0f / std::max(10.0f, 0.5f * (maxV - minV));

            for (const auto& p : boundaryPts) {
                float nu = ((p.x - mx) * ax + (p.y - my) * ay) * invU;
                float nv = ((p.x - mx) * bx + (p.y - my) * by) * invV;
                float scores[4] = {
                    -nu - nv, // 0: TL
                     nu - nv, // 1: TR
                     nu + nv, // 2: BR
                    -nu + nv  // 3: BL
                };
                for (int c = 0; c < 4; ++c) {
                    if (scores[c] > bestScore[c]) {
                        bestScore[c] = scores[c];
                        bestCorner[c] = p;
                    }
                }
            }
            if (validateDocumentQuad(bestCorner, w, h)) {
                for (int c = 0; c < 4; ++c) quad[c] = bestCorner[c];
                ok = true;
            }
        }
    }

    // Fallback: 4-border directional neural Hough line intersection when background blends tightly with paper
    const float cx = w * 0.5f;
    const float cy = h * 0.5f;
    const int stepOff = std::max(4, std::min(w, h) / 36);
    if (!ok) {
        auto scoreHorizontalBorder = [&](float y0, float slope, int dir) -> float {
            int xStart = static_cast<int>(w * 0.14f);
            int xEnd = static_cast<int>(w * 0.86f);
            float sum = 0.0f;
            int valid = 0, strongHits = 0;
            for (int x = xStart; x <= xEnd; x += 2) {
                int y = static_cast<int>(y0 + slope * (x - cx) + 0.5f);
                if (y < 2 || y >= h - 2) continue;
                float g = edgeY[y * w + x];
                int yIn = std::max(0, std::min(h - 1, y + dir * stepOff));
                int yOut = std::max(0, std::min(h - 1, y - dir * stepOff));
                int iIn = yIn * w + x, iOut = yOut * w + x;
                float step = paperProb[iIn] - paperProb[iOut];
                float lumIn = 0.299f * rCh[iIn] + 0.587f * gCh[iIn] + 0.114f * bCh[iIn];
                float lumOut = 0.299f * rCh[iOut] + 0.587f * gCh[iOut] + 0.114f * bCh[iOut];
                float dChroma = std::fabs((rCh[iIn] - bCh[iIn]) - (rCh[iOut] - bCh[iOut])) +
                                std::fabs((gCh[iIn] - bCh[iIn]) - (gCh[iOut] - bCh[iOut]));
                float neuralConf = tinyNeuralEdgeScore(step, g, lumIn - lumOut, dChroma);
                if (neuralConf > 0.62f && step > 0.05f) strongHits++;
                sum += neuralConf * 52.0f + step * 28.0f + std::min(g, 28.0f) * (step > 0.0f ? 0.9f : 0.15f);
                valid++;
            }
            if (valid < 16) return -1e9f;
            return (sum / valid) + (static_cast<float>(strongHits) / valid) * 28.0f;
        };

        auto scoreVerticalBorder = [&](float x0, float slope, int dir) -> float {
            int yStart = static_cast<int>(h * 0.14f);
            int yEnd = static_cast<int>(h * 0.86f);
            float sum = 0.0f;
            int valid = 0, strongHits = 0;
            for (int y = yStart; y <= yEnd; y += 2) {
                int x = static_cast<int>(x0 + slope * (y - cy) + 0.5f);
                if (x < 2 || x >= w - 2) continue;
                float g = edgeX[y * w + x];
                int xIn = std::max(0, std::min(w - 1, x + dir * stepOff));
                int xOut = std::max(0, std::min(w - 1, x - dir * stepOff));
                int iIn = y * w + xIn, iOut = y * w + xOut;
                float step = paperProb[iIn] - paperProb[iOut];
                float lumIn = 0.299f * rCh[iIn] + 0.587f * gCh[iIn] + 0.114f * bCh[iIn];
                float lumOut = 0.299f * rCh[iOut] + 0.587f * gCh[iOut] + 0.114f * bCh[iOut];
                float dChroma = std::fabs((rCh[iIn] - bCh[iIn]) - (rCh[iOut] - bCh[iOut])) +
                                std::fabs((gCh[iIn] - bCh[iIn]) - (gCh[iOut] - bCh[iOut]));
                float neuralConf = tinyNeuralEdgeScore(step, g, lumIn - lumOut, dChroma);
                if (neuralConf > 0.62f && step > 0.05f) strongHits++;
                sum += neuralConf * 52.0f + step * 28.0f + std::min(g, 28.0f) * (step > 0.0f ? 0.9f : 0.15f);
                valid++;
            }
            if (valid < 16) return -1e9f;
            return (sum / valid) + (static_cast<float>(strongHits) / valid) * 28.0f;
        };

        auto findH = [&](float minF, float maxF, int dir, float& outPos, float& outSl) {
            float best = -1e9f;
            outPos = (minF + maxF) * 0.5f * h;
            outSl = 0.0f;
            float sp = std::max(1.5f, h * 0.006f);
            for (float y0 = h * minF; y0 <= h * maxF; y0 += sp) {
                for (float sl = -0.22f; sl <= 0.221f; sl += 0.025f) {
                    float sc = scoreHorizontalBorder(y0, sl, dir);
                    if (sc > best) { best = sc; outPos = y0; outSl = sl; }
                }
            }
            float bY = outPos, bSl = outSl;
            for (float y0 = bY - 2.5f; y0 <= bY + 2.51f; y0 += 0.5f) {
                for (float sl = bSl - 0.03f; sl <= bSl + 0.031f; sl += 0.006f) {
                    float sc = scoreHorizontalBorder(y0, sl, dir);
                    if (sc > best) { best = sc; outPos = y0; outSl = sl; }
                }
            }
        };

        auto findV = [&](float minF, float maxF, int dir, float& outPos, float& outSl) {
            float best = -1e9f;
            outPos = (minF + maxF) * 0.5f * w;
            outSl = 0.0f;
            float sp = std::max(1.5f, w * 0.006f);
            for (float x0 = w * minF; x0 <= w * maxF; x0 += sp) {
                for (float sl = -0.22f; sl <= 0.221f; sl += 0.025f) {
                    float sc = scoreVerticalBorder(x0, sl, dir);
                    if (sc > best) { best = sc; outPos = x0; outSl = sl; }
                }
            }
            float bX = outPos, bSl = outSl;
            for (float x0 = bX - 2.5f; x0 <= bX + 2.51f; x0 += 0.5f) {
                for (float sl = bSl - 0.03f; sl <= bSl + 0.031f; sl += 0.006f) {
                    float sc = scoreVerticalBorder(x0, sl, dir);
                    if (sc > best) { best = sc; outPos = x0; outSl = sl; }
                }
            }
        };

        float topY, topSl, botY, botSl, leftX, leftSl, rightX, rightSl;
        findH(0.015f, 0.42f, +1, topY, topSl);
        findH(0.58f, 0.985f, -1, botY, botSl);
        findV(0.015f, 0.42f, +1, leftX, leftSl);
        findV(0.58f, 0.985f, -1, rightX, rightSl);

        Line2D topL = makeHorizontalLine(topY, topSl, cx);
        Line2D botL = makeHorizontalLine(botY, botSl, cx);
        Line2D leftL = makeVerticalLine(leftX, leftSl, cy);
        Line2D rightL = makeVerticalLine(rightX, rightSl, cy);

        ok = intersectLines(topL, leftL, quad[0]) &&
             intersectLines(topL, rightL, quad[1]) &&
             intersectLines(botL, rightL, quad[2]) &&
             intersectLines(botL, leftL, quad[3]) &&
             validateDocumentQuad(quad, w, h);
    }

    if (!ok) {
        return makeFlat8Array(fallbackQuad);
    }

    // Stage 2: Tight 2px Mask-Crossing + Gradient Viterbi Contour Tracer (ZERO 8px plateau!)
    // Follows both straight sub-segments AND curved stretches on the SAME edge cleanly.
    constexpr int TRACE_N = 33; // k = 0..32
    std::vector<Pt> sideTraces[4];

    auto sampleBilinear = [&](const std::vector<float>& grid, float fx, float fy) -> float {
        float cxp = clampf(fx, 0.0f, static_cast<float>(w - 1));
        float cyp = clampf(fy, 0.0f, static_cast<float>(h - 1));
        int x0 = std::min(w - 2, std::max(0, static_cast<int>(cxp)));
        int y0 = std::min(h - 2, std::max(0, static_cast<int>(cyp)));
        float tx = cxp - x0, ty = cyp - y0;
        float top = grid[y0 * w + x0] * (1.0f - tx) + grid[y0 * w + x0 + 1] * tx;
        float bot = grid[(y0 + 1) * w + x0] * (1.0f - tx) + grid[(y0 + 1) * w + x0 + 1] * tx;
        return top * (1.0f - ty) + bot * ty;
    };

    auto evalTightEdgeScore = [&](float px, float py, float nx, float ny) -> float {
        int ix = std::max(1, std::min(w - 2, static_cast<int>(px + 0.5f)));
        int iy = std::max(1, std::min(h - 2, static_cast<int>(py + 0.5f)));

        // Tight 2.0px probe straddling the exact paper boundary (zero wide-band plateau!)
        float pIn = sampleBilinear(paperProb, px + nx * 2.0f, py + ny * 2.0f);
        float pOut = sampleBilinear(paperProb, px - nx * 2.0f, py - ny * 2.0f);
        float tightStep = pIn - pOut;

        float maskCross = 0.0f;
        if (maskValid) {
            int xIn = std::max(0, std::min(w - 1, static_cast<int>(px + nx * 1.6f + 0.5f)));
            int yIn = std::max(0, std::min(h - 1, static_cast<int>(py + ny * 1.6f + 0.5f)));
            int xOut = std::max(0, std::min(w - 1, static_cast<int>(px - nx * 1.6f + 0.5f)));
            int yOut = std::max(0, std::min(h - 1, static_cast<int>(py - ny * 1.6f + 0.5f)));
            maskCross = static_cast<float>(docMask[yIn * w + xIn]) - static_cast<float>(docMask[yOut * w + xOut]);
        }

        float dirGrad = std::fabs(edgeX[iy * w + ix] * nx) + std::fabs(edgeY[iy * w + ix] * ny);
        float lumIn = 0.299f * sampleBilinear(rCh, px + nx * 2.5f, py + ny * 2.5f) +
                      0.587f * sampleBilinear(gCh, px + nx * 2.5f, py + ny * 2.5f) +
                      0.114f * sampleBilinear(bCh, px + nx * 2.5f, py + ny * 2.5f);
        float lumOut = 0.299f * sampleBilinear(rCh, px - nx * 2.5f, py - ny * 2.5f) +
                       0.587f * sampleBilinear(gCh, px - nx * 2.5f, py - ny * 2.5f) +
                       0.114f * sampleBilinear(bCh, px - nx * 2.5f, py - ny * 2.5f);
        float nc = tinyNeuralEdgeScore(tightStep, dirGrad, lumIn - lumOut, 0.0f);

        return maskCross * 36.0f + tightStep * 42.0f + nc * 24.0f +
               std::min(dirGrad, 28.0f) * (tightStep > 0.03f || maskCross > 0.5f ? 1.15f : 0.12f);
    };

    for (int s = 0; s < 4; ++s) {
        Pt a = quad[s];
        Pt b = quad[(s + 1) % 4];
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float len = std::max(1.0f, std::hypot(dx, dy));
        float tx = dx / len;
        float ty = dy / len;
        // Clockwise screen coordinates -> (-ty, tx) points inward into the paper
        float nx = -ty;
        float ny = tx;

        int bandR = std::max(10, std::min(44, static_cast<int>(len * 0.145f)));
        int states = 2 * bandR + 1;

        std::vector<float> dpPrev(states, -1e9f), dpCurr(states, -1e9f);
        std::vector<int> backPtr(TRACE_N * states, bandR);
        dpPrev[bandR] = 0.0f; // Pin start corner

        for (int k = 1; k < TRACE_N - 1; ++k) {
            float u = static_cast<float>(k) / (TRACE_N - 1);
            float baseX = a.x + dx * u;
            float baseY = a.y + dy * u;

            std::fill(dpCurr.begin(), dpCurr.end(), -1e9f);
            for (int si = 0; si < states; ++si) {
                int d = si - bandR;
                float px = baseX + nx * d;
                float py = baseY + ny * d;
                if (px < 1.0f || px > w - 2.0f || py < 1.0f || py > h - 2.0f) continue;

                float emit = evalTightEdgeScore(px, py, nx, ny) - 0.045f * std::fabs(static_cast<float>(d));
                float bestVal = -1e9f;
                int bestPrev = si;
                int pLo = std::max(0, si - 4);
                int pHi = std::min(states - 1, si + 4);
                for (int pi = pLo; pi <= pHi; ++pi) {
                    if (dpPrev[pi] < -1e8f) continue;
                    int dd = si - pi;
                    float cand = dpPrev[pi] - 0.85f * static_cast<float>(dd * dd) + emit;
                    if (cand > bestVal) {
                        bestVal = cand;
                        bestPrev = pi;
                    }
                }
                dpCurr[si] = bestVal;
                backPtr[k * states + si] = bestPrev;
            }
            dpPrev.swap(dpCurr);
        }

        // Pin end corner
        int bestEndPrev = bandR;
        float bestEndVal = -1e9f;
        for (int pi = std::max(0, bandR - 4); pi <= std::min(states - 1, bandR + 4); ++pi) {
            if (dpPrev[pi] < -1e8f) continue;
            int dd = bandR - pi;
            float cand = dpPrev[pi] - 0.85f * static_cast<float>(dd * dd);
            if (cand > bestEndVal) {
                bestEndVal = cand;
                bestEndPrev = pi;
            }
        }

        std::vector<float> off(TRACE_N, 0.0f);
        int curState = bestEndPrev;
        for (int k = TRACE_N - 2; k >= 1; --k) {
            off[k] = static_cast<float>(curState - bandR);
            curState = backPtr[k * states + curState];
        }

        // Two gentle 3-tap smoothing passes suppress 1px quantization noise while keeping real curls crisp
        for (int pass = 0; pass < 2; ++pass) {
            std::vector<float> sm = off;
            for (int k = 1; k < TRACE_N - 1; ++k) {
                sm[k] = 0.25f * off[k - 1] + 0.50f * off[k] + 0.25f * off[k + 1];
            }
            off.swap(sm);
        }

        // Scale-invariant flat sub-segment snap (~0.68% of edge length) so 1-2px shadow/rim jitter stays razor-straight!
        const float flatSnapPx = std::max(2.15f, len * 0.0068f);
        std::vector<float> cleanOff = off;
        for (int k = 1; k < TRACE_N - 1; ++k) {
            float localMax = std::max(std::fabs(off[k]), std::max(std::fabs(off[k - 1]), std::fabs(off[k + 1])));
            if (localMax < flatSnapPx) {
                cleanOff[k] = 0.0f;
            }
        }

        sideTraces[s].resize(TRACE_N);
        for (int k = 0; k < TRACE_N; ++k) {
            float u = static_cast<float>(k) / (TRACE_N - 1);
            sideTraces[s][k] = {
                clampf(a.x + dx * u + nx * cleanOff[k], 1.0f, w - 2.0f),
                clampf(a.y + dy * u + ny * cleanOff[k], 1.0f, h - 2.0f)
            };
        }
    }

    // Stage 3: Global Dynamic Knot Allocator (Guaranteed Min 8 .. Max 20 AI Points!)
    // Concentrates extra knots ONLY on genuine curved sub-segments (>= 0.76% of page span),
    // while reserving 1 exact collinear midpoint for every straight side so user always has >= 8 handles.
    struct SpanCand {
        int side;
        int i;
        int j;
        int bestK;
        float err;
        bool operator<(const SpanCand& o) const { return err < o.err; } // max-heap
    };

    const float minDevErr = std::max(2.45f, std::min(w, h) * 0.0076f);
    auto makeSpanCand = [&](int side, int i, int j, SpanCand& out) -> bool {
        if (j - i < 4) return false;
        const Pt& pA = sideTraces[side][i];
        const Pt& pB = sideTraces[side][j];
        float vx = pB.x - pA.x;
        float vy = pB.y - pA.y;
        float segLen = std::hypot(vx, vy);
        if (segLen < 1.0f) return false;

        int bestK = -1;
        float bestErr = 0.0f;
        for (int k = i + 2; k <= j - 2; ++k) {
            const Pt& pK = sideTraces[side][k];
            float cross = std::fabs((pK.x - pA.x) * vy - (pK.y - pA.y) * vx);
            float perpDist = cross / segLen;
            if (perpDist > bestErr) {
                bestErr = perpDist;
                bestK = k;
            }
        }
        if (bestK < 0 || bestErr < minDevErr) return false;
        out = {side, i, j, bestK, bestErr};
        return true;
    };

    std::vector<int> sideKnots[4];
    std::priority_queue<SpanCand> pq;
    for (int s = 0; s < 4; ++s) {
        sideKnots[s] = {0, TRACE_N - 1};
        SpanCand cand;
        if (makeSpanCand(s, 0, TRACE_N - 1, cand)) {
            pq.push(cand);
        }
    }

    int totalPts = 4;
    auto countEmptySides = [&]() -> int {
        int empty = 0;
        for (int s = 0; s < 4; ++s) {
            if (sideKnots[s].size() == 2) empty++;
        }
        return empty;
    };

    while (!pq.empty()) {
        SpanCand top = pq.top();
        pq.pop();
        int emptyBefore = countEmptySides();
        int reservedAfter = (sideKnots[top.side].size() == 2) ? (emptyBefore - 1) : emptyBefore;
        if (totalPts + 1 + reservedAfter > 20) continue;

        sideKnots[top.side].push_back(top.bestK);
        totalPts++;

        SpanCand leftC, rightC;
        if (makeSpanCand(top.side, top.i, top.bestK, leftC)) pq.push(leftC);
        if (makeSpanCand(top.side, top.bestK, top.j, rightC)) pq.push(rightC);
    }

    for (int s = 0; s < 4; ++s) {
        std::sort(sideKnots[s].begin(), sideKnots[s].end());
    }

    // Guarantee Min 8 Points: any straight side with 0 curve knots receives 1 exact collinear midpoint
    // (PCHIP collinear lock keeps straight sides 100% distortion-free while giving immediate handle control!)
    std::vector<Pt> sideFinalInterior[4];
    for (int s = 0; s < 4; ++s) {
        if (sideKnots[s].size() > 2) {
            for (size_t idx = 1; idx + 1 < sideKnots[s].size(); ++idx) {
                sideFinalInterior[s].push_back(sideTraces[s][sideKnots[s][idx]]);
            }
        } else {
            const Pt& a = quad[s];
            const Pt& b = quad[(s + 1) % 4];
            sideFinalInterior[s].push_back({0.5f * (a.x + b.x), 0.5f * (a.y + b.y)});
        }
    }

    // Pack normalized 4 primary corners + variable interior points per side (total ALWAYS in [8..20])
    std::vector<jfloat> packed;
    packed.reserve(12 + 32);
    for (int i = 0; i < 4; ++i) {
        packed.push_back(clampf(quad[i].x / static_cast<float>(w), 0.005f, 0.995f));
        packed.push_back(clampf(quad[i].y / static_cast<float>(h), 0.005f, 0.995f));
    }
    for (int s = 0; s < 4; ++s) {
        packed.push_back(static_cast<jfloat>(sideFinalInterior[s].size()));
        for (const auto& pt : sideFinalInterior[s]) {
            packed.push_back(clampf(pt.x / static_cast<float>(w), 0.005f, 0.995f));
            packed.push_back(clampf(pt.y / static_cast<float>(h), 0.005f, 0.995f));
        }
    }

    jfloatArray res = env->NewFloatArray(static_cast<jsize>(packed.size()));
    env->SetFloatArrayRegion(res, 0, static_cast<jsize>(packed.size()), packed.data());
    return res;
}

// True Paper-Border Magnetic Snap & Manual Alignment Scorer:
// handleType: 0=TL, 1=TR, 2=BR, 3=BL (corners), 4=Top, 5=Right, 6=Bottom, 7=Left (edges).
// Orientation-Aware (Angled) + Signed Paper-vs-Background Magnet Engine v3:
// Samples multi-channel RGB gradients perpendicular to the ACTUAL tilted paper border (not just 0/90 deg!)
// and verifies signed Inside-Paper vs Outside-Desk contrast so drop shadows & interior text lines are rejected!
// Returns 4 floats: [snappedX, snappedY, edgeConfidence (0..1), directAlignmentScore (0..1)]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeSnapPointToEdge(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jfloat normX,
    jfloat normY,
    jfloat radiusNorm,
    jint handleType,
    jfloat edgeDirX,
    jfloat edgeDirY
) {
    jfloat outArr[4] = {normX, normY, 0.0f, 0.0f};

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        jfloatArray res = env->NewFloatArray(4);
        env->SetFloatArrayRegion(res, 0, 4, outArr);
        return res;
    }

    const int sw = static_cast<int>(info.width);
    const int sh = static_cast<int>(info.height);
    const int stride = static_cast<int>(info.stride);
    const uint8_t* srcBytes = static_cast<const uint8_t*>(pixels);

    const float scale = std::min(1.0f, 520.0f / std::max(sw, sh));
    const int w = std::max(80, static_cast<int>(sw * scale));
    const int h = std::max(80, static_cast<int>(sh * scale));

    const int cx = std::max(4, std::min(w - 5, static_cast<int>(normX * w + 0.5f)));
    const int cy = std::max(4, std::min(h - 5, static_cast<int>(normY * h + 0.5f)));
    const int searchR = std::max(6, static_cast<int>(radiusNorm * std::min(w, h)));
    const int barLen = std::max(10, std::min(w, h) / 22);
    const int pad = barLen + 6;

    int rx0 = std::max(0, cx - searchR - pad);
    int ry0 = std::max(0, cy - searchR - pad);
    int rx1 = std::min(w - 1, cx + searchR + pad);
    int ry1 = std::min(h - 1, cy + searchR + pad);
    int rw = rx1 - rx0 + 1;
    int rh = ry1 - ry0 + 1;

    if (rw < 14 || rh < 14) {
        AndroidBitmap_unlockPixels(env, bitmap);
        jfloatArray res = env->NewFloatArray(4);
        env->SetFloatArrayRegion(res, 0, 4, outArr);
        return res;
    }

    std::vector<float> rR(rw * rh), rG(rw * rh), rB(rw * rh), rL(rw * rh);
    for (int y = 0; y < rh; ++y) {
        int sy = std::min(sh - 1, static_cast<int>(((ry0 + y) + 0.5f) * sh / h));
        const uint8_t* row = srcBytes + sy * stride;
        for (int x = 0; x < rw; ++x) {
            int sx = std::min(sw - 1, static_cast<int>(((rx0 + x) + 0.5f) * sw / w));
            const uint8_t* p = row + sx * 4;
            int i = y * rw + x;
            rR[i] = p[0];
            rG[i] = p[1];
            rB[i] = p[2];
            rL[i] = 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    // Safe nearest-sample helper inside ROI
    auto sampleIdx = [&](float fx, float fy) -> int {
        int ix = std::max(0, std::min(rw - 1, static_cast<int>(fx + 0.5f)));
        int iy = std::max(0, std::min(rh - 1, static_cast<int>(fy + 0.5f)));
        return iy * rw + ix;
    };

    // Oriented perpendicular step gradient + signed inside-vs-outside bonus at (fx, fy)
    // (nx, ny) points INWARD toward the paper interior
    auto orientedEdgeResponse = [&](float fx, float fy, float nx, float ny, float& outInLuma, float& outOutLuma) -> float {
        int in1 = sampleIdx(fx + nx * 1.5f, fy + ny * 1.5f);
        int out1 = sampleIdx(fx - nx * 1.5f, fy - ny * 1.5f);
        int in2 = sampleIdx(fx + nx * 3.5f, fy + ny * 3.5f);
        int out2 = sampleIdx(fx - nx * 3.5f, fy - ny * 3.5f);

        float rIn = 0.55f * rR[in1] + 0.45f * rR[in2];
        float gIn = 0.55f * rG[in1] + 0.45f * rG[in2];
        float bIn = 0.55f * rB[in1] + 0.45f * rB[in2];
        float rOut = 0.55f * rR[out1] + 0.45f * rR[out2];
        float gOut = 0.55f * rG[out1] + 0.45f * rG[out2];
        float bOut = 0.55f * rB[out1] + 0.45f * rB[out2];

        outInLuma = 0.55f * rL[in1] + 0.45f * rL[in2];
        outOutLuma = 0.55f * rL[out1] + 0.45f * rL[out2];

        float dr = std::fabs(rIn - rOut);
        float dg = std::fabs(gIn - gOut);
        float db = std::fabs(bIn - bOut);
        return std::min(std::max(dr, std::max(dg, db)), 44.0f);
    };

    // Determine nominal tangent (tx, ty) in pixel space for edge handles (4=Top, 5=Right, 6=Bottom, 7=Left)
    float baseTx = (handleType == 4 || handleType == 6) ? 1.0f : 0.0f;
    float baseTy = (handleType == 4 || handleType == 6) ? 0.0f : 1.0f;
    if (handleType >= 4 && std::hypot(edgeDirX, edgeDirY) > 0.05f) {
        float px = edgeDirX * static_cast<float>(w);
        float py = edgeDirY * static_cast<float>(h);
        float pl = std::hypot(px, py);
        if (pl > 1e-3f) {
            baseTx = px / pl;
            baseTy = py / pl;
        }
    }

    auto makeInwardNormal = [&](float tx, float ty) -> std::pair<float, float> {
        float nx = -ty;
        float ny = tx;
        // Flip so normal always points INTO the document interior
        if (handleType == 4 && ny < 0.0f) { nx = -nx; ny = -ny; }       // Top -> downward
        else if (handleType == 6 && ny > 0.0f) { nx = -nx; ny = -ny; }  // Bottom -> upward
        else if (handleType == 7 && nx < 0.0f) { nx = -nx; ny = -ny; }  // Left -> rightward
        else if (handleType == 5 && nx > 0.0f) { nx = -nx; ny = -ny; }  // Right -> leftward
        return {nx, ny};
    };

    // Micro-angle fan (-6 deg, 0 deg, +6 deg) catches slight perspective/curve tilt automatically
    const float cosA[3] = {0.9945f, 1.0f, 0.9945f};
    const float sinA[3] = {-0.1045f, 0.0f, 0.1045f};

    auto scoreCandidate = [&](int lx, int ly) -> float {
        if (handleType >= 4 && handleType <= 7) {
            float bestAngleScore = 0.0f;
            for (int a = 0; a < 3; ++a) {
                float tx = baseTx * cosA[a] - baseTy * sinA[a];
                float ty = baseTx * sinA[a] + baseTy * cosA[a];
                std::pair<float, float> norm = makeInwardNormal(tx, ty);
                float nx = norm.first;
                float ny = norm.second;
                float sumGrad = 0.0f;
                float sumInL = 0.0f, sumOutL = 0.0f;
                int cnt = 0;
                for (int k = -barLen; k <= barLen; k += 2) {
                    float fx = static_cast<float>(lx) + tx * static_cast<float>(k);
                    float fy = static_cast<float>(ly) + ty * static_cast<float>(k);
                    if (fx < 4.0f || fx >= rw - 4.0f || fy < 4.0f || fy >= rh - 4.0f) continue;
                    float inL = 0.0f, outL = 0.0f;
                    sumGrad += orientedEdgeResponse(fx, fy, nx, ny, inL, outL);
                    sumInL += inL;
                    sumOutL += outL;
                    cnt++;
                }
                if (cnt < 3) continue;
                float avgGrad = sumGrad / cnt;
                float avgInL = sumInL / cnt;
                float avgOutL = sumOutL / cnt;
                // Signed Inside-Paper vs Outside-Desk multiplier:
                // Rewards bright clean paper inside meeting darker desk/shadow outside,
                // and suppresses uniform bright-to-bright interior text lines or dark-to-dark table shadows!
                float signMult = 1.0f;
                if (avgInL > 130.0f && avgInL > avgOutL + 7.0f) {
                    signMult = 1.24f;
                } else if (avgInL > 185.0f && avgOutL > 185.0f && std::fabs(avgInL - avgOutL) < 14.0f) {
                    signMult = 0.52f;
                } else if (avgOutL > avgInL + 12.0f && avgOutL > 155.0f) {
                    // Penalize snapping to inverted shadow edge outside bright paper
                    signMult = 0.68f;
                }
                float sc = avgGrad * signMult;
                if (sc > bestAngleScore) bestAngleScore = sc;
            }
            return bestAngleScore;
        } else {
            // Corner handle (0=TL, 1=TR, 2=BR, 3=BL): two tilted perspective arms + inside-quadrant contrast!
            float armDirX = (handleType == 0 || handleType == 3) ? 1.0f : -1.0f;
            float armDirY = (handleType == 0 || handleType == 1) ? 1.0f : -1.0f;
            float bestCorner = 0.0f;
            for (int a = 0; a < 3; ++a) {
                float hTx = armDirX * cosA[a];
                float hTy = armDirX * sinA[a];
                float hNx = 0.0f, hNy = armDirY; // inward toward page

                float vTx = -armDirY * sinA[a];
                float vTy = armDirY * cosA[a];
                float vNx = armDirX, vNy = 0.0f; // inward toward page

                float sumH = 0.0f, sumV = 0.0f;
                float inL = 0.0f, outL = 0.0f;
                int cnt = 0;
                for (int k = 2; k <= barLen; k += 2) {
                    float hfx = lx + hTx * k, hfy = ly + hTy * k;
                    float vfx = lx + vTx * k, vfy = ly + vTy * k;
                    if (hfx >= 4 && hfx < rw - 4 && hfy >= 4 && hfy < rh - 4 &&
                        vfx >= 4 && vfx < rw - 4 && vfy >= 4 && vfy < rh - 4) {
                        float i1, o1, i2, o2;
                        sumH += orientedEdgeResponse(hfx, hfy, hNx, hNy, i1, o1);
                        sumV += orientedEdgeResponse(vfx, vfy, vNx, vNy, i2, o2);
                        inL += 0.5f * (i1 + i2);
                        outL += 0.5f * (o1 + o2);
                        cnt++;
                    }
                }
                if (cnt < 2) continue;
                float avgH = sumH / cnt;
                float avgV = sumV / cnt;
                float avgInL = inL / cnt;
                float avgOutL = outL / cnt;
                float signMult = (avgInL > 125.0f && avgInL > avgOutL + 6.0f) ? 1.22f
                    : ((avgInL > 185.0f && avgOutL > 185.0f && std::fabs(avgInL - avgOutL) < 14.0f) ? 0.55f : 1.0f);
                float sc = std::sqrt(std::max(0.0f, avgH * avgV)) * signMult;
                if (sc > bestCorner) bestCorner = sc;
            }
            return bestCorner;
        }
    };

    int lcx = cx - rx0;
    int lcy = cy - ry0;
    float bestWeighted = 0.0f;
    float bestRaw = 0.0f;
    int bestLx = lcx;
    int bestLy = lcy;

    for (int dy = -searchR; dy <= searchR; ++dy) {
        int ly = lcy + dy;
        if (ly < 3 || ly >= rh - 3) continue;
        for (int dx = -searchR; dx <= searchR; ++dx) {
            if (dx * dx + dy * dy > searchR * searchR) continue;
            int lx = lcx + dx;
            if (lx < 3 || lx >= rw - 3) continue;
            float raw = scoreCandidate(lx, ly);
            float dist = std::hypot(static_cast<float>(dx), static_cast<float>(dy));
            float weight = 1.0f - 0.42f * (dist / std::max(1, searchR));
            float sc = raw * weight;
            if (sc > bestWeighted) {
                bestWeighted = sc;
                bestRaw = raw;
                bestLx = lx;
                bestLy = ly;
            }
        }
    }

    // Threshold: continuous paper border average oriented RGB gradient >= 8.0 (prevents weak shadow hijacking)
    float confidence = clampf((bestRaw - 8.0f) / 17.5f, 0.0f, 1.0f);
    if (confidence > 0.30f) {
        outArr[0] = clampf(static_cast<float>(rx0 + bestLx) / static_cast<float>(w), 0.005f, 0.995f);
        outArr[1] = clampf(static_cast<float>(ry0 + bestLy) / static_cast<float>(h), 0.005f, 0.995f);
        outArr[2] = confidence;

        float distPx = std::hypot(static_cast<float>(bestLx - lcx), static_cast<float>(bestLy - lcy));
        float alignTolPx = std::max(3.5f, std::min(w, h) * 0.012f);
        if (distPx <= alignTolPx) {
            outArr[3] = clampf((1.0f - distPx / alignTolPx) * confidence * 1.4f, 0.0f, 1.0f);
        }
    }

    jfloatArray res = env->NewFloatArray(4);
    env->SetFloatArrayRegion(res, 0, 4, outArr);
    return res;
}

// Single-Pass Bicubic HD Optical Engine (Printer Pro v3 + Clarity Filters + OCR-Clean Mode):
// filterMode:
//   0 = ORIGINAL, 1 = MAGIC COLOR, 2 = B&W CRISP, 3 = GRAYSCALE,
//   4 = INK SAVER (ECO), 5 = PRINTER PRO v3, 6 = OCR CLEAN (natural anti-aliased strokes)
extern "C" JNIEXPORT void JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeWarpAndFilter(
    JNIEnv* env,
    jobject /* thiz */,
    jobject srcBitmap,
    jfloatArray topPtsArr,
    jfloatArray rightPtsArr,
    jfloatArray bottomPtsArr,
    jfloatArray leftPtsArr,
    jintArray topSegModesArr,
    jintArray rightSegModesArr,
    jintArray bottomSegModesArr,
    jintArray leftSegModesArr,
    jint filterMode,
    jfloat brightness,
    jfloat contrast,
    jfloat sharpness,
    jboolean flatbedDewarp,
    jint dewarpMode,
    jfloat ocrSkewHintDeg,
    jfloat manualSkewDeg,
    jobject outBitmap
) {
    if (gNativeSealBroken.load()) {
        return;
    }
    AndroidBitmapInfo srcInfo, dstInfo;
    void* srcPixels = nullptr;
    void* dstPixels = nullptr;

    if (AndroidBitmap_getInfo(env, srcBitmap, &srcInfo) != ANDROID_BITMAP_RESULT_SUCCESS ||
        AndroidBitmap_getInfo(env, outBitmap, &dstInfo) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return;
    }
    if (srcInfo.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        dstInfo.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        return;
    }

    if (AndroidBitmap_lockPixels(env, srcBitmap, &srcPixels) != ANDROID_BITMAP_RESULT_SUCCESS) return;
    if (AndroidBitmap_lockPixels(env, outBitmap, &dstPixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        AndroidBitmap_unlockPixels(env, srcBitmap);
        return;
    }

    std::vector<Pt> topCtrl = unpackPoints(env, topPtsArr);
    std::vector<Pt> rightCtrl = unpackPoints(env, rightPtsArr);
    std::vector<Pt> bottomCtrl = unpackPoints(env, bottomPtsArr);
    std::vector<Pt> leftCtrl = unpackPoints(env, leftPtsArr);

    std::vector<int> topSegModes = unpackIntArray(env, topSegModesArr);
    std::vector<int> rightSegModes = unpackIntArray(env, rightSegModesArr);
    std::vector<int> bottomSegModes = unpackIntArray(env, bottomSegModesArr);
    std::vector<int> leftSegModes = unpackIntArray(env, leftSegModesArr);

    if (topCtrl.size() < 2 || rightCtrl.size() < 2 || bottomCtrl.size() < 2 || leftCtrl.size() < 2) {
        AndroidBitmap_unlockPixels(env, srcBitmap);
        AndroidBitmap_unlockPixels(env, outBitmap);
        return;
    }

    Pt corners[4] = {
        topCtrl.front(),
        topCtrl.back(),
        bottomCtrl.back(),
        bottomCtrl.front()
    };

    double H[9];
    bool hasH = computeUnitSquareHomography(corners, H);

    const int sw = static_cast<int>(srcInfo.width);
    const int sh = static_cast<int>(srcInfo.height);
    const int sStride = static_cast<int>(srcInfo.stride);
    const int dw = static_cast<int>(dstInfo.width);
    const int dh = static_cast<int>(dstInfo.height);
    const int dStride = static_cast<int>(dstInfo.stride);

    const uint8_t* srcBytes = static_cast<const uint8_t*>(srcPixels);
    uint8_t* dstBytes = static_cast<uint8_t*>(dstPixels);

    const bool hasCurves = (topCtrl.size() > 2 || rightCtrl.size() > 2 ||
                            bottomCtrl.size() > 2 || leftCtrl.size() > 2);

    // Estimate global deskew and non-planar 3D dewarping displacement field directly from sensor preview
    DewarpGrid dewarpGrid = estimateFlatbedDeskewAndDewarp(
        srcBytes, sw, sh, sStride, H,
        topCtrl, rightCtrl, bottomCtrl, leftCtrl,
        topSegModes, rightSegModes, bottomSegModes, leftSegModes,
        hasCurves, dw, dh, ocrSkewHintDeg, manualSkewDeg,
        flatbedDewarp == JNI_TRUE, dewarpMode
    );

    float deskewDeg = dewarpGrid.deskewDeg;
    const bool applyDeskew = std::fabs(deskewDeg) >= 0.25f;
    const float radA = -deskewDeg * 3.14159265f / 180.0f;
    const float cosA = std::cos(radA);
    const float sinA = std::sin(radA);
    const float halfW = (dw - 1) * 0.5f;
    const float halfH = (dh - 1) * 0.5f;
    // Exact aspect-aware fit scale keeps all 4 rotated corners inside [0, 1] without slicing wide receipts
    const float aspect = static_cast<float>(dw) / std::max(1, dh);
    const float fitW = std::fabs(cosA) + std::fabs(sinA) / std::max(0.25f, aspect);
    const float fitH = std::fabs(cosA) + std::fabs(sinA) * std::min(4.0f, aspect);
    const float invFit = applyDeskew ? clampf(std::max(fitW, fitH), 1.0f, 1.18f) : 1.0f;

    std::vector<float> warpedRGB(dw * dh * 3, 255.0f);
    std::vector<float> gray(dw * dh, 255.0f);
    std::vector<uint8_t> outOfFrameMask(dw * dh, 0);
    std::atomic<bool> anyOutOfFrameAtomic{false};

    Pt tl = corners[0], tr = corners[1], br = corners[2], bl = corners[3];

    // Precompute Universal Projective-Normal PCHIP edges ONCE outside the pixel loop (~3x faster, zero shear!)
    NormalCurveEdge topN = hasCurves ? buildNormalCurveEdge(topCtrl, topSegModes) : NormalCurveEdge{};
    NormalCurveEdge botN = hasCurves ? buildNormalCurveEdge(bottomCtrl, bottomSegModes) : NormalCurveEdge{};
    NormalCurveEdge leftN = hasCurves ? buildNormalCurveEdge(leftCtrl, leftSegModes) : NormalCurveEdge{};
    NormalCurveEdge rightN = hasCurves ? buildNormalCurveEdge(rightCtrl, rightSegModes) : NormalCurveEdge{};
    const bool anyCurveActive = topN.active || botN.active || leftN.active || rightN.active;

    // Stage 1: Single-Pass Multi-Threaded 3D Cylindrical Unroll + Baseline Leveling + Anti-Ringing Catmull-Rom Bicubic Warp
    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        bool localOut = false;
        for (int y = yStart; y < yEnd; ++y) {
            float tanBandY = dewarpGrid.active ? dewarpGrid.tanBandDegY[y] : 0.0f;
            for (int x = 0; x < dw; ++x) {
                float ux, vy;
                if (applyDeskew) {
                    float dx = x - halfW;
                    float dy = y - halfH;
                    float rx = (dx * cosA - dy * sinA) * invFit + halfW;
                    float ry = (dx * sinA + dy * cosA) * invFit + halfH;
                    ux = rx / std::max(1, dw - 1);
                    vy = ry / std::max(1, dh - 1);
                } else {
                    ux = static_cast<float>(x) / std::max(1, dw - 1);
                    vy = static_cast<float>(y) / std::max(1, dh - 1);
                }

                int idx = y * dw + x;
                if (ux < 0.0f || ux > 1.0f || vy < 0.0f || vy > 1.0f) {
                    outOfFrameMask[idx] = 1;
                    localOut = true;
                    continue;
                }

                float uDewarp = ux;
                float vDewarp = vy;
                if (dewarpGrid.active) {
                    if (dewarpGrid.hasRulingField) {
                        float rDx = sampleRulingField(dewarpGrid.fieldDx, dewarpGrid.fieldW, dewarpGrid.fieldH, ux, vy);
                        float rDy = sampleRulingField(dewarpGrid.fieldDy, dewarpGrid.fieldW, dewarpGrid.fieldH, ux, vy);
                        uDewarp = ux + dewarpGrid.deltaU[x] + rDx;
                        vDewarp = vy + tanBandY * dewarpGrid.uRel[x] + dewarpGrid.archV[x] + rDy;
                        if (uDewarp < 0.0f || uDewarp > 1.0f || vDewarp < 0.0f || vDewarp > 1.0f) {
                            outOfFrameMask[idx] = 1;
                            localOut = true;
                            continue;
                        }
                    } else {
                        uDewarp = clampf(ux + dewarpGrid.deltaU[x], 0.0f, 1.0f);
                        vDewarp = clampf(vy + tanBandY * dewarpGrid.uRel[x] + dewarpGrid.archV[x], 0.0f, 1.0f);
                    }
                }

                Pt mapped;
                if (hasH) {
                    mapped = applyHomography(H, uDewarp, vDewarp);
                    if (anyCurveActive) {
                        float sxU = uDewarp * uDewarp * (3.0f - 2.0f * uDewarp);
                        float syV = vDewarp * vDewarp * (3.0f - 2.0f * vDewarp);
                        if (topN.active) {
                            Pt dT = evalNormalEdgeDelta(topN, applyHomography(H, uDewarp, 0.0f));
                            mapped.x += (1.0f - syV) * dT.x;
                            mapped.y += (1.0f - syV) * dT.y;
                        }
                        if (botN.active) {
                            Pt dB = evalNormalEdgeDelta(botN, applyHomography(H, uDewarp, 1.0f));
                            mapped.x += syV * dB.x;
                            mapped.y += syV * dB.y;
                        }
                        if (leftN.active) {
                            Pt dL = evalNormalEdgeDelta(leftN, applyHomography(H, 0.0f, vDewarp));
                            mapped.x += (1.0f - sxU) * dL.x;
                            mapped.y += (1.0f - sxU) * dL.y;
                        }
                        if (rightN.active) {
                            Pt dR = evalNormalEdgeDelta(rightN, applyHomography(H, 1.0f, vDewarp));
                            mapped.x += sxU * dR.x;
                            mapped.y += sxU * dR.y;
                        }
                    }
                } else {
                    mapped = {
                        (1.0f - uDewarp) * (1.0f - vDewarp) * tl.x + uDewarp * (1.0f - vDewarp) * tr.x +
                            uDewarp * vDewarp * br.x + (1.0f - uDewarp) * vDewarp * bl.x,
                        (1.0f - uDewarp) * (1.0f - vDewarp) * tl.y + uDewarp * (1.0f - vDewarp) * tr.y +
                            uDewarp * vDewarp * br.y + (1.0f - uDewarp) * vDewarp * bl.y
                    };
                }

                // Extended / torn-corner pixels falling outside the source photo frame are marked for Intelligent Paper Fill
                if (mapped.x < 0.001f || mapped.x > 0.999f || mapped.y < 0.001f || mapped.y > 0.999f) {
                    outOfFrameMask[idx] = 1;
                    localOut = true;
                    continue;
                }

                float sx = clampf(mapped.x * (sw - 1), 0.0f, static_cast<float>(sw - 1));
                float sy = clampf(mapped.y * (sh - 1), 0.0f, static_cast<float>(sh - 1));

                float r, g, b;
                sampleBicubicRGB(srcBytes, sw, sh, sStride, sx, sy, r, g, b);

                warpedRGB[idx * 3] = r;
                warpedRGB[idx * 3 + 1] = g;
                warpedRGB[idx * 3 + 2] = b;
                gray[idx] = 0.299f * r + 0.587f * g + 0.114f * b;
            }
        }
        if (localOut) {
            anyOutOfFrameAtomic.store(true, std::memory_order_relaxed);
        }
    });
    const bool anyOutOfFrame = anyOutOfFrameAtomic.load(std::memory_order_relaxed);
    AndroidBitmap_unlockPixels(env, srcBitmap);

    // Stage 1.5: Intelligent Paper Fill for Out-of-Frame / Torn-Corner Extensions & Deskew Slivers
    // Estimates local lighting-matched paper tone and smoothly feathers the boundary (zero edge streaks or harsh cutouts!)
    if (anyOutOfFrame) {
        struct PaperSample { float l, r, g, b; };
        std::vector<PaperSample> samples;
        samples.reserve(1600);
        int stepY = std::max(1, dh / 40);
        int stepX = std::max(1, dw / 40);
        for (int y = 0; y < dh; y += stepY) {
            for (int x = 0; x < dw; x += stepX) {
                int idx = y * dw + x;
                if (outOfFrameMask[idx]) continue;
                samples.push_back({
                    gray[idx],
                    warpedRGB[idx * 3],
                    warpedRGB[idx * 3 + 1],
                    warpedRGB[idx * 3 + 2]
                });
            }
        }
        float paperR = 246.0f, paperG = 246.0f, paperB = 244.0f;
        if (samples.size() >= 16) {
            std::sort(samples.begin(), samples.end(), [](const PaperSample& a, const PaperSample& b) {
                return a.l < b.l;
            });
            size_t lo = (samples.size() * 65) / 100;
            size_t hi = (samples.size() * 92) / 100;
            if (hi > lo) {
                double sr = 0.0, sg = 0.0, sb = 0.0;
                for (size_t i = lo; i < hi; ++i) {
                    sr += samples[i].r;
                    sg += samples[i].g;
                    sb += samples[i].b;
                }
                double inv = 1.0 / static_cast<double>(hi - lo);
                paperR = static_cast<float>(sr * inv);
                paperG = static_cast<float>(sg * inv);
                paperB = static_cast<float>(sb * inv);
            }
        }
        const float paperLuma = 0.299f * paperR + 0.587f * paperG + 0.114f * paperB;

        // Build coarse 48x48 local clean-paper color field so shaded/warm corners inherit local lighting smoothly
        const int gw = 48;
        const int gh = 48;
        std::vector<float> gridR(gw * gh, 0.0f);
        std::vector<float> gridG(gw * gh, 0.0f);
        std::vector<float> gridB(gw * gh, 0.0f);
        std::vector<float> gridW(gw * gh, 0.0f);

        int gStepY = std::max(1, dh / 240);
        int gStepX = std::max(1, dw / 240);
        for (int y = 0; y < dh; y += gStepY) {
            int gy = std::min(gh - 1, (y * gh) / std::max(1, dh));
            for (int x = 0; x < dw; x += gStepX) {
                int idx = y * dw + x;
                if (outOfFrameMask[idx]) continue;
                float r = warpedRGB[idx * 3];
                float g = warpedRGB[idx * 3 + 1];
                float b = warpedRGB[idx * 3 + 2];
                float l = gray[idx];
                float chroma = std::max(r, std::max(g, b)) - std::min(r, std::min(g, b));
                // Include only clean paper pixels (skip dark ink strokes, colored stamps, and dark desk edges)
                if (l >= paperLuma * 0.78f && chroma < 42.0f) {
                    int gx = std::min(gw - 1, (x * gw) / std::max(1, dw));
                    int gi = gy * gw + gx;
                    gridR[gi] += r;
                    gridG[gi] += g;
                    gridB[gi] += b;
                    gridW[gi] += 1.0f;
                }
            }
        }
        std::vector<uint8_t> gridValid(gw * gh, 0);
        for (int i = 0; i < gw * gh; ++i) {
            if (gridW[i] > 0.5f) {
                gridR[i] /= gridW[i];
                gridG[i] /= gridW[i];
                gridB[i] /= gridW[i];
                gridValid[i] = 1;
            } else {
                gridR[i] = paperR;
                gridG[i] = paperG;
                gridB[i] = paperB;
            }
        }
        // Diffuse valid local paper tones smoothly into out-of-frame corner cells
        for (int iter = 0; iter < 14; ++iter) {
            std::vector<float> nR = gridR, nG = gridG, nB = gridB;
            std::vector<uint8_t> nV = gridValid;
            for (int gy = 0; gy < gh; ++gy) {
                for (int gx = 0; gx < gw; ++gx) {
                    int gi = gy * gw + gx;
                    if (gridValid[gi]) continue;
                    float sr = 0.0f, sg = 0.0f, sb = 0.0f;
                    int cnt = 0;
                    const int dx4[4] = {-1, 1, 0, 0};
                    const int dy4[4] = {0, 0, -1, 1};
                    for (int k = 0; k < 4; ++k) {
                        int nx = gx + dx4[k], ny = gy + dy4[k];
                        if (nx >= 0 && nx < gw && ny >= 0 && ny < gh) {
                            int ni = ny * gw + nx;
                            if (gridValid[ni]) {
                                sr += gridR[ni];
                                sg += gridG[ni];
                                sb += gridB[ni];
                                cnt++;
                            }
                        }
                    }
                    if (cnt > 0) {
                        // Gently pull 8% toward global paper color per step so distant corners stay spotless
                        nR[gi] = (sr / cnt) * 0.92f + paperR * 0.08f;
                        nG[gi] = (sg / cnt) * 0.92f + paperG * 0.08f;
                        nB[gi] = (sb / cnt) * 0.92f + paperB * 0.08f;
                        nV[gi] = 1;
                    }
                }
            }
            gridR = std::move(nR);
            gridG = std::move(nG);
            gridB = std::move(nB);
            gridValid = std::move(nV);
        }

        auto samplePaperGrid = [&](int x, int y, float& outR, float& outG, float& outB) {
            float fx = (static_cast<float>(x) / std::max(1, dw - 1)) * (gw - 1);
            float fy = (static_cast<float>(y) / std::max(1, dh - 1)) * (gh - 1);
            int x0 = std::max(0, std::min(gw - 2, static_cast<int>(fx)));
            int y0 = std::max(0, std::min(gh - 2, static_cast<int>(fy)));
            float tx = clampf(fx - x0, 0.0f, 1.0f);
            float ty = clampf(fy - y0, 0.0f, 1.0f);
            int i00 = y0 * gw + x0;
            int i10 = i00 + 1;
            int i01 = i00 + gw;
            int i11 = i01 + 1;
            auto bilerp = [&](const std::vector<float>& g) -> float {
                float top = g[i00] + (g[i10] - g[i00]) * tx;
                float bot = g[i01] + (g[i11] - g[i01]) * tx;
                return top + (bot - top) * ty;
            };
            outR = bilerp(gridR);
            outG = bilerp(gridG);
            outB = bilerp(gridB);
        };

        // Fast 2-pass Manhattan distance field into valid pixels for smooth seam-free boundary feathering
        const int featherPx = std::max(6, std::min(14, std::min(dw, dh) / 140));
        std::vector<uint8_t> distIn(dw * dh, static_cast<uint8_t>(featherPx + 1));
        for (int i = 0; i < dw * dh; ++i) {
            if (outOfFrameMask[i]) distIn[i] = 0;
        }
        for (int y = 0; y < dh; ++y) {
            for (int x = 0; x < dw; ++x) {
                int i = y * dw + x;
                uint8_t d = distIn[i];
                if (d == 0) continue;
                if (x > 0 && distIn[i - 1] + 1 < d) d = distIn[i - 1] + 1;
                if (y > 0 && distIn[i - dw] + 1 < d) d = distIn[i - dw] + 1;
                distIn[i] = d;
            }
        }
        for (int y = dh - 1; y >= 0; --y) {
            for (int x = dw - 1; x >= 0; --x) {
                int i = y * dw + x;
                uint8_t d = distIn[i];
                if (d == 0) continue;
                if (x + 1 < dw && distIn[i + 1] + 1 < d) d = distIn[i + 1] + 1;
                if (y + 1 < dh && distIn[i + dw] + 1 < d) d = distIn[i + dw] + 1;
                distIn[i] = d;
            }
        }

        for (int y = 0; y < dh; ++y) {
            for (int x = 0; x < dw; ++x) {
                int idx = y * dw + x;
                uint8_t d = distIn[idx];
                if (d > featherPx) continue;
                float pr, pg, pb;
                samplePaperGrid(x, y, pr, pg, pb);
                if (d == 0) {
                    // Subtle deterministic paper grain (+/- 1.2) in Original mode avoids synthetic flat blocks
                    float grain = 0.0f;
                    if (filterMode == 0) {
                        uint32_t h = static_cast<uint32_t>(x * 374761393u + y * 668265263u);
                        h = (h ^ (h >> 13)) * 1274126177u;
                        grain = (static_cast<float>((h >> 24) & 0xFFu) / 255.0f - 0.5f) * 2.4f;
                    }
                    float fr = clampf(pr + grain, 0.0f, 255.0f);
                    float fg = clampf(pg + grain, 0.0f, 255.0f);
                    float fb = clampf(pb + grain, 0.0f, 255.0f);
                    warpedRGB[idx * 3] = fr;
                    warpedRGB[idx * 3 + 1] = fg;
                    warpedRGB[idx * 3 + 2] = fb;
                    gray[idx] = 0.299f * fr + 0.587f * fg + 0.114f * fb;
                } else {
                    float t = static_cast<float>(d) / static_cast<float>(featherPx + 1);
                    float keepW = t * t * (3.0f - 2.0f * t);
                    float fillW = 1.0f - keepW;
                    float fr = warpedRGB[idx * 3] * keepW + pr * fillW;
                    float fg = warpedRGB[idx * 3 + 1] * keepW + pg * fillW;
                    float fb = warpedRGB[idx * 3 + 2] * keepW + pb * fillW;
                    warpedRGB[idx * 3] = fr;
                    warpedRGB[idx * 3 + 1] = fg;
                    warpedRGB[idx * 3 + 2] = fb;
                    gray[idx] = 0.299f * fr + 0.587f * fg + 0.114f * fb;
                }
            }
        }
    }

    // Stage 2: Preserve exact projective geometry from Stage 1 (global deskew already applied cleanly;
    // skipping non-linear 3-band parabolic shear prevents wavy text, bent tables, and double-resampling blur!)

    // Stage 2: Automatic Noise Floor Estimation + Edge-Preserving Joint Bilateral & Chroma Denoiser
    // Smooths sensor ISO grain & colored blotches on flat paper BEFORE normalization while keeping ink razor-sharp!
    const float noiseSigma = estimateImageNoiseSigma(gray, dw, dh);
    if (filterMode != 0) {
        denoisePreservingText(warpedRGB, gray, dw, dh, noiseSigma, false);
    } else if (noiseSigma >= 3.0f) {
        denoisePreservingText(warpedRGB, gray, dw, dh, noiseSigma, true);
    }

    // Stage 3: Concurrent Per-Channel RGB Local Paper Background + Integral Structures
    std::vector<double> integral;
    std::vector<double> sqIntegral;
    std::vector<float> localBg;
    std::vector<float> localBgR, localBgG, localBgB;
    int bgW = 0, bgH = 0;

    if (filterMode != 0) {
        if (filterMode == 5 || filterMode == 1 || filterMode == 6) {
            std::vector<float> planeR(dw * dh), planeG(dw * dh), planeB(dw * dh);
            parallelForRows(0, dh, [&](int yStart, int yEnd) {
                for (int y = yStart; y < yEnd; ++y) {
                    int rowBase = y * dw;
                    for (int x = 0; x < dw; ++x) {
                        int i = rowBase + x;
                        planeR[i] = warpedRGB[i * 3];
                        planeG[i] = warpedRGB[i * 3 + 1];
                        planeB[i] = warpedRGB[i * 3 + 2];
                    }
                }
            });
            int tmpWG = 0, tmpHG = 0, tmpWB = 0, tmpHB = 0;
            std::thread tInt([&]() { buildIntegral(gray, dw, dh, integral); });
            std::thread tBgL([&]() { estimateLocalPaperBg(gray, dw, dh, localBg, bgW, bgH); });
            std::thread tBgR([&]() { estimateLocalPaperBg(planeR, dw, dh, localBgR, tmpWG, tmpHG); });
            std::thread tBgG([&]() { estimateLocalPaperBg(planeG, dw, dh, localBgG, tmpWB, tmpHB); });
            estimateLocalPaperBg(planeB, dw, dh, localBgB, tmpWB, tmpHB);
            tInt.join();
            tBgL.join();
            tBgR.join();
            tBgG.join();
        } else if (filterMode == 2) {
            std::vector<float> graySq(dw * dh);
            parallelForRows(0, dh, [&](int yStart, int yEnd) {
                for (int y = yStart; y < yEnd; ++y) {
                    int rowBase = y * dw;
                    for (int x = 0; x < dw; ++x) {
                        int i = rowBase + x;
                        graySq[i] = gray[i] * gray[i];
                    }
                }
            });
            std::thread tInt([&]() { buildIntegral(gray, dw, dh, integral); });
            std::thread tSq([&]() { buildIntegral(graySq, dw, dh, sqIntegral); });
            estimateLocalPaperBg(gray, dw, dh, localBg, bgW, bgH);
            tInt.join();
            tSq.join();
        } else {
            std::thread tInt([&]() { buildIntegral(gray, dw, dh, integral); });
            estimateLocalPaperBg(gray, dw, dh, localBg, bgW, bgH);
            tInt.join();
        }
    }

    int bwRadius = std::max(14, static_cast<int>(std::min(dw, dh) * 0.026f));
    int lceRadius = std::max(7, static_cast<int>(std::min(dw, dh) * 0.009f));
    float contrastFactor = (100.0f + contrast) / 100.0f;
    float brightOffset = brightness * 1.35f;

    // Noise-aware gain ceiling prevents dividing dark shadow pixels into amplified ISO noise
    const float minSafeBg = clampf(72.0f + noiseSigma * 4.2f, 75.0f, 138.0f);
    const float lceNoiseGate = 2.5f + noiseSigma * 0.42f;

    std::vector<float> filteredRGB(dw * dh * 3, 255.0f);

    // Stage 4: Multi-Threaded Optical Filter Rendering + Noise-Gated Integral Local Contrast Enhancement
    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            for (int x = 0; x < dw; ++x) {
                int idx = y * dw + x;
                float r = warpedRGB[idx * 3];
                float g = warpedRGB[idx * 3 + 1];
                float b = warpedRGB[idx * 3 + 2];
                float luma = gray[idx];

                float outR = r, outG = g, outB = b;

                if (filterMode == 5) {
                    // PRINTER PRO v8 (Natural Flatbed Preservation + Noise-Gated Local Ink Contrast)
                    float bgL = std::max(minSafeBg, sampleLowResBg(localBg, bgW, bgH, x, y, dw, dh));
                    float bgR = std::max(minSafeBg, sampleLowResBg(localBgR, bgW, bgH, x, y, dw, dh));
                    float bgG = std::max(minSafeBg, sampleLowResBg(localBgG, bgW, bgH, x, y, dw, dh));
                    float bgB = std::max(minSafeBg, sampleLowResBg(localBgB, bgW, bgH, x, y, dw, dh));

                    float effBgR = bgR * 0.55f + bgL * 0.45f;
                    float effBgG = bgG * 0.55f + bgL * 0.45f;
                    float effBgB = bgB * 0.55f + bgL * 0.45f;

                    float nr = clampf((r / effBgR) * 255.0f, 0.0f, 255.0f);
                    float ng = clampf((g / effBgG) * 255.0f, 0.0f, 255.0f);
                    float nb = clampf((b / effBgB) * 255.0f, 0.0f, 255.0f);

                    float localMeanL = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, lceRadius));
                    float strokeDeficit = localMeanL - luma;
                    if (strokeDeficit > lceNoiseGate * 0.78f) {
                        float lcePull = clampf((strokeDeficit - lceNoiseGate * 0.78f) * 0.56f, 0.0f, 42.0f);
                        float normScale = std::max(0.46f, 1.0f - lcePull / std::max(45.0f, localMeanL));
                        nr = clampf(nr * normScale, 0.0f, 255.0f);
                        ng = clampf(ng * normScale, 0.0f, 255.0f);
                        nb = clampf(nb * normScale, 0.0f, 255.0f);
                    }

                    float normLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb;
                    float maxC = std::max(nr, std::max(ng, nb));
                    float minC = std::min(nr, std::min(ng, nb));
                    float normChroma = maxC - minC;

                    // Protect faint ink strokes and pastel colored watermarks from being bleached to pure white
                    float strokeProtect = clampf(1.0f - (strokeDeficit - 5.5f) / 13.0f, 0.0f, 1.0f);
                    float paperLift = clampf((normLuma - 202.0f) / 36.0f, 0.0f, 1.0f);
                    float neutralFactor = clampf((18.0f - normChroma) / 11.0f, 0.0f, 1.0f);
                    float whiteBlend = paperLift * paperLift * (3.0f - 2.0f * paperLift) * neutralFactor * strokeProtect;

                    auto toneCurve = [](float v) -> float {
                        float t = clampf(v / 255.0f, 0.0f, 1.0f);
                        float s = t * t * (3.0f - 2.0f * t);
                        float yVal = t * 0.48f + s * 0.52f;
                        return clampf((yVal - 0.045f) / 0.91f * 255.0f, 0.0f, 255.0f);
                    };

                    float tr = toneCurve(nr);
                    float tg = toneCurve(ng);
                    float tb = toneCurve(nb);

                    float meanC = (tr + tg + tb) / 3.0f;
                    float satBoost = (normChroma > 12.0f) ? 1.12f : 0.96f;
                    float cr = clampf(meanC + (tr - meanC) * satBoost, 0.0f, 255.0f);
                    float cg = clampf(meanC + (tg - meanC) * satBoost, 0.0f, 255.0f);
                    float cb = clampf(meanC + (tb - meanC) * satBoost, 0.0f, 255.0f);

                    outR = cr + (255.0f - cr) * whiteBlend;
                    outG = cg + (255.0f - cg) * whiteBlend;
                    outB = cb + (255.0f - cb) * whiteBlend;
                } else if (filterMode == 6) {
                    // AI INK-PRESERVING OCR RENDER v5
                    float bgR = std::max(54.0f, sampleLowResBg(localBgR, bgW, bgH, x, y, dw, dh));
                    float bgG = std::max(54.0f, sampleLowResBg(localBgG, bgW, bgH, x, y, dw, dh));
                    float bgB = std::max(54.0f, sampleLowResBg(localBgB, bgW, bgH, x, y, dw, dh));
                    float nr = clampf((r / bgR) * 255.0f, 0.0f, 255.0f);
                    float ng = clampf((g / bgG) * 255.0f, 0.0f, 255.0f);
                    float nb = clampf((b / bgB) * 255.0f, 0.0f, 255.0f);
                    float normLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb;
                    float minCh = std::min(nr, std::min(ng, nb));
                    float chroma = std::max(nr, std::max(ng, nb)) - minCh;

                    float inkLuma = (chroma > 14.0f)
                        ? std::min(normLuma, minCh * 0.72f + normLuma * 0.28f)
                        : normLuma;

                    float localMeanL = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, lceRadius));
                    float localStroke = localMeanL - luma;
                    if (localStroke > lceNoiseGate * 0.80f) {
                        inkLuma = clampf(inkLuma - (localStroke - lceNoiseGate * 0.80f) * 0.78f, 0.0f, 255.0f);
                    }

                    // Protect faint handwritten strokes inside glare corners from clipping to white before OCR
                    float ocrStrokeProtect = clampf(1.0f - (localStroke - 5.0f) / 12.0f, 0.0f, 1.0f);
                    float v;
                    if (inkLuma >= 224.0f && chroma < 16.0f && ocrStrokeProtect > 0.75f) {
                        v = 255.0f;
                    } else {
                        v = clampf((inkLuma - 122.0f) * 1.34f + 130.0f, 0.0f, 255.0f);
                    }
                    outR = v;
                    outG = v;
                    outB = v;
                } else if (filterMode == 1) {
                    // MAGIC COLOR v5 (White-Balanced Flatbed Vivid + Noise-Gated Contrast)
                    float bgL = std::max(minSafeBg, sampleLowResBg(localBg, bgW, bgH, x, y, dw, dh));
                    float bgR = std::max(minSafeBg, sampleLowResBg(localBgR, bgW, bgH, x, y, dw, dh));
                    float bgG = std::max(minSafeBg, sampleLowResBg(localBgG, bgW, bgH, x, y, dw, dh));
                    float bgB = std::max(minSafeBg, sampleLowResBg(localBgB, bgW, bgH, x, y, dw, dh));

                    float effBgR = bgR * 0.82f + bgL * 0.18f;
                    float effBgG = bgG * 0.82f + bgL * 0.18f;
                    float effBgB = bgB * 0.82f + bgL * 0.18f;

                    float nr = clampf((r / effBgR) * 255.0f, 0.0f, 255.0f);
                    float ng = clampf((g / effBgG) * 255.0f, 0.0f, 255.0f);
                    float nb = clampf((b / effBgB) * 255.0f, 0.0f, 255.0f);

                    float localMeanL = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, lceRadius));
                    float localDelta = localMeanL - luma;
                    if (localDelta > lceNoiseGate + 0.8f) {
                        float pull = clampf((localDelta - (lceNoiseGate + 0.8f)) * 0.32f, 0.0f, 20.0f);
                        float scaleM = std::max(0.65f, 1.0f - pull / std::max(45.0f, localMeanL));
                        nr = clampf(nr * scaleM, 0.0f, 255.0f);
                        ng = clampf(ng * scaleM, 0.0f, 255.0f);
                        nb = clampf(nb * scaleM, 0.0f, 255.0f);
                    }

                    float normL = 0.299f * nr + 0.587f * ng + 0.114f * nb;
                    float normChroma = std::max(nr, std::max(ng, nb)) - std::min(nr, std::min(ng, nb));

                    if (normL >= 214.0f && normChroma < 22.0f && localDelta <= 7.0f) {
                        float t = clampf((normL - 214.0f) / 26.0f, 0.0f, 1.0f);
                        nr += (255.0f - nr) * t;
                        ng += (255.0f - ng) * t;
                        nb += (255.0f - nb) * t;
                    }
                    float meanC = (nr + ng + nb) / 3.0f;
                    float sat = (normChroma > 12.0f) ? 1.18f : 1.04f;
                    outR = clampf(((meanC + (nr - meanC) * sat) - 128.0f) * 1.16f + 132.0f, 0.0f, 255.0f);
                    outG = clampf(((meanC + (ng - meanC) * sat) - 128.0f) * 1.16f + 132.0f, 0.0f, 255.0f);
                    outB = clampf(((meanC + (nb - meanC) * sat) - 128.0f) * 1.16f + 132.0f, 0.0f, 255.0f);
                } else if (filterMode == 2) {
                    // B&W CRISP v4 (Sauvola Adaptive Local-Variance Threshold)
                    float localMean = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bwRadius));
                    float localMeanSq = static_cast<float>(queryIntegralMean(sqIntegral, dw, dh, x, y, bwRadius));
                    float variance = std::max(0.0f, localMeanSq - localMean * localMean);
                    float stdDev = std::sqrt(variance);
                    float bg = sampleLowResBg(localBg, bgW, bgH, x, y, dw, dh);

                    float sauvolaT = localMean * (1.0f + 0.32f * ((stdDev / 128.0f) - 1.0f));
                    float maxAllowedT = std::min(bg * 0.92f, localMean - (8.0f + noiseSigma * 0.35f));
                    float thresh = std::min(sauvolaT, maxAllowedT);

                    float minRgb = std::min(r, std::min(g, b));
                    float effLuma = std::min(luma, luma * 0.72f + minRgb * 0.28f);

                    float diff = thresh - effLuma;
                    float t = clampf((diff + 4.0f) / 12.0f, 0.0f, 1.0f);
                    t = t * t * (3.0f - 2.0f * t);
                    float v = 255.0f * (1.0f - t);
                    outR = v;
                    outG = v;
                    outB = v;
                } else if (filterMode == 3) {
                    // GRAYSCALE v3
                    float bg = sampleLowResBg(localBg, bgW, bgH, x, y, dw, dh);
                    float norm = clampf((luma / std::max(minSafeBg, bg)) * 255.0f, 0.0f, 255.0f);
                    float localMeanL = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, lceRadius));
                    float strokeDiff = localMeanL - luma;
                    if (strokeDiff > lceNoiseGate) {
                        norm = clampf(norm - (strokeDiff - lceNoiseGate) * 0.45f, 0.0f, 255.0f);
                    }
                    float v = clampf((norm - 128.0f) * 1.32f + 134.0f, 0.0f, 255.0f);
                    outR = v;
                    outG = v;
                    outB = v;
                } else if (filterMode == 4) {
                    // INK SAVER (ECO)
                    float bg = sampleLowResBg(localBg, bgW, bgH, x, y, dw, dh);
                    float ratio = luma / std::max(minSafeBg, bg);
                    float v;
                    if (ratio >= 0.85f) {
                        v = 255.0f;
                    } else {
                        float t = clampf((ratio - 0.52f) / 0.33f, 0.0f, 1.0f);
                        v = 52.0f + t * 203.0f;
                    }
                    outR = v;
                    outG = v;
                    outB = v;
                }

                if (filterMode != 6) {
                    outR = clampf((outR - 128.0f) * contrastFactor + 128.0f + brightOffset, 0.0f, 255.0f);
                    outG = clampf((outG - 128.0f) * contrastFactor + 128.0f + brightOffset, 0.0f, 255.0f);
                    outB = clampf((outB - 128.0f) * contrastFactor + 128.0f + brightOffset, 0.0f, 255.0f);
                }

                filteredRGB[idx * 3] = outR;
                filteredRGB[idx * 3 + 1] = outG;
                filteredRGB[idx * 3 + 2] = outB;
            }
        }
    });

    // Release large Stage 1-4 intermediate buffers before Stage 5 stroke polish
    std::vector<float>().swap(warpedRGB);
    std::vector<double>().swap(integral);
    std::vector<double>().swap(sqIntegral);
    std::vector<float>().swap(localBg);
    std::vector<float>().swap(localBgR);
    std::vector<float>().swap(localBgG);
    std::vector<float>().swap(localBgB);

    // Stage 5: Safe 2px crop fringe cleanup, B&W dust suppression & Edge-Directed Ink Stroke Polish
    if (filterMode == 5 || filterMode == 2 || filterMode == 4) {
        cleanOuterBorderShadows(filteredRGB, gray, dw, dh);
    }
    std::vector<float>().swap(gray);
    if (filterMode == 2) {
        despeckleIsolatedDust(filteredRGB, dw, dh);
    }
    if (filterMode == 5 || filterMode == 6) {
        enhanceInkStrokesEdgeDirected(filteredRGB, dw, dh);
    }

    // Stage 6: Multi-Threaded Adaptive Noise-Gated Two-Scale Edge Enhancement & RGBA output
    float normSharp = clampf(sharpness / 100.0f, 0.0f, 1.0f);
    float sharpAmt = (filterMode == 6)
        ? 0.56f
        : (filterMode == 0 && sharpness <= 0.5f ? 0.0f : (normSharp * 0.86f + (filterMode != 0 ? 0.14f : 0.0f)));
    const float adaptiveCoring = clampf(2.6f + noiseSigma * 0.48f, 2.6f, 7.0f);

    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            uint8_t* dstRow = dstBytes + y * dStride;
            int ym1 = std::max(0, y - 1);
            int yp1 = std::min(dh - 1, y + 1);
            int ym2 = std::max(0, y - 2);
            int yp2 = std::min(dh - 1, y + 2);
            for (int x = 0; x < dw; ++x) {
                int xm1 = std::max(0, x - 1);
                int xp1 = std::min(dw - 1, x + 1);
                int xm2 = std::max(0, x - 2);
                int xp2 = std::min(dw - 1, x + 2);
                int idx = (y * dw + x) * 3;
                uint8_t* outP = dstRow + x * 4;

                if (sharpAmt > 0.02f) {
                    int iU1 = (ym1 * dw + x) * 3;
                    int iD1 = (yp1 * dw + x) * 3;
                    int iL1 = (y * dw + xm1) * 3;
                    int iR1 = (y * dw + xp1) * 3;
                    int iUL = (ym1 * dw + xm1) * 3;
                    int iUR = (ym1 * dw + xp1) * 3;
                    int iDL = (yp1 * dw + xm1) * 3;
                    int iDR = (yp1 * dw + xp1) * 3;

                    int iU2 = (ym2 * dw + x) * 3;
                    int iD2 = (yp2 * dw + x) * 3;
                    int iL2 = (y * dw + xm2) * 3;
                    int iR2 = (y * dw + xp2) * 3;

                    for (int c = 0; c < 3; ++c) {
                        float center = filteredRGB[idx + c];
                        float blur3 = (
                            4.0f * center +
                            2.0f * (filteredRGB[iU1 + c] + filteredRGB[iD1 + c] + filteredRGB[iL1 + c] + filteredRGB[iR1 + c]) +
                            (filteredRGB[iUL + c] + filteredRGB[iUR + c] + filteredRGB[iDL + c] + filteredRGB[iDR + c])
                        ) * 0.0625f;
                        float blur5 = (
                            2.0f * center +
                            filteredRGB[iU1 + c] + filteredRGB[iD1 + c] + filteredRGB[iL1 + c] + filteredRGB[iR1 + c] +
                            filteredRGB[iU2 + c] + filteredRGB[iD2 + c] + filteredRGB[iL2 + c] + filteredRGB[iR2 + c]
                        ) * 0.10f;

                        float rawDetail = 0.68f * (center - blur3) + 0.32f * (center - blur5);
                        float absDet = std::fabs(rawDetail);
                        float detail = (absDet <= adaptiveCoring)
                            ? 0.0f
                            : (rawDetail > 0.0f ? (absDet - adaptiveCoring) : -(absDet - adaptiveCoring));

                        float edgeBoost = (detail < 0.0f) ? (detail * 1.18f) : (detail * 0.72f);
                        edgeBoost = clampf(edgeBoost, -32.0f, 14.0f);
                        outP[c] = clampByte(center + edgeBoost * sharpAmt);
                    }
                } else {
                    outP[0] = clampByte(filteredRGB[idx]);
                    outP[1] = clampByte(filteredRGB[idx + 1]);
                    outP[2] = clampByte(filteredRGB[idx + 2]);
                }
                outP[3] = 255;
            }
        }
    });

    AndroidBitmap_unlockPixels(env, outBitmap);
}

// Fast Zero-Allocation Live Camera Y-Plane Analyzer (Real-Time Tiny Neural Quad + Focus Sharpness):
// Processes raw CameraX Y-plane bytes directly in C++ without Bitmap allocation (< 4ms per frame).
// Returns 10 floats: [x0, y0, x1, y1, x2, y2, x3, y3, confidence (0..1), sharpness (0..1)]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeAnalyzeLiveYuv(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray yPlaneArr,
    jint rawWidth,
    jint rawHeight,
    jint rowStride,
    jint rotationDeg
) {
    jfloat outArr[10] = {
        0.06f, 0.06f, 0.94f, 0.06f, 0.94f, 0.94f, 0.06f, 0.94f,
        0.0f, 0.0f
    };

    if (yPlaneArr == nullptr || rawWidth < 32 || rawHeight < 32 || rowStride < rawWidth) {
        jfloatArray res = env->NewFloatArray(10);
        env->SetFloatArrayRegion(res, 0, 10, outArr);
        return res;
    }

    jsize yLen = env->GetArrayLength(yPlaneArr);
    jbyte* ySigned = env->GetByteArrayElements(yPlaneArr, nullptr);
    if (ySigned == nullptr) {
        jfloatArray res = env->NewFloatArray(10);
        env->SetFloatArrayRegion(res, 0, 10, outArr);
        return res;
    }
    const uint8_t* yBytes = reinterpret_cast<const uint8_t*>(ySigned);

    // 1. Measure real optical focus sharpness using native-resolution Laplacian energy in center zone
    const int x0Raw = rawWidth / 4;
    const int x1Raw = (rawWidth * 3) / 4;
    const int y0Raw = rawHeight / 4;
    const int y1Raw = (rawHeight * 3) / 4;
    const int stepX = std::max(4, (x1Raw - x0Raw) / 36);
    const int stepY = std::max(4, (y1Raw - y0Raw) / 36);

    double lapSum = 0.0;
    int lapCnt = 0;
    for (int ry = y0Raw + 2; ry < y1Raw - 2; ry += stepY) {
        if ((ry + 1) * rowStride + x1Raw >= yLen) break;
        const uint8_t* rUp = yBytes + (ry - 1) * rowStride;
        const uint8_t* rCur = yBytes + ry * rowStride;
        const uint8_t* rDn = yBytes + (ry + 1) * rowStride;
        for (int rx = x0Raw + 2; rx < x1Raw - 2; rx += stepX) {
            float lap = std::fabs(
                4.0f * static_cast<float>(rCur[rx]) -
                static_cast<float>(rCur[rx - 1]) -
                static_cast<float>(rCur[rx + 1]) -
                static_cast<float>(rUp[rx]) -
                static_cast<float>(rDn[rx])
            );
            lapSum += lap;
            lapCnt++;
        }
    }
    float meanLap = lapCnt > 0 ? static_cast<float>(lapSum / lapCnt) : 0.0f;
    // Printed crisp sheet averages ~7..24; motion blur drops under ~4
    float sharpness = clampf((meanLap - 3.2f) / 14.0f, 0.0f, 1.0f);

    // 2. Sample upright rotated ~144px grid matching preview orientation
    int rot = ((rotationDeg % 360) + 360) % 360;
    bool swapped = (rot == 90 || rot == 270);
    int upSrcW = swapped ? rawHeight : rawWidth;
    int upSrcH = swapped ? rawWidth : rawHeight;
    float scale = std::min(1.0f, 144.0f / std::max(upSrcW, upSrcH));
    int w = std::max(48, static_cast<int>(upSrcW * scale));
    int h = std::max(48, static_cast<int>(upSrcH * scale));

    std::vector<float> rawY(w * h, 128.0f);
    for (int y = 0; y < h; ++y) {
        float vy = (y + 0.5f) / h;
        for (int x = 0; x < w; ++x) {
            float ux = (x + 0.5f) / w;
            int rx, ry;
            if (rot == 90) {
                rx = static_cast<int>(vy * (rawWidth - 1));
                ry = static_cast<int>((1.0f - ux) * (rawHeight - 1));
            } else if (rot == 180) {
                rx = static_cast<int>((1.0f - ux) * (rawWidth - 1));
                ry = static_cast<int>((1.0f - vy) * (rawHeight - 1));
            } else if (rot == 270) {
                rx = static_cast<int>((1.0f - vy) * (rawWidth - 1));
                ry = static_cast<int>(ux * (rawHeight - 1));
            } else {
                rx = static_cast<int>(ux * (rawWidth - 1));
                ry = static_cast<int>(vy * (rawHeight - 1));
            }
            rx = std::max(0, std::min(rawWidth - 1, rx));
            ry = std::max(0, std::min(rawHeight - 1, ry));
            int off = ry * rowStride + rx;
            rawY[y * w + x] = (off >= 0 && off < yLen) ? static_cast<float>(yBytes[off]) : 128.0f;
        }
    }
    env->ReleaseByteArrayElements(yPlaneArr, ySigned, JNI_ABORT);

    // 3x3 Gaussian smoothing suppresses text strokes while preserving outer sheet outline
    std::vector<float> luma(w * h);
    for (int y = 0; y < h; ++y) {
        int ym = std::max(0, y - 1);
        int yp = std::min(h - 1, y + 1);
        for (int x = 0; x < w; ++x) {
            int xm = std::max(0, x - 1);
            int xp = std::min(w - 1, x + 1);
            luma[y * w + x] = (
                rawY[ym * w + xm] + 2.0f * rawY[ym * w + x] + rawY[ym * w + xp] +
                2.0f * rawY[y * w + xm] + 4.0f * rawY[y * w + x] + 2.0f * rawY[y * w + xp] +
                rawY[yp * w + xm] + 2.0f * rawY[yp * w + x] + rawY[yp * w + xp]
            ) * (1.0f / 16.0f);
        }
    }

    // Estimate paper brightness prototype from brighter central pixels
    std::vector<float> centerVals;
    int cx0 = static_cast<int>(w * 0.26f), cx1 = static_cast<int>(w * 0.74f);
    int cy0 = static_cast<int>(h * 0.26f), cy1 = static_cast<int>(h * 0.74f);
    centerVals.reserve((cx1 - cx0) * (cy1 - cy0));
    for (int y = cy0; y < cy1; y += 2) {
        for (int x = cx0; x < cx1; x += 2) {
            centerVals.push_back(luma[y * w + x]);
        }
    }
    std::sort(centerVals.begin(), centerVals.end());
    float paperY = centerVals.empty() ? 200.0f : centerVals[static_cast<size_t>(centerVals.size() * 0.76f)];

    // Estimate spread vs outer rim
    double borderDiff = 0.0;
    int borderCnt = 0;
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            if (x < 3 || x >= w - 3 || y < 3 || y >= h - 3) {
                borderDiff += std::fabs(luma[y * w + x] - paperY);
                borderCnt++;
            }
        }
    }
    float sigmaY = std::max(16.0f, std::min(58.0f, static_cast<float>(borderDiff / std::max(1, borderCnt)) * 0.7f));

    std::vector<float> paperProb(w * h, 0.0f);
    std::vector<float> edgeX(w * h, 0.0f);
    std::vector<float> edgeY(w * h, 0.0f);
    for (int i = 0; i < w * h; ++i) {
        float d = luma[i] - paperY;
        paperProb[i] = std::exp(-(d * d) / (2.0f * sigmaY * sigmaY));
    }
    for (int y = 1; y < h - 1; ++y) {
        for (int x = 1; x < w - 1; ++x) {
            float gx = -luma[(y - 1) * w + (x - 1)] + luma[(y - 1) * w + (x + 1)]
                       - 2.0f * luma[y * w + (x - 1)] + 2.0f * luma[y * w + (x + 1)]
                       - luma[(y + 1) * w + (x - 1)] + luma[(y + 1) * w + (x + 1)];
            float gy = -luma[(y - 1) * w + (x - 1)] - 2.0f * luma[(y - 1) * w + x] - luma[(y - 1) * w + (x + 1)]
                       + luma[(y + 1) * w + (x - 1)] + 2.0f * luma[(y + 1) * w + x] + luma[(y + 1) * w + (x + 1)];
            edgeX[y * w + x] = std::fabs(gx) * 0.25f;
            edgeY[y * w + x] = std::fabs(gy) * 0.25f;
        }
    }

    const float cx = w * 0.5f;
    const float cy = h * 0.5f;
    const int stepOff = std::max(3, std::min(w, h) / 28);

    auto scoreH = [&](float y0, float slope, int dir, float& outNeuralAvg) -> float {
        int xs = static_cast<int>(w * 0.16f), xe = static_cast<int>(w * 0.84f);
        float sum = 0.0f, nSum = 0.0f;
        int cnt = 0;
        for (int x = xs; x <= xe; x += 2) {
            int y = static_cast<int>(y0 + slope * (x - cx) + 0.5f);
            if (y < 2 || y >= h - 2) continue;
            int yIn = std::max(0, std::min(h - 1, y + dir * stepOff));
            int yOut = std::max(0, std::min(h - 1, y - dir * stepOff));
            float step = paperProb[yIn * w + x] - paperProb[yOut * w + x];
            float g = edgeY[y * w + x];
            float nc = tinyNeuralEdgeScore(step, g, luma[yIn * w + x] - luma[yOut * w + x], 0.0f);
            sum += nc * 48.0f + step * 24.0f + std::min(g, 24.0f) * 0.7f;
            nSum += nc;
            cnt++;
        }
        if (cnt < 10) { outNeuralAvg = 0.0f; return -1e9f; }
        outNeuralAvg = nSum / cnt;
        return sum / cnt;
    };

    auto scoreV = [&](float x0, float slope, int dir, float& outNeuralAvg) -> float {
        int ys = static_cast<int>(h * 0.16f), ye = static_cast<int>(h * 0.84f);
        float sum = 0.0f, nSum = 0.0f;
        int cnt = 0;
        for (int y = ys; y <= ye; y += 2) {
            int x = static_cast<int>(x0 + slope * (y - cy) + 0.5f);
            if (x < 2 || x >= w - 2) continue;
            int xIn = std::max(0, std::min(w - 1, x + dir * stepOff));
            int xOut = std::max(0, std::min(w - 1, x - dir * stepOff));
            float step = paperProb[y * w + xIn] - paperProb[y * w + xOut];
            float g = edgeX[y * w + x];
            float nc = tinyNeuralEdgeScore(step, g, luma[y * w + xIn] - luma[y * w + xOut], 0.0f);
            sum += nc * 48.0f + step * 24.0f + std::min(g, 24.0f) * 0.7f;
            nSum += nc;
            cnt++;
        }
        if (cnt < 10) { outNeuralAvg = 0.0f; return -1e9f; }
        outNeuralAvg = nSum / cnt;
        return sum / cnt;
    };

    auto findH = [&](float fMin, float fMax, int dir, float& outPos, float& outSl, float& outNeural) {
        float best = -1e9f;
        outPos = (fMin + fMax) * 0.5f * h;
        outSl = 0.0f;
        outNeural = 0.0f;
        for (float y0 = h * fMin; y0 <= h * fMax; y0 += 2.0f) {
            for (float sl = -0.18f; sl <= 0.181f; sl += 0.03f) {
                float nc = 0.0f;
                float sc = scoreH(y0, sl, dir, nc);
                if (sc > best) { best = sc; outPos = y0; outSl = sl; outNeural = nc; }
            }
        }
    };

    auto findV = [&](float fMin, float fMax, int dir, float& outPos, float& outSl, float& outNeural) {
        float best = -1e9f;
        outPos = (fMin + fMax) * 0.5f * w;
        outSl = 0.0f;
        outNeural = 0.0f;
        for (float x0 = w * fMin; x0 <= w * fMax; x0 += 2.0f) {
            for (float sl = -0.18f; sl <= 0.181f; sl += 0.03f) {
                float nc = 0.0f;
                float sc = scoreV(x0, sl, dir, nc);
                if (sc > best) { best = sc; outPos = x0; outSl = sl; outNeural = nc; }
            }
        }
    };

    float tY, tSl, tN, bY, bSl, bN, lX, lSl, lN, rX, rSl, rN;
    findH(0.03f, 0.42f, +1, tY, tSl, tN);
    findH(0.58f, 0.97f, -1, bY, bSl, bN);
    findV(0.03f, 0.42f, +1, lX, lSl, lN);
    findV(0.58f, 0.97f, -1, rX, rSl, rN);

    Line2D topL = makeHorizontalLine(tY, tSl, cx);
    Line2D botL = makeHorizontalLine(bY, bSl, cx);
    Line2D leftL = makeVerticalLine(lX, lSl, cy);
    Line2D rightL = makeVerticalLine(rX, rSl, cy);

    Pt quad[4];
    bool ok = intersectLines(topL, leftL, quad[0]) &&
              intersectLines(topL, rightL, quad[1]) &&
              intersectLines(botL, rightL, quad[2]) &&
              intersectLines(botL, leftL, quad[3]) &&
              validateDocumentQuad(quad, w, h);

    float avgNeural = (tN + bN + lN + rN) * 0.25f;
    if (ok) {
        for (int i = 0; i < 4; ++i) {
            outArr[i * 2] = clampf(quad[i].x / static_cast<float>(w), 0.01f, 0.99f);
            outArr[i * 2 + 1] = clampf(quad[i].y / static_cast<float>(h), 0.01f, 0.99f);
        }
        outArr[8] = clampf((avgNeural - 0.34f) / 0.36f, 0.0f, 1.0f);
    } else {
        outArr[8] = 0.0f;
    }
    outArr[9] = sharpness;

    jfloatArray res = env->NewFloatArray(10);
    env->SetFloatArrayRegion(res, 0, 10, outArr);
    return res;
}

// Native Visual Document AI Analyzer (< 10ms, 100% offline, +0 KB external models):
// 1. Classifies document type (0=Text Print, 1=Color Certificate/Form, 2=Photo/ID Card, 3=Low-Contrast Receipt)
// 2. Measures clean paper fraction & colored ink fraction (drives smart PDF clarity compression)
// 3. Detects REAL drawn horizontal/vertical ruled Table Grid regions (eliminates fake bordered tables in Word!)
// 4. Detects Official Stamps, Round Seals & Colored Signature graphic regions for authentic Word .docx embedding
//
// Packed output FloatArray:
// [docClass, recommendedFilterCode, whitePaperRatio, colorInkRatio,
//  tableCount, (l, t, r, b) * tableCount,
//  graphicCount, (l, t, r, b) * graphicCount]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeAnalyzeDocumentVisuals(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    auto makeDefault = [&]() {
        float def[6] = {0.0f, 5.0f, 0.78f, 0.0f, 0.0f, 0.0f};
        jfloatArray arr = env->NewFloatArray(6);
        env->SetFloatArrayRegion(arr, 0, 6, def);
        return arr;
    };

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        info.width < 32 || info.height < 32) {
        return makeDefault();
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return makeDefault();
    }

    const int sw = static_cast<int>(info.width);
    const int sh = static_cast<int>(info.height);
    const int stride = static_cast<int>(info.stride);
    const uint8_t* bytes = reinterpret_cast<const uint8_t*>(pixels);

    // Downscale cleanly to <= 480px long edge for fast morphological line & seal analysis
    const int maxDim = std::max(sw, sh);
    const float scale = (maxDim > 480) ? (480.0f / static_cast<float>(maxDim)) : 1.0f;
    const int w = std::max(48, static_cast<int>(std::round(sw * scale)));
    const int h = std::max(48, static_cast<int>(std::round(sh * scale)));

    std::vector<uint8_t> darkMask(w * h, 0);
    std::vector<uint8_t> colorInkMask(w * h, 0);
    std::vector<float> gray(w * h, 255.0f);

    int whitePx = 0;
    int darkPx = 0;
    int vividColorPx = 0;
    int strongInkColorPx = 0;
    int lowContrastPx = 0;
    const int totalPx = w * h;

    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, static_cast<int>(y / scale));
        const uint8_t* row = bytes + sy * stride;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, static_cast<int>(x / scale));
            const uint8_t* p = row + sx * 4;
            float r = static_cast<float>(p[0]);
            float g = static_cast<float>(p[1]);
            float b = static_cast<float>(p[2]);
            float luma = 0.299f * r + 0.587f * g + 0.114f * b;
            float maxC = std::max(r, std::max(g, b));
            float minC = std::min(r, std::min(g, b));
            float chroma = maxC - minC;

            int idx = y * w + x;
            gray[idx] = luma;

            if (luma >= 218.0f && chroma < 24.0f) {
                whitePx++;
            } else if (luma < 178.0f || chroma >= 30.0f) {
                darkPx++;
                darkMask[idx] = 1;
            } else {
                lowContrastPx++;
            }

            if (chroma >= 32.0f && luma < 235.0f) {
                vividColorPx++;
            }
            // Pen ink / stamp seal chroma: blue, green, purple, red ink on white paper
            if (chroma >= 26.0f && luma < 215.0f && minC < 185.0f) {
                strongInkColorPx++;
                colorInkMask[idx] = 1;
            }
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);

    float whitePaperRatio = static_cast<float>(whitePx) / static_cast<float>(std::max(1, totalPx));
    float colorInkRatio = static_cast<float>(strongInkColorPx) / static_cast<float>(std::max(1, totalPx));
    float vividRatio = static_cast<float>(vividColorPx) / static_cast<float>(std::max(1, totalPx));
    float lowContrastRatio = static_cast<float>(lowContrastPx) / static_cast<float>(std::max(1, totalPx));

    // Document Type Classification:
    // 0 = Printed Text Document, 1 = Color Certificate / Signed Form, 2 = Photo / Laminated ID, 3 = Low-Contrast Receipt
    float docClass = 0.0f;
    float recFilter = 5.0f; // Default: Printer Pro
    if (vividRatio > 0.22f || whitePaperRatio < 0.36f) {
        docClass = 2.0f;
        recFilter = 1.0f; // Magic Color for photos / rich IDs
    } else if (colorInkRatio >= 0.008f) {
        docClass = 1.0f;
        recFilter = 5.0f; // Printer Pro v4 preserves blue/green pen ink & official seals on snow-white paper!
    } else if (lowContrastRatio > 0.30f) {
        docClass = 3.0f;
        recFilter = 5.0f;
    }

    // --- 1. REAL RULED TABLE GRID DETECTION ---
    // Detect continuous thin horizontal and vertical ruled border lines (ignoring short underlines / dotted blanks)
    struct Box4 { float l, t, r, b; };
    std::vector<uint8_t> horizLineMask(w * h, 0);
    std::vector<uint8_t> vertLineMask(w * h, 0);

    const int minHRun = std::max(45, static_cast<int>(w * 0.24f));
    const int minVRun = std::max(26, static_cast<int>(h * 0.085f));
    const int gapTol = 2;

    // Horizontal ruled lines (skip 2% outer scan margin)
    int marginX = std::max(4, w / 40);
    int marginY = std::max(4, h / 40);
    for (int y = marginY; y < h - marginY; ++y) {
        int x = marginX;
        while (x < w - marginX) {
            if (!darkMask[y * w + x]) { x++; continue; }
            int startX = x;
            int gaps = 0;
            int lastDark = x;
            while (x < w - marginX) {
                if (darkMask[y * w + x]) {
                    lastDark = x;
                    gaps = 0;
                } else {
                    gaps++;
                    if (gaps > gapTol) break;
                }
                x++;
            }
            int runLen = lastDark - startX + 1;
            if (runLen >= minHRun) {
                // Verify it's a thin ruled line (not a solid black photo bar)
                int thick = 0;
                int midX = (startX + lastDark) / 2;
                for (int dy = -4; dy <= 4; ++dy) {
                    int yy = y + dy;
                    if (yy >= 0 && yy < h && darkMask[yy * w + midX]) thick++;
                }
                if (thick <= 6) {
                    for (int k = startX; k <= lastDark; ++k) horizLineMask[y * w + k] = 1;
                }
            }
        }
    }

    // Vertical ruled lines
    for (int x = marginX; x < w - marginX; ++x) {
        int y = marginY;
        while (y < h - marginY) {
            if (!darkMask[y * w + x]) { y++; continue; }
            int startY = y;
            int gaps = 0;
            int lastDark = y;
            while (y < h - marginY) {
                if (darkMask[y * w + x]) {
                    lastDark = y;
                    gaps = 0;
                } else {
                    gaps++;
                    if (gaps > gapTol) break;
                }
                y++;
            }
            int runLen = lastDark - startY + 1;
            if (runLen >= minVRun) {
                int thick = 0;
                int midY = (startY + lastDark) / 2;
                for (int dx = -4; dx <= 4; ++dx) {
                    int xx = x + dx;
                    if (xx >= 0 && xx < w && darkMask[midY * w + xx]) thick++;
                }
                if (thick <= 6) {
                    for (int k = startY; k <= lastDark; ++k) vertLineMask[k * w + x] = 1;
                }
            }
        }
    }

    // Dilate union of H+V lines slightly (3px) and extract connected grid networks that contain BOTH >=2 H-lines and >=2 V-lines
    std::vector<uint8_t> gridMask(w * h, 0);
    for (int y = 2; y < h - 2; ++y) {
        for (int x = 2; x < w - 2; ++x) {
            if (horizLineMask[y * w + x] || vertLineMask[y * w + x]) {
                for (int dy = -2; dy <= 2; ++dy) {
                    for (int dx = -2; dx <= 2; ++dx) {
                        gridMask[(y + dy) * w + (x + dx)] = 1;
                    }
                }
            }
        }
    }

    std::vector<uint8_t> visited(w * h, 0);
    std::vector<Box4> tableBoxes;
    std::vector<int> q;
    q.reserve(4096);

    for (int y = marginY; y < h - marginY; ++y) {
        for (int x = marginX; x < w - marginX; ++x) {
            int start = y * w + x;
            if (!gridMask[start] || visited[start]) continue;
            q.clear();
            q.push_back(start);
            visited[start] = 1;
            int minX = x, maxX = x, minY = y, maxY = y;
            int hPix = 0, vPix = 0;
            size_t head = 0;
            while (head < q.size()) {
                int cur = q[head++];
                int cy = cur / w;
                int cx = cur % w;
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cy < minY) minY = cy;
                if (cy > maxY) maxY = cy;
                if (horizLineMask[cur]) hPix++;
                if (vertLineMask[cur]) vPix++;
                const int dirs[4][2] = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                for (auto& d : dirs) {
                    int nx = cx + d[0];
                    int ny = cy + d[1];
                    if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                        int nIdx = ny * w + nx;
                        if (gridMask[nIdx] && !visited[nIdx]) {
                            visited[nIdx] = 1;
                            q.push_back(nIdx);
                        }
                    }
                }
            }
            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            // Must have BOTH real horizontal and vertical border strokes (not a single underline or page frame!)
            bool isPageFrame = (bw > w * 0.92f && bh > h * 0.90f);
            if (!isPageFrame && bw >= w * 0.28f && bh >= h * 0.08f && hPix >= bw * 1.4f && vPix >= bh * 1.4f) {
                tableBoxes.push_back({
                    static_cast<float>(minX) / w,
                    static_cast<float>(minY) / h,
                    static_cast<float>(maxX) / w,
                    static_cast<float>(maxY) / h
                });
            }
        }
    }
    std::sort(tableBoxes.begin(), tableBoxes.end(), [](const Box4& a, const Box4& b) { return a.t < b.t; });
    if (tableBoxes.size() > 6) tableBoxes.resize(6);

    // --- 2. OFFICIAL SEAL / STAMP / SIGNATURE GRAPHIC DETECTION ---
    // Focus on distinctive multi-line colored graphic clusters (official circular seals, green/blue signatures)
    // while ignoring thin single-line blue handwritten text fields in the middle of forms.
    std::vector<Box4> graphicBoxes;
    if (docClass != 2.0f && colorInkRatio >= 0.004f && colorInkRatio <= 0.35f) {
        // Dilate color ink mask into local stamp/signature blobs (radius ~5px)
        const int rad = std::max(4, std::min(w, h) / 72);
        std::vector<uint8_t> blobMask(w * h, 0);
        for (int y = marginY; y < h - marginY; ++y) {
            for (int x = marginX; x < w - marginX; ++x) {
                if (!colorInkMask[y * w + x]) continue;
                int y0 = std::max(0, y - rad);
                int y1 = std::min(h - 1, y + rad);
                int x0 = std::max(0, x - rad);
                int x1 = std::min(w - 1, x + rad);
                for (int yy = y0; yy <= y1; ++yy) {
                    for (int xx = x0; xx <= x1; ++xx) {
                        blobMask[yy * w + xx] = 1;
                    }
                }
            }
        }

        std::fill(visited.begin(), visited.end(), 0);
        for (int y = marginY; y < h - marginY; ++y) {
            for (int x = marginX; x < w - marginX; ++x) {
                int start = y * w + x;
                if (!blobMask[start] || visited[start]) continue;
                q.clear();
                q.push_back(start);
                visited[start] = 1;
                int minX = x, maxX = x, minY = y, maxY = y;
                int rawColorCount = 0;
                size_t head = 0;
                while (head < q.size()) {
                    int cur = q[head++];
                    int cy = cur / w;
                    int cx = cur % w;
                    if (cx < minX) minX = cx;
                    if (cx > maxX) maxX = cx;
                    if (cy < minY) minY = cy;
                    if (cy > maxY) maxY = cy;
                    if (colorInkMask[cur]) rawColorCount++;
                    const int dirs[4][2] = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                    for (auto& d : dirs) {
                        int nx = cx + d[0];
                        int ny = cy + d[1];
                        if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                            int nIdx = ny * w + nx;
                            if (blobMask[nIdx] && !visited[nIdx]) {
                                visited[nIdx] = 1;
                                q.push_back(nIdx);
                            }
                        }
                    }
                }

                float bwNorm = static_cast<float>(maxX - minX + 1) / w;
                float bhNorm = static_cast<float>(maxY - minY + 1) / h;
                float cyNorm = (minY + maxY) * 0.5f / h;
                float aspect = bwNorm / std::max(0.005f, bhNorm);

                // Official Seal / Stamp / Signature heuristic:
                // - Tall enough to be a stamp or multi-stroke signature (bh >= 5.5% of page height)
                // - Compact width (not a full-width handwritten line across the page: bw <= 48%)
                // - Concentrated ink mass (rawColorCount >= 110)
                // - Located either in signature/footer zone (y >= 0.58) or square/round emblem (0.65..1.85 aspect)
                bool isSealShape = (bhNorm >= 0.068f && bwNorm >= 0.08f && bwNorm <= 0.45f && aspect >= 0.55f && aspect <= 2.2f);
                bool isBottomSignature = (cyNorm >= 0.58f && bhNorm >= 0.048f && bwNorm >= 0.09f && bwNorm <= 0.48f && aspect <= 4.2f);
                if (rawColorCount >= 110 && (isSealShape || isBottomSignature)) {
                    float padX = 0.012f;
                    float padY = 0.010f;
                    graphicBoxes.push_back({
                        clampf(static_cast<float>(minX) / w - padX, 0.005f, 0.99f),
                        clampf(static_cast<float>(minY) / h - padY, 0.005f, 0.99f),
                        clampf(static_cast<float>(maxX) / w + padX, 0.01f, 0.995f),
                        clampf(static_cast<float>(maxY) / h + padY, 0.01f, 0.995f)
                    });
                }
            }
        }
        std::sort(graphicBoxes.begin(), graphicBoxes.end(), [](const Box4& a, const Box4& b) {
            if (std::fabs(a.t - b.t) > 0.06f) return a.t < b.t;
            return a.l < b.l;
        });
        if (graphicBoxes.size() > 4) graphicBoxes.resize(4);
    }

    // Pack output array
    std::vector<float> out;
    out.reserve(6 + tableBoxes.size() * 4 + graphicBoxes.size() * 4);
    out.push_back(docClass);
    out.push_back(recFilter);
    out.push_back(whitePaperRatio);
    out.push_back(colorInkRatio);
    out.push_back(static_cast<float>(tableBoxes.size()));
    for (const auto& tb : tableBoxes) {
        out.push_back(tb.l);
        out.push_back(tb.t);
        out.push_back(tb.r);
        out.push_back(tb.b);
    }
    out.push_back(static_cast<float>(graphicBoxes.size()));
    for (const auto& gb : graphicBoxes) {
        out.push_back(gb.l);
        out.push_back(gb.t);
        out.push_back(gb.r);
        out.push_back(gb.b);
    }

    jfloatArray res = env->NewFloatArray(static_cast<jsize>(out.size()));
    env->SetFloatArrayRegion(res, 0, static_cast<jsize>(out.size()), out.data());
    return res;
}

// AI-Guided Smart Edge Point Stepper Helper (< 3ms, 100% offline):
// Given the current clockwise 4 sides (Top: TL->TR, Right: TR->BR, Bottom: BR->BL, Left: BL->TL),
// scans perpendicular paper-border gradients along every sub-segment and returns the EXACT spot
// where the physical paper curves/deviates most from the current curve!
// Returns 4 floats: [sideIdx (0..3), insertIdx (0..interiorCount), normX, normY]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeFindBestNextEdgePoint(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jfloatArray topPtsArr,
    jfloatArray rightPtsArr,
    jfloatArray bottomPtsArr,
    jfloatArray leftPtsArr
) {
    std::vector<Pt> sides[4] = {
        unpackPoints(env, topPtsArr),
        unpackPoints(env, rightPtsArr),
        unpackPoints(env, bottomPtsArr),
        unpackPoints(env, leftPtsArr)
    };

    auto makeFallback = [&]() {
        // Fallback: split longest segment across the 4 sides at its midpoint
        int bestSide = 0;
        int bestSeg = 0;
        float bestLen = -1.0f;
        Pt midPt{0.5f, 0.08f};
        for (int s = 0; s < 4; ++s) {
            for (size_t i = 0; i + 1 < sides[s].size(); ++i) {
                float d = std::hypot(sides[s][i + 1].x - sides[s][i].x, sides[s][i + 1].y - sides[s][i].y);
                if (d > bestLen) {
                    bestLen = d;
                    bestSide = s;
                    bestSeg = static_cast<int>(i);
                    midPt = {0.5f * (sides[s][i].x + sides[s][i + 1].x), 0.5f * (sides[s][i].y + sides[s][i + 1].y)};
                }
            }
        }
        float out[4] = {static_cast<float>(bestSide), static_cast<float>(bestSeg), midPt.x, midPt.y};
        jfloatArray arr = env->NewFloatArray(4);
        env->SetFloatArrayRegion(arr, 0, 4, out);
        return arr;
    };

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        info.width < 32 || info.height < 32) {
        return makeFallback();
    }
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return makeFallback();
    }

    const int sw = static_cast<int>(info.width);
    const int sh = static_cast<int>(info.height);
    const int stride = static_cast<int>(info.stride);
    const uint8_t* bytes = static_cast<const uint8_t*>(pixels);

    const float scale = std::min(1.0f, 360.0f / std::max(sw, sh));
    const int w = std::max(48, static_cast<int>(std::round(sw * scale)));
    const int h = std::max(48, static_cast<int>(std::round(sh * scale)));

    std::vector<float> luma(w * h, 128.0f);
    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, static_cast<int>((y + 0.5f) * sh / h));
        const uint8_t* row = bytes + sy * stride;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, static_cast<int>((x + 0.5f) * sw / w));
            const uint8_t* p = row + sx * 4;
            luma[y * w + x] = 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    // 3x3 smooth luminance + directional gradient field
    std::vector<float> smooth(w * h, 128.0f);
    for (int y = 0; y < h; ++y) {
        int ym = std::max(0, y - 1);
        int yp = std::min(h - 1, y + 1);
        for (int x = 0; x < w; ++x) {
            int xm = std::max(0, x - 1);
            int xp = std::min(w - 1, x + 1);
            smooth[y * w + x] = (
                luma[ym * w + xm] + 2.0f * luma[ym * w + x] + luma[ym * w + xp] +
                2.0f * luma[y * w + xm] + 4.0f * luma[y * w + x] + 2.0f * luma[y * w + xp] +
                luma[yp * w + xm] + 2.0f * luma[yp * w + x] + luma[yp * w + xp]
            ) * 0.0625f;
        }
    }

    auto sampleLuma = [&](float fx, float fy) -> float {
        int ix = std::max(0, std::min(w - 1, static_cast<int>(fx + 0.5f)));
        int iy = std::max(0, std::min(h - 1, static_cast<int>(fy + 0.5f)));
        return smooth[iy * w + ix];
    };

    // Approximate polygon center so inward normal always points inside the document
    float polyCx = 0.5f * w, polyCy = 0.5f * h;
    if (sides[0].size() >= 2 && sides[2].size() >= 2) {
        polyCx = 0.25f * (sides[0].front().x + sides[0].back().x + sides[2].front().x + sides[2].back().x) * w;
        polyCy = 0.25f * (sides[0].front().y + sides[0].back().y + sides[2].front().y + sides[2].back().y) * h;
    }

    int bestSide = -1;
    int bestSeg = 0;
    float bestScore = -1.0f;
    Pt bestNormPt{0.5f, 0.5f};

    const int searchR = std::max(14, std::min(w, h) / 9);
    const float uSamples[5] = {0.25f, 0.375f, 0.50f, 0.625f, 0.75f};

    for (int s = 0; s < 4; ++s) {
        const auto& pts = sides[s];
        if (pts.size() < 2) continue;
        // Skip sides that already have 10+ interior knots unless no other side qualifies
        float sidePenalty = (pts.size() >= 10) ? 0.45f : 1.0f;

        for (size_t seg = 0; seg + 1 < pts.size(); ++seg) {
            float ax = pts[seg].x * w, ay = pts[seg].y * h;
            float bx = pts[seg + 1].x * w, by = pts[seg + 1].y * h;
            float dx = bx - ax, dy = by - ay;
            float segLen = std::hypot(dx, dy);
            if (segLen < 14.0f) continue;

            // Compute inward-pointing unit normal
            float nx = -dy / segLen;
            float ny = dx / segLen;
            float mx = 0.5f * (ax + bx);
            float my = 0.5f * (ay + by);
            if ((polyCx - mx) * nx + (polyCy - my) * ny < 0.0f) {
                nx = -nx;
                ny = -ny;
            }

            for (float u : uSamples) {
                float px = ax + dx * u;
                float py = ay + dy * u;

                // Search perpendicular normal for strongest paper-to-background transition
                float bestEdgeStr = -1e9f;
                int bestD = 0;
                for (int d = -searchR; d <= searchR; ++d) {
                    float qx = px + nx * d;
                    float qy = py + ny * d;
                    if (qx < 3.0f || qx > w - 4.0f || qy < 3.0f || qy > h - 4.0f) continue;
                    float inL = sampleLuma(qx + nx * 2.5f, qy + ny * 2.5f);
                    float outL = sampleLuma(qx - nx * 2.5f, qy - ny * 2.5f);
                    // Bright paper inside vs darker background outside OR strong color contrast edge
                    float contrast = (inL - outL) + 0.35f * std::fabs(inL - outL);
                    // Mild centering preference so flat edges stay centered cleanly
                    float scoreD = contrast - 0.55f * std::fabs(static_cast<float>(d));
                    if (scoreD > bestEdgeStr) {
                        bestEdgeStr = scoreD;
                        bestD = d;
                    }
                }

                // Prioritize spots where the real paper edge deviates strongly from current straight segment
                // + gentle length tie-breaker so flat polygons split longest edge cleanly!
                float edgeConf = clampf((bestEdgeStr - 10.0f) / 40.0f, 0.0f, 1.0f);
                float bendGain = std::fabs(static_cast<float>(bestD)) * edgeConf;
                float lenTie = (segLen / std::max(1, std::max(w, h))) * (1.0f - 0.35f * std::fabs(u - 0.5f));
                float totalScore = (bendGain * 2.2f + lenTie * 3.0f) * sidePenalty;

                if (totalScore > bestScore) {
                    bestScore = totalScore;
                    bestSide = s;
                    bestSeg = static_cast<int>(seg);
                    // Only apply normal snap offset when real border contrast is confident
                    float appliedD = (edgeConf > 0.25f) ? static_cast<float>(bestD) : 0.0f;
                    bestNormPt = {
                        clampf((px + nx * appliedD) / static_cast<float>(w), 0.008f, 0.992f),
                        clampf((py + ny * appliedD) / static_cast<float>(h), 0.008f, 0.992f)
                    };
                }
            }
        }
    }

    if (bestSide < 0) return makeFallback();

    float out[4] = {
        static_cast<float>(bestSide),
        static_cast<float>(bestSeg),
        bestNormPt.x,
        bestNormPt.y
    };
    jfloatArray arr = env->NewFloatArray(4);
    env->SetFloatArrayRegion(arr, 0, 4, out);
    return arr;
}

// 4-Corner-Locked AI Edge Curve Tracer:
// Keeps the user's 4 primary corners [TL, TR, BR, BL] 100% FIXED and traces ONLY the curved/bent
// intermediate border points along each of the 4 sides using Viterbi smooth-path dynamic programming
// over signed paper-vs-background contrast!
// Returns packed variable-length mesh array: [8 locked corner floats, topCount, topXY..., rightCount, ..., bottomCount, ..., leftCount, ...]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeTraceEdgeCurvesFromCorners(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jfloatArray cornersArr
) {
    auto makeLockedFallback = [&](const Pt c[4]) -> jfloatArray {
        std::vector<jfloat> packed;
        packed.reserve(24);
        for (int i = 0; i < 4; ++i) {
            packed.push_back(c[i].x);
            packed.push_back(c[i].y);
        }
        for (int s = 0; s < 4; ++s) {
            packed.push_back(1.0f);
            packed.push_back(0.5f * (c[s].x + c[(s + 1) % 4].x));
            packed.push_back(0.5f * (c[s].y + c[(s + 1) % 4].y));
        }
        jfloatArray arr = env->NewFloatArray(static_cast<jsize>(packed.size()));
        env->SetFloatArrayRegion(arr, 0, static_cast<jsize>(packed.size()), packed.data());
        return arr;
    };

    Pt lockedNorm[4] = {
        {0.08f, 0.08f}, {0.92f, 0.08f}, {0.92f, 0.92f}, {0.08f, 0.92f}
    };
    if (cornersArr != nullptr && env->GetArrayLength(cornersArr) >= 8) {
        jfloat* cRaw = env->GetFloatArrayElements(cornersArr, nullptr);
        if (cRaw != nullptr) {
            for (int i = 0; i < 4; ++i) {
                lockedNorm[i] = {cRaw[i * 2], cRaw[i * 2 + 1]};
            }
            env->ReleaseFloatArrayElements(cornersArr, cRaw, JNI_ABORT);
        }
    }

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return makeLockedFallback(lockedNorm);
    }

    const int sw = static_cast<int>(info.width);
    const int sh = static_cast<int>(info.height);
    const int stride = static_cast<int>(info.stride);
    const uint8_t* srcBytes = static_cast<const uint8_t*>(pixels);

    const float scale = std::min(1.0f, 440.0f / std::max(sw, sh));
    const int w = std::max(80, static_cast<int>(sw * scale));
    const int h = std::max(80, static_cast<int>(sh * scale));

    std::vector<float> rR(w * h), rG(w * h), rB(w * h), luma(w * h);
    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, static_cast<int>((y + 0.5f) * sh / h));
        const uint8_t* row = srcBytes + sy * stride;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, static_cast<int>((x + 0.5f) * sw / w));
            const uint8_t* p = row + sx * 4;
            int idx = y * w + x;
            rR[idx] = p[0];
            rG[idx] = p[1];
            rB[idx] = p[2];
            luma[idx] = 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    // Light 3x3 smoothing on luminance for stable perpendicular gradient tracing
    std::vector<float> smL(w * h);
    for (int y = 0; y < h; ++y) {
        int ym = std::max(0, y - 1), yp = std::min(h - 1, y + 1);
        for (int x = 0; x < w; ++x) {
            int xm = std::max(0, x - 1), xp = std::min(w - 1, x + 1);
            smL[y * w + x] = (
                luma[ym * w + xm] + 2.0f * luma[ym * w + x] + luma[ym * w + xp] +
                2.0f * luma[y * w + xm] + 4.0f * luma[y * w + x] + 2.0f * luma[y * w + xp] +
                luma[yp * w + xm] + 2.0f * luma[yp * w + x] + luma[yp * w + xp]
            ) * (1.0f / 16.0f);
        }
    }

    auto sampleIdx = [&](float fx, float fy) -> int {
        int ix = std::max(0, std::min(w - 1, static_cast<int>(fx + 0.5f)));
        int iy = std::max(0, std::min(h - 1, static_cast<int>(fy + 0.5f)));
        return iy * w + ix;
    };

    Pt quadPx[4];
    float polyCx = 0.0f, polyCy = 0.0f;
    for (int i = 0; i < 4; ++i) {
        quadPx[i] = {lockedNorm[i].x * w, lockedNorm[i].y * h};
        polyCx += quadPx[i].x * 0.25f;
        polyCy += quadPx[i].y * 0.25f;
    }

    const int numSteps = 24;
    // Tight search band keeps AI curve tracing anchored to genuine page bends instead of jumping onto tile grout or inner text borders.
    const int searchR = std::max(8, std::min(18, std::min(w, h) / 28));
    const int numStates = searchR * 2 + 1;

    std::vector<Pt> sideFinalInterior[4];

    for (int s = 0; s < 4; ++s) {
        Pt a = quadPx[s];
        Pt b = quadPx[(s + 1) % 4];
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float segLen = std::hypot(dx, dy);
        if (segLen < 18.0f) {
            sideFinalInterior[s].push_back({
                0.5f * (lockedNorm[s].x + lockedNorm[(s + 1) % 4].x),
                0.5f * (lockedNorm[s].y + lockedNorm[(s + 1) % 4].y)
            });
            continue;
        }

        // Inward unit normal pointing toward the page interior
        float nx = -dy / segLen;
        float ny = dx / segLen;
        float mx = 0.5f * (a.x + b.x);
        float my = 0.5f * (a.y + b.y);
        if ((polyCx - mx) * nx + (polyCy - my) * ny < 0.0f) {
            nx = -nx;
            ny = -ny;
        }

        // Viterbi dynamic programming anchored at d=0 at t=0 and t=1 (user's exact corners!)
        std::vector<float> dpPrev(numStates, -1e9f);
        std::vector<float> dpCurr(numStates, -1e9f);
        std::vector<int> backPtr((numSteps + 1) * numStates, searchR);
        dpPrev[searchR] = 0.0f;

        for (int step = 1; step <= numSteps; ++step) {
            float t = static_cast<float>(step) / static_cast<float>(numSteps);
            float bx = a.x + dx * t;
            float by = a.y + dy * t;
            std::fill(dpCurr.begin(), dpCurr.end(), -1e9f);

            int dMin = (step == numSteps) ? 0 : -searchR;
            int dMax = (step == numSteps) ? 0 : searchR;

            for (int d = dMin; d <= dMax; ++d) {
                int st = d + searchR;
                float qx = bx + nx * static_cast<float>(d);
                float qy = by + ny * static_cast<float>(d);

                float edgeScore = 0.0f;
                if (step < numSteps && qx >= 3.0f && qx <= w - 4.0f && qy >= 3.0f && qy <= h - 4.0f) {
                    int in1 = sampleIdx(qx + nx * 2.2f, qy + ny * 2.2f);
                    int out1 = sampleIdx(qx - nx * 2.2f, qy - ny * 2.2f);
                    int in2 = sampleIdx(qx + nx * 4.2f, qy + ny * 4.2f);
                    int out2 = sampleIdx(qx - nx * 4.2f, qy - ny * 4.2f);

                    float inL = 0.55f * smL[in1] + 0.45f * smL[in2];
                    float outL = 0.55f * smL[out1] + 0.45f * smL[out2];
                    float lumaJump = inL - outL;
                    float colDiff = std::max(
                        std::fabs(rR[in1] - rR[out1]),
                        std::max(std::fabs(rG[in1] - rG[out1]), std::fabs(rB[in1] - rB[out1]))
                    );
                    // Only reward color contrast when it aligns with bright-paper-over-background polarity (prevents jumping to ink borders/grout).
                    float polarityWeight = (lumaJump >= -2.0f) ? 0.35f : 0.0f;
                    float signedJump = lumaJump * 0.78f + colDiff * polarityWeight;
                    // Stronger pull toward the straight chord & smooth transitions keeps flat receipts crisp.
                    edgeScore = std::min(signedJump, 50.0f) - 1.15f * std::fabs(static_cast<float>(d));
                }

                float bestVal = -1e9f;
                int bestPrev = searchR;
                int pStart = std::max(0, st - 3);
                int pEnd = std::min(numStates - 1, st + 3);
                for (int ps = pStart; ps <= pEnd; ++ps) {
                    float dd = static_cast<float>(st - ps);
                    float val = dpPrev[ps] + edgeScore - 3.8f * dd * dd;
                    if (val > bestVal) {
                        bestVal = val;
                        bestPrev = ps;
                    }
                }
                dpCurr[st] = bestVal;
                backPtr[step * numStates + st] = bestPrev;
            }
            dpPrev.swap(dpCurr);
        }

        // Backtrack optimal normal offsets d[0..numSteps]
        std::vector<float> dTrace(numSteps + 1, 0.0f);
        int curSt = searchR;
        for (int step = numSteps; step >= 0; --step) {
            dTrace[step] = static_cast<float>(curSt - searchR);
            if (step > 0) curSt = backPtr[step * numStates + curSt];
        }
        // Gentle 3-tap smooth on interior offsets
        std::vector<float> dSmooth = dTrace;
        for (int step = 1; step < numSteps; ++step) {
            dSmooth[step] = 0.25f * dTrace[step - 1] + 0.50f * dTrace[step] + 0.25f * dTrace[step + 1];
        }

        // Build traced polyline points
        std::vector<Pt> tracePts(numSteps + 1);
        float maxDev = 0.0f;
        for (int step = 0; step <= numSteps; ++step) {
            float t = static_cast<float>(step) / static_cast<float>(numSteps);
            tracePts[step] = {
                a.x + dx * t + nx * dSmooth[step],
                a.y + dy * t + ny * dSmooth[step]
            };
            maxDev = std::max(maxDev, std::fabs(dSmooth[step]));
        }

        // Recursive RDP knot selection (up to 3 interior knots per side for curved edges; 1 clean midpoint for flat edges)
        std::vector<int> knotIdx = {0, numSteps};
        const float minCurveTol = std::max(2.6f, segLen * 0.011f);
        if (maxDev >= minCurveTol) {
            for (int iter = 0; iter < 3; ++iter) {
                std::sort(knotIdx.begin(), knotIdx.end());
                int bestK = -1;
                float bestErr = minCurveTol;
                for (size_t k = 0; k + 1 < knotIdx.size(); ++k) {
                    int i0 = knotIdx[k], i1 = knotIdx[k + 1];
                    if (i1 - i0 < 4) continue;
                    Pt p0 = tracePts[i0], p1 = tracePts[i1];
                    float sdx = p1.x - p0.x, sdy = p1.y - p0.y;
                    float sl = std::max(1e-3f, std::hypot(sdx, sdy));
                    for (int i = i0 + 2; i <= i1 - 2; ++i) {
                        float err = std::fabs((tracePts[i].x - p0.x) * (-sdy) + (tracePts[i].y - p0.y) * sdx) / sl;
                        if (err > bestErr) {
                            bestErr = err;
                            bestK = i;
                        }
                    }
                }
                if (bestK < 0) break;
                knotIdx.push_back(bestK);
            }
            std::sort(knotIdx.begin(), knotIdx.end());
        }

        if (knotIdx.size() > 2) {
            for (size_t idx = 1; idx + 1 < knotIdx.size(); ++idx) {
                const Pt& pt = tracePts[knotIdx[idx]];
                sideFinalInterior[s].push_back({
                    clampf(pt.x / static_cast<float>(w), -0.10f, 1.10f),
                    clampf(pt.y / static_cast<float>(h), -0.10f, 1.10f)
                });
            }
        } else {
            // Flat straight side: place 1 clean exact midpoint between the locked corners
            sideFinalInterior[s].push_back({
                0.5f * (lockedNorm[s].x + lockedNorm[(s + 1) % 4].x),
                0.5f * (lockedNorm[s].y + lockedNorm[(s + 1) % 4].y)
            });
        }
    }

    // Pack exact untouched locked corners + newly traced interior edge points
    std::vector<jfloat> packed;
    packed.reserve(12 + 32);
    for (int i = 0; i < 4; ++i) {
        packed.push_back(lockedNorm[i].x);
        packed.push_back(lockedNorm[i].y);
    }
    for (int s = 0; s < 4; ++s) {
        packed.push_back(static_cast<jfloat>(sideFinalInterior[s].size()));
        for (const auto& pt : sideFinalInterior[s]) {
            packed.push_back(pt.x);
            packed.push_back(pt.y);
        }
    }

    jfloatArray res = env->NewFloatArray(static_cast<jsize>(packed.size()));
    env->SetFloatArrayRegion(res, 0, static_cast<jsize>(packed.size()), packed.data());
    return res;
}

// Fast Native AI Frame Quality & Noise Analyzer (< 4ms):
// Scores captured frames for burst selection and live viewfinder quality telemetry.
// Returns 5 floats: [sharpness (0..1), noiseScore (0..1, higher=noisier), brightness (0..1), glareFraction (0..1), contrast (0..1)]
extern "C" JNIEXPORT jfloatArray JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeAssessFrameQuality(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    jfloat outArr[5] = { 0.5f, 0.1f, 0.6f, 0.0f, 0.5f };
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        jfloatArray res = env->NewFloatArray(5);
        env->SetFloatArrayRegion(res, 0, 5, outArr);
        return res;
    }

    const int sw = static_cast<int>(info.width);
    const int sh = static_cast<int>(info.height);
    const int stride = static_cast<int>(info.stride);
    const uint8_t* srcBytes = static_cast<const uint8_t*>(pixels);

    // Sample up to ~360px grid cleanly to measure optical sharpness, noise MAD, brightness, glare & contrast
    const float scale = std::min(1.0f, 360.0f / std::max(1, std::max(sw, sh)));
    const int w = std::max(24, static_cast<int>(sw * scale));
    const int h = std::max(24, static_cast<int>(sh * scale));
    std::vector<float> gray(w * h, 128.0f);

    double lumaSum = 0.0;
    int glareCount = 0;
    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, (y * sh) / h);
        const uint8_t* row = srcBytes + sy * stride;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, (x * sw) / w);
            const uint8_t* p = row + sx * 4;
            float l = 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
            gray[y * w + x] = l;
            lumaSum += l;
            if (p[0] >= 251 && p[1] >= 251 && p[2] >= 251) {
                glareCount++;
            }
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    // Measure text-edge acutance using top 20% edge Laplacian gradients (immune to blank paper margins)
    std::vector<float> edgeLaps;
    edgeLaps.reserve((w * h) / 4);
    int x0 = w / 8, x1 = (w * 7) / 8;
    int y0 = h / 8, y1 = (h * 7) / 8;
    for (int y = y0 + 1; y < y1 - 1; ++y) {
        for (int x = x0 + 1; x < x1 - 1; ++x) {
            float c = gray[y * w + x];
            float lap = std::fabs(
                4.0f * c -
                gray[y * w + (x - 1)] - gray[y * w + (x + 1)] -
                gray[(y - 1) * w + x] - gray[(y + 1) * w + x]
            );
            float gx = std::fabs(gray[y * w + (x + 1)] - gray[y * w + (x - 1)]);
            float gy = std::fabs(gray[(y + 1) * w + x] - gray[(y - 1) * w + x]);
            if (gx + gy > 14.0f) {
                edgeLaps.push_back(lap);
            }
        }
    }

    float sharpness = 0.35f;
    if (!edgeLaps.empty()) {
        size_t p85 = (edgeLaps.size() * 85) / 100;
        std::nth_element(edgeLaps.begin(), edgeLaps.begin() + p85, edgeLaps.end());
        sharpness = clampf((edgeLaps[p85] - 8.0f) / 44.0f, 0.0f, 1.0f);
    }

    float noiseSigma = estimateImageNoiseSigma(gray, w, h);
    float noiseScore = clampf((noiseSigma - 1.2f) / 14.0f, 0.0f, 1.0f);
    float meanLuma = static_cast<float>(lumaSum / std::max(1, w * h));
    float brightness = clampf(meanLuma / 255.0f, 0.0f, 1.0f);
    float glareFrac = clampf(static_cast<float>(glareCount) / std::max(1, w * h), 0.0f, 1.0f);

    std::vector<float> sortedG = gray;
    size_t p10 = (sortedG.size() * 10) / 100;
    size_t p90 = (sortedG.size() * 90) / 100;
    std::nth_element(sortedG.begin(), sortedG.begin() + p10, sortedG.end());
    float lowL = sortedG[p10];
    std::nth_element(sortedG.begin() + p10, sortedG.begin() + p90, sortedG.end());
    float highL = sortedG[p90];
    float contrast = clampf((highL - lowL) / 180.0f, 0.0f, 1.0f);

    outArr[0] = sharpness;
    outArr[1] = noiseScore;
    outArr[2] = brightness;
    outArr[3] = glareFrac;
    outArr[4] = contrast;

    jfloatArray res = env->NewFloatArray(5);
    env->SetFloatArrayRegion(res, 0, 5, outArr);
    return res;
}

// Multi-Threaded Direct Anti-Noise & Edge-Crispness Enhancer for Pre-Cropped / AI-Scanned Bitmaps:
// Eliminates JPEG/sensor noise and micro-smudge without re-warping geometry.
extern "C" JNIEXPORT void JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeEnhanceCapturedBitmap(
    JNIEnv* env,
    jobject /* thiz */,
    jobject srcBitmap,
    jfloat sharpness,
    jobject outBitmap
) {
    AndroidBitmapInfo srcInfo, dstInfo;
    void* srcPixels = nullptr;
    void* dstPixels = nullptr;
    if (AndroidBitmap_getInfo(env, srcBitmap, &srcInfo) != ANDROID_BITMAP_RESULT_SUCCESS ||
        AndroidBitmap_getInfo(env, outBitmap, &dstInfo) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return;
    }
    if (srcInfo.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        dstInfo.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        srcInfo.width != dstInfo.width || srcInfo.height != dstInfo.height) {
        return;
    }
    if (AndroidBitmap_lockPixels(env, srcBitmap, &srcPixels) != ANDROID_BITMAP_RESULT_SUCCESS) return;
    if (AndroidBitmap_lockPixels(env, outBitmap, &dstPixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        AndroidBitmap_unlockPixels(env, srcBitmap);
        return;
    }

    const int dw = static_cast<int>(srcInfo.width);
    const int dh = static_cast<int>(srcInfo.height);
    const int sStride = static_cast<int>(srcInfo.stride);
    const int dStride = static_cast<int>(dstInfo.stride);
    const uint8_t* srcBytes = static_cast<const uint8_t*>(srcPixels);
    uint8_t* dstBytes = static_cast<uint8_t*>(dstPixels);

    std::vector<float> rgb(dw * dh * 3);
    std::vector<float> gray(dw * dh);
    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            const uint8_t* sRow = srcBytes + y * sStride;
            int rowBase = y * dw;
            for (int x = 0; x < dw; ++x) {
                const uint8_t* p = sRow + x * 4;
                int i = rowBase + x;
                float r = static_cast<float>(p[0]);
                float g = static_cast<float>(p[1]);
                float b = static_cast<float>(p[2]);
                rgb[i * 3] = r;
                rgb[i * 3 + 1] = g;
                rgb[i * 3 + 2] = b;
                gray[i] = 0.299f * r + 0.587f * g + 0.114f * b;
            }
        }
    });
    AndroidBitmap_unlockPixels(env, srcBitmap);

    const float noiseSigma = estimateImageNoiseSigma(gray, dw, dh);
    denoisePreservingText(rgb, gray, dw, dh, noiseSigma, false);
    enhanceInkStrokesEdgeDirected(rgb, dw, dh);

    const float sharpAmt = clampf(sharpness / 100.0f, 0.0f, 1.0f) * 0.80f;
    const float adaptiveCoring = clampf(2.2f + noiseSigma * 0.62f, 2.2f, 9.5f);

    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            uint8_t* dRow = dstBytes + y * dStride;
            int ym1 = std::max(0, y - 1);
            int yp1 = std::min(dh - 1, y + 1);
            for (int x = 0; x < dw; ++x) {
                int xm1 = std::max(0, x - 1);
                int xp1 = std::min(dw - 1, x + 1);
                int idx = (y * dw + x) * 3;
                uint8_t* outP = dRow + x * 4;
                if (sharpAmt > 0.02f) {
                    int iU = (ym1 * dw + x) * 3;
                    int iD = (yp1 * dw + x) * 3;
                    int iL = (y * dw + xm1) * 3;
                    int iR = (y * dw + xp1) * 3;
                    int iUL = (ym1 * dw + xm1) * 3;
                    int iUR = (ym1 * dw + xp1) * 3;
                    int iDL = (yp1 * dw + xm1) * 3;
                    int iDR = (yp1 * dw + xp1) * 3;
                    for (int c = 0; c < 3; ++c) {
                        float center = rgb[idx + c];
                        float blur3 = (
                            4.0f * center +
                            2.0f * (rgb[iU + c] + rgb[iD + c] + rgb[iL + c] + rgb[iR + c]) +
                            (rgb[iUL + c] + rgb[iUR + c] + rgb[iDL + c] + rgb[iDR + c])
                        ) * 0.0625f;
                        float rawDet = center - blur3;
                        float absDet = std::fabs(rawDet);
                        float det = (absDet <= adaptiveCoring)
                            ? 0.0f
                            : (rawDet > 0.0f ? (absDet - adaptiveCoring) : -(absDet - adaptiveCoring));
                        float boost = (det < 0.0f) ? (det * 1.35f) : (det * 0.85f);
                        outP[c] = clampByte(center + clampf(boost, -34.0f, 16.0f) * sharpAmt);
                    }
                } else {
                    outP[0] = clampByte(rgb[idx]);
                    outP[1] = clampByte(rgb[idx + 1]);
                    outP[2] = clampByte(rgb[idx + 2]);
                }
                outP[3] = 255;
            }
        }
    });

    AndroidBitmap_unlockPixels(env, outBitmap);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_shree_lumenscan_nativebridge_NativeScannerEngine_nativeCheckBuildSeal(
    JNIEnv* env,
    jobject /* this */,
    jstring jCertSha256,
    jstring jPackageName
) {
    const char* expectedHex = OFFICIAL_CERT_SHA256;
    if (expectedHex == nullptr || expectedHex[0] == '\0') {
        gNativeSealBroken.store(false);
        return JNI_TRUE;
    }

    if (jCertSha256 == nullptr || jPackageName == nullptr) {
        gNativeSealBroken.store(true);
        return JNI_FALSE;
    }

    const char* liveCert = env->GetStringUTFChars(jCertSha256, nullptr);
    const char* livePkg = env->GetStringUTFChars(jPackageName, nullptr);
    bool pkgOk = (livePkg != nullptr && std::strcmp(livePkg, "shree.lumenscan") == 0);
    bool certOk = false;

    if (liveCert != nullptr) {
        size_t expLen = std::strlen(expectedHex);
        size_t liveLen = std::strlen(liveCert);
        if (expLen == 64 && liveLen == 64) {
            certOk = true;
            for (size_t i = 0; i < 64; ++i) {
                if (std::toupper(static_cast<unsigned char>(expectedHex[i])) !=
                    std::toupper(static_cast<unsigned char>(liveCert[i]))) {
                    certOk = false;
                    break;
                }
            }
        }
    }

    if (liveCert != nullptr) env->ReleaseStringUTFChars(jCertSha256, liveCert);
    if (livePkg != nullptr) env->ReleaseStringUTFChars(jPackageName, livePkg);

    const bool ok = pkgOk && certOk;
    gNativeSealBroken.store(!ok);
    return ok ? JNI_TRUE : JNI_FALSE;
}





