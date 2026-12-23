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
            float m = 0.0f;
            for (int sy = sy0; sy < sy1; ++sy) {
                for (int sx = sx0; sx < sx1; ++sx) {
                    float v = gray[sy * dw + sx];
                    if (v > m) m = v;
                }
            }
            sub[y * lw + x] = m;
            histSamples.push_back(m);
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

    // Broad morphological dilation (~6.5% of shorter page edge) bridges over logos, stamps, and photo boxes
    int maxR = std::max(5, std::min(lw, lh) / 15);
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
    int smoothFineR = std::max(5, std::min(lw, lh) / 16);
    int smoothCoarseR = std::max(smoothFineR + 3, std::min(lw, lh) / 7);
    bgLow.assign(lw * lh, 255.0f);
    for (int y = 0; y < lh; ++y) {
        for (int x = 0; x < lw; ++x) {
            float fineV = static_cast<float>(queryIntegralMean(integ, lw, lh, x, y, smoothFineR));
            float coarseV = static_cast<float>(queryIntegralMean(integ, lw, lh, x, y, smoothCoarseR));
            float blended = std::max(globalPaperFloor, fineV * 0.55f + coarseV * 0.45f);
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

// BEFORE full-resolution warping so perspective + deskew happen in ONE crisp bicubic pass!
float estimateDeskewAngleFromSource(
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
    float ocrSkewHintDeg
) {
    // Validate 0.0 deg, +/- ocrSkewHintDeg, and [-6.0..+6.0] deg via printed-line projection energy.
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
            // Skip out-of-frame / torn-corner pixels so dark photo rims never corrupt skew estimation
            if (mapped.x < 0.005f || mapped.x > 0.995f || mapped.y < 0.005f || mapped.y > 0.995f) {
                subGray[y * pw + x] = 255.0f;
                continue;
            }
            int sx = std::max(0, std::min(sw - 1, static_cast<int>(mapped.x * (sw - 1) + 0.5f)));
            int sy = std::max(0, std::min(sh - 1, static_cast<int>(mapped.y * (sh - 1) + 0.5f)));
            const uint8_t* p = srcBytes + sy * stride + sx * 4;
            subGray[y * pw + x] = 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
        }
    }

    std::vector<double> integ;
    buildIntegral(subGray, pw, ph, integ);
    int rad = std::max(3, std::min(pw, ph) / 32);
    std::vector<Pt> inkPtsTop;
    std::vector<Pt> inkPtsBot;
    inkPtsTop.reserve((pw * ph) / 10);
    inkPtsBot.reserve((pw * ph) / 10);
    int x0 = static_cast<int>(pw * 0.07f), x1 = static_cast<int>(pw * 0.93f);
    int y0 = static_cast<int>(ph * 0.05f), y1 = static_cast<int>(ph * 0.95f);
    float cx = pw * 0.5f, cy = ph * 0.5f;

    // Collect crisp ink pixels prioritizing horizontal printed text strokes (suppresses stamps/vertical lines)
    for (int y = y0; y < y1; ++y) {
        for (int x = x0; x < x1; ++x) {
            float mean = static_cast<float>(queryIntegralMean(integ, pw, ph, x, y, rad));
            float diff = mean - subGray[y * pw + x];
            if (diff > 15.0f) {
                float leftD = (x > 1) ? (mean - subGray[y * pw + (x - 1)]) : 0.0f;
                float rightD = (x + 1 < pw) ? (mean - subGray[y * pw + (x + 1)]) : 0.0f;
                if (leftD > 7.5f || rightD > 7.5f) {
                    if (y < ph / 2) {
                        inkPtsTop.push_back({x - cx, y - cy});
                    } else {
                        inkPtsBot.push_back({x - cx, y - cy});
                    }
                }
            }
        }
    }
    if (inkPtsTop.size() + inkPtsBot.size() < 80) return 0.0f;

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

    // Coarse search across full realistic handheld skew range [-6.0..+6.0 deg]
    for (float a = -6.0f; a <= 6.01f; a += 0.25f) {
        double sc = scoreAngle(a);
        if (sc > bestScore) {
            bestScore = sc;
            bestAngleDeg = a;
        }
    }

    // Explicitly validate both +ocrSkewHintDeg and -ocrSkewHintDeg through scoreAngle so sign never flips wrong
    if (std::fabs(ocrSkewHintDeg) >= 0.25f && std::fabs(ocrSkewHintDeg) <= 6.0f) {
        float cands[2] = { ocrSkewHintDeg, -ocrSkewHintDeg };
        for (float cand : cands) {
            double sc = scoreAngle(cand);
            if (sc > bestScore) {
                bestScore = sc;
                bestAngleDeg = cand;
            }
        }
    }

    // Fine 0.05 deg refinement around winning candidate for laser-flat printed baselines
    float centerA = bestAngleDeg;
    for (float a = centerA - 0.28f; a <= centerA + 0.29f; a += 0.05f) {
        if (std::fabs(a) > 6.2f) continue;
        double sc = scoreAngle(a);
        if (sc > bestScore) {
            bestScore = sc;
            bestAngleDeg = a;
        }
    }

    // Dual-half consistency check with strong-global-gain allowance (handles pages with blank header/logo + dense body)
    bool bothHalvesValid = (inkPtsTop.size() >= 45 && inkPtsBot.size() >= 45);
    if (bothHalvesValid) {
        double bestTop = scoreHalf(inkPtsTop, bestAngleDeg);
        double bestBot = scoreHalf(inkPtsBot, bestAngleDeg);
        bool halvesAgree = (bestTop >= zeroTop * 0.97 && bestBot >= zeroBot * 0.97);
        bool strongGlobalGain = (bestScore >= zeroScore * 1.16) &&
                                (bestTop >= zeroTop * 0.90 || bestBot >= zeroBot * 0.90);
        if (!halvesAgree && !strongGlobalGain) {
            return 0.0f;
        }
    }

    // Require clear 6% projection sharpness gain over 0.0 deg and >= 0.25 deg slant before rotating
    if (std::fabs(bestAngleDeg) < 0.25f || bestScore < zeroScore * 1.06) return 0.0f;
    return bestAngleDeg;
}

