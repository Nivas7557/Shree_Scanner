#pragma once

#include "doc_geometry.hpp"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <thread>
#include <vector>

namespace docengine {

/** Lightweight bounded parallel row splitter for header-only C++ processing. */
template <typename Fn>
inline void forRows(int height, Fn&& fn) {
    if (height <= 0) return;
    unsigned int hw = std::thread::hardware_concurrency();
    int threads = static_cast<int>(hw == 0 ? 4 : std::min(8u, std::max(2u, hw)));
    if (height < 160 || threads <= 1) {
        fn(0, height);
        return;
    }
    threads = std::min(threads, height / 32);
    if (threads <= 1) {
        fn(0, height);
        return;
    }
    std::vector<std::thread> workers;
    workers.reserve(static_cast<size_t>(threads - 1));
    int chunk = height / threads;
    int rem = height % threads;
    int cur = 0;
    for (int t = 0; t < threads - 1; ++t) {
        int next = cur + chunk + (t < rem ? 1 : 0);
        workers.emplace_back([&, cur, next]() { fn(cur, next); });
        cur = next;
    }
    fn(cur, height);
    for (auto& w : workers) w.join();
}

struct IlluminationField {
    int gw = 0;
    int gh = 0;
    std::vector<float> luma;
    float castR = 1.0f;
    float castG = 1.0f;
    float castB = 1.0f;
};

/** Immerkaer 3x3 Laplacian MAD noise estimator on flat non-ink patches (luma vector overload). */
inline float estimateNoiseSigma(const std::vector<float>& gray, int w, int h) {
    if (w < 24 || h < 24 || static_cast<int>(gray.size()) < w * h) return 2.0f;
    int stepY = std::max(2, h / 56);
    int stepX = std::max(2, w / 56);
    std::vector<float> residuals;
    residuals.reserve(static_cast<size_t>((h / stepY + 1) * (w / stepX + 1)));

    for (int y = 2; y < h - 2; y += stepY) {
        int rPrev = (y - 1) * w;
        int rCur = y * w;
        int rNext = (y + 1) * w;
        for (int x = 2; x < w - 2; x += stepX) {
            float c = gray[rCur + x];
            if (c < 90.0f) continue;
            float l = gray[rCur + x - 1], r = gray[rCur + x + 1];
            float u = gray[rPrev + x], d = gray[rNext + x];
            if (std::fabs(r - l) <= 18.0f && std::fabs(d - u) <= 18.0f) {
                float ul = gray[rPrev + x - 1], ur = gray[rPrev + x + 1];
                float dl = gray[rNext + x - 1], dr = gray[rNext + x + 1];
                float lap = std::fabs(4.0f * c - 2.0f * (u + d + l + r) + (ul + ur + dl + dr)) / 6.0f;
                residuals.push_back(lap);
            }
        }
    }
    if (residuals.size() < 20) return 2.0f;
    size_t mid = residuals.size() / 2;
    std::nth_element(residuals.begin(), residuals.begin() + mid, residuals.end());
    return clampf(residuals[mid] * 1.65f, 0.8f, 16.0f);
}

/** Immerkaer 3x3 Laplacian MAD noise estimator on interleaved RGB float buffer. */
inline float estimateNoiseSigmaRGB(const std::vector<float>& rgb, int w, int h) {
    if (w < 24 || h < 24 || static_cast<int>(rgb.size()) < w * h * 3) return 2.0f;
    int stepY = std::max(2, h / 56);
    int stepX = std::max(2, w / 56);
    std::vector<float> residuals;
    residuals.reserve(static_cast<size_t>((h / stepY + 1) * (w / stepX + 1)));

    auto lumaAt = [&](int idx) -> float {
        int i = idx * 3;
        return 0.299f * rgb[i] + 0.587f * rgb[i + 1] + 0.114f * rgb[i + 2];
    };

    for (int y = 2; y < h - 2; y += stepY) {
        int rPrev = (y - 1) * w;
        int rCur = y * w;
        int rNext = (y + 1) * w;
        for (int x = 2; x < w - 2; x += stepX) {
            float c = lumaAt(rCur + x);
            if (c < 90.0f) continue;
            float l = lumaAt(rCur + x - 1), r = lumaAt(rCur + x + 1);
            float u = lumaAt(rPrev + x), d = lumaAt(rNext + x);
            if (std::fabs(r - l) <= 18.0f && std::fabs(d - u) <= 18.0f) {
                float ul = lumaAt(rPrev + x - 1), ur = lumaAt(rPrev + x + 1);
                float dl = lumaAt(rNext + x - 1), dr = lumaAt(rNext + x + 1);
                float lap = std::fabs(4.0f * c - 2.0f * (u + d + l + r) + (ul + ur + dl + dr)) / 6.0f;
                residuals.push_back(lap);
            }
        }
    }
    if (residuals.size() < 20) return 2.0f;
    size_t mid = residuals.size() / 2;
    std::nth_element(residuals.begin(), residuals.begin() + mid, residuals.end());
    return clampf(residuals[mid] * 1.65f, 0.8f, 16.0f);
}

inline std::vector<float> boxBlurGrid(const std::vector<float>& src, int gw, int gh, int radius) {
    std::vector<float> cur = src;
    std::vector<float> tmp(src.size(), 0.0f);
    for (int pass = 0; pass < 2; ++pass) {
        for (int y = 0; y < gh; ++y) {
            int row = y * gw;
            for (int x = 0; x < gw; ++x) {
                float sum = 0.0f;
                int cnt = 0;
                for (int dx = -radius; dx <= radius; ++dx) {
                    int cx = std::max(0, std::min(gw - 1, x + dx));
                    sum += cur[row + cx];
                    cnt++;
                }
                tmp[row + x] = sum / std::max(1, cnt);
            }
        }
        for (int y = 0; y < gh; ++y) {
            for (int x = 0; x < gw; ++x) {
                float sum = 0.0f;
                int cnt = 0;
                for (int dy = -radius; dy <= radius; ++dy) {
                    int cy = std::max(0, std::min(gh - 1, y + dy));
                    sum += tmp[cy * gw + x];
                    cnt++;
                }
                cur[y * gw + x] = sum / std::max(1, cnt);
            }
        }
    }
    return cur;
}

/**
 * Smooth luminance-anchored illumination surface + gentle global white-balance cast ratio.
 * Selects bright low-chroma neutral paper candidates so colored headers/logos/watermarks
 * are preserved instead of bleached.
 */
inline IlluminationField estimateIlluminationField(const std::vector<float>& rgb, int w, int h) {
    IlluminationField f;
    f.gw = std::max(16, std::min(w, 48));
    f.gh = std::max(16, std::min(std::min(h, 64), static_cast<int>(std::lround(static_cast<float>(f.gw) * h / std::max(1, w)))));
    const int size = f.gw * f.gh;
    std::vector<float> rawL(size, 240.0f);
    std::vector<float> sortedL(size, 240.0f);

    double sumR = 0.0, sumG = 0.0, sumB = 0.0;
    int paperCnt = 0;

    for (int gy = 0; gy < f.gh; ++gy) {
        int y0 = (gy * h) / f.gh;
        int y1 = std::max(y0 + 1, ((gy + 1) * h) / f.gh);
        int sy = std::max(1, (y1 - y0) / 5);
        for (int gx = 0; gx < f.gw; ++gx) {
            int x0 = (gx * w) / f.gw;
            int x1 = std::max(x0 + 1, ((gx + 1) * w) / f.gw);
            int sx = std::max(1, (x1 - x0) / 5);

            float s1 = -1e5f, l1 = 240.0f, r1 = 255.0f, g1 = 255.0f, b1 = 255.0f;
            float s2 = -1e5f, l2 = 240.0f, r2 = 255.0f, g2 = 255.0f, b2 = 255.0f;
            float s3 = -1e5f, l3 = 240.0f, r3 = 255.0f, g3 = 255.0f, b3 = 255.0f;

            for (int y = y0; y < y1; y += sy) {
                int row = y * w;
                for (int x = x0; x < x1; x += sx) {
                    int i = (row + x) * 3;
                    float r = rgb[i], g = rgb[i + 1], b = rgb[i + 2];
                    float luma = 0.299f * r + 0.587f * g + 0.114f * b;
                    float chroma = std::max(r, std::max(g, b)) - std::min(r, std::min(g, b));
                    float score = luma - chroma * 0.55f;
                    if (score > s1) {
                        s3 = s2; l3 = l2; r3 = r2; g3 = g2; b3 = b2;
                        s2 = s1; l2 = l1; r2 = r1; g2 = g1; b2 = b1;
                        s1 = score; l1 = luma; r1 = r; g1 = g; b1 = b;
                    } else if (score > s2) {
                        s3 = s2; l3 = l2; r3 = r2; g3 = g2; b3 = b2;
                        s2 = score; l2 = luma; r2 = r; g2 = g; b2 = b;
                    } else if (score > s3) {
                        s3 = score; l3 = luma; r3 = r; g3 = g; b3 = b;
                    }
                }
            }

            float chosenL = (s3 > -1e4f) ? l3 : ((s2 > -1e4f) ? l2 : l1);
            float cr = (s3 > -1e4f) ? r3 : ((s2 > -1e4f) ? r2 : r1);
            float cg = (s3 > -1e4f) ? g3 : ((s2 > -1e4f) ? g2 : g1);
            float cb = (s3 > -1e4f) ? b3 : ((s2 > -1e4f) ? b2 : b1);

            int idx = gy * f.gw + gx;
            rawL[idx] = chosenL;
            sortedL[idx] = chosenL;

            float chr = std::max(cr, std::max(cg, cb)) - std::min(cr, std::min(cg, cb));
            if (chosenL >= 115.0f && chr <= 26.0f) {
                sumR += cr; sumG += cg; sumB += cb;
                paperCnt++;
            }
        }
    }

    size_t p75Idx = static_cast<size_t>((size * 75) / 100);
    std::nth_element(sortedL.begin(), sortedL.begin() + p75Idx, sortedL.end());
    float floorVal = clampf(sortedL[p75Idx] * 0.62f, 78.0f, 200.0f);

    int dilR = std::max(3, std::min(f.gw, f.gh) / 9);
    std::vector<float> hDil(size, 0.0f);
    for (int y = 0; y < f.gh; ++y) {
        int row = y * f.gw;
        for (int x = 0; x < f.gw; ++x) {
            float m = 0.0f;
            for (int dx = -dilR; dx <= dilR; ++dx) {
                int cx = std::max(0, std::min(f.gw - 1, x + dx));
                m = std::max(m, rawL[row + cx]);
            }
            hDil[row + x] = m;
        }
    }
    std::vector<float> vDil(size, 0.0f);
    for (int y = 0; y < f.gh; ++y) {
        for (int x = 0; x < f.gw; ++x) {
            float m = 0.0f;
            for (int dy = -dilR; dy <= dilR; ++dy) {
                int cy = std::max(0, std::min(f.gh - 1, y + dy));
                m = std::max(m, hDil[cy * f.gw + x]);
            }
            vDil[y * f.gw + x] = std::max(floorVal, m);
        }
    }

    auto fine = boxBlurGrid(vDil, f.gw, f.gh, std::max(2, std::min(f.gw, f.gh) / 12));
    auto coarse = boxBlurGrid(vDil, f.gw, f.gh, std::max(4, std::min(f.gw, f.gh) / 5));
    f.luma.resize(size);
    for (int i = 0; i < size; ++i) {
        f.luma[i] = std::max(80.0f, fine[i] * 0.35f + coarse[i] * 0.65f);
    }

    if (paperCnt >= 8) {
        float mr = static_cast<float>(sumR / paperCnt);
        float mg = static_cast<float>(sumG / paperCnt);
        float mb = static_cast<float>(sumB / paperCnt);
        float avg = (mr + mg + mb) / 3.0f;
        if (avg >= 80.0f) {
            f.castR = clampf(avg / std::max(40.0f, mr), 0.84f, 1.18f);
            f.castG = clampf(avg / std::max(40.0f, mg), 0.84f, 1.18f);
            f.castB = clampf(avg / std::max(40.0f, mb), 0.84f, 1.18f);
        }
    }
    return f;
}

/** Edge-preserving 3x3 bilateral smoother that cleans flat ISO grain without softening text edges. */
inline void denoiseFlatPaperOnly(std::vector<float>& rgb, int w, int h, float noiseSigma) {
    if (w < 8 || h < 8) return;
    std::vector<float> src = rgb;
    float rangeSigma = clampf(noiseSigma * 2.4f, 5.0f, 22.0f);
    float invRangeSq = 1.0f / std::max(1.0f, rangeSigma * rangeSigma);
    float blend = clampf((noiseSigma - 1.8f) / 8.0f, 0.22f, 0.72f);

    forRows(h, [&](int yStart, int yEnd) {
        int ys = std::max(1, yStart);
        int ye = std::min(h - 1, yEnd);
        for (int y = ys; y < ye; ++y) {
            for (int x = 1; x < w - 1; ++x) {
                int idx = (y * w + x) * 3;
                float cr = src[idx], cg = src[idx + 1], cb = src[idx + 2];
                float cl = 0.299f * cr + 0.587f * cg + 0.114f * cb;

                float sr = 0.0f, sg = 0.0f, sb = 0.0f, sw = 0.0f;
                for (int dy = -1; dy <= 1; ++dy) {
                    int nRow = (y + dy) * w;
                    float syW = (dy == 0) ? 1.0f : 0.75f;
                    for (int dx = -1; dx <= 1; ++dx) {
                        float sxW = (dx == 0) ? 1.0f : 0.75f;
                        int ni = (nRow + x + dx) * 3;
                        float nr = src[ni], ng = src[ni + 1], nb = src[ni + 2];
                        float nl = 0.299f * nr + 0.587f * ng + 0.114f * nb;
                        float d = nl - cl;
                        float wt = (syW * sxW) / (1.0f + d * d * invRangeSq);
                        sr += nr * wt;
                        sg += ng * wt;
                        sb += nb * wt;
                        sw += wt;
                    }
                }
                if (sw > 1e-4f) {
                    rgb[idx] = clampf(cr + (sr / sw - cr) * blend, 0.0f, 255.0f);
                    rgb[idx + 1] = clampf(cg + (sg / sw - cg) * blend, 0.0f, 255.0f);
                    rgb[idx + 2] = clampf(cb + (sb / sw - cb) * blend, 0.0f, 255.0f);
                }
            }
        }
    });
}

/**
 * Single-pass noise-cored unsharp mask with strict bright-halo cap.
 * Prevents dot-matrix numbers and paper fibers from sparkling/glittering.
 */
inline void applyGentleUnsharpMask(
    std::vector<float>& rgb,
    int w,
    int h,
    float amount,
    float coring,
    float maxBrightHalo = 7.0f,
    float maxDarkBoost = 18.0f
) {
    if (amount <= 0.02f || w < 8 || h < 8) return;
    std::vector<float> src = rgb;

    forRows(h, [&](int yStart, int yEnd) {
        int ys = std::max(1, yStart);
        int ye = std::min(h - 1, yEnd);
        for (int y = ys; y < ye; ++y) {
            int rPrev = (y - 1) * w;
            int rCur = y * w;
            int rNext = (y + 1) * w;
            for (int x = 1; x < w - 1; ++x) {
                int iC = (rCur + x) * 3;
                int iU = (rPrev + x) * 3;
                int iD = (rNext + x) * 3;
                int iL = iC - 3;
                int iR = iC + 3;
                int iUL = (rPrev + x - 1) * 3;
                int iUR = (rPrev + x + 1) * 3;
                int iDL = (rNext + x - 1) * 3;
                int iDR = (rNext + x + 1) * 3;

                float cr = src[iC], cg = src[iC + 1], cb = src[iC + 2];
                float br = (4.0f * cr + 2.0f * (src[iU] + src[iD] + src[iL] + src[iR]) +
                    src[iUL] + src[iUR] + src[iDL] + src[iDR]) * 0.0625f;
                float bg = (4.0f * cg + 2.0f * (src[iU + 1] + src[iD + 1] + src[iL + 1] + src[iR + 1]) +
                    src[iUL + 1] + src[iUR + 1] + src[iDL + 1] + src[iDR + 1]) * 0.0625f;
                float bb = (4.0f * cb + 2.0f * (src[iU + 2] + src[iD + 2] + src[iL + 2] + src[iR + 2]) +
                    src[iUL + 2] + src[iUR + 2] + src[iDL + 2] + src[iDR + 2]) * 0.0625f;

                float detL = 0.299f * (cr - br) + 0.587f * (cg - bg) + 0.114f * (cb - bb);
                float absDet = std::fabs(detL);
                if (absDet <= coring) continue;

                float cored = (detL > 0.0f) ? (absDet - coring) : -(absDet - coring);
                float delta = clampf(cored * amount, -maxDarkBoost, maxBrightHalo);
                rgb[iC] = clampf(cr + delta, 0.0f, 255.0f);
                rgb[iC + 1] = clampf(cg + delta, 0.0f, 255.0f);
                rgb[iC + 2] = clampf(cb + delta, 0.0f, 255.0f);
            }
        }
    });
}

inline void applyBasicTone(std::vector<float>& rgb, int w, int h, float brightShift, float contrastMul) {
    forRows(h, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            int row = y * w;
            for (int x = 0; x < w; ++x) {
                int i = (row + x) * 3;
                rgb[i] = clampf((rgb[i] - 127.5f) * contrastMul + 127.5f + brightShift, 0.0f, 255.0f);
                rgb[i + 1] = clampf((rgb[i + 1] - 127.5f) * contrastMul + 127.5f + brightShift, 0.0f, 255.0f);
                rgb[i + 2] = clampf((rgb[i + 2] - 127.5f) * contrastMul + 127.5f + brightShift, 0.0f, 255.0f);
            }
        }
    });
}

