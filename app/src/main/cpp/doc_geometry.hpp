#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace docengine {

struct Pt2 {
    float x = 0.0f;
    float y = 0.0f;
};

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline uint8_t clampByte(float v) {
    int iv = static_cast<int>(v + 0.5f);
    return static_cast<uint8_t>(std::max(0, std::min(255, iv)));
}

struct NormalCurveEdge {
    bool active = false;
    float ax = 0.0f, ay = 0.0f;
    float vx = 0.0f, vy = 0.0f;
    float nx = 0.0f, ny = 0.0f;
    float invLenSq = 1.0f;
    std::vector<float> sKnots;
    std::vector<float> dKnots;
    std::vector<float> slopes;
    std::vector<uint8_t> isLinearSeg;
};

inline void computePchipSlopes(
    const std::vector<float>& h,
    const std::vector<float>& delta,
    int segCount,
    std::vector<float>& slopes
) {
    int n = segCount + 1;
    slopes.assign(n, 0.0f);
    if (segCount <= 0) return;
    if (segCount == 1) {
        slopes[0] = delta[0];
        slopes[1] = delta[0];
        return;
    }
    for (int i = 1; i < n - 1; ++i) {
        float dPrev = delta[i - 1];
        float dNext = delta[i];
        if (dPrev * dNext > 0.0f) {
            float w1 = 2.0f * h[i] + h[i - 1];
            float w2 = h[i] + 2.0f * h[i - 1];
            float denom = w1 / dPrev + w2 / dNext;
            slopes[i] = (std::fabs(denom) > 1e-6f) ? ((w1 + w2) / denom) : 0.0f;
        } else {
            slopes[i] = 0.0f;
        }
    }
    float d0 = ((2.0f * h[0] + h[1]) * delta[0] - h[0] * delta[1]) / std::max(1e-5f, h[0] + h[1]);
    if (d0 * delta[0] <= 0.0f) d0 = 0.0f;
    else if (std::fabs(d0) > 3.0f * std::fabs(delta[0])) d0 = 3.0f * delta[0];
    slopes[0] = d0;

    int last = segCount - 1;
    float dn = ((2.0f * h[last] + h[last - 1]) * delta[last] - h[last] * delta[last - 1]) /
        std::max(1e-5f, h[last] + h[last - 1]);
    if (dn * delta[last] <= 0.0f) dn = 0.0f;
    else if (std::fabs(dn) > 3.0f * std::fabs(delta[last])) dn = 3.0f * delta[last];
    slopes[n - 1] = dn;
}

inline NormalCurveEdge buildNormalCurveEdge(
    const std::vector<Pt2>& ctrl,
    const std::vector<int>& segModes
) {
    NormalCurveEdge edge;
    if (ctrl.size() <= 2) return edge;
    edge.ax = ctrl.front().x;
    edge.ay = ctrl.front().y;
    edge.vx = ctrl.back().x - edge.ax;
    edge.vy = ctrl.back().y - edge.ay;
    float lenSq = edge.vx * edge.vx + edge.vy * edge.vy;
    float len = std::sqrt(lenSq);
    if (len < 1e-4f) return edge;
    edge.invLenSq = 1.0f / lenSq;
    edge.nx = -edge.vy / len;
    edge.ny = edge.vx / len;

    struct Knot {
        float s;
        float d;
        int segModeAfter;
    };

    auto modeAt = [&](size_t idx) -> int {
        if (idx < segModes.size()) {
            int m = segModes[idx];
            if (m == 1 || m == 2) return m;
        }
        return 0;
    };

    std::vector<Knot> raw;
    raw.reserve(ctrl.size());
    raw.push_back({0.0f, 0.0f, modeAt(0)});
    float maxAbsD = 0.0f;
    for (size_t i = 1; i + 1 < ctrl.size(); ++i) {
        float dx = ctrl[i].x - edge.ax;
        float dy = ctrl[i].y - edge.ay;
        float s = clampf((dx * edge.vx + dy * edge.vy) * edge.invLenSq, 0.01f, 0.99f);
        float d = dx * edge.nx + dy * edge.ny;
        if (std::fabs(d) > maxAbsD) maxAbsD = std::fabs(d);
        raw.push_back({s, d, modeAt(i)});
    }
    raw.push_back({1.0f, 0.0f, 0});
    if (maxAbsD < 0.0015f) return edge;

    std::sort(raw.begin(), raw.end(), [](const Knot& a, const Knot& b) {
        return a.s < b.s;
    });

    std::vector<int> modes;
    for (const auto& k : raw) {
        if (!edge.sKnots.empty() && std::fabs(k.s - edge.sKnots.back()) < 0.008f) {
            if (std::fabs(k.d) > std::fabs(edge.dKnots.back())) {
                edge.dKnots.back() = k.d;
            }
            if (k.segModeAfter != 0) modes.back() = k.segModeAfter;
        } else {
            edge.sKnots.push_back(k.s);
            edge.dKnots.push_back(k.d);
            modes.push_back(k.segModeAfter);
        }
    }
    if (edge.sKnots.size() <= 2) return edge;
    edge.sKnots.front() = 0.0f;
    edge.dKnots.front() = 0.0f;
    edge.sKnots.back() = 1.0f;
    edge.dKnots.back() = 0.0f;

    int n = static_cast<int>(edge.sKnots.size());
    int segCount = n - 1;
    std::vector<float> h(segCount), delta(segCount);
    edge.isLinearSeg.assign(segCount, 0);
    for (int i = 0; i < segCount; ++i) {
        h[i] = std::max(1e-4f, edge.sKnots[i + 1] - edge.sKnots[i]);
        delta[i] = (edge.dKnots[i + 1] - edge.dKnots[i]) / h[i];
    }
    for (int i = 0; i < segCount; ++i) {
        int mode = (i < static_cast<int>(modes.size())) ? modes[i] : 0;
        if (mode == 1) {
            edge.isLinearSeg[i] = 1;
        } else if (mode == 2) {
            edge.isLinearSeg[i] = 0;
        } else {
            bool flat = std::fabs(edge.dKnots[i]) < 0.0018f && std::fabs(edge.dKnots[i + 1]) < 0.0018f;
            float minAdj = 1.0f;
            if (i > 0) minAdj = std::min(minAdj, h[i - 1]);
            if (i + 1 < segCount) minAdj = std::min(minAdj, h[i + 1]);
            bool longStraight = (n >= 4) && (h[i] >= 0.36f || (h[i] >= 0.26f && h[i] >= 2.15f * minAdj));
            edge.isLinearSeg[i] = (flat || longStraight) ? 1 : 0;
        }
    }

    computePchipSlopes(h, delta, segCount, edge.slopes);
    edge.active = true;
    return edge;
}

