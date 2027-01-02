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

#include "doc_geometry.hpp"
#include "doc_alignment.hpp"
#include "doc_filters.hpp"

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

// Legacy bicubic sampler removed in clean rebuild -> see doc_geometry.hpp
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

// Legacy deskew/dewarp/filter/sharpen code removed in clean rebuild -> see doc_*.hpp

// Compact edge-boundary confidence scorer used by nativeDetectEdges and nativeAnalyzeLiveYuv.
// Fuses paper-probability step, directional gradient, luminance jump, and chroma contrast into [0, 1].
inline float tinyNeuralEdgeScore(
    float probStep,
    float gradMag,
    float lumaStep,
    float chromaStep
) {
    const float pFeat = clampf(probStep * 2.6f, -1.5f, 1.8f);
    const float gFeat = clampf(gradMag / 22.0f, 0.0f, 2.0f);
    const float lFeat = clampf(lumaStep / 48.0f, -1.2f, 1.5f);
    const float cFeat = clampf(chromaStep / 42.0f, 0.0f, 1.4f);
    const float z = clampf(-1.25f + 1.85f * pFeat + 1.05f * gFeat + 0.55f * lFeat + 0.45f * cFeat, -12.0f, 12.0f);
    return 1.0f / (1.0f + std::exp(-z));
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
    (void)ocrSkewHintDeg; // Intentionally ignored: dot-matrix/handwritten hints caused false tilt
    if (gNativeSealBroken.load()) return;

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

    auto toPt2 = [](const std::vector<Pt>& src) {
        std::vector<docengine::Pt2> out;
        out.reserve(src.size());
        for (const auto& p : src) out.push_back({p.x, p.y});
        return out;
    };

    std::vector<docengine::Pt2> topCtrl = toPt2(unpackPoints(env, topPtsArr));
    std::vector<docengine::Pt2> rightCtrl = toPt2(unpackPoints(env, rightPtsArr));
    std::vector<docengine::Pt2> bottomCtrl = toPt2(unpackPoints(env, bottomPtsArr));
    std::vector<docengine::Pt2> leftCtrl = toPt2(unpackPoints(env, leftPtsArr));

    std::vector<int> topSegModes = unpackIntArray(env, topSegModesArr);
    std::vector<int> rightSegModes = unpackIntArray(env, rightSegModesArr);
    std::vector<int> bottomSegModes = unpackIntArray(env, bottomSegModesArr);
    std::vector<int> leftSegModes = unpackIntArray(env, leftSegModesArr);

    if (topCtrl.size() < 2 || rightCtrl.size() < 2 || bottomCtrl.size() < 2 || leftCtrl.size() < 2) {
        AndroidBitmap_unlockPixels(env, srcBitmap);
        AndroidBitmap_unlockPixels(env, outBitmap);
        return;
    }

    docengine::Pt2 corners[4] = {
        topCtrl.front(),
        topCtrl.back(),
        bottomCtrl.back(),
        bottomCtrl.front()
    };

    double H[9];
    const bool hasH = docengine::computeUnitSquareHomography(corners, H);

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
    docengine::NormalCurveEdge topN = hasCurves ? docengine::buildNormalCurveEdge(topCtrl, topSegModes) : docengine::NormalCurveEdge{};
    docengine::NormalCurveEdge rightN = hasCurves ? docengine::buildNormalCurveEdge(rightCtrl, rightSegModes) : docengine::NormalCurveEdge{};
    docengine::NormalCurveEdge botN = hasCurves ? docengine::buildNormalCurveEdge(bottomCtrl, bottomSegModes) : docengine::NormalCurveEdge{};
    docengine::NormalCurveEdge leftN = hasCurves ? docengine::buildNormalCurveEdge(leftCtrl, leftSegModes) : docengine::NormalCurveEdge{};
    const bool anyCurve = topN.active || rightN.active || botN.active || leftN.active;

    // Strict zero-over-rotation alignment check on compact preview (1:1 with DocAlignment.kt)
    const bool autoAlignEnabled = (flatbedDewarp == JNI_TRUE) && (dewarpMode != 2);
    docengine::AlignmentResult alignment{0.0f, false};
    if (std::fabs(manualSkewDeg) >= 0.05f) {
        alignment = docengine::resolveDeskew(nullptr, 0, 0, filterMode, autoAlignEnabled, manualSkewDeg);
    } else if (hasH && filterMode != 0 && autoAlignEnabled) {
        const int pw = 280;
        const int ph = std::max(140, static_cast<int>(std::lround(280.0f * dh / std::max(1, dw))));
        std::vector<float> previewLuma(static_cast<size_t>(pw) * static_cast<size_t>(ph), 255.0f);
        const double pInvW = 1.0 / std::max(1, pw - 1);
        const double pInvH = 1.0 / std::max(1, ph - 1);
        for (int py = 0; py < ph; ++py) {
            double v = py * pInvH;
            int row = py * pw;
            for (int px = 0; px < pw; ++px) {
                double u = px * pInvW;
                docengine::Pt2 mapped = docengine::applyHomography(H, u, v);
                float r, g, b;
                docengine::sampleBilinearRGB(
                    srcBytes, sw, sh, sStride,
                    mapped.x * static_cast<float>(sw - 1),
                    mapped.y * static_cast<float>(sh - 1),
                    r, g, b
                );
                previewLuma[row + px] = 0.299f * r + 0.587f * g + 0.114f * b;
            }
        }
        alignment = docengine::resolveDeskew(&previewLuma, pw, ph, filterMode, autoAlignEnabled, 0.0f);
    }

    const float aspect = static_cast<float>(dw) / std::max(1, dh);
    const bool applyRot = alignment.active;
    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;
    const float rad = -alignment.deskewDeg * kDegToRad;
    const float cosA = std::cos(rad);
    const float sinA = std::sin(rad);
    const float invFit = applyRot ? docengine::computeFitScale(alignment.deskewDeg, aspect) : 1.0f;
    const float invW = 1.0f / std::max(1, dw - 1);
    const float invH = 1.0f / std::max(1, dh - 1);
    const float swMax = static_cast<float>(sw - 1);
    const float shMax = static_cast<float>(sh - 1);

    std::vector<float> rgb(static_cast<size_t>(dw) * static_cast<size_t>(dh) * 3, 255.0f);
    docengine::forRows(dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            float rawV = y * invH;
            int rowOff = y * dw;
            for (int x = 0; x < dw; ++x) {
                float rawU = x * invW;
                float uF = rawU;
                float vF = rawV;
                if (applyRot) {
                    float dx = (rawU - 0.5f) * aspect;
                    float dy = rawV - 0.5f;
                    uF = (dx * cosA - dy * sinA) * invFit / aspect + 0.5f;
                    vF = (dx * sinA + dy * cosA) * invFit + 0.5f;
                    if (uF < 0.0f || uF > 1.0f || vF < 0.0f || vF > 1.0f) {
                        continue; // stays crisp white
                    }
                }

                float mx, my;
                if (hasH) {
                    docengine::Pt2 mapped = docengine::applyHomography(H, uF, vF);
                    mx = mapped.x;
                    my = mapped.y;
                    if (anyCurve) {
                        float sxU = uF * uF * (3.0f - 2.0f * uF);
                        float syV = vF * vF * (3.0f - 2.0f * vF);
                        if (topN.active) {
                            auto edge = docengine::applyHomography(H, uF, 0.0);
                            auto d = docengine::evalNormalEdgeDelta(topN, edge.x, edge.y);
                            mx += (1.0f - syV) * d.x; my += (1.0f - syV) * d.y;
                        }
                        if (botN.active) {
                            auto edge = docengine::applyHomography(H, uF, 1.0);
                            auto d = docengine::evalNormalEdgeDelta(botN, edge.x, edge.y);
                            mx += syV * d.x; my += syV * d.y;
                        }
                        if (leftN.active) {
                            auto edge = docengine::applyHomography(H, 0.0, vF);
                            auto d = docengine::evalNormalEdgeDelta(leftN, edge.x, edge.y);
                            mx += (1.0f - sxU) * d.x; my += (1.0f - sxU) * d.y;
                        }
                        if (rightN.active) {
                            auto edge = docengine::applyHomography(H, 1.0, vF);
                            auto d = docengine::evalNormalEdgeDelta(rightN, edge.x, edge.y);
                            mx += sxU * d.x; my += sxU * d.y;
                        }
                    }
                } else {
                    mx = (1.0f - uF) * (1.0f - vF) * corners[0].x + uF * (1.0f - vF) * corners[1].x +
                         uF * vF * corners[2].x + (1.0f - uF) * vF * corners[3].x;
                    my = (1.0f - uF) * (1.0f - vF) * corners[0].y + uF * (1.0f - vF) * corners[1].y +
                         uF * vF * corners[2].y + (1.0f - uF) * vF * corners[3].y;
                }

                if (mx < 0.001f || mx > 0.999f || my < 0.001f || my > 0.999f) {
                    continue;
                }
                int i = (rowOff + x) * 3;
                docengine::sampleBicubicAntiRingRGB(
                    srcBytes, sw, sh, sStride,
                    mx * swMax, my * shMax,
                    rgb[i], rgb[i + 1], rgb[i + 2]
                );
            }
        }
    });
    AndroidBitmap_unlockPixels(env, srcBitmap);

    docengine::applyFilterPipeline(rgb, dw, dh, filterMode, brightness, contrast, sharpness);

    docengine::forRows(dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            uint8_t* dRow = dstBytes + y * dStride;
            int rowOff = y * dw;
            for (int x = 0; x < dw; ++x) {
                int i = (rowOff + x) * 3;
                uint8_t* outP = dRow + x * 4;
                outP[0] = docengine::clampByte(rgb[i]);
                outP[1] = docengine::clampByte(rgb[i + 1]);
                outP[2] = docengine::clampByte(rgb[i + 2]);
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

    float noiseSigma = docengine::estimateNoiseSigma(gray, w, h);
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

    std::vector<float> rgb(static_cast<size_t>(dw) * static_cast<size_t>(dh) * 3);
    docengine::forRows(dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            const uint8_t* sRow = srcBytes + y * sStride;
            int rowOff = y * dw;
            for (int x = 0; x < dw; ++x) {
                const uint8_t* p = sRow + x * 4;
                int i = (rowOff + x) * 3;
                rgb[i] = static_cast<float>(p[0]);
                rgb[i + 1] = static_cast<float>(p[1]);
                rgb[i + 2] = static_cast<float>(p[2]);
            }
        }
    });
    AndroidBitmap_unlockPixels(env, srcBitmap);

    docengine::enhanceCapturedBitmap(rgb, dw, dh, sharpness);

    docengine::forRows(dh, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            uint8_t* dRow = dstBytes + y * dStride;
            int rowOff = y * dw;
            for (int x = 0; x < dw; ++x) {
                int i = (rowOff + x) * 3;
                uint8_t* outP = dRow + x * 4;
                outP[0] = docengine::clampByte(rgb[i]);
                outP[1] = docengine::clampByte(rgb[i + 1]);
                outP[2] = docengine::clampByte(rgb[i + 2]);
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