inline void applyIlluminationLeveledColor(
    std::vector<float>& rgb,
    int width,
    int height,
    const IlluminationField& illum,
    float wbStrength,
    float paperLift,
    float inkBlackPoint,
    float curveStrength,
    float saturationBoost,
    bool monochrome,
    float brightShift,
    float contrastMul
) {
    const int gw = illum.gw;
    const int gh = illum.gh;
    const float xScale = (width > 1) ? static_cast<float>(gw - 1) / (width - 1) : 0.0f;
    const float yScale = (height > 1) ? static_cast<float>(gh - 1) / (height - 1) : 0.0f;

    const float gR = 1.0f + (illum.castR - 1.0f) * wbStrength;
    const float gG = 1.0f + (illum.castG - 1.0f) * wbStrength;
    const float gB = 1.0f + (illum.castB - 1.0f) * wbStrength;

    std::vector<int> x0Arr(width), x1Arr(width);
    std::vector<float> txArr(width);
    for (int x = 0; x < width; ++x) {
        float fx = x * xScale;
        int x0 = std::max(0, std::min(gw - 1, static_cast<int>(fx)));
        x0Arr[x] = x0;
        x1Arr[x] = std::min(gw - 1, x0 + 1);
        txArr[x] = fx - x0;
    }

    const float invSpan = 1.0f / std::max(0.30f, 1.0f - inkBlackPoint);
    const float liftStart = paperLift * 255.0f;
    const float liftDenom = std::max(12.0f, 255.0f - liftStart);

    forRows(height, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            float fy = y * yScale;
            int y0 = std::max(0, std::min(gh - 1, static_cast<int>(fy)));
            int y1 = std::min(gh - 1, y0 + 1);
            float ty = fy - y0;
            float ity = 1.0f - ty;
            int row = y * width;
            int b0 = y0 * gw;
            int b1 = y1 * gw;
            for (int x = 0; x < width; ++x) {
                int x0 = x0Arr[x], x1 = x1Arr[x];
                float tx = txArr[x], itx = 1.0f - tx;
                float bgL = std::max(
                    82.0f,
                    illum.luma[b0 + x0] * itx * ity + illum.luma[b0 + x1] * tx * ity +
                        illum.luma[b1 + x0] * itx * ty + illum.luma[b1 + x1] * tx * ty
                );

                int i = (row + x) * 3;
                float gain = clampf(252.0f / bgL, 0.88f, 2.35f);
                float r = clampf(rgb[i] * gain * gR, 0.0f, 255.0f);
                float g = clampf(rgb[i + 1] * gain * gG, 0.0f, 255.0f);
                float b = clampf(rgb[i + 2] * gain * gB, 0.0f, 255.0f);

                if (monochrome) {
                    float m = 0.299f * r + 0.587f * g + 0.114f * b;
                    r = g = b = m;
                }

                float normL = (0.299f * r + 0.587f * g + 0.114f * b) / 255.0f;
                float stretched = clampf((normL - inkBlackPoint) * invSpan, 0.0f, 1.0f);
                float sCurve = stretched * stretched * (3.0f - 2.0f * stretched);
                float targetL = stretched * (1.0f - curveStrength) + sCurve * curveStrength;
                float lumaScale = (normL > 0.02f) ? (targetL / normL) : 0.0f;

                r = clampf(r * lumaScale, 0.0f, 255.0f);
                g = clampf(g * lumaScale, 0.0f, 255.0f);
                b = clampf(b * lumaScale, 0.0f, 255.0f);

                float maxC = std::max(r, std::max(g, b));
                float minC = std::min(r, std::min(g, b));
                float chroma = maxC - minC;

                if (!monochrome && std::fabs(saturationBoost - 1.0f) > 0.01f && chroma > 14.0f) {
                    float satMask = clampf((chroma - 14.0f) / 24.0f, 0.0f, 1.0f);
                    float sat = 1.0f + (saturationBoost - 1.0f) * satMask;
                    float ml = 0.299f * r + 0.587f * g + 0.114f * b;
                    r = clampf(ml + (r - ml) * sat, 0.0f, 255.0f);
                    g = clampf(ml + (g - ml) * sat, 0.0f, 255.0f);
                    b = clampf(ml + (b - ml) * sat, 0.0f, 255.0f);
                }

                float postLuma = 0.299f * r + 0.587f * g + 0.114f * b;
                if (postLuma > liftStart && chroma < 16.0f) {
                    float tL = clampf((postLuma - liftStart) / liftDenom, 0.0f, 1.0f);
                    float tC = clampf((16.0f - chroma) / 10.0f, 0.0f, 1.0f);
                    float w = tL * tL * (3.0f - 2.0f * tL) * tC;
                    r += (255.0f - r) * w;
                    g += (255.0f - g) * w;
                    b += (255.0f - b) * w;
                }

                if (std::fabs(contrastMul - 1.0f) > 0.01f || std::fabs(brightShift) > 0.5f) {
                    r = (r - 127.5f) * contrastMul + 127.5f + brightShift;
                    g = (g - 127.5f) * contrastMul + 127.5f + brightShift;
                    b = (b - 127.5f) * contrastMul + 127.5f + brightShift;
                }

                rgb[i] = clampf(r, 0.0f, 255.0f);
                rgb[i + 1] = clampf(g, 0.0f, 255.0f);
                rgb[i + 2] = clampf(b, 0.0f, 255.0f);
            }
        }
    });
}

