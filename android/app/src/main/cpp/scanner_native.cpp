#include <jni.h>
#include <android/bitmap.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace {

struct Pt {
    float x;
    float y;
};

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline uint8_t clampByte(float v) {
    if (v <= 0.0f) return 0;
    if (v >= 255.0f) return 255;
    return static_cast<uint8_t>(v + 0.5f);
}

// Solves 3x3 projective homography mapping unit square (0..1,0..1) -> quad [TL, TR, BR, BL]
void solveUnitSquareHomography(const Pt dst[4], float H[9]) {
    const Pt& p0 = dst[0];
    const Pt& p1 = dst[1];
    const Pt& p2 = dst[2];
    const Pt& p3 = dst[3];

    float dx1 = p1.x - p2.x;
    float dx2 = p3.x - p2.x;
    float dx3 = p0.x - p1.x + p2.x - p3.x;

    float dy1 = p1.y - p2.y;
    float dy2 = p3.y - p2.y;
    float dy3 = p0.y - p1.y + p2.y - p3.y;

    float det = dx1 * dy2 - dx2 * dy1;
    if (std::fabs(det) < 1e-8f) {
        H[0] = 1.0f; H[1] = 0.0f; H[2] = p0.x;
        H[3] = 0.0f; H[4] = 1.0f; H[5] = p0.y;
        H[6] = 0.0f; H[7] = 0.0f; H[8] = 1.0f;
        return;
    }

    float g = (dx3 * dy2 - dx2 * dy3) / det;
    float h = (dx1 * dy3 - dx3 * dy1) / det;
    H[0] = p1.x - p0.x + g * p1.x;
    H[1] = p3.x - p0.x + h * p3.x;
    H[2] = p0.x;
    H[3] = p1.y - p0.y + g * p1.y;
    H[4] = p3.y - p0.y + h * p3.y;
    H[5] = p0.y;
    H[6] = g;
    H[7] = h;
    H[8] = 1.0f;
}

Pt evaluateCatmullRom(const std::vector<Pt>& pts, float t) {
    if (pts.empty()) return {0.0f, 0.0f};
    if (pts.size() == 1) return pts[0];
    if (pts.size() == 2) {
        return {
            pts[0].x + (pts[1].x - pts[0].x) * t,
            pts[0].y + (pts[1].y - pts[0].y) * t
        };
    }

    std::vector<float> segLens(pts.size(), 0.0f);
    float totalLen = 0.0f;
    for (size_t i = 1; i < pts.size(); ++i) {
        totalLen += std::hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y);
        segLens[i] = totalLen;
    }
    if (totalLen < 1e-6f) return pts[0];

    float targetDist = clampf(t, 0.0f, 1.0f) * totalLen;
    size_t segIdx = 0;
    for (size_t i = 0; i + 1 < segLens.size(); ++i) {
        if (targetDist >= segLens[i] && targetDist <= segLens[i + 1]) {
            segIdx = i;
            break;
        }
    }

    float segStart = segLens[segIdx];
    float segEnd = segLens[segIdx + 1];
    float localT = (segEnd - segStart > 1e-6f) ? (targetDist - segStart) / (segEnd - segStart) : 0.0f;

    const Pt& p0 = pts[segIdx > 0 ? segIdx - 1 : 0];
    const Pt& p1 = pts[segIdx];
    const Pt& p2 = pts[std::min(pts.size() - 1, segIdx + 1)];
    const Pt& p3 = pts[std::min(pts.size() - 1, segIdx + 2)];

    float t2 = localT * localT;
    float t3 = t2 * localT;

    float x = 0.5f * (2.0f * p1.x +
        (-p0.x + p2.x) * localT +
        (2.0f * p0.x - 5.0f * p1.x + 4.0f * p2.x - p3.x) * t2 +
        (-p0.x + 3.0f * p1.x - 3.0f * p2.x + p3.x) * t3);
    float y = 0.5f * (2.0f * p1.y +
        (-p0.y + p2.y) * localT +
        (2.0f * p0.y - 5.0f * p1.y + 4.0f * p2.y - p3.y) * t2 +
        (-p0.y + 3.0f * p1.y - 3.0f * p2.y + p3.y) * t3);
    return {x, y};
}