inline Pt2 evalNormalEdgeDelta(const NormalCurveEdge& e, float qx, float qy) {
    if (!e.active) return {0.0f, 0.0f};
    float s = clampf(((qx - e.ax) * e.vx + (qy - e.ay) * e.vy) * e.invLenSq, 0.0f, 1.0f);
    int n = static_cast<int>(e.sKnots.size());
    int seg = 0;
    while (seg < n - 2 && s > e.sKnots[seg + 1]) ++seg;
    float span = std::max(1e-4f, e.sKnots[seg + 1] - e.sKnots[seg]);
    float u = clampf((s - e.sKnots[seg]) / span, 0.0f, 1.0f);

    float d;
    if (e.isLinearSeg[seg]) {
        d = e.dKnots[seg] + (e.dKnots[seg + 1] - e.dKnots[seg]) * u;
    } else {
        float u2 = u * u;
        float u3 = u2 * u;
        d = (2.0f * u3 - 3.0f * u2 + 1.0f) * e.dKnots[seg] +
            (u3 - 2.0f * u2 + u) * span * e.slopes[seg] +
            (-2.0f * u3 + 3.0f * u2) * e.dKnots[seg + 1] +
            (u3 - u2) * span * e.slopes[seg + 1];
    }
    return {e.nx * d, e.ny * d};
}

inline bool computeUnitSquareHomography(const Pt2 corners[4], double H[9]) {
    double x0 = corners[0].x, y0 = corners[0].y;
    double x1 = corners[1].x, y1 = corners[1].y;
    double x2 = corners[2].x, y2 = corners[2].y;
    double x3 = corners[3].x, y3 = corners[3].y;

    double dx1 = x1 - x2;
    double dx2 = x3 - x2;
    double dx3 = x0 - x1 + x2 - x3;
    double dy1 = y1 - y2;
    double dy2 = y3 - y2;
    double dy3 = y0 - y1 + y2 - y3;

    double det = dx1 * dy2 - dx2 * dy1;
    if (std::fabs(det) < 1e-8) return false;

    double g = (dx3 * dy2 - dx2 * dy3) / det;
    double h = (dx1 * dy3 - dx3 * dy1) / det;

    H[0] = x1 - x0 + g * x1;
    H[1] = x3 - x0 + h * x3;
    H[2] = x0;
    H[3] = y1 - y0 + g * y1;
    H[4] = y3 - y0 + h * y3;
    H[5] = y0;
    H[6] = g;
    H[7] = h;
    H[8] = 1.0;
    return true;
}

