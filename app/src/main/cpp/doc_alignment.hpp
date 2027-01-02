#pragma once

#include "doc_geometry.hpp"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace docengine {

struct AlignmentResult {
    float deskewDeg = 0.0f;
    bool active = false;
};

/**
 * Ultra-conservative, zero-over-rotation document alignment estimator (1:1 parity with DocAlignment.kt).
 * - Original (filterCode == 0) always stays 0°.
 * - Auto-deskew is strictly capped at ±2.5°.
 * - Top and bottom halves must independently agree on sign & angle within 0.65° with >= 1.35x gain.
 * - Vertical borders veto any rotation that fails to sharpen them by >= 1.15x.
 * - External OCR skew hints are intentionally never applied blindly.
 */
inline float estimateStrictMicroSkewDeg(const std::vector<float>& luma, int w, int h) {
    if (w < 64 || h < 64 || static_cast<int>(luma.size()) < w * h) return 0.0f;

    const int iw = w + 1;
    std::vector<double> integ(static_cast<size_t>(iw) * static_cast<size_t>(h + 1), 0.0);
    for (int y = 0; y < h; ++y) {
        double rSum = 0.0;
        const int rOff = y * w;
        const int cur = (y + 1) * iw;
        const int prev = y * iw;
        for (int x = 0; x < w; ++x) {
            rSum += luma[rOff + x];
            integ[cur + x + 1] = integ[prev + x + 1] + rSum;
        }
    }

    const int rad = std::max(4, std::min(w, h) / 28);
    const int xLo = static_cast<int>(w * 0.08f);
    const int xHi = static_cast<int>(w * 0.92f);
    const int yLo = static_cast<int>(h * 0.08f);
    const int yHi = static_cast<int>(h * 0.92f);
    const float cx = w * 0.5f;
    const float cy = h * 0.5f;

    std::vector<Pt2> topPts, botPts, vertPts;
    topPts.reserve(1024);
    botPts.reserve(1024);
    vertPts.reserve(512);

    for (int y = yLo; y < yHi; ++y) {
        const int ya = std::max(0, y - rad);
        const int yb = std::min(h - 1, y + rad);
        const int rOff = y * w;
        for (int x = xLo; x < xHi; ++x) {
            const int xa = std::max(0, x - rad);
            const int xb = std::min(w - 1, x + rad);
            const double area = static_cast<double>((xb - xa + 1) * (yb - ya + 1));
            const double sum = integ[(yb + 1) * iw + (xb + 1)] - integ[ya * iw + (xb + 1)] -
                integ[(yb + 1) * iw + xa] + integ[ya * iw + xa];
            const float mean = static_cast<float>(sum / std::max(1.0, area));
            if (mean - luma[rOff + x] < 14.0f) continue;

            const float gx = std::fabs(luma[rOff + x + 1] - luma[rOff + x - 1]);
            const float gy = std::fabs(luma[(y + 1) * w + x] - luma[(y - 1) * w + x]);

            if (gy > 10.0f && gy >= gx * 1.15f) {
                Pt2 pt{static_cast<float>(x) - cx, static_cast<float>(y) - cy};
                if (y < h / 2) topPts.push_back(pt);
                else botPts.push_back(pt);
            } else if (gx > 14.0f && gx >= gy * 1.85f) {
                vertPts.push_back({static_cast<float>(x) - cx, static_cast<float>(y) - cy});
            }
        }
    }

    if (topPts.size() < 120 || botPts.size() < 120) return 0.0f;

    std::vector<int> hist(std::max(w, h), 0);
    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;

    auto scoreHorizontal = [&](const std::vector<Pt2>& pts, float deg) -> double {
        float r = deg * kDegToRad;
        float s = std::sin(r), c = std::cos(r);
        std::fill(hist.begin(), hist.begin() + h, 0);
        for (const auto& p : pts) {
            int ry = static_cast<int>(p.x * s + p.y * c + cy + 0.5f);
            if (ry >= 0 && ry < h) hist[ry]++;
        }
        double e = 0.0;
        for (int y = 1; y < h; ++y) {
            double d = static_cast<double>(hist[y] - hist[y - 1]);
            e += d * d;
        }
        return e;
    };

    auto scoreVertical = [&](float deg) -> double {
        float r = deg * kDegToRad;
        float s = std::sin(r), c = std::cos(r);
        std::fill(hist.begin(), hist.begin() + w, 0);
        for (const auto& p : vertPts) {
            int rx = static_cast<int>(p.x * c - p.y * s + cx + 0.5f);
            if (rx >= 0 && rx < w) hist[rx]++;
        }
        double e = 0.0;
        for (int x = 1; x < w; ++x) {
            double d = static_cast<double>(hist[x] - hist[x - 1]);
            e += d * d;
        }
        return e;
    };

    auto bestAngleFor = [&](const std::vector<Pt2>& pts, float& outDeg, double& outGain) {
        double zeroE = scoreHorizontal(pts, 0.0f);
        float bestA = 0.0f;
        double bestE = zeroE;
        for (float deg = -2.5f; deg <= 2.51f; deg += 0.25f) {
            double e = scoreHorizontal(pts, deg);
            if (e > bestE) {
                bestE = e;
                bestA = deg;
            }
        }
        outDeg = bestA;
        outGain = (zeroE > 1.0) ? (bestE / zeroE) : 1.0;
    };

    float topDeg = 0.0f, botDeg = 0.0f;
    double topGain = 1.0, botGain = 1.0;
    bestAngleFor(topPts, topDeg, topGain);
    bestAngleFor(botPts, botDeg, botGain);

    if (std::fabs(topDeg) < 0.85f || std::fabs(botDeg) < 0.85f) return 0.0f;
    if (topDeg * botDeg <= 0.0f) return 0.0f;
    if (std::fabs(topDeg - botDeg) > 0.65f) return 0.0f;
    if (topGain < 1.35 || botGain < 1.35) return 0.0f;

    float candidate = clampf((topDeg + botDeg) * 0.5f, -2.5f, 2.5f);

    if (vertPts.size() >= 90) {
        double vZero = scoreVertical(0.0f);
        double vCand = scoreVertical(candidate);
        if (vZero > 1.0 && vCand < vZero * 1.15) return 0.0f;
    }

    double topZero = scoreHorizontal(topPts, 0.0f);
    double botZero = scoreHorizontal(botPts, 0.0f);
    float bestFine = candidate;
    double bestFineScore = scoreHorizontal(topPts, candidate) + scoreHorizontal(botPts, candidate);
    for (float d = candidate - 0.25f; d <= candidate + 0.26f; d += 0.05f) {
        double sc = scoreHorizontal(topPts, d) + scoreHorizontal(botPts, d);
        if (sc > bestFineScore) {
            bestFineScore = sc;
            bestFine = d;
        }
    }
    double fineGain = (topZero + botZero > 1.0) ? (bestFineScore / (topZero + botZero)) : 1.0;
    if (fineGain < 1.35 || std::fabs(bestFine) < 0.85f) return 0.0f;
    return clampf(bestFine, -2.5f, 2.5f);
}