inline void levelLuminanceToGray(
    const std::vector<float>& rgb,
    int w,
    int h,
    const IlluminationField& illum,
    std::vector<uint8_t>& outLuma
) {
    outLuma.resize(static_cast<size_t>(w) * static_cast<size_t>(h));
    const int gw = illum.gw;
    const int gh = illum.gh;
    const float xScale = (w > 1) ? static_cast<float>(gw - 1) / (w - 1) : 0.0f;
    const float yScale = (h > 1) ? static_cast<float>(gh - 1) / (h - 1) : 0.0f;

    forRows(h, [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            float fy = y * yScale;
            int y0 = std::max(0, std::min(gh - 1, static_cast<int>(fy)));
            int y1 = std::min(gh - 1, y0 + 1);
            float ty = fy - y0;
            float ity = 1.0f - ty;
            int row = y * w;
            for (int x = 0; x < w; ++x) {
                float fx = x * xScale;
                int x0 = std::max(0, std::min(gw - 1, static_cast<int>(fx)));
                int x1 = std::min(gw - 1, x0 + 1);
                float tx = fx - x0;
                float itx = 1.0f - tx;
                float bgL = std::max(
                    80.0f,
                    illum.luma[y0 * gw + x0] * itx * ity + illum.luma[y0 * gw + x1] * tx * ity +
                        illum.luma[y1 * gw + x0] * itx * ty + illum.luma[y1 * gw + x1] * tx * ty
                );
                int i = (row + x) * 3;
                float l = 0.299f * rgb[i] + 0.587f * rgb[i + 1] + 0.114f * rgb[i + 2];
                outLuma[row + x] = clampByte((l / bgL) * 250.0f);
            }
        }
    });
}

