#include <jni.h>
#include <android/bitmap.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <queue>
#include <utility>
#include <vector>

namespace {

struct Pt {
    float x;
    float y;
};

// Line representation in ax + by + c = 0 form (normalized so a*a + b*b = 1)
struct Line2D {
    float a;
    float b;
    float c;
    bool valid;
};

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline uint8_t clampByte(float v) {
    if (v <= 0.0f) return 0;
    if (v >= 255.0f) return 255;
    return static_cast<uint8_t>(v + 0.5f);
}

// Solves 3x3 projective homography mapping unit square (0..1, 0..1) -> quad [TL, TR, BR, BL]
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

// Evaluates Catmull-Rom spline along an edge control polygon for smooth curved mesh warping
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

// Fast O(1) box mean lookup using a precomputed 2D summed-area integral image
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

void buildIntegral(const std::vector<float>& gray, int w, int h, std::vector<double>& integral) {
    integral.assign((w + 1) * (h + 1), 0.0);
    int istride = w + 1;
    for (int y = 1; y <= h; ++y) {
        double rowSum = 0.0;
        for (int x = 1; x <= w; ++x) {
            rowSum += gray[(y - 1) * w + (x - 1)];
            integral[y * istride + x] = integral[(y - 1) * istride + x] + rowSum;
        }
    }
}

// Fits a robust straight line to 2D edge pixels using trimmed orthogonal PCA with outlier rejection
Line2D fitRobustLine(const std::vector<Pt>& pts) {
    if (pts.size() < 6) return {0.0f, 0.0f, 0.0f, false};

    std::vector<Pt> working = pts;
    Line2D line = {0.0f, 0.0f, 0.0f, false};

    for (int iter = 0; iter < 3; ++iter) {
        if (working.size() < 4) break;
        double mx = 0.0, my = 0.0;
        for (const auto& p : working) {
            mx += p.x;
            my += p.y;
        }
        mx /= working.size();
        my /= working.size();

        double sxx = 0.0, syy = 0.0, sxy = 0.0;
        for (const auto& p : working) {
            double dx = p.x - mx;
            double dy = p.y - my;
            sxx += dx * dx;
            syy += dy * dy;
            sxy += dx * dy;
        }

        // Principal axis angle of point cloud; normal vector is perpendicular to principal axis
        double theta = 0.5 * std::atan2(2.0 * sxy, sxx - syy);
        float a = static_cast<float>(-std::sin(theta));
        float b = static_cast<float>(std::cos(theta));
        float c = static_cast<float>(-(a * mx + b * my));
        line = {a, b, c, true};

        if (iter < 2) {
            std::vector<float> dists;
            dists.reserve(working.size());
            for (const auto& p : working) {
                dists.push_back(std::fabs(a * p.x + b * p.y + c));
            }
            std::vector<float> sorted = dists;
            std::sort(sorted.begin(), sorted.end());
            float cutoff = std::max(2.2f, sorted[static_cast<size_t>(sorted.size() * 0.72f)] * 1.5f);

            std::vector<Pt> filtered;
            filtered.reserve(working.size());
            for (size_t i = 0; i < working.size(); ++i) {
                if (dists[i] <= cutoff) filtered.push_back(working[i]);
            }
            if (filtered.size() >= 6) working = std::move(filtered);
        }
    }
    return line;
}

// Solves intersection of two 2D lines; returns false if nearly parallel
bool intersectLines(const Line2D& l1, const Line2D& l2, Pt& out) {
    if (!l1.valid || !l2.valid) return false;
    float det = l1.a * l2.b - l2.a * l1.b;
    if (std::fabs(det) < 1e-4f) return false;
    out.x = (l1.b * l2.c - l2.b * l1.c) / det;
    out.y = (l2.a * l1.c - l1.a * l2.c) / det;
    return true;
}

// Computes morphological closing (local max) paper illumination map at 1/4 resolution.
// Because local maxima sample un-inked paper instead of averaging dark text/seals,
// printed headings and stamps never create gray halos in Printer Pro mode.
void estimateMorphologicalPaperBg(
    const std::vector<float>& gray,
    int dw,
    int dh,
    std::vector<float>& bgLow,
    int& lw,
    int& lh
) {
    const int step = 4;
    lw = std::max(16, (dw + step - 1) / step);
    lh = std::max(16, (dh + step - 1) / step);
    std::vector<float> down(lw * lh, 255.0f);

    for (int y = 0; y < lh; ++y) {
        int sy0 = y * step;
        int sy1 = std::min(dh, sy0 + step);
        for (int x = 0; x < lw; ++x) {
            int sx0 = x * step;
            int sx1 = std::min(dw, sx0 + step);
            float maxV = 0.0f;
            for (int sy = sy0; sy < sy1; ++sy) {
                const float* row = &gray[sy * dw];
                for (int sx = sx0; sx < sx1; ++sx) {
                    if (row[sx] > maxV) maxV = row[sx];
                }
            }
            down[y * lw + x] = maxV;
        }
    }

    int rad = std::max(5, std::min(lw, lh) / 28);
    // Separable 1D horizontal dilation (local max)
    std::vector<float> tmp(lw * lh, 0.0f);
    for (int y = 0; y < lh; ++y) {
        const float* row = &down[y * lw];
        float* out = &tmp[y * lw];
        for (int x = 0; x < lw; ++x) {
            int x0 = std::max(0, x - rad);
            int x1 = std::min(lw - 1, x + rad);
            float m = 0.0f;
            for (int k = x0; k <= x1; ++k) {
                if (row[k] > m) m = row[k];
            }
            out[x] = m;
        }
    }

    // Separable 1D vertical dilation (local max)
    std::vector<float> dilated(lw * lh, 0.0f);
    for (int y = 0; y < lh; ++y) {
        int y0 = std::max(0, y - rad);
        int y1 = std::min(lh - 1, y + rad);
        for (int x = 0; x < lw; ++x) {
            float m = 0.0f;
            for (int k = y0; k <= y1; ++k) {
                float v = tmp[k * lw + x];
                if (v > m) m = v;
            }
            dilated[y * lw + x] = m;
        }
    }

    // Smooth the dilated illumination surface with an integral box filter for seamless shading removal
    std::vector<double> integ;
    buildIntegral(dilated, lw, lh, integ);
    int smoothRad = std::max(3, rad / 2);
    bgLow.assign(lw * lh, 255.0f);
    for (int y = 0; y < lh; ++y) {
        for (int x = 0; x < lw; ++x) {
            bgLow[y * lw + x] = std::max(
                65.0f,
                static_cast<float>(queryIntegralMean(integ, lw, lh, x, y, smoothRad))
            );
        }
    }
}

// Bilinearly samples the downsampled illumination map at full-res coordinates (x, y)
inline float sampleLowResBg(const std::vector<float>& bgLow, int lw, int lh, int dw, int dh, int x, int y) {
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

// Fine Auto-Deskew: detects residual page slant (-5.5 to +5.5 deg) using horizontal
// ink projection variance (or blends external OCR median line angle) and rotates cleanly to 0.0 deg.
void deskewFlatbed(
    std::vector<float>& warpedRGB,
    std::vector<float>& gray,
    int dw,
    int dh,
    float ocrSkewHintDeg
) {
    if (dw < 200 || dh < 200) return;

    float bestAngleDeg = 0.0f;

    if (std::fabs(ocrSkewHintDeg) >= 0.15f && std::fabs(ocrSkewHintDeg) <= 6.5f) {
        // ML Kit reports clockwise line tilt; negate it to obtain the counter-clockwise correction angle
        bestAngleDeg = -ocrSkewHintDeg;
    } else {
        // Build fast 1/4-resolution binary ink map for projection-profile skew search
        const int ds = 4;
        int sw = dw / ds;
        int sh = dh / ds;
        if (sw < 48 || sh < 48) return;

        std::vector<float> subGray(sw * sh, 255.0f);
        for (int y = 0; y < sh; ++y) {
            for (int x = 0; x < sw; ++x) {
                subGray[y * sw + x] = gray[(y * ds) * dw + (x * ds)];
            }
        }
        std::vector<double> integ;
        buildIntegral(subGray, sw, sh, integ);
        int rad = std::max(3, std::min(sw, sh) / 36);

        std::vector<Pt> inkPts;
        inkPts.reserve((sw * sh) / 6);
        int x0 = static_cast<int>(sw * 0.08f), x1 = static_cast<int>(sw * 0.92f);
        int y0 = static_cast<int>(sh * 0.06f), y1 = static_cast<int>(sh * 0.94f);
        float cx = sw * 0.5f, cy = sh * 0.5f;

        for (int y = y0; y < y1; ++y) {
            for (int x = x0; x < x1; ++x) {
                float mean = static_cast<float>(queryIntegralMean(integ, sw, sh, x, y, rad));
                if (mean - subGray[y * sw + x] > 14.0f) {
                    inkPts.push_back({x - cx, y - cy});
                }
            }
        }
        if (inkPts.size() < 60) return;

        auto scoreAngle = [&](float deg) -> double {
            float radA = deg * 3.14159265f / 180.0f;
            float s = std::sin(radA);
            float c = std::cos(radA);
            std::vector<int> hist(sh, 0);
            for (const auto& p : inkPts) {
                int ry = static_cast<int>(p.x * s + p.y * c + cy + 0.5f);
                if (ry >= 0 && ry < sh) hist[ry]++;
            }
            // Sharp horizontal text rows maximize squared row-to-row contrast in projection histogram
            double energy = 0.0;
            for (int y = 1; y < sh; ++y) {
                double diff = static_cast<double>(hist[y] - hist[y - 1]);
                energy += diff * diff;
            }
            return energy;
        };

        // Coarse search (-5.0 to +5.0 deg, step 0.4 deg)
        double bestScore = -1.0;
        for (float a = -5.0f; a <= 5.01f; a += 0.4f) {
            double sc = scoreAngle(a);
            if (sc > bestScore) {
                bestScore = sc;
                bestAngleDeg = a;
            }
        }

        // Fine search around peak (step 0.1 deg)
        float centerA = bestAngleDeg;
        for (float a = centerA - 0.5f; a <= centerA + 0.51f; a += 0.1f) {
            double sc = scoreAngle(a);
            if (sc > bestScore) {
                bestScore = sc;
                bestAngleDeg = a;
            }
        }
    }

    // Skip negligible sub-0.2 degree rotations to avoid unnecessary resampling
    if (std::fabs(bestAngleDeg) < 0.2f) return;

    float radA = -bestAngleDeg * 3.14159265f / 180.0f;
    float cosA = std::cos(radA);
    float sinA = std::sin(radA);
    float cx = (dw - 1) * 0.5f;
    float cy = (dh - 1) * 0.5f;

    std::vector<float> rotRGB(dw * dh * 3, 255.0f);
    for (int y = 0; y < dh; ++y) {
        float dy = y - cy;
        for (int x = 0; x < dw; ++x) {
            float dx = x - cx;
            float sx = dx * cosA - dy * sinA + cx;
            float sy = dx * sinA + dy * cosA + cy;
            int dstIdx = (y * dw + x) * 3;
            if (sx < 0.0f || sx >= dw - 1 || sy < 0.0f || sy >= dh - 1) {
                rotRGB[dstIdx] = 255.0f;
                rotRGB[dstIdx + 1] = 255.0f;
                rotRGB[dstIdx + 2] = 255.0f;
                gray[y * dw + x] = 255.0f;
                continue;
            }
            int x0 = static_cast<int>(sx);
            int y0 = static_cast<int>(sy);
            float fx = sx - x0;
            float fy = sy - y0;
            int i00 = (y0 * dw + x0) * 3;
            int i10 = i00 + 3;
            int i01 = ((y0 + 1) * dw + x0) * 3;
            int i11 = i01 + 3;
            float w00 = (1.0f - fx) * (1.0f - fy);
            float w10 = fx * (1.0f - fy);
            float w01 = (1.0f - fx) * fy;
            float w11 = fx * fy;

            float r = warpedRGB[i00] * w00 + warpedRGB[i10] * w10 + warpedRGB[i01] * w01 + warpedRGB[i11] * w11;
            float g = warpedRGB[i00 + 1] * w00 + warpedRGB[i10 + 1] * w10 + warpedRGB[i01 + 1] * w01 + warpedRGB[i11 + 1] * w11;
            float b = warpedRGB[i00 + 2] * w00 + warpedRGB[i10 + 2] * w10 + warpedRGB[i01 + 2] * w01 + warpedRGB[i11 + 2] * w11;
            rotRGB[dstIdx] = r;
            rotRGB[dstIdx + 1] = g;
            rotRGB[dstIdx + 2] = b;
            gray[y * dw + x] = 0.299f * r + 0.587f * g + 0.114f * b;
        }
    }
    warpedRGB = std::move(rotRGB);
}

// Flatbed Text-Line Baseline Straightener v2:
// Tracks vertical baseline drift & curvature across 12x12 bands via normalized cross-correlation,
// centers around median baseline (flattening both waves and subtle local tilt), and resamples smoothly.
void straightenTextWaves(std::vector<float>& warpedRGB, std::vector<float>& gray, int dw, int dh) {
    if (dw < 200 || dh < 200) return;

    std::vector<double> inkIntegral;
    buildIntegral(gray, dw, dh, inkIntegral);
    int localRad = std::max(8, std::min(dw, dh) / 48);

    std::vector<float> ink(dw * dh, 0.0f);
    for (int y = 0; y < dh; ++y) {
        for (int x = 0; x < dw; ++x) {
            int idx = y * dw + x;
            float mean = static_cast<float>(queryIntegralMean(inkIntegral, dw, dh, x, y, localRad));
            float diff = mean - gray[idx] - 9.0f;
            ink[idx] = (diff > 0.0f) ? std::min(85.0f, diff) : 0.0f;
        }
    }

    const int COLS = 12;
    const int ROWS = 12;
    const int maxShift = std::max(6, std::min(28, dh / 58));
    const int xMargin = static_cast<int>(dw * 0.04f);
    const int yMargin = static_cast<int>(dh * 0.03f);
    const int usableW = std::max(10, dw - 2 * xMargin);
    const int usableH = std::max(10, dh - 2 * yMargin);
    const int colW = usableW / COLS;
    const int rowH = usableH / ROWS;
    if (colW < 10 || rowH < 24) return;

    std::vector<std::vector<float>> dyGrid(ROWS, std::vector<float>(COLS, 0.0f));

    for (int r = 0; r < ROWS; ++r) {
        int yStart = yMargin + r * rowH;
        int yEnd = std::min(dh - 1, yStart + rowH);
        int hLen = yEnd - yStart;
        if (hLen <= maxShift * 2 + 6) continue;

        std::vector<std::vector<float>> profiles(COLS, std::vector<float>(hLen, 0.0f));
        std::vector<float> colEnergy(COLS, 0.0f);

        for (int c = 0; c < COLS; ++c) {
            int x0 = xMargin + c * colW;
            int x1 = std::min(dw, x0 + colW);
            for (int dy = 0; dy < hLen; ++dy) {
                float sum = 0.0f;
                const float* rowPtr = &ink[(yStart + dy) * dw];
                for (int x = x0; x < x1; ++x) sum += rowPtr[x];
                profiles[c][dy] = sum / std::max(1, x1 - x0);
            }
            std::vector<float> sm(hLen, 0.0f);
            float mean = 0.0f;
            for (int dy = 0; dy < hLen; ++dy) {
                float pPrev = profiles[c][std::max(0, dy - 1)];
                float pCurr = profiles[c][dy];
                float pNext = profiles[c][std::min(hLen - 1, dy + 1)];
                sm[dy] = 0.25f * pPrev + 0.5f * pCurr + 0.25f * pNext;
                mean += sm[dy];
            }
            mean /= hLen;
            float energy = 0.0f;
            for (int dy = 0; dy < hLen; ++dy) {
                sm[dy] -= mean;
                energy += sm[dy] * sm[dy];
            }
            profiles[c] = std::move(sm);
            colEnergy[c] = energy;
        }

        std::vector<float> cumShift(COLS, 0.0f);
        for (int c = 0; c < COLS - 1; ++c) {
            if (colEnergy[c] < 6.0f || colEnergy[c + 1] < 6.0f) {
                cumShift[c + 1] = cumShift[c];
                continue;
            }
            int bestShift = 0;
            float bestCorr = -1.0f;
            int minD = -std::min(maxShift / 2 + 2, 9);
            int maxD = -minD;
            for (int s = minD; s <= maxD; ++s) {
                float dot = 0.0f, normA = 0.0f, normB = 0.0f;
                for (int dy = maxShift; dy < hLen - maxShift; ++dy) {
                    float a = profiles[c][dy];
                    float b = profiles[c + 1][dy + s];
                    dot += a * b;
                    normA += a * a;
                    normB += b * b;
                }
                float denom = std::sqrt(normA * normB);
                float corr = (denom > 1e-4f) ? (dot / denom) : 0.0f;
                if (corr > bestCorr) {
                    bestCorr = corr;
                    bestShift = s;
                }
            }
            if (bestCorr > 0.34f) {
                cumShift[c + 1] = cumShift[c] + static_cast<float>(bestShift);
            } else {
                cumShift[c + 1] = cumShift[c];
            }
        }

        // Center each row band around its median vertical offset so both curved waves and
        // local line tilt flatten toward a ruler-straight horizontal baseline.
        std::vector<float> sorted = cumShift;
        std::sort(sorted.begin(), sorted.end());
        float medianShift = sorted[COLS / 2];

        for (int c = 0; c < COLS; ++c) {
            float delta = cumShift[c] - medianShift;
            dyGrid[r][c] = clampf(delta, -static_cast<float>(maxShift), static_cast<float>(maxShift));
        }
    }

    // Gentle 2D smoothing preserves real line flattening while preventing abrupt shear on stamps
    std::vector<std::vector<float>> smoothGrid = dyGrid;
    for (int pass = 0; pass < 2; ++pass) {
        std::vector<std::vector<float>> next = smoothGrid;
        for (int r = 0; r < ROWS; ++r) {
            for (int c = 0; c < COLS; ++c) {
                float acc = 0.0f;
                float wsum = 0.0f;
                for (int dr = -1; dr <= 1; ++dr) {
                    for (int dc = -1; dc <= 1; ++dc) {
                        int rr = std::max(0, std::min(ROWS - 1, r + dr));
                        int cc = std::max(0, std::min(COLS - 1, c + dc));
                        float wt = (dr == 0 && dc == 0) ? 5.0f : ((dr == 0 || dc == 0) ? 2.0f : 1.0f);
                        acc += smoothGrid[rr][cc] * wt;
                        wsum += wt;
                    }
                }
                next[r][c] = acc / wsum;
            }
        }
        smoothGrid = std::move(next);
    }

    // Resample warpedRGB vertically to flatten baselines
    std::vector<float> flatRGB(dw * dh * 3, 255.0f);
    for (int y = 0; y < dh; ++y) {
        float rf = clampf((static_cast<float>(y - yMargin) / std::max(1, usableH)) * (ROWS - 1), 0.0f, static_cast<float>(ROWS - 1));
        int r0 = std::min(ROWS - 2, static_cast<int>(rf));
        float rT = rf - r0;

        for (int x = 0; x < dw; ++x) {
            float cf = clampf((static_cast<float>(x - xMargin) / std::max(1, usableW)) * (COLS - 1), 0.0f, static_cast<float>(COLS - 1));
            int c0 = std::min(COLS - 2, static_cast<int>(cf));
            float cT = cf - c0;

            float dy00 = smoothGrid[r0][c0];
            float dy10 = smoothGrid[r0][c0 + 1];
            float dy01 = smoothGrid[r0 + 1][c0];
            float dy11 = smoothGrid[r0 + 1][c0 + 1];

            float dyTop = dy00 + (dy10 - dy00) * cT;
            float dyBot = dy01 + (dy11 - dy01) * cT;
            float dy = dyTop + (dyBot - dyTop) * rT;

            float srcY = clampf(static_cast<float>(y) + dy, 0.0f, static_cast<float>(dh - 1));
            int yA = std::min(dh - 2, static_cast<int>(srcY));
            float fY = srcY - yA;

            int idxA = (yA * dw + x) * 3;
            int idxB = ((yA + 1) * dw + x) * 3;
            int dstIdx = (y * dw + x) * 3;

            float rVal = warpedRGB[idxA] * (1.0f - fY) + warpedRGB[idxB] * fY;
            float gVal = warpedRGB[idxA + 1] * (1.0f - fY) + warpedRGB[idxB + 1] * fY;
            float bVal = warpedRGB[idxA + 2] * (1.0f - fY) + warpedRGB[idxB + 2] * fY;

            flatRGB[dstIdx] = rVal;
            flatRGB[dstIdx + 1] = gVal;
            flatRGB[dstIdx + 2] = bVal;
            gray[y * dw + x] = 0.299f * rVal + 0.587f * gVal + 0.114f * bVal;
        }
    }
    warpedRGB = std::move(flatRGB);
}

} // namespace

// Upgraded Document Edge Detector:
// Uses largest central connected paper component + 4-side robust line fitting + line intersections
// so background floor highlights or uneven shadows do not pull document corners off the paper.
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeDetectEdges(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    // Returns 16 floats: TL, TR, BR, BL, TopMid, RightMid, BottomMid, LeftMid
    jfloat outArr[16] = {
        0.08f, 0.08f, 0.92f, 0.08f, 0.92f, 0.92f, 0.08f, 0.92f,
        0.50f, 0.08f, 0.92f, 0.50f, 0.50f, 0.92f, 0.08f, 0.50f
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

    int maxSide = 260;
    float scale = std::min(1.0f, static_cast<float>(maxSide) / std::max(sw, sh));
    int w = std::max(40, static_cast<int>(sw * scale));
    int h = std::max(40, static_cast<int>(sh * scale));

    std::vector<float> gray(w * h, 0.0f);
    std::vector<float> rCh(w * h, 0.0f), gCh(w * h, 0.0f), bCh(w * h, 0.0f);
    for (int y = 0; y < h; ++y) {
        int sy = std::min(sh - 1, (y * sh) / h);
        const uint8_t* row = src + sy * strideBytes;
        for (int x = 0; x < w; ++x) {
            int sx = std::min(sw - 1, (x * sw) / w);
            int p = sx * 4;
            int idx = y * w + x;
            rCh[idx] = row[p];
            gCh[idx] = row[p + 1];
            bCh[idx] = row[p + 2];
            gray[idx] = 0.299f * row[p] + 0.587f * row[p + 1] + 0.114f * row[p + 2];
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    // 3x3 Gaussian blur to suppress surface grain before segmentation
    std::vector<float> smoothGray = gray;
    for (int y = 1; y < h - 1; ++y) {
        for (int x = 1; x < w - 1; ++x) {
            int i = y * w + x;
            smoothGray[i] = (
                gray[i - w - 1] + 2.0f * gray[i - w] + gray[i - w + 1] +
                2.0f * gray[i - 1] + 4.0f * gray[i] + 2.0f * gray[i + 1] +
                gray[i + w - 1] + 2.0f * gray[i + w] + gray[i + w + 1]
            ) * (1.0f / 16.0f);
        }
    }

    // Estimate background color from outer frame and paper color from central 40% region
    double bR = 0.0, bG = 0.0, bB = 0.0, bL = 0.0;
    int bCnt = 0;
    for (int x = 0; x < w; ++x) {
        int i1 = x;
        int i2 = (h - 1) * w + x;
        bR += rCh[i1] + rCh[i2]; bG += gCh[i1] + gCh[i2]; bB += bCh[i1] + bCh[i2];
        bL += smoothGray[i1] + smoothGray[i2];
        bCnt += 2;
    }
    for (int y = 0; y < h; ++y) {
        int i1 = y * w;
        int i2 = y * w + (w - 1);
        bR += rCh[i1] + rCh[i2]; bG += gCh[i1] + gCh[i2]; bB += bCh[i1] + bCh[i2];
        bL += smoothGray[i1] + smoothGray[i2];
        bCnt += 2;
    }
    float bgR = static_cast<float>(bR / std::max(1, bCnt));
    float bgG = static_cast<float>(bG / std::max(1, bCnt));
    float bgB = static_cast<float>(bB / std::max(1, bCnt));
    float bgL = static_cast<float>(bL / std::max(1, bCnt));

    // Use 75th percentile brightness in center as paper estimate (robust against dark text)
    std::vector<float> centerVals;
    double cR = 0.0, cG = 0.0, cB = 0.0;
    int cCnt = 0;
    for (int y = static_cast<int>(h * 0.28f); y < static_cast<int>(h * 0.72f); ++y) {
        for (int x = static_cast<int>(w * 0.28f); x < static_cast<int>(w * 0.72f); ++x) {
            int idx = y * w + x;
            centerVals.push_back(smoothGray[idx]);
            cR += rCh[idx]; cG += gCh[idx]; cB += bCh[idx];
            cCnt++;
        }
    }
    std::sort(centerVals.begin(), centerVals.end());
    float paperL = centerVals.empty() ? 200.0f : centerVals[static_cast<size_t>(centerVals.size() * 0.75f)];
    float pR = static_cast<float>(cR / std::max(1, cCnt));
    float pG = static_cast<float>(cG / std::max(1, cCnt));
    float pB = static_cast<float>(cB / std::max(1, cCnt));

    float colorSep = std::hypot(pR - bgR, std::hypot(pG - bgG, pB - bgB));
    float lumThresh = bgL + (paperL - bgL) * 0.48f;

    // Build paper foreground mask using luminance + RGB similarity to center paper
    std::vector<uint8_t> mask(w * h, 0);
    for (int y = 2; y < h - 2; ++y) {
        for (int x = 2; x < w - 2; ++x) {
            int i = y * w + x;
            if (paperL > bgL + 14.0f) {
                if (smoothGray[i] > lumThresh) mask[i] = 1;
            } else if (colorSep > 22.0f) {
                float dPaper = std::hypot(rCh[i] - pR, std::hypot(gCh[i] - pG, bCh[i] - pB));
                float dBg = std::hypot(rCh[i] - bgR, std::hypot(gCh[i] - bgG, bCh[i] - bgB));
                if (dPaper < dBg * 0.92f) mask[i] = 1;
            }
        }
    }

    // Morphological close (3x3 dilate then erode) to bridge dark text lines inside the paper mask
    std::vector<uint8_t> closed(w * h, 0);
    for (int y = 1; y < h - 1; ++y) {
        for (int x = 1; x < w - 1; ++x) {
            int cnt = 0;
            for (int dy = -1; dy <= 1; ++dy) {
                for (int dx = -1; dx <= 1; ++dx) {
                    cnt += mask[(y + dy) * w + (x + dx)];
                }
            }
            if (cnt >= 4) closed[y * w + x] = 1;
        }
    }

    // Connected component search to isolate the largest central document blob
    std::vector<int> labels(w * h, 0);
    int bestLabel = 0;
    float bestScore = 0.0f;
    int nextLabel = 1;
    std::queue<int> q;

    for (int y = 2; y < h - 2; ++y) {
        for (int x = 2; x < w - 2; ++x) {
            int start = y * w + x;
            if (closed[start] == 0 || labels[start] != 0) continue;

            int curLabel = nextLabel++;
            int count = 0;
            double sumX = 0.0, sumY = 0.0;
            labels[start] = curLabel;
            q.push(start);

            while (!q.empty()) {
                int idx = q.front();
                q.pop();
                int cx = idx % w;
                int cy = idx / w;
                count++;
                sumX += cx;
                sumY += cy;

                const int dirs[4] = {-1, 1, -w, w};
                for (int d : dirs) {
                    int ni = idx + d;
                    if (ni < 0 || ni >= w * h) continue;
                    int nx = ni % w;
                    int ny = ni / w;
                    if (std::abs(nx - cx) + std::abs(ny - cy) != 1) continue;
                    if (closed[ni] == 1 && labels[ni] == 0) {
                        labels[ni] = curLabel;
                        q.push(ni);
                    }
                }
            }

            if (count > (w * h) / 14) {
                float mx = static_cast<float>(sumX / count) / w;
                float my = static_cast<float>(sumY / count) / h;
                float centerDist = std::hypot(mx - 0.5f, my - 0.5f);
                // Prefer large blobs centered in the frame over bright floor edges
                float score = static_cast<float>(count) * (1.25f - centerDist);
                if (score > bestScore) {
                    bestScore = score;
                    bestLabel = curLabel;
                }
            }
        }
    }

    if (bestLabel > 0) {
        // Extract exact boundary pixels of the winning paper blob
        std::vector<Pt> boundary;
        boundary.reserve(w * 4 + h * 4);
        for (int y = 2; y < h - 2; ++y) {
            for (int x = 2; x < w - 2; ++x) {
                int idx = y * w + x;
                if (labels[idx] != bestLabel) continue;
                if (labels[idx - 1] != bestLabel || labels[idx + 1] != bestLabel ||
                    labels[idx - w] != bestLabel || labels[idx + w] != bestLabel) {
                    boundary.push_back({static_cast<float>(x), static_cast<float>(y)});
                }
            }
        }

        if (boundary.size() >= 24) {
            // Initial extreme corners on boundary
            Pt initTL = boundary[0], initTR = boundary[0], initBR = boundary[0], initBL = boundary[0];
            float minSum = 1e9f, maxSum = -1e9f, minDiff = 1e9f, maxDiff = -1e9f;
            for (const auto& p : boundary) {
                float sum = p.x + p.y;
                float diff = p.y - p.x;
                if (sum < minSum) { minSum = sum; initTL = p; }
                if (sum > maxSum) { maxSum = sum; initBR = p; }
                if (diff < minDiff) { minDiff = diff; initTR = p; }
                if (diff > maxDiff) { maxDiff = diff; initBL = p; }
            }

            // Assign boundary points to the 4 sides (ignoring 10% corner zones) for straight-edge fitting
            std::vector<Pt> topPts, rightPts, bottomPts, leftPts;
            auto distToSeg = [](const Pt& p, const Pt& a, const Pt& b, float& outT) -> float {
                float vx = b.x - a.x, vy = b.y - a.y;
                float lenSq = std::max(1e-4f, vx * vx + vy * vy);
                float t = clampf(((p.x - a.x) * vx + (p.y - a.y) * vy) / lenSq, 0.0f, 1.0f);
                outT = t;
                float px = a.x + t * vx, py = a.y + t * vy;
                return std::hypot(p.x - px, p.y - py);
            };

            float bandTol = std::max(8.0f, std::min(w, h) * 0.09f);
            for (const auto& p : boundary) {
                float tTop, tRight, tBot, tLeft;
                float dTop = distToSeg(p, initTL, initTR, tTop);
                float dRight = distToSeg(p, initTR, initBR, tRight);
                float dBot = distToSeg(p, initBR, initBL, tBot);
                float dLeft = distToSeg(p, initBL, initTL, tLeft);

                float bestD = std::min(std::min(dTop, dRight), std::min(dBot, dLeft));
                if (bestD > bandTol) continue;

                if (bestD == dTop && tTop > 0.12f && tTop < 0.88f) topPts.push_back(p);
                else if (bestD == dRight && tRight > 0.12f && tRight < 0.88f) rightPts.push_back(p);
                else if (bestD == dBot && tBot > 0.12f && tBot < 0.88f) bottomPts.push_back(p);
                else if (bestD == dLeft && tLeft > 0.12f && tLeft < 0.88f) leftPts.push_back(p);
            }

            Line2D lTop = fitRobustLine(topPts);
            Line2D lRight = fitRobustLine(rightPts);
            Line2D lBot = fitRobustLine(bottomPts);
            Line2D lLeft = fitRobustLine(leftPts);

            Pt cTL = initTL, cTR = initTR, cBR = initBR, cBL = initBL;
            Pt tmp;
            if (intersectLines(lTop, lLeft, tmp)) cTL = tmp;
            if (intersectLines(lTop, lRight, tmp)) cTR = tmp;
            if (intersectLines(lBot, lRight, tmp)) cBR = tmp;
            if (intersectLines(lBot, lLeft, tmp)) cBL = tmp;

            Pt corners[4] = {
                {clampf(cTL.x / w, 0.015f, 0.985f), clampf(cTL.y / h, 0.015f, 0.985f)},
                {clampf(cTR.x / w, 0.015f, 0.985f), clampf(cTR.y / h, 0.015f, 0.985f)},
                {clampf(cBR.x / w, 0.015f, 0.985f), clampf(cBR.y / h, 0.015f, 0.985f)},
                {clampf(cBL.x / w, 0.015f, 0.985f), clampf(cBL.y / h, 0.015f, 0.985f)}
            };

            float area = 0.5f * std::fabs(
                corners[0].x * corners[1].y - corners[1].x * corners[0].y +
                corners[1].x * corners[2].y - corners[2].x * corners[1].y +
                corners[2].x * corners[3].y - corners[3].x * corners[2].y +
                corners[3].x * corners[0].y - corners[0].x * corners[3].y
            );

            // Validate convex ordering and minimum document area before committing corners
            if (area > 0.09f && corners[0].x < corners[1].x && corners[3].x < corners[2].x &&
                corners[0].y < corners[3].y && corners[1].y < corners[2].y) {
                Pt mTop = {0.5f * (corners[0].x + corners[1].x), 0.5f * (corners[0].y + corners[1].y)};
                Pt mRight = {0.5f * (corners[1].x + corners[2].x), 0.5f * (corners[1].y + corners[2].y)};
                Pt mBottom = {0.5f * (corners[2].x + corners[3].x), 0.5f * (corners[2].y + corners[3].y)};
                Pt mLeft = {0.5f * (corners[3].x + corners[0].x), 0.5f * (corners[3].y + corners[0].y)};

                outArr[0] = corners[0].x; outArr[1] = corners[0].y;
                outArr[2] = corners[1].x; outArr[3] = corners[1].y;
                outArr[4] = corners[2].x; outArr[5] = corners[2].y;
                outArr[6] = corners[3].x; outArr[7] = corners[3].y;
                outArr[8] = mTop.x;       outArr[9] = mTop.y;
                outArr[10] = mRight.x;    outArr[11] = mRight.y;
                outArr[12] = mBottom.x;   outArr[13] = mBottom.y;
                outArr[14] = mLeft.x;     outArr[15] = mLeft.y;
            }
        }
    }

    jfloatArray res = env->NewFloatArray(16);
    env->SetFloatArrayRegion(res, 0, 16, outArr);
    return res;
}

// Magnetic Edge Snapper:
// Searches a small local patch around a dragged handle (normX, normY) and locks onto the
// strongest paper boundary gradient within radiusNorm, returning [snappedX, snappedY, confidence].
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_lumenscan_app_nativebridge_NativeScannerEngine_nativeSnapPointToEdge(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jfloat normX,
    jfloat normY,
    jfloat radiusNorm
) {
    jfloat outArr[3] = {normX, normY, 0.0f};

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        jfloatArray res = env->NewFloatArray(3);
        env->SetFloatArrayRegion(res, 0, 3, outArr);
        return res;
    }

    int sw = static_cast<int>(info.width);
    int sh = static_cast<int>(info.height);
    int strideBytes = static_cast<int>(info.stride);
    const uint8_t* src = static_cast<const uint8_t*>(pixels);

    // Search patch in source pixel space using stride-2 subsampling for instant 60fps feedback
    int cx = clampf(normX * (sw - 1), 4.0f, static_cast<float>(sw - 5));
    int cy = clampf(normY * (sh - 1), 4.0f, static_cast<float>(sh - 5));
    int radPx = std::max(8, std::min(64, static_cast<int>(radiusNorm * std::min(sw, sh))));

    int x0 = std::max(2, cx - radPx);
    int y0 = std::max(2, cy - radPx);
    int x1 = std::min(sw - 3, cx + radPx);
    int y1 = std::min(sh - 3, cy + radPx);

    auto lumAt = [&](int x, int y) -> float {
        const uint8_t* p = src + y * strideBytes + x * 4;
        return 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
    };

    float bestScore = 0.0f;
    float bestMag = 0.0f;
    int bestX = cx;
    int bestY = cy;
    float invRadSq = 1.0f / std::max(1.0f, static_cast<float>(radPx * radPx));

    for (int y = y0; y <= y1; y += 2) {
        for (int x = x0; x <= x1; x += 2) {
            float dx = static_cast<float>(x - cx);
            float dy = static_cast<float>(y - cy);
            float distSq = dx * dx + dy * dy;
            if (distSq > static_cast<float>(radPx * radPx)) continue;

            // Sobel gradient across a 2-pixel step to ignore tiny ink/paper noise
            float gx = -lumAt(x - 2, y - 2) + lumAt(x + 2, y - 2)
                - 2.0f * lumAt(x - 2, y) + 2.0f * lumAt(x + 2, y)
                - lumAt(x - 2, y + 2) + lumAt(x + 2, y + 2);
            float gy = -lumAt(x - 2, y - 2) - 2.0f * lumAt(x, y - 2) - lumAt(x + 2, y - 2)
                + lumAt(x - 2, y + 2) + 2.0f * lumAt(x, y + 2) + lumAt(x + 2, y + 2);
            float mag = std::hypot(gx, gy);

            // Soft Gaussian proximity bias so points smoothly attract to the closest real paper border
            float weight = std::exp(-1.15f * distSq * invRadSq);
            float score = mag * weight;
            if (score > bestScore) {
                bestScore = score;
                bestMag = mag;
                bestX = x;
                bestY = y;
            }
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);

    // Require strong paper-edge gradient so magnet only locks onto real edges, not faint paper grain
    if (bestMag > 95.0f) {
        outArr[0] = clampf(static_cast<float>(bestX) / std::max(1, sw - 1), 0.01f, 0.99f);
        outArr[1] = clampf(static_cast<float>(bestY) / std::max(1, sh - 1), 0.01f, 0.99f);
        outArr[2] = clampf((bestMag - 95.0f) / 180.0f, 0.15f, 1.0f);
    }

    jfloatArray res = env->NewFloatArray(3);
    env->SetFloatArrayRegion(res, 0, 3, outArr);
    return res;
}

// Core Warp + True Flatbed Optical Engine (Printer Pro v2 & Clarity Filters):
// 1. Projective homography + Coons-patch curved boundary un-warping
// 2. Auto fine-deskew (projection profile / OCR median angle)
// 3. Text-line baseline wave straightening
// 4. Morphological zero-halo paper illumination + chroma-safe laser ink sharpening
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
    jboolean flatbedDewarp,
    jfloat ocrSkewHintDeg,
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

    std::vector<float> warpedRGB(dw * dh * 3, 255.0f);
    std::vector<float> gray(dw * dh, 255.0f);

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

    AndroidBitmap_unlockPixels(env, srcBitmap);

    // Stage 2 & 3: Flatbed auto-deskew (0.1 deg level) + text-line baseline flattening
    if (flatbedDewarp == JNI_TRUE && filterMode != 0) {
        deskewFlatbed(warpedRGB, gray, dw, dh, ocrSkewHintDeg);
        straightenTextWaves(warpedRGB, gray, dw, dh);
    }

    // Stage 4: Precompute illumination fields (morphological zero-halo BG + integral mean)
    std::vector<double> integral;
    std::vector<float> morphBg;
    int morphW = 0, morphH = 0;

    if (filterMode != 0) {
        buildIntegral(gray, dw, dh, integral);
        if (filterMode == 5 || filterMode == 1 || filterMode == 3) {
            estimateMorphologicalPaperBg(gray, dw, dh, morphBg, morphW, morphH);
        }
    }

    int bwRadius = std::max(12, static_cast<int>(std::min(dw, dh) * 0.032f));
    float contrastFactor = (100.0f + contrast) / 100.0f;
    float brightOffset = brightness * 1.4f;

    std::vector<float> filteredRGB(dw * dh * 3, 255.0f);
    int edgeCleanPx = std::max(2, std::min(dw, dh) / 260);

    for (int y = 0; y < dh; ++y) {
        for (int x = 0; x < dw; ++x) {
            int idx = y * dw + x;
            float r = warpedRGB[idx * 3];
            float g = warpedRGB[idx * 3 + 1];
            float b = warpedRGB[idx * 3 + 2];

            if (filterMode == 5) { // Printer Pro v2 (True Flatbed Scanner Look)
                // Clean outer 3-4px dark border fringe from table edges to pure scanner white
                bool onOuterBorder = (x < edgeCleanPx || x >= dw - edgeCleanPx ||
                                      y < edgeCleanPx || y >= dh - edgeCleanPx);
                float paperBg = sampleLowResBg(morphBg, morphW, morphH, dw, dh, x, y);
                float gain = 256.0f / std::max(60.0f, paperBg);
                r = clampf(r * gain, 0.0f, 265.0f);
                g = clampf(g * gain, 0.0f, 265.0f);
                b = clampf(b * gain, 0.0f, 265.0f);

                float lum = 0.299f * r + 0.587f * g + 0.114f * b;
                float maxCh = std::max(r, std::max(g, b));
                float minCh = std::min(r, std::min(g, b));
                float chroma = maxCh - minCh;

                if (onOuterBorder && lum < 235.0f && chroma < 28.0f) {
                    r = g = b = 255.0f;
                } else if (lum > 220.0f && chroma < 22.0f) {
                    // Pure flatbed white paper with zero grain or gray halo
                    r = g = b = 255.0f;
                } else if (chroma >= 20.0f) {
                    // Preserve blue/green ink signatures & colored official seals vibrantly
                    float satBoost = 1.42f;
                    r = lum + (r - lum) * satBoost;
                    g = lum + (g - lum) * satBoost;
                    b = lum + (b - lum) * satBoost;
                    if (lum < 215.0f) {
                        float t = clampf(lum / 215.0f, 0.0f, 1.0f);
                        float curved = std::pow(t, 1.25f) * 215.0f;
                        float ratio = curved / std::max(1.0f, lum);
                        r *= ratio; g *= ratio; b *= ratio;
                    }
                } else {
                    // Laser-crisp dark printed ink curve for razor-sharp serif/handwriting edges
                    if (lum < 205.0f) {
                        float t = clampf((lum - 18.0f) / 187.0f, 0.0f, 1.0f);
                        float crisp = std::pow(t, 1.58f) * 205.0f;
                        r = g = b = crisp;
                    } else {
                        float whiten = clampf((lum - 205.0f) / 15.0f, 0.0f, 1.0f);
                        float v = lum + (255.0f - lum) * whiten;
                        r = g = b = v;
                    }
                }
            } else if (filterMode == 1) { // Magic Color
                float paperBg = sampleLowResBg(morphBg, morphW, morphH, dw, dh, x, y);
                float gain = 248.0f / std::max(68.0f, paperBg);
                r *= gain; g *= gain; b *= gain;
                float lum = 0.299f * r + 0.587f * g + 0.114f * b;
                float satBoost = (lum > 225.0f) ? 0.9f : 1.34f;
                r = lum + (r - lum) * satBoost;
                g = lum + (g - lum) * satBoost;
                b = lum + (b - lum) * satBoost;
                if (lum > 218.0f) {
                    float whiten = std::min(1.0f, (lum - 218.0f) / 32.0f);
                    r += (255.0f - r) * whiten * 0.88f;
                    g += (255.0f - g) * whiten * 0.88f;
                    b += (255.0f - b) * whiten * 0.88f;
                } else {
                    r = (r - 128.0f) * 1.18f + 122.0f;
                    g = (g - 128.0f) * 1.18f + 122.0f;
                    b = (b - 128.0f) * 1.18f + 122.0f;
                }
            } else if (filterMode == 2) { // B&W Crisp (Adaptive)
                float localMean = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bwRadius));
                float ratio = gray[idx] / std::max(1.0f, localMean);
                float val = 255.0f;
                if (ratio < 0.86f) val = 10.0f;
                else if (ratio < 0.94f) val = ((ratio - 0.86f) / 0.08f) * 245.0f + 10.0f;
                r = g = b = val;
            } else if (filterMode == 3) { // Grayscale Clean
                float paperBg = sampleLowResBg(morphBg, morphW, morphH, dw, dh, x, y);
                float norm = (gray[idx] / std::max(68.0f, paperBg)) * 248.0f;
                norm = (norm - 135.0f) * 1.25f + 145.0f;
                r = g = b = norm;
            } else if (filterMode == 4) { // Ink Saver
                float localMean = static_cast<float>(queryIntegralMean(integral, dw, dh, x, y, bwRadius));
                float ratio = gray[idx] / std::max(1.0f, localMean);
                float val = (ratio < 0.89f) ? 74.0f : 254.0f;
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

    // Final unsharp mask pass for crisp glyph edges
    float sharpAmt = (sharpness > 4.0f) ? (sharpness / 100.0f) * 0.78f : 0.0f;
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

    AndroidBitmap_unlockPixels(env, outBitmap);
}