std::vector<Pt> unpackPoints(JNIEnv* env, jfloatArray arr) {
    jsize len = env->GetArrayLength(arr);
    std::vector<jfloat> buf(len);
    env->GetFloatArrayRegion(arr, 0, len, buf.data());
    std::vector<Pt> pts;
    pts.reserve(len / 2);
    for (jsize i = 0; i + 1 < len; i += 2) {
        pts.push_back({buf[i], buf[i + 1]});
    }
    return pts;
}

inline double queryIntegralMean(
    const std::vector<double>& integral,
    int w,
    int h,
    int cx,
    int cy,
    int radius
) {
    int stride = w + 1;
    int x1 = std::max(0, cx - radius);
    int y1 = std::max(0, cy - radius);
    int x2 = std::min(w - 1, cx + radius);
    int y2 = std::min(h - 1, cy + radius);
    int count = (x2 - x1 + 1) * (y2 - y1 + 1);
    double sum = integral[(y2 + 1) * stride + (x2 + 1)]
        - integral[y1 * stride + (x2 + 1)]
        - integral[(y2 + 1) * stride + x1]
        + integral[y1 * stride + x1];
    return sum / std::max(1, count);
}

} // namespace

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeDetectEdges(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    // Returns 16 floats: TL, TR, BR, BL, TopMid, RightMid, BottomMid, LeftMid
    jfloat outArr[16] = {
        0.10f, 0.10f, 0.90f, 0.10f, 0.90f, 0.90f, 0.10f, 0.90f,
        0.50f, 0.10f, 0.90f, 0.50f, 0.50f, 0.90f, 0.10f, 0.50f
    };

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        jfloatArray res = env->NewFloatArray(16);
        env->SetFloatArrayRegion(res, 0, 16, outArr);
        return res;
    }

    int sw = static_cast<int>(info.width);
    int sh = static_cast<int>(info.height);
    int strideBytes = static_cast<int>(info.stride);
    const uint8_t* src = static_cast<const uint8_t*>(pixels);

    int maxSide = 240;
    float scale = std::min(1.0f, static_cast<float>(maxSide) / std::max(sw, sh));
    int w = std::max(32, static_cast<int>(sw * scale));
    int h = std::max(32, static_cast<int>(sh * scale));

    std::vector<float> gray(w * h, 0.0f);
    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, (y * sh) / h);
        const uint8_t* row = src + sy * strideBytes;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, (x * sw) / w);
            int p = sx * 4;
            gray[y * w + x] = 0.299f * row[p] + 0.587f * row[p + 1] + 0.114f * row[p + 2];
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);

    double borderSum = 0.0;
    int borderCount = 0;
    for (int x = 0; x < w; ++x) {
        borderSum += gray[x] + gray[(h - 1) * w + x];
        borderCount += 2;
    }
    for (int y = 0; y < h; ++y) {
        borderSum += gray[y * w] + gray[y * w + (w - 1)];
        borderCount += 2;
    }
    float borderMean = static_cast<float>(borderSum / std::max(1, borderCount));

    double centerSum = 0.0;
    int centerCount = 0;
    for (int y = static_cast<int>(h * 0.3f); y < static_cast<int>(h * 0.7f); ++y) {
        for (int x = static_cast<int>(w * 0.3f); x < static_cast<int>(w * 0.7f); ++x) {
            centerSum += gray[y * w + x];
            centerCount++;
        }
    }
    float centerMean = static_cast<float>(centerSum / std::max(1, centerCount));
    bool paperBrighter = centerMean > borderMean + 15.0f;
    float threshold = 0.5f * (borderMean + centerMean);

    std::vector<float> grad(w * h, 0.0f);
    for (int y = 1; y < h - 1; ++y) {
        for (int x = 1; x < w - 1; ++x) {
            int i = y * w + x;
            float gx = -gray[i - w - 1] + gray[i - w + 1]
                - 2.0f * gray[i - 1] + 2.0f * gray[i + 1]
                - gray[i + w - 1] + gray[i + w + 1];
            float gy = -gray[i - w - 1] - 2.0f * gray[i - w] - gray[i - w + 1]
                + gray[i + w - 1] + 2.0f * gray[i + w] + gray[i + w + 1];
            grad[i] = std::hypot(gx, gy);
        }
    }

    std::vector<Pt> maskPts;
    maskPts.reserve((w * h) / 4);
    for (int y = 3; y < h - 3; y += 2) {
        for (int x = 3; x < w - 3; x += 2) {
            int i = y * w + x;
            if (paperBrighter) {
                if (gray[i] > threshold && (grad[i] > 26.0f || gray[i] > threshold + 16.0f)) {
                    maskPts.push_back({static_cast<float>(x), static_cast<float>(y)});
                }
            } else if (grad[i] > 70.0f) {
                maskPts.push_back({static_cast<float>(x), static_cast<float>(y)});
            }
        }
    }

    if (maskPts.size() >= 30) {
        Pt tl = maskPts[0], tr = maskPts[0], br = maskPts[0], bl = maskPts[0];
        float minSum = 1e9f, maxSum = -1e9f, minDiff = 1e9f, maxDiff = -1e9f;
        for (const auto& p : maskPts) {
            float sum = p.x + p.y;
            float diff = p.y - p.x;
            if (sum < minSum) { minSum = sum; tl = p; }
            if (sum > maxSum) { maxSum = sum; br = p; }
            if (diff < minDiff) { minDiff = diff; tr = p; }
            if (diff > maxDiff) { maxDiff = diff; bl = p; }
        }

        Pt corners[4] = {
            {clampf(tl.x / w, 0.02f, 0.98f), clampf(tl.y / h, 0.02f, 0.98f)},
            {clampf(tr.x / w, 0.02f, 0.98f), clampf(tr.y / h, 0.02f, 0.98f)},
            {clampf(br.x / w, 0.02f, 0.98f), clampf(br.y / h, 0.02f, 0.98f)},
            {clampf(bl.x / w, 0.02f, 0.98f), clampf(bl.y / h, 0.02f, 0.98f)}
        };

        float area = 0.5f * std::fabs(
            corners[0].x * corners[1].y - corners[1].x * corners[0].y +
            corners[1].x * corners[2].y - corners[2].x * corners[1].y +
            corners[2].x * corners[3].y - corners[3].x * corners[2].y +
            corners[3].x * corners[0].y - corners[0].x * corners[3].y
        );

        if (area > 0.08f) {
            auto sampleMid = [&](Pt a, Pt b) -> Pt {
                float mx = 0.5f * (a.x + b.x);
                float my = 0.5f * (a.y + b.y);
                float dx = b.x - a.x;
                float dy = b.y - a.y;
                float len = std::max(1e-4f, std::hypot(dx, dy));
                float nx = dy / len;
                float ny = -dx / len;
                Pt best = {mx, my};
                float bestScore = -1.0f;
                for (float t = -0.05f; t <= 0.05f; t += 0.005f) {
                    int px = static_cast<int>(clampf(mx + nx * t, 0.01f, 0.99f) * (w - 1));
                    int py = static_cast<int>(clampf(my + ny * t, 0.01f, 0.99f) * (h - 1));
                    float g = grad[py * w + px];
                    if (g > bestScore && g > 24.0f) {
                        bestScore = g;
                        best = {clampf(mx + nx * t, 0.02f, 0.98f), clampf(my + ny * t, 0.02f, 0.98f)};
                    }
                }
                return best;
            };

            Pt mTop = sampleMid(corners[0], corners[1]);
            Pt mRight = sampleMid(corners[1], corners[2]);
            Pt mBottom = sampleMid(corners[2], corners[3]);
            Pt mLeft = sampleMid(corners[3], corners[0]);

            outArr[0] = corners[0].x; outArr[1] = corners[0].y;
            outArr[2] = corners[1].x; outArr[3] = corners[1].y;
            outArr[4] = corners[2].x; outArr[5] = corners[2].y;
            outArr[6] = corners[3].x; outArr[7] = corners[3].y;
            outArr[8] = mTop.x;     outArr[9] = mTop.y;
            outArr[10] = mRight.x;  outArr[11] = mRight.y;
            outArr[12] = mBottom.x; outArr[13] = mBottom.y;
            outArr[14] = mLeft.x;   outArr[15] = mLeft.y;
        }
    }

    jfloatArray res = env->NewFloatArray(16);
    env->SetFloatArrayRegion(res, 0, 16, outArr);
    return res;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeWarpAndFilter(
    JNIEnv* env,
    jobject /* thiz */,
    jobject srcBitmap,
    jfloatArray topPtsArr,
    jfloatArray rightPtsArr,
    jfloatArray bottomPtsArr,
    jfloatArray leftPtsArr,
    jint filterMode,
    jfloat brightness,
    jfloat contrast,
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

    if (topCtrl.size() < 2 || rightCtrl.size() < 2 || bottomCtrl.size() < 2 || leftCtrl.size() < 2) {
        AndroidBitmap_unlockPixels(env, srcBitmap);
        AndroidBitmap_unlockPixels(env, outBitmap);
        return;
    }

    Pt quad[4] = {topCtrl.front(), topCtrl.back(), rightCtrl.back(), bottomCtrl.front()};
    float H[9];
    solveUnitSquareHomography(quad, H);

    auto projectH = [&](float u, float v) -> Pt {
        float denom = H[6] * u + H[7] * v + H[8];
        return {(H[0] * u + H[1] * v + H[2]) / denom, (H[3] * u + H[4] * v + H[5]) / denom};
    };

    const int SAMPLES = 256;
    std::vector<float> topRX(SAMPLES + 1), topRY(SAMPLES + 1);
    std::vector<float> botRX(SAMPLES + 1), botRY(SAMPLES + 1);
    std::vector<float> leftRX(SAMPLES + 1), leftRY(SAMPLES + 1);
    std::vector<float> rightRX(SAMPLES + 1), rightRY(SAMPLES + 1);

    for (int i = 0; i <= SAMPLES; ++i) {
        float t = static_cast<float>(i) / SAMPLES;
        Pt ct = evaluateCatmullRom(topCtrl, t);
        Pt ht = projectH(t, 0.0f);
        topRX[i] = ct.x - ht.x; topRY[i] = ct.y - ht.y;

        Pt cb = evaluateCatmullRom(bottomCtrl, t);
        Pt hb = projectH(t, 1.0f);
        botRX[i] = cb.x - hb.x; botRY[i] = cb.y - hb.y;

        Pt cl = evaluateCatmullRom(leftCtrl, t);
        Pt hl = projectH(0.0f, t);
        leftRX[i] = cl.x - hl.x; leftRY[i] = cl.y - hl.y;

        Pt cr = evaluateCatmullRom(rightCtrl, t);
        Pt hr = projectH(1.0f, t);
        rightRX[i] = cr.x - hr.x; rightRY[i] = cr.y - hr.y;
    }

    int sw = static_cast<int>(srcInfo.width);
    int sh = static_cast<int>(srcInfo.height);
    int srcStride = static_cast<int>(srcInfo.stride);
    int dw = static_cast<int>(dstInfo.width);
    int dh = static_cast<int>(dstInfo.height);
    int dstStride = static_cast<int>(dstInfo.stride);

    const uint8_t* src = static_cast<const uint8_t*>(srcPixels);
    uint8_t* dst = static_cast<uint8_t*>(dstPixels);

    std::vector<float> warpedRGB(dw * dh * 3, 0.0f);
    std::vector<float> gray(dw * dh, 0.0f);

    for (int y = 0; y < dh; ++y) {
        float v = static_cast<float>(y) / std::max(1, dh - 1);
        float vf = v * SAMPLES;
        int vi = std::min(SAMPLES - 1, static_cast<int>(vf));
        float vt = vf - vi;

        float lx = leftRX[vi] + (leftRX[vi + 1] - leftRX[vi]) * vt;
        float ly = leftRY[vi] + (leftRY[vi + 1] - leftRY[vi]) * vt;
        float rx = rightRX[vi] + (rightRX[vi + 1] - rightRX[vi]) * vt;
        float ry = rightRY[vi] + (rightRY[vi + 1] - rightRY[vi]) * vt;

        for (int x = 0; x < dw; ++x) {
            float u = static_cast<float>(x) / std::max(1, dw - 1);
            float uf = u * SAMPLES;
            int ui = std::min(SAMPLES - 1, static_cast<int>(uf));
            float ut = uf - ui;

            float tx = topRX[ui] + (topRX[ui + 1] - topRX[ui]) * ut;
            float ty = topRY[ui] + (topRY[ui + 1] - topRY[ui]) * ut;
            float bx = botRX[ui] + (botRX[ui + 1] - botRX[ui]) * ut;
            float by = botRY[ui] + (botRY[ui + 1] - botRY[ui]) * ut;

            float denom = H[6] * u + H[7] * v + H[8];
            float baseX = (H[0] * u + H[1] * v + H[2]) / denom;
            float baseY = (H[3] * u + H[4] * v + H[5]) / denom;

            float normX = baseX + (1.0f - v) * tx + v * bx + (1.0f - u) * lx + u * rx;
            float normY = baseY + (1.0f - v) * ty + v * by + (1.0f - u) * ly + u * ry;

            float sx = normX * (sw - 1);
            float sy = normY * (sh - 1);

            int x0 = std::max(0, std::min(sw - 2, static_cast<int>(std::floor(sx))));
            int y0 = std::max(0, std::min(sh - 2, static_cast<int>(std::floor(sy))));
            float fx = clampf(sx - x0, 0.0f, 1.0f);
            float fy = clampf(sy - y0, 0.0f, 1.0f);

            const uint8_t* p00 = src + y0 * srcStride + x0 * 4;
            const uint8_t* p10 = p00 + 4;
            const uint8_t* p01 = p00 + srcStride;
            const uint8_t* p11 = p01 + 4;

            float w00 = (1.0f - fx) * (1.0f - fy);
            float w10 = fx * (1.0f - fy);
            float w01 = (1.0f - fx) * fy;
            float w11 = fx * fy;

            float r = p00[0] * w00 + p10[0] * w10 + p01[0] * w01 + p11[0] * w11;
            float g = p00[1] * w00 + p10[1] * w10 + p01[1] * w01 + p11[1] * w11;
            float b = p00[2] * w00 + p10[2] * w10 + p01[2] * w01 + p11[2] * w11;

            int idx = y * dw + x;
            warpedRGB[idx * 3] = r;
            warpedRGB[idx * 3 + 1] = g;
            warpedRGB[idx * 3 + 2] = b;
            gray[idx] = 0.299f * r + 0.587f * g + 0.114f * b;
        }
    }

    std::vector<double> integral;
    if (filterMode != 0) {
        integral.assign((dw + 1) * (dh + 1), 0.0);
        int istride = dw + 1;
        for (int y = 1; y <= dh; ++y) {
            double rowSum = 0.0;
            for (int x = 1; x <= dw; ++x) {
                rowSum += gray[(y - 1) * dw + (x - 1)];
                integral[y * istride + x] = integral[(y - 1) * istride + x] + rowSum;
            }
        }
    }

    int bgRadius = std::max(18, static_cast<int>(std::min(dw, dh) * 0.055f));
    int bwRadius = std::max(12, static_cast<int>(std::min(dw, dh) * 0.032f));
    float contrastFactor = (100.0f + contrast) / 100.0f;
    float brightOffset = brightness * 1.4f;

    std::vector<float> filteredRGB(dw * dh * 3, 0.0f);

    for (int y = 0; y < dh; ++y) {
        for (int x = 0; x < dw; ++x) {
            int idx = y * dw + x;
            float r = warpedRGB[idx * 3];
            float g = warpedRGB[idx * 3 + 1];
            float b = warpedRGB[idx * 3 + 2];

            if (filterMode == 1) { // Magic Color
                float localBg = std::max(70.0f, static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bgRadius)));
                float gain = 246.0f / localBg;
                r *= gain; g *= gain; b *= gain;
                float lum = 0.299f * r + 0.587f * g + 0.114f * b;
                float satBoost = (lum > 225.0f) ? 0.9f : 1.32f;
                r = lum + (r - lum) * satBoost;
                g = lum + (g - lum) * satBoost;
                b = lum + (b - lum) * satBoost;
                if (lum > 218.0f) {
                    float whiten = std::min(1.0f, (lum - 218.0f) / 34.0f);
                    r += (254.0f - r) * whiten * 0.85f;
                    g += (254.0f - g) * whiten * 0.85f;
                    b += (254.0f - b) * whiten * 0.85f;
                } else {
                    r = (r - 128.0f) * 1.18f + 122.0f;
                    g = (g - 128.0f) * 1.18f + 122.0f;
                    b = (b - 128.0f) * 1.18f + 122.0f;
                }
            } else if (filterMode == 2) { // B&W Crisp (Bradley Adaptive)
                float localMean = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bwRadius));
                float ratio = gray[idx] / std::max(1.0f, localMean);
                float val = 255.0f;
                if (ratio < 0.86f) val = 14.0f;
                else if (ratio < 0.94f) val = ((ratio - 0.86f) / 0.08f) * 241.0f + 14.0f;
                r = g = b = val;
            } else if (filterMode == 3) { // Grayscale Clean
                float localBg = std::max(70.0f, static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bgRadius)));
                float norm = (gray[idx] / localBg) * 244.0f;
                norm = (norm - 135.0f) * 1.25f + 145.0f;
                r = g = b = norm;
            } else if (filterMode == 4) { // Ink Saver
                float localMean = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bwRadius));
                float ratio = gray[idx] / std::max(1.0f, localMean);
                float val = (ratio < 0.89f) ? 76.0f : 254.0f;
                r = g = b = val;
            }

            if (contrast != 0.0f || brightness != 0.0f) {
                r = (r - 128.0f) * contrastFactor + 128.0f + brightOffset;
                g = (g - 128.0f) * contrastFactor + 128.0f + brightOffset;
                b = (b - 128.0f) * contrastFactor + 128.0f + brightOffset;
            }

            filteredRGB[idx * 3] = r;
            filteredRGB[idx * 3 + 1] = g;
            filteredRGB[idx * 3 + 2] = b;
        }
    }

    float sharpAmt = (sharpness > 5.0f) ? (sharpness / 100.0f) * 0.65f : 0.0f;
    for (int y = 0; y < dh; ++y) {
        uint8_t* outRow = dst + y * dstStride;
        for (int x = 0; x < dw; ++x) {
            int idx = y * dw + x;
            float r = filteredRGB[idx * 3];
            float g = filteredRGB[idx * 3 + 1];
            float b = filteredRGB[idx * 3 + 2];

            if (sharpAmt > 0.0f && x > 0 && x < dw - 1 && y > 0 && y < dh - 1) {
                int l = idx - 1, ri = idx + 1, u = idx - dw, d = idx + dw;
                float avgR = 0.25f * (filteredRGB[l * 3] + filteredRGB[ri * 3] + filteredRGB[u * 3] + filteredRGB[d * 3]);
                float avgG = 0.25f * (filteredRGB[l * 3 + 1] + filteredRGB[ri * 3 + 1] + filteredRGB[u * 3 + 1] + filteredRGB[d * 3 + 1]);
                float avgB = 0.25f * (filteredRGB[l * 3 + 2] + filteredRGB[ri * 3 + 2] + filteredRGB[u * 3 + 2] + filteredRGB[d * 3 + 2]);
                r += (r - avgR) * sharpAmt;
                g += (g - avgG) * sharpAmt;
                b += (b - avgB) * sharpAmt;
            }

            outRow[x * 4] = clampByte(r);
            outRow[x * 4 + 1] = clampByte(g);
            outRow[x * 4 + 2] = clampByte(b);
            outRow[x * 4 + 3] = 255;
        }
    }

    AndroidBitmap_unlockPixels(env, srcBitmap);
    AndroidBitmap_unlockPixels(env, outBitmap);
}