inline void applySauvolaMonochrome(
    std::vector<float>& rgb,
    const std::vector<uint8_t>& srcLuma,
    int w,
    int h,
    float k,
    bool ecoMode,
    float bias
) {
    const int radius = std::max(11, std::min(w, h) / 48);
    const float inkVal = ecoMode ? 68.0f : 14.0f;

    std::vector<int64_t> colSum(w, 0);
    std::vector<int64_t> colSumSq(w, 0);
    for (int y = 0; y <= std::min(h - 1, radius); ++y) {
        int row = y * w;
        for (int x = 0; x < w; ++x) {
            int64_t v = srcLuma[row + x];
            colSum[x] += v;
            colSumSq[x] += v * v;
        }
    }

    for (int y = 0; y < h; ++y) {
        if (y > 0) {
            int addY = y + radius;
            if (addY < h) {
                int row = addY * w;
                for (int x = 0; x < w; ++x) {
                    int64_t v = srcLuma[row + x];
                    colSum[x] += v;
                    colSumSq[x] += v * v;
                }
            }
            int remY = y - radius - 1;
            if (remY >= 0) {
                int row = remY * w;
                for (int x = 0; x < w; ++x) {
                    int64_t v = srcLuma[row + x];
                    colSum[x] -= v;
                    colSumSq[x] -= v * v;
                }
            }
        }
        int64_t yCnt = std::min(h - 1, y + radius) - std::max(0, y - radius) + 1;
        int64_t winSum = 0, winSq = 0;
        for (int x = 0; x <= std::min(w - 1, radius); ++x) {
            winSum += colSum[x];
            winSq += colSumSq[x];
        }
        int row = y * w;
        for (int x = 0; x < w; ++x) {
            if (x > 0) {
                int ax = x + radius;
                if (ax < w) { winSum += colSum[ax]; winSq += colSumSq[ax]; }
                int rx = x - radius - 1;
                if (rx >= 0) { winSum -= colSum[rx]; winSq -= colSumSq[rx]; }
            }
            int64_t xCnt = std::min(w - 1, x + radius) - std::max(0, x - radius) + 1;
            float area = static_cast<float>(std::max<int64_t>(1, xCnt * yCnt));
            float mean = static_cast<float>(winSum) / area;
            float var = std::max(0.0f, static_cast<float>(winSq) / area - mean * mean);
            float stdDev = std::sqrt(var);
            float thresh = std::min(mean * (1.0f + k * ((stdDev / 128.0f) - 1.0f)), mean - 10.0f) + bias;
            float l = static_cast<float>(srcLuma[row + x]);
            float t = clampf((thresh - l + 4.0f) / 11.0f, 0.0f, 1.0f);
            float s = t * t * (3.0f - 2.0f * t);
            float out = clampf(255.0f - (255.0f - inkVal) * s, 0.0f, 255.0f);
            int i = (row + x) * 3;
            rgb[i] = out; rgb[i + 1] = out; rgb[i + 2] = out;
        }
    }
}