inline AlignmentResult resolveDeskew(
    const std::vector<float>* previewLuma,
    int pw,
    int ph,
    int filterCode,
    bool autoAlignEnabled,
    float manualSkewDeg
) {
    if (std::fabs(manualSkewDeg) >= 0.05f) {
        float clamped = clampf(manualSkewDeg, -12.0f, 12.0f);
        return {clamped, std::fabs(clamped) >= 0.15f};
    }
    if (filterCode == 0 || !autoAlignEnabled || previewLuma == nullptr || pw < 64 || ph < 64) {
        return {0.0f, false};
    }
    float autoDeg = estimateStrictMicroSkewDeg(*previewLuma, pw, ph);
    return {autoDeg, std::fabs(autoDeg) >= 0.85f};
}

inline float computeFitScale(float deskewDeg, float aspect) {
    if (std::fabs(deskewDeg) < 0.15f) return 1.0f;
    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;
    float rad = -deskewDeg * kDegToRad;
    float c = std::fabs(std::cos(rad));
    float s = std::fabs(std::sin(rad));
    float fitW = c + s / std::max(0.25f, aspect);
    float fitH = c + s * std::min(4.0f, aspect);
    return clampf(std::max(fitW, fitH), 1.0f, 1.18f);
}

} // namespace docengine