// Coherent Fold / Curve Baseline Straightener:
// Measures horizontal printed-ink alignment across 3 vertical zones + left/right page halves.
// Keeps already-flat sheets/tables untouched while reliably leveling slanted/curved text baselines to 0.00 deg!
void levelSlantedTextBands(
    std::vector<float>& warpedRGB,
    std::vector<float>& gray,
    int dw,
    int dh
) {
    if (dw < 240 || dh < 240) return;

    const int ds = std::max(1, dw / 320);
    const int pw = std::max(80, dw / ds);
    const int ph = std::max(80, dh / ds);

    std::vector<float> subGray(pw * ph, 255.0f);
    for (int y = 0; y < ph; ++y) {
        int sy = std::min(dh - 1, y * ds);
        for (int x = 0; x < pw; ++x) {
            int sx = std::min(dw - 1, x * ds);
            subGray[y * pw + x] = gray[sy * dw + sx];
        }
    }

    std::vector<double> integ;
    buildIntegral(subGray, pw, ph, integ);
    const int rad = std::max(3, std::min(pw, ph) / 34);

    // Collect horizontal printed text strokes and tall vertical table border strokes
    std::vector<Pt> leftPts, rightPts, allPrintedPts, vertPts;
    allPrintedPts.reserve((pw * ph) / 8);
    leftPts.reserve((pw * ph) / 14);
    rightPts.reserve((pw * ph) / 14);
    vertPts.reserve((pw * ph) / 16);

    const int x0 = static_cast<int>(pw * 0.08f);
    const int x1 = static_cast<int>(pw * 0.92f);
    const int y0 = static_cast<int>(ph * 0.05f);
    const int y1 = static_cast<int>(ph * 0.95f);
    const float midPx = pw * 0.5f;

    for (int y = y0; y < y1; ++y) {
        for (int x = x0; x < x1; ++x) {
            float mean = static_cast<float>(queryIntegralMean(integ, pw, ph, x, y, rad));
            float diff = mean - subGray[y * pw + x];
            if (diff > 15.5f) {
                float leftD = (x > 1) ? (mean - subGray[y * pw + (x - 1)]) : 0.0f;
                float rightD = (x + 1 < pw) ? (mean - subGray[y * pw + (x + 1)]) : 0.0f;
                float upD = (y > 1) ? (mean - subGray[(y - 1) * pw + x]) : 0.0f;
                float dnD = (y + 1 < ph) ? (mean - subGray[(y + 1) * pw + x]) : 0.0f;

                if (leftD > 7.5f || rightD > 7.5f) {
                    Pt p{static_cast<float>(x), static_cast<float>(y)};
                    allPrintedPts.push_back(p);
                    if (x < midPx) leftPts.push_back(p);
                    else rightPts.push_back(p);
                }
                if (upD > 10.0f && dnD > 10.0f && leftD < 6.0f && rightD < 6.0f) {
                    vertPts.push_back({static_cast<float>(x), static_cast<float>(y)});
                }
            }
        }
    }
    if (allPrintedPts.size() < 100 || leftPts.size() < 35 || rightPts.size() < 35) return;

    // 1. Orthogonal table/column straightness check: raises gain bar slightly on straight vertical grids
    // without blindly aborting genuinely slanted/folded text lines!
    bool strictVerticalGrid = false;
    if (vertPts.size() >= 65) {
        auto scoreVertical = [&](float deg) -> double {
            float radA = deg * 3.14159265f / 180.0f;
            float s = std::sin(radA);
            float c = std::cos(radA);
            std::vector<int> vHist(pw, 0);
            float vcx = pw * 0.5f, vcy = ph * 0.5f;
            for (const auto& p : vertPts) {
                int rx = static_cast<int>((p.x - vcx) * c - (p.y - vcy) * s + vcx + 0.5f);
                if (rx >= 0 && rx < pw) vHist[rx]++;
            }
            double e = 0.0;
            for (int x = 1; x < pw; ++x) {
                double d = static_cast<double>(vHist[x] - vHist[x - 1]);
                e += d * d;
            }
            return e;
        };
        double vZero = scoreVertical(0.0f);
        double vTiltMax = 0.0;
        for (float a = -2.5f; a <= 2.51f; a += 0.25f) {
            if (std::fabs(a) < 0.24f) continue;
            vTiltMax = std::max(vTiltMax, scoreVertical(a));
        }
        if (vZero >= vTiltMax * 1.04) {
            strictVerticalGrid = true;
        }
    }

    // Universal Multi-Band Horizontal Text-Line Leveling:
    // Measures dominant printed baseline slant independently across 3 overlapping vertical zones
    // (Top, Middle, Bottom) AND arched left-vs-right halves with 0.05 deg fine precision.
    auto findSlantInSubset = [&](const std::vector<Pt>& pts, float& bestDeg, double& zeroSc, double& bestSc) {
        if (pts.size() < 40) {
            bestDeg = 0.0f;
            zeroSc = 1.0;
            bestSc = 1.0;
            return;
        }
        auto evalDeg = [&](float deg) -> double {
            float radA = deg * 3.14159265f / 180.0f;
            float s = std::sin(radA);
            float c = std::cos(radA);
            float cyAll = ph * 0.5f;
            std::vector<int> hist(ph, 0);
            for (const auto& p : pts) {
                int ry = static_cast<int>((p.x - midPx) * s + (p.y - cyAll) * c + cyAll + 0.5f);
                if (ry >= 0 && ry < ph) hist[ry]++;
            }
            double energy = 0.0;
            for (int y = 1; y < ph; ++y) {
                double d = static_cast<double>(hist[y] - hist[y - 1]);
                energy += d * d;
            }
            return energy;
        };
        zeroSc = evalDeg(0.0f);
        bestSc = zeroSc;
        bestDeg = 0.0f;
        for (float a = -4.5f; a <= 4.51f; a += 0.25f) {
            double sc = evalDeg(a);
            if (sc > bestSc) {
                bestSc = sc;
                bestDeg = a;
            }
        }
        float cDeg = bestDeg;
        for (float a = cDeg - 0.25f; a <= cDeg + 0.26f; a += 0.05f) {
            if (std::fabs(a) > 4.6f) continue;
            double sc = evalDeg(a);
            if (sc > bestSc) {
                bestSc = sc;
                bestDeg = a;
            }
        }
    };

    const double bandGainReq = strictVerticalGrid ? 1.16 : 1.08;

    // 1. Measure 3 overlapping vertical bands (Top / Mid / Bottom)
    const float bandMinF[3] = {0.04f, 0.30f, 0.58f};
    const float bandMaxF[3] = {0.42f, 0.70f, 0.96f};
    float bandDeg[3] = {0.0f, 0.0f, 0.0f};
    bool anyBandTilted = false;
    for (int b = 0; b < 3; ++b) {
        std::vector<Pt> bPts;
        bPts.reserve(allPrintedPts.size() / 2);
        float yLo = ph * bandMinF[b];
        float yHi = ph * bandMaxF[b];
        for (const auto& p : allPrintedPts) {
            if (p.y >= yLo && p.y <= yHi) bPts.push_back(p);
        }
        float bDeg = 0.0f;
        double zSc = 0.0, bSc = 0.0;
        findSlantInSubset(bPts, bDeg, zSc, bSc);
        if (bPts.size() >= 55 && std::fabs(bDeg) >= 0.28f && bSc > zSc * bandGainReq) {
            bandDeg[b] = clampf(bDeg, -4.4f, 4.4f);
            anyBandTilted = true;
        }
    }

    // 2. Measure arched book-page curvature (left half vs right half opposite slopes)
    float degL = 0.0f, degR = 0.0f;
    double zeroL = 0.0, bestL = 0.0, zeroR = 0.0, bestR = 0.0;
    findSlantInSubset(leftPts, degL, zeroL, bestL);
    findSlantInSubset(rightPts, degR, zeroR, bestR);
    const double archGainReq = strictVerticalGrid ? 1.24 : 1.15;
    bool archedBook = (std::fabs(degL) >= 0.45f && bestL > zeroL * archGainReq) &&
                      (std::fabs(degR) >= 0.45f && bestR > zeroR * archGainReq) &&
                      (std::fabs(degR - degL) >= 0.55f);

    if (!anyBandTilted && !archedBook) {
        return;
    }

    const float halfW = (dw - 1) * 0.5f;
    float archC2 = 0.0f;
    if (archedBook) {
        float slopeL = -std::tan(degL * 3.14159265f / 180.0f) * halfW;
        float slopeR = -std::tan(degR * 3.14159265f / 180.0f) * halfW;
        archC2 = 0.5f * (slopeR - slopeL);
        if (!anyBandTilted) {
            float avgDeg = 0.5f * (degL + degR);
            bandDeg[0] = avgDeg;
            bandDeg[1] = avgDeg;
            bandDeg[2] = avgDeg;
        }
    }

    // Smooth C1 vertical interpolation of band tilt angle across page height (centers at 0.20, 0.50, 0.80)
    auto interpBandDeg = [&](float vNorm) -> float {
        if (vNorm <= 0.20f) return bandDeg[0];
        if (vNorm >= 0.80f) return bandDeg[2];
        if (vNorm < 0.50f) {
            float t = (vNorm - 0.20f) / 0.30f;
            float s = t * t * (3.0f - 2.0f * t);
            return bandDeg[0] + (bandDeg[1] - bandDeg[0]) * s;
        } else {
            float t = (vNorm - 0.50f) / 0.30f;
            float s = t * t * (3.0f - 2.0f * t);
            return bandDeg[1] + (bandDeg[2] - bandDeg[1]) * s;
        }
    };

    const float maxShift = dh * 0.048f;
    float maxObservedShift = 0.0f;
    std::vector<float> slopeAtY(dh, 0.0f);
    for (int y = 0; y < dh; ++y) {
        float vNorm = static_cast<float>(y) / std::max(1, dh - 1);
        float degY = interpBandDeg(vNorm);
        float c1Y = -std::tan(degY * 3.14159265f / 180.0f) * halfW;
        slopeAtY[y] = c1Y;
        maxObservedShift = std::max(maxObservedShift, std::fabs(c1Y) + std::fabs(archC2));
    }
    if (maxObservedShift < 1.8f) return;
    if (maxObservedShift > maxShift) {
        float scaleCap = maxShift / maxObservedShift;
        for (float& s : slopeAtY) s *= scaleCap;
        archC2 *= scaleCap;
    }

    // Estimate clean paper RGB for filling tiny shifted top/bottom slivers seamlessly
    float fillR = 250.0f, fillG = 250.0f, fillB = 250.0f;
    {
        struct Sample { float l, r, g, b; };
        std::vector<Sample> samples;
        samples.reserve(400);
        int stepY = std::max(1, dh / 20);
        int stepX = std::max(1, dw / 20);
        for (int y = stepY; y < dh - stepY; y += stepY) {
            for (int x = stepX; x < dw - stepX; x += stepX) {
                int i3 = (y * dw + x) * 3;
                samples.push_back({gray[y * dw + x], warpedRGB[i3], warpedRGB[i3 + 1], warpedRGB[i3 + 2]});
            }
        }
        if (samples.size() >= 16) {
            std::sort(samples.begin(), samples.end(), [](const Sample& a, const Sample& b) { return a.l < b.l; });
            size_t lo = (samples.size() * 68) / 100;
            size_t hi = (samples.size() * 92) / 100;
            if (hi > lo) {
                double sr = 0.0, sg = 0.0, sb = 0.0;
                for (size_t i = lo; i < hi; ++i) {
                    sr += samples[i].r;
                    sg += samples[i].g;
                    sb += samples[i].b;
                }
                double inv = 1.0 / static_cast<double>(hi - lo);
                fillR = static_cast<float>(sr * inv);
                fillG = static_cast<float>(sg * inv);
                fillB = static_cast<float>(sb * inv);
            }
        }
    }
    const float fillLuma = 0.299f * fillR + 0.587f * fillG + 0.114f * fillB;

    std::vector<float> uAtX(dw, 0.0f);
    std::vector<float> quadAtX(dw, 0.0f);
    for (int x = 0; x < dw; ++x) {
        float u = (x - halfW) / std::max(1.0f, halfW);
        uAtX[x] = u;
        quadAtX[x] = archC2 * (u * u - 0.333f);
    }

    std::vector<float> flatRGB(dw * dh * 3, 255.0f);
    for (int y = 0; y < dh; ++y) {
        float c1Y = slopeAtY[y];
        for (int x = 0; x < dw; ++x) {
            float sy = y + c1Y * uAtX[x] + quadAtX[x];
            int dstIdx = (y * dw + x) * 3;

            if (sy < 0.0f || sy > static_cast<float>(dh - 1)) {
                flatRGB[dstIdx] = fillR;
                flatRGB[dstIdx + 1] = fillG;
                flatRGB[dstIdx + 2] = fillB;
                gray[y * dw + x] = fillLuma;
                continue;
            }

            int iy = static_cast<int>(std::floor(sy));
            float fy = sy - iy;

            // 1D vertical Catmull-Rom preserves 100% horizontal sharpness
            float r = 0.0f, g = 0.0f, bVal = 0.0f;
            for (int k = 0; k < 4; ++k) {
                int py = std::max(0, std::min(dh - 1, iy + k - 1));
                float wk = cubicWeight(fy - (k - 1));
                int srcIdx = (py * dw + x) * 3;
                r += warpedRGB[srcIdx] * wk;
                g += warpedRGB[srcIdx + 1] * wk;
                bVal += warpedRGB[srcIdx + 2] * wk;
            }
            r = clampf(r, 0.0f, 255.0f);
            g = clampf(g, 0.0f, 255.0f);
            bVal = clampf(bVal, 0.0f, 255.0f);
            flatRGB[dstIdx] = r;
            flatRGB[dstIdx + 1] = g;
            flatRGB[dstIdx + 2] = bVal;
            gray[y * dw + x] = 0.299f * r + 0.587f * g + 0.114f * bVal;
        }
    }
    warpedRGB = std::move(flatRGB);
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeDetectEdges(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeSnapPointToEdge(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeWarpAndFilter(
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

    // Pre-estimate fine deskew angle on fast preview so perspective + deskew merge into ONE bicubic pass!
    // If user explicitly set a manual fine-straighten angle, apply it directly; otherwise use Printed-Line Lock.
    float deskewDeg = 0.0f;
    if (std::fabs(manualSkewDeg) >= 0.05f) {
        deskewDeg = clampf(manualSkewDeg, -6.0f, 6.0f);
    } else if (flatbedDewarp == JNI_TRUE && filterMode != 0 && hasH) {
        deskewDeg = estimateDeskewAngleFromSource(
            srcBytes, sw, sh, sStride, H,
            topCtrl, rightCtrl, bottomCtrl, leftCtrl,
            topSegModes, rightSegModes, bottomSegModes, leftSegModes,
            hasCurves, dw, dh, ocrSkewHintDeg
        );
    }

    const bool applyDeskew = std::fabs(deskewDeg) >= 0.05f;
    const float radA = -deskewDeg * 3.14159265f / 180.0f;
    const float cosA = std::cos(radA);
    const float sinA = std::sin(radA);
    const float halfW = (dw - 1) * 0.5f;
    const float halfH = (dh - 1) * 0.5f;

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

    // Stage 1: Multi-Threaded Single-Pass Anti-Ringing Catmull-Rom Bicubic + Projective-Normal Coons + Deskew Warp
    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        bool localOut = false;
        for (int y = yStart; y < yEnd; ++y) {
            for (int x = 0; x < dw; ++x) {
                float ux, vy;
                if (applyDeskew) {
                    float dx = x - halfW;
                    float dy = y - halfH;
                    float rx = dx * cosA - dy * sinA + halfW;
                    float ry = dx * sinA + dy * cosA + halfH;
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

                Pt mapped;
                if (hasH) {
                    mapped = applyHomography(H, ux, vy);
                    if (anyCurveActive) {
                        float sxU = ux * ux * (3.0f - 2.0f * ux);
                        float syV = vy * vy * (3.0f - 2.0f * vy);
                        if (topN.active) {
                            Pt dT = evalNormalEdgeDelta(topN, applyHomography(H, ux, 0.0f));
                            mapped.x += (1.0f - syV) * dT.x;
                            mapped.y += (1.0f - syV) * dT.y;
                        }
                        if (botN.active) {
                            Pt dB = evalNormalEdgeDelta(botN, applyHomography(H, ux, 1.0f));
                            mapped.x += syV * dB.x;
                            mapped.y += syV * dB.y;
                        }
                        if (leftN.active) {
                            Pt dL = evalNormalEdgeDelta(leftN, applyHomography(H, 0.0f, vy));
                            mapped.x += (1.0f - sxU) * dL.x;
                            mapped.y += (1.0f - sxU) * dL.y;
                        }
                        if (rightN.active) {
                            Pt dR = evalNormalEdgeDelta(rightN, applyHomography(H, 1.0f, vy));
                            mapped.x += sxU * dR.x;
                            mapped.y += sxU * dR.y;
                        }
                    }
                } else {
                    mapped = {
                        (1.0f - ux) * (1.0f - vy) * tl.x + ux * (1.0f - vy) * tr.x +
                            ux * vy * br.x + (1.0f - ux) * vy * bl.x,
                        (1.0f - ux) * (1.0f - vy) * tl.y + ux * (1.0f - vy) * tr.y +
                            ux * vy * br.y + (1.0f - ux) * vy * bl.y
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
                    if (strokeDeficit > lceNoiseGate) {
                        float lcePull = clampf((strokeDeficit - lceNoiseGate) * 0.44f, 0.0f, 30.0f);
                        float normScale = std::max(0.54f, 1.0f - lcePull / std::max(45.0f, localMeanL));
                        nr = clampf(nr * normScale, 0.0f, 255.0f);
                        ng = clampf(ng * normScale, 0.0f, 255.0f);
                        nb = clampf(nb * normScale, 0.0f, 255.0f);
                    }

                    float normLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb;
                    float maxC = std::max(nr, std::max(ng, nb));
                    float minC = std::min(nr, std::min(ng, nb));
                    float normChroma = maxC - minC;

                    float paperLift = clampf((normLuma - 190.0f) / 44.0f, 0.0f, 1.0f);
                    float neutralFactor = clampf((30.0f - normChroma) / 18.0f, 0.0f, 1.0f);
                    float whiteBlend = paperLift * paperLift * (3.0f - 2.0f * paperLift) * neutralFactor;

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
                    float satBoost = (normChroma > 12.0f) ? 1.20f : 0.95f;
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
                    if (localStroke > lceNoiseGate) {
                        inkLuma = clampf(inkLuma - (localStroke - lceNoiseGate) * 0.65f, 0.0f, 255.0f);
                    }

                    float v;
                    if (inkLuma >= 224.0f && chroma < 16.0f) {
                        v = 255.0f;
                    } else {
                        v = clampf((inkLuma - 122.0f) * 1.32f + 130.0f, 0.0f, 255.0f);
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

                    if (normL >= 206.0f && normChroma < 22.0f) {
                        float t = clampf((normL - 206.0f) / 26.0f, 0.0f, 1.0f);
                        nr += (255.0f - nr) * t;
                        ng += (255.0f - ng) * t;
                        nb += (255.0f - nb) * t;
                    }
                    float meanC = (nr + ng + nb) / 3.0f;
                    float sat = (normChroma > 12.0f) ? 1.32f : 1.06f;
                    outR = clampf(((meanC + (nr - meanC) * sat) - 128.0f) * 1.20f + 132.0f, 0.0f, 255.0f);
                    outG = clampf(((meanC + (ng - meanC) * sat) - 128.0f) * 1.20f + 132.0f, 0.0f, 255.0f);
                    outB = clampf(((meanC + (nb - meanC) * sat) - 128.0f) * 1.20f + 132.0f, 0.0f, 255.0f);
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

    // Stage 5: Safe 2px crop fringe cleanup, B&W dust suppression & Edge-Directed Ink Stroke Polish
    if (filterMode == 5 || filterMode == 2 || filterMode == 4) {
        cleanOuterBorderShadows(filteredRGB, gray, dw, dh);
    }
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
    const float adaptiveCoring = clampf(2.0f + noiseSigma * 0.62f, 2.0f, 9.5f);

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

                        float edgeBoost = (detail < 0.0f) ? (detail * 1.40f) : (detail * 0.85f);
                        edgeBoost = clampf(edgeBoost, -38.0f, 18.0f);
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeAnalyzeLiveYuv(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeAnalyzeDocumentVisuals(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeFindBestNextEdgePoint(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeTraceEdgeCurvesFromCorners(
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
    const int searchR = std::max(14, std::min(w, h) / 11);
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
                    float colDiff = std::max(
                        std::fabs(rR[in1] - rR[out1]),
                        std::max(std::fabs(rG[in1] - rG[out1]), std::fabs(rB[in1] - rB[out1]))
                    );
                    float signedJump = (inL - outL) * 0.70f + colDiff * 0.55f;
                    // Mild pull toward straight chord when contrast is weak so straight edges never wiggle!
                    edgeScore = std::min(signedJump, 58.0f) - 0.55f * std::fabs(static_cast<float>(d));
                }

                float bestVal = -1e9f;
                int bestPrev = searchR;
                int pStart = std::max(0, st - 4);
                int pEnd = std::min(numStates - 1, st + 4);
                for (int ps = pStart; ps <= pEnd; ++ps) {
                    float dd = static_cast<float>(st - ps);
                    float val = dpPrev[ps] + edgeScore - 2.6f * dd * dd;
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeAssessFrameQuality(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeEnhanceCapturedBitmap(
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
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeCheckBuildSeal(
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

// Multi-Threaded 1:1 Native OCR Preprocessor ("LumenScan Ink Recovery"):
// Flattens camera shadows/tinted paper, darkens faint/colored ballpoint & thermal ink strokes,
// denoises sensor grain, and applies edge-directed anti-aliased sharpening WITHOUT altering pixel coordinates.
extern "C" JNIEXPORT void JNICALL
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativePreprocessForOcr(
    JNIEnv* env,
    jobject /* thiz */,
    jobject srcBitmap,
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
    const int dw = static_cast<int>(srcInfo.width);
    const int dh = static_cast<int>(srcInfo.height);
    if (dw < 4 || dh < 4) return;

    if (AndroidBitmap_lockPixels(env, srcBitmap, &srcPixels) != ANDROID_BITMAP_RESULT_SUCCESS) return;
    if (AndroidBitmap_lockPixels(env, outBitmap, &dstPixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        AndroidBitmap_unlockPixels(env, srcBitmap);
        return;
    }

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

    // Build concurrent per-channel paper illumination fields + integral image for faint-stroke recovery
    std::vector<float> planeR(dw * dh), planeG(dw * dh), planeB(dw * dh);
    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            int rowBase = y * dw;
            for (int x = 0; x < dw; ++x) {
                int i = rowBase + x;
                planeR[i] = rgb[i * 3];
                planeG[i] = rgb[i * 3 + 1];
                planeB[i] = rgb[i * 3 + 2];
            }
        }
    });

    std::vector<double> integral;
    std::vector<float> localBgR, localBgG, localBgB;
    int bgW = 0, bgH = 0, tmpW = 0, tmpH = 0;
    std::thread tInt([&]() { buildIntegral(gray, dw, dh, integral); });
    std::thread tBgR([&]() { estimateLocalPaperBg(planeR, dw, dh, localBgR, bgW, bgH); });
    std::thread tBgG([&]() { estimateLocalPaperBg(planeG, dw, dh, localBgG, tmpW, tmpH); });
    estimateLocalPaperBg(planeB, dw, dh, localBgB, tmpW, tmpH);
    tInt.join();
    tBgR.join();
    tBgG.join();

    const int lceRadius = std::max(7, std::min(18, std::min(dw, dh) / 96));
    const float lceNoiseGate = std::max(2.2f, noiseSigma * 0.48f);

    parallelForRows(0, dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            for (int x = 0; x < dw; ++x) {
                int i = y * dw + x;
                float r = rgb[i * 3];
                float g = rgb[i * 3 + 1];
                float b = rgb[i * 3 + 2];
                float bgR = std::max(48.0f, sampleLowResBg(localBgR, bgW, bgH, x, y, dw, dh));
                float bgG = std::max(48.0f, sampleLowResBg(localBgG, bgW, bgH, x, y, dw, dh));
                float bgB = std::max(48.0f, sampleLowResBg(localBgB, bgW, bgH, x, y, dw, dh));

                float nr = clampf((r / bgR) * 255.0f, 0.0f, 255.0f);
                float ng = clampf((g / bgG) * 255.0f, 0.0f, 255.0f);
                float nb = clampf((b / bgB) * 255.0f, 0.0f, 255.0f);
                float normLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb;
                float minCh = std::min(nr, std::min(ng, nb));
                float chroma = std::max(nr, std::max(ng, nb)) - minCh;

                // Darken colored pens/stamps & faint ink selectively
                float inkLuma = (chroma > 12.0f)
                    ? std::min(normLuma, minCh * 0.76f + normLuma * 0.24f)
                    : normLuma;

                float localMeanL = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, lceRadius));
                float localStroke = localMeanL - gray[i];
                if (localStroke > lceNoiseGate) {
                    inkLuma = clampf(inkLuma - (localStroke - lceNoiseGate) * 0.72f, 0.0f, 255.0f);
                }

                float v;
                if (inkLuma >= 238.0f && chroma < 14.0f) {
                    v = 255.0f;
                } else {
                    // Smooth Hermite cubic curve preserving delicate Hindi matras & Telugu loops without erosion
                    float norm = inkLuma / 255.0f;
                    float sCurve = norm * norm * (3.0f - 2.0f * norm);
                    float blended = 0.60f * sCurve + 0.40f * norm;
                    v = clampf(blended * 255.0f * 1.06f - 10.0f, 0.0f, 255.0f);
                }
                rgb[i * 3] = v;
                rgb[i * 3 + 1] = v;
                rgb[i * 3 + 2] = v;
            }
        }
    });

    enhanceInkStrokesEdgeDirected(rgb, dw, dh);

    const float adaptiveCoring = clampf(2.0f + noiseSigma * 0.55f, 2.0f, 8.5f);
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
                int iU = (ym1 * dw + x) * 3;
                int iD = (yp1 * dw + x) * 3;
                int iL = (y * dw + xm1) * 3;
                int iR = (y * dw + xp1) * 3;
                float center = rgb[idx];
                float blur = (4.0f * center + rgb[iU] + rgb[iD] + rgb[iL] + rgb[iR]) * 0.125f;
                float rawDet = center - blur;
                float absDet = std::fabs(rawDet);
                float det = (absDet <= adaptiveCoring)
                    ? 0.0f
                    : (rawDet > 0.0f ? (absDet - adaptiveCoring) : -(absDet - adaptiveCoring));
                float boost = (det < 0.0f) ? (det * 1.38f) : (det * 0.72f);
                uint8_t finalV = clampByte(center + clampf(boost, -32.0f, 14.0f) * 0.60f);
                outP[0] = finalV;
                outP[1] = finalV;
                outP[2] = finalV;
                outP[3] = 255;
            }
        }
    });

    AndroidBitmap_unlockPixels(env, outBitmap);
}