inline void removeIsolatedSpecks(std::vector<float>& rgb, int w, int h) {
    if (w < 20 || h < 20) return;
    const int r = 4;
    std::vector<float> copy = rgb;
    for (int y = r; y < h - r; ++y) {
        for (int x = r; x < w - r; ++x) {
            if (copy[(y * w + x) * 3] >= 230.0f) continue;
            bool cleanRing = true;
            for (int dx = -r; dx <= r; ++dx) {
                if (copy[((y - r) * w + (x + dx)) * 3] < 235.0f ||
                    copy[((y + r) * w + (x + dx)) * 3] < 235.0f) {
                    cleanRing = false; break;
                }
            }
            if (!cleanRing) continue;
            for (int dy = -r + 1; dy < r; ++dy) {
                if (copy[((y + dy) * w + (x - r)) * 3] < 235.0f ||
                    copy[((y + dy) * w + (x + r)) * 3] < 235.0f) {
                    cleanRing = false; break;
                }
            }
            if (cleanRing) {
                int dark = 0;
                for (int dy = -r + 1; dy < r; ++dy) {
                    for (int dx = -r + 1; dx < r; ++dx) {
                        if (copy[((y + dy) * w + (x + dx)) * 3] < 230.0f) dark++;
                    }
                }
                if (dark <= 10) {
                    int i = (y * w + x) * 3;
                    rgb[i] = rgb[i + 1] = rgb[i + 2] = 255.0f;
                }
            }
        }
    }
}