inline Pt2 applyHomography(const double H[9], double u, double v) {
    double denom = H[6] * u + H[7] * v + 1.0;
    double invD = (std::fabs(denom) < 1e-6) ? 1e6 : (1.0 / denom);
    return {
        static_cast<float>((H[0] * u + H[1] * v + H[2]) * invD),
        static_cast<float>((H[3] * u + H[4] * v + H[5]) * invD)
    };
}

inline float cubicWeight(float t) {
    float a = std::fabs(t);
    if (a < 1.0f) return (1.5f * a - 2.5f) * a * a + 1.0f;
    if (a < 2.0f) return ((-0.5f * a + 2.5f) * a - 4.0f) * a + 2.0f;
    return 0.0f;
}

/**
 * Anti-ringing 4x4 Catmull-Rom bicubic sampling for RGBA8888 buffers.
 * Clamps overshoot strictly to the local 2x2 texel envelope to eliminate edge halos/glitter.
 */
inline void sampleBicubicAntiRingRGB(
    const uint8_t* srcBytes,
    int sw,
    int sh,
    int stride,
    float fx,
    float fy,
    float& outR,
    float& outG,
    float& outB
) {
    int ix = static_cast<int>(std::floor(fx));
    int iy = static_cast<int>(std::floor(fy));
    float tx = fx - ix;
    float ty = fy - iy;

    float wx[4] = {
        cubicWeight(tx + 1.0f),
        cubicWeight(tx),
        cubicWeight(tx - 1.0f),
        cubicWeight(tx - 2.0f)
    };
    float wy[4] = {
        cubicWeight(ty + 1.0f),
        cubicWeight(ty),
        cubicWeight(ty - 1.0f),
        cubicWeight(ty - 2.0f)
    };

    float r = 0.0f, g = 0.0f, b = 0.0f;
    float minR = 255.0f, maxR = 0.0f;
    float minG = 255.0f, maxG = 0.0f;
    float minB = 255.0f, maxB = 0.0f;

    for (int j = 0; j < 4; ++j) {
        int py = std::max(0, std::min(sh - 1, iy + j - 1));
        const uint8_t* row = srcBytes + py * stride;
        float rr = 0.0f, gg = 0.0f, bb = 0.0f;
        for (int i = 0; i < 4; ++i) {
            int px = std::max(0, std::min(sw - 1, ix + i - 1));
            const uint8_t* p = row + px * 4;
            float cr = static_cast<float>(p[0]);
            float cg = static_cast<float>(p[1]);
            float cb = static_cast<float>(p[2]);
            if ((j == 1 || j == 2) && (i == 1 || i == 2)) {
                minR = std::min(minR, cr); maxR = std::max(maxR, cr);
                minG = std::min(minG, cg); maxG = std::max(maxG, cg);
                minB = std::min(minB, cb); maxB = std::max(maxB, cb);
            }
            rr += cr * wx[i];
            gg += cg * wx[i];
            bb += cb * wx[i];
        }
        r += rr * wy[j];
        g += gg * wy[j];
        b += bb * wy[j];
    }

    outR = clampf(clampf(r, minR, maxR), 0.0f, 255.0f);
    outG = clampf(clampf(g, minG, maxG), 0.0f, 255.0f);
    outB = clampf(clampf(b, minB, maxB), 0.0f, 255.0f);
}

inline void sampleBilinearRGB(
    const uint8_t* srcBytes,
    int sw,
    int sh,
    int stride,
    float fx,
    float fy,
    float& outR,
    float& outG,
    float& outB
) {
    float x = clampf(fx, 0.0f, static_cast<float>(sw - 1));
    float y = clampf(fy, 0.0f, static_cast<float>(sh - 1));
    int x0 = static_cast<int>(x);
    int y0 = static_cast<int>(y);
    int x1 = std::min(sw - 1, x0 + 1);
    int y1 = std::min(sh - 1, y0 + 1);
    float tx = x - x0;
    float ty = y - y0;
    float itx = 1.0f - tx;
    float ity = 1.0f - ty;
    float w00 = itx * ity, w10 = tx * ity, w01 = itx * ty, w11 = tx * ty;

    const uint8_t* p00 = srcBytes + y0 * stride + x0 * 4;
    const uint8_t* p10 = srcBytes + y0 * stride + x1 * 4;
    const uint8_t* p01 = srcBytes + y1 * stride + x0 * 4;
    const uint8_t* p11 = srcBytes + y1 * stride + x1 * 4;

    outR = clampf(p00[0] * w00 + p10[0] * w10 + p01[0] * w01 + p11[0] * w11, 0.0f, 255.0f);
    outG = clampf(p00[1] * w00 + p10[1] * w10 + p01[1] * w01 + p11[1] * w11, 0.0f, 255.0f);
    outB = clampf(p00[2] * w00 + p10[2] * w10 + p01[2] * w01 + p11[2] * w11, 0.0f, 255.0f);
}

} // namespace docengine