/**
 * Rebuilt uniform document filter pipeline (1:1 parity with DocFilterPipeline.kt).
 */
inline void applyFilterPipeline(
    std::vector<float>& rgb,
    int width,
    int height,
    int filterCode,
    float brightness,
    float contrast,
    float sharpness
) {
    if (width < 8 || height < 8) return;

    const float brightShift = clampf(brightness * 1.30f, -60.0f, 60.0f);
    const float contrastMul = clampf(1.0f + contrast / 95.0f, 0.45f, 1.90f);
    const float normSharp = clampf(sharpness / 100.0f, 0.0f, 1.0f);

    if (filterCode == 0) {
        if (std::fabs(brightShift) > 0.5f || std::fabs(contrastMul - 1.0f) > 0.01f) {
            applyBasicTone(rgb, width, height, brightShift, contrastMul);
        }
        if (normSharp > 0.08f) {
            float sigma = estimateNoiseSigmaRGB(rgb, width, height);
            applyGentleUnsharpMask(rgb, width, height, normSharp * 0.25f, std::max(3.5f, sigma * 1.4f), 6.0f, 16.0f);
        }
        return;
    }

    const float noiseSigma = estimateNoiseSigmaRGB(rgb, width, height);
    if (noiseSigma >= 2.0f && filterCode != 2 && filterCode != 4) {
        denoiseFlatPaperOnly(rgb, width, height, noiseSigma);
    }

    const IlluminationField illum = estimateIlluminationField(rgb, width, height);

    switch (filterCode) {
        case 5: // PRINTER PRO (Rebuilt)
            applyIlluminationLeveledColor(rgb, width, height, illum, 0.34f, 0.87f, 0.07f, 0.42f, 1.06f, false, brightShift, contrastMul);
            applyGentleUnsharpMask(rgb, width, height, 0.14f + normSharp * 0.22f, std::max(4.2f, noiseSigma * 1.55f), 7.0f, 18.0f);
            break;
        case 1: // MAGIC COLOR
            applyIlluminationLeveledColor(rgb, width, height, illum, 0.38f, 0.88f, 0.05f, 0.36f, 1.15f, false, brightShift, contrastMul);
            applyGentleUnsharpMask(rgb, width, height, 0.12f + normSharp * 0.20f, std::max(4.2f, noiseSigma * 1.55f), 7.0f, 16.0f);
            break;
        case 3: // GRAYSCALE
            applyIlluminationLeveledColor(rgb, width, height, illum, 0.0f, 0.87f, 0.08f, 0.40f, 0.0f, true, brightShift, contrastMul);
            applyGentleUnsharpMask(rgb, width, height, 0.12f + normSharp * 0.20f, std::max(3.8f, noiseSigma * 1.45f), 6.0f, 16.0f);
            break;
        case 6: // OCR NATURAL
            applyIlluminationLeveledColor(rgb, width, height, illum, 0.20f, 0.90f, 0.06f, 0.32f, 0.0f, true, 0.0f, 1.05f);
            applyGentleUnsharpMask(rgb, width, height, 0.16f, std::max(3.5f, noiseSigma * 1.35f), 6.0f, 16.0f);
            break;
        case 2: { // B&W CRISP
            std::vector<uint8_t> luma;
            levelLuminanceToGray(rgb, width, height, illum, luma);
            float k = clampf(0.20f - contrast / 230.0f, 0.08f, 0.34f);
            applySauvolaMonochrome(rgb, luma, width, height, k, false, -brightShift * 0.42f);
            removeIsolatedSpecks(rgb, width, height);
            break;
        }
        case 4: { // INK SAVER (ECO)
            std::vector<uint8_t> luma;
            levelLuminanceToGray(rgb, width, height, illum, luma);
            float k = clampf(0.18f - contrast / 245.0f, 0.08f, 0.32f);
            applySauvolaMonochrome(rgb, luma, width, height, k, true, -brightShift * 0.38f);
            removeIsolatedSpecks(rgb, width, height);
            break;
        }
        default:
            break;
    }
}

/** Gentle noise-cored enhancement for pre-cropped bitmaps (zero glitter halos). */
inline void enhanceCapturedBitmap(std::vector<float>& rgb, int w, int h, float sharpness) {
    if (w < 8 || h < 8) return;
    float sigma = estimateNoiseSigmaRGB(rgb, w, h);
    if (sigma >= 2.0f) {
        denoiseFlatPaperOnly(rgb, w, h, sigma);
    }
    float normSharp = clampf(sharpness / 100.0f, 0.0f, 1.0f);
    applyGentleUnsharpMask(rgb, w, h, 0.08f + normSharp * 0.26f, std::max(3.8f, sigma * 1.45f), 6.0f, 16.0f);
}

} // namespace docengine
