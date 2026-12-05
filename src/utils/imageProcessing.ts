import type { EdgeMesh, EdgeSide, FilterAdjustments, FilterMode, Point } from '../types/scanner';

let pointUid = 1;
export function nextPointId(prefix = 'pt'): string {
  pointUid += 1;
  return `${prefix}-${Date.now().toString(36)}-${pointUid}`;
}

export function createDefaultMesh(includeMidpoints = true): EdgeMesh {
  const tl: Point = { id: nextPointId('c'), x: 0.1, y: 0.1 };
  const tr: Point = { id: nextPointId('c'), x: 0.9, y: 0.1 };
  const br: Point = { id: nextPointId('c'), x: 0.9, y: 0.9 };
  const bl: Point = { id: nextPointId('c'), x: 0.1, y: 0.9 };

  return {
    corners: [tl, tr, br, bl],
    edges: includeMidpoints
      ? {
          top: [{ id: nextPointId('e'), x: 0.5, y: 0.1 }],
          right: [{ id: nextPointId('e'), x: 0.9, y: 0.5 }],
          bottom: [{ id: nextPointId('e'), x: 0.5, y: 0.9 }],
          left: [{ id: nextPointId('e'), x: 0.1, y: 0.5 }],
        }
      : { top: [], right: [], bottom: [], left: [] },
  };
}

export function countMeshPoints(mesh: EdgeMesh): number {
  return (
    4 +
    mesh.edges.top.length +
    mesh.edges.right.length +
    mesh.edges.bottom.length +
    mesh.edges.left.length
  );
}

/**
 * Loads an image URL/dataUrl into an HTMLImageElement.
 */
export function loadImageElement(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error('Failed to load image'));
    img.src = src;
  });
}

/**
 * Returns a rotated canvas (0, 90, 180, 270) from an image source.
 */
export function createRotatedSourceCanvas(
  img: HTMLImageElement,
  rotation: 0 | 90 | 180 | 270,
  maxDim = 1800
): HTMLCanvasElement {
  const scale = Math.min(1, maxDim / Math.max(img.naturalWidth, img.naturalHeight));
  const w = Math.max(1, Math.round(img.naturalWidth * scale));
  const h = Math.max(1, Math.round(img.naturalHeight * scale));

  const canvas = document.createElement('canvas');
  const swap = rotation === 90 || rotation === 270;
  canvas.width = swap ? h : w;
  canvas.height = swap ? w : h;

  const ctx = canvas.getContext('2d');
  if (!ctx) return canvas;

  ctx.save();
  ctx.translate(canvas.width / 2, canvas.height / 2);
  ctx.rotate((rotation * Math.PI) / 180);
  ctx.drawImage(img, -w / 2, -h / 2, w, h);
  ctx.restore();
  return canvas;
}

/**
 * Fast lightweight document edge detector (mirrors C++ NDK Sobel + bright paper quad detection).
 * Detects document boundary contrast against darker desk/table surfaces and places 4 corners + 4 edge midpoints.
 */
export function detectDocumentEdges(sourceCanvas: HTMLCanvasElement): EdgeMesh {
  const targetMax = 260;
  const scale = Math.min(1, targetMax / Math.max(sourceCanvas.width, sourceCanvas.height));
  const w = Math.max(40, Math.round(sourceCanvas.width * scale));
  const h = Math.max(40, Math.round(sourceCanvas.height * scale));

  const work = document.createElement('canvas');
  work.width = w;
  work.height = h;
  const ctx = work.getContext('2d', { willReadFrequently: true });
  if (!ctx) return createDefaultMesh(true);

  ctx.drawImage(sourceCanvas, 0, 0, w, h);
  const { data } = ctx.getImageData(0, 0, w, h);

  // Convert to grayscale + 3x3 box blur for noise resistance
  const gray = new Float32Array(w * h);
  for (let i = 0; i < w * h; i++) {
    const idx = i * 4;
    gray[i] = 0.299 * data[idx] + 0.587 * data[idx + 1] + 0.114 * data[idx + 2];
  }

  // Estimate background border brightness vs center paper brightness
  let borderSum = 0;
  let borderCount = 0;
  for (let x = 0; x < w; x++) {
    borderSum += gray[x] + gray[(h - 1) * w + x];
    borderCount += 2;
  }
  for (let y = 0; y < h; y++) {
    borderSum += gray[y * w] + gray[y * w + (w - 1)];
    borderCount += 2;
  }
  const borderMean = borderSum / Math.max(1, borderCount);

  let centerSum = 0;
  let centerCount = 0;
  for (let y = Math.floor(h * 0.3); y < Math.floor(h * 0.7); y++) {
    for (let x = Math.floor(w * 0.3); x < Math.floor(w * 0.7); x++) {
      centerSum += gray[y * w + x];
      centerCount++;
    }
  }
  const centerMean = centerSum / Math.max(1, centerCount);

  // If paper is noticeably brighter than background, use adaptive paper mask + Sobel
  const paperIsBrighter = centerMean > borderMean + 16;
  const threshold = (borderMean + centerMean) * 0.5;

  // Compute Sobel gradient magnitude
  const grad = new Float32Array(w * h);
  for (let y = 1; y < h - 1; y++) {
    for (let x = 1; x < w - 1; x++) {
      const i = y * w + x;
      const gx =
        -gray[i - w - 1] +
        gray[i - w + 1] -
        2 * gray[i - 1] +
        2 * gray[i + 1] -
        gray[i + w - 1] +
        gray[i + w + 1];
      const gy =
        -gray[i - w - 1] -
        2 * gray[i - w] -
        gray[i - w + 1] +
        gray[i + w - 1] +
        2 * gray[i + w] +
        gray[i + w + 1];
      grad[i] = Math.hypot(gx, gy);
    }
  }

  // Collect strong candidate foreground/edge points
  const maskPts: Array<{ x: number; y: number }> = [];
  if (paperIsBrighter) {
    for (let y = 3; y < h - 3; y += 2) {
      for (let x = 3; x < w - 3; x += 2) {
        const i = y * w + x;
        if (gray[i] > threshold && (grad[i] > 28 || gray[i] > threshold + 18)) {
          maskPts.push({ x, y });
        }
      }
    }
  } else {
    for (let y = 4; y < h - 4; y += 2) {
      for (let x = 4; x < w - 4; x += 2) {
        if (grad[y * w + x] > 75) {
          maskPts.push({ x, y });
        }
      }
    }
  }

  if (maskPts.length < 30) {
    return createDefaultMesh(true);
  }

  // Find extremal corners in rotated coordinate frames (x+y, x-y) -> classic robust quad corner estimator
  let tl = maskPts[0];
  let tr = maskPts[0];
  let br = maskPts[0];
  let bl = maskPts[0];

  let minSum = Infinity;
  let maxSum = -Infinity;
  let minDiff = Infinity; // y - x -> top-right has smallest y-x
  let maxDiff = -Infinity; // y - x -> bottom-left has largest y-x

  for (const p of maskPts) {
    const sum = p.x + p.y;
    const diff = p.y - p.x;
    if (sum < minSum) {
      minSum = sum;
      tl = p;
    }
    if (sum > maxSum) {
      maxSum = sum;
      br = p;
    }
    if (diff < minDiff) {
      minDiff = diff;
      tr = p;
    }
    if (diff > maxDiff) {
      maxDiff = diff;
      bl = p;
    }
  }

  const clamp01 = (v: number) => Math.max(0.02, Math.min(0.98, v));
  const toNorm = (p: { x: number; y: number }): Point => ({
    id: nextPointId('c'),
    x: clamp01(p.x / w),
    y: clamp01(p.y / h),
  });

  const cTL = toNorm(tl);
  const cTR = toNorm(tr);
  const cBR = toNorm(br);
  const cBL = toNorm(bl);

  // Sanity check quad area (avoid collapsed quads)
  const area =
    0.5 *
    Math.abs(
      cTL.x * cTR.y -
        cTR.x * cTL.y +
        (cTR.x * cBR.y - cBR.x * cTR.y) +
        (cBR.x * cBL.y - cBL.x * cBR.y) +
        (cBL.x * cTL.y - cTL.x * cBL.y)
    );
  if (area < 0.08) {
    return createDefaultMesh(true);
  }

  // Refine midpoints along each edge by scanning near the midpoint normal for peak paper edge
  const sampleEdgeMidpoint = (a: Point, b: Point): Point => {
    const mx = (a.x + b.x) * 0.5;
    const my = (a.y + b.y) * 0.5;
    const dx = b.x - a.x;
    const dy = b.y - a.y;
    const len = Math.hypot(dx, dy) || 1;
    // Outward normal
    const nx = dy / len;
    const ny = -dx / len;

    let bestX = mx;
    let bestY = my;
    let bestScore = -1;

    for (let t = -0.05; t <= 0.05; t += 0.005) {
      const px = Math.round(clamp01(mx + nx * t) * (w - 1));
      const py = Math.round(clamp01(my + ny * t) * (h - 1));
      const g = grad[py * w + px];
      if (g > bestScore && g > 25) {
        bestScore = g;
        bestX = clamp01(mx + nx * t);
        bestY = clamp01(my + ny * t);
      }
    }
    return { id: nextPointId('e'), x: bestX, y: bestY };
  };

  return {
    corners: [cTL, cTR, cBR, cBL],
    edges: {
      top: [sampleEdgeMidpoint(cTL, cTR)],
      right: [sampleEdgeMidpoint(cTR, cBR)],
      bottom: [sampleEdgeMidpoint(cBR, cBL)],
      left: [sampleEdgeMidpoint(cBL, cTL)],
    },
  };
}

/**
 * Solves a 3x3 planar projective homography mapping unit square (0..1, 0..1) -> dstQuad [TL, TR, BR, BL].
 */
function solveUnitSquareHomography(dst: [Point, Point, Point, Point]): number[] {
  const [p0, p1, p2, p3] = dst;
  // Standard unit-square to quad closed-form homography
  const dx1 = p1.x - p2.x;
  const dx2 = p3.x - p2.x;
  const dx3 = p0.x - p1.x + p2.x - p3.x;

  const dy1 = p1.y - p2.y;
  const dy2 = p3.y - p2.y;
  const dy3 = p0.y - p1.y + p2.y - p3.y;

  const det = dx1 * dy2 - dx2 * dy1;
  if (Math.abs(det) < 1e-8) {
    return [1, 0, p0.x, 0, 1, p0.y, 0, 0, 1];
  }

  const g = (dx3 * dy2 - dx2 * dy3) / det;
  const h = (dx1 * dy3 - dx3 * dy1) / det;
  const a = p1.x - p0.x + g * p1.x;
  const b = p3.x - p0.x + h * p3.x;
  const c = p0.x;
  const d = p1.y - p0.y + g * p1.y;
  const e = p3.y - p0.y + h * p3.y;
  const f = p0.y;

  return [a, b, c, d, e, f, g, h, 1];
}

/**
 * Evaluates a smooth Catmull-Rom spline curve through ordered control points at parameter t in [0, 1].
 */
function evaluateCatmullRomCurve(pts: Array<{ x: number; y: number }>, t: number): { x: number; y: number } {
  if (pts.length === 0) return { x: 0, y: 0 };
  if (pts.length === 1) return pts[0];
  if (pts.length === 2) {
    return {
      x: pts[0].x + (pts[1].x - pts[0].x) * t,
      y: pts[0].y + (pts[1].y - pts[0].y) * t,
    };
  }

  // Arc-length parameterization so points placed unevenly along an edge don't stretch text unevenly
  const segLens: number[] = [0];
  let totalLen = 0;
  for (let i = 1; i < pts.length; i++) {
    totalLen += Math.hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y);
    segLens.push(totalLen);
  }
  if (totalLen < 1e-6) return pts[0];

  const targetDist = Math.max(0, Math.min(1, t)) * totalLen;
  let segIdx = 0;
  for (let i = 0; i < segLens.length - 1; i++) {
    if (targetDist >= segLens[i] && targetDist <= segLens[i + 1]) {
      segIdx = i;
      break;
    }
  }
  const segStart = segLens[segIdx];
  const segEnd = segLens[segIdx + 1];
  const localT = segEnd - segStart > 1e-6 ? (targetDist - segStart) / (segEnd - segStart) : 0;

  const p0 = pts[Math.max(0, segIdx - 1)];
  const p1 = pts[segIdx];
  const p2 = pts[Math.min(pts.length - 1, segIdx + 1)];
  const p3 = pts[Math.min(pts.length - 1, segIdx + 2)];

  const t2 = localT * localT;
  const t3 = t2 * localT;

  const x =
    0.5 *
    (2 * p1.x +
      (-p0.x + p2.x) * localT +
      (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 +
      (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3);
  const y =
    0.5 *
    (2 * p1.y +
      (-p0.y + p2.y) * localT +
      (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 +
      (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3);

  return { x, y };
}

/**
 * Generates sampled curve points for one side of the EdgeMesh (used both for SVG overlay and warping).
 */
export function getEdgeCurvePoints(
  mesh: EdgeMesh,
  side: EdgeSide,
  samples = 24
): Array<{ x: number; y: number }> {
  const [tl, tr, br, bl] = mesh.corners;
  let ctrl: Array<{ x: number; y: number }>;
  switch (side) {
    case 'top':
      ctrl = [tl, ...mesh.edges.top, tr];
      break;
    case 'right':
      ctrl = [tr, ...mesh.edges.right, br];
      break;
    case 'bottom':
      ctrl = [br, ...mesh.edges.bottom, bl];
      break;
    case 'left':
      ctrl = [bl, ...mesh.edges.left, tl];
      break;
  }

  const out: Array<{ x: number; y: number }> = [];
  for (let i = 0; i <= samples; i++) {
    out.push(evaluateCatmullRomCurve(ctrl, i / samples));
  }
  return out;
}

/**
 * Hybrid Projective Homography + Coons Patch Curved Mesh Warp.
 * - With 4 corners: exact projective perspective homography.
 * - With >4 custom points: preserves exact projective depth AND smoothly flattens curved book/paper edges!
 */
export function warpDocument(
  sourceCanvas: HTMLCanvasElement,
  mesh: EdgeMesh,
  maxOutputDim = 1500
): HTMLCanvasElement {
  const sw = sourceCanvas.width;
  const sh = sourceCanvas.height;

  const [tl, tr, br, bl] = mesh.corners;
  const topW = Math.hypot((tr.x - tl.x) * sw, (tr.y - tl.y) * sh);
  const botW = Math.hypot((br.x - bl.x) * sw, (br.y - bl.y) * sh);
  const leftH = Math.hypot((bl.x - tl.x) * sw, (bl.y - tl.y) * sh);
  const rightH = Math.hypot((br.x - tr.x) * sw, (br.y - tr.y) * sh);

  let outW = Math.max(240, Math.round((topW + botW) * 0.5));
  let outH = Math.max(240, Math.round((leftH + rightH) * 0.5));
  const scale = Math.min(1, maxOutputDim / Math.max(outW, outH));
  outW = Math.max(120, Math.round(outW * scale));
  outH = Math.max(120, Math.round(outH * scale));

  const outCanvas = document.createElement('canvas');
  outCanvas.width = outW;
  outCanvas.height = outH;

  const srcCtx = sourceCanvas.getContext('2d', { willReadFrequently: true });
  const dstCtx = outCanvas.getContext('2d');
  if (!srcCtx || !dstCtx) return outCanvas;

  const srcImg = srcCtx.getImageData(0, 0, sw, sh);
  const srcData = srcImg.data;
  const dstImg = dstCtx.createImageData(outW, outH);
  const dstData = dstImg.data;

  // Homography mapping (u, v) -> projective quad position
  const H = solveUnitSquareHomography(mesh.corners);
  const projectH = (u: number, v: number) => {
    const denom = H[6] * u + H[7] * v + H[8];
    return {
      x: (H[0] * u + H[1] * v + H[2]) / denom,
      y: (H[3] * u + H[4] * v + H[5]) / denom,
    };
  };

  // Precompute 1D boundary curve residuals relative to the projective homography edges
  const SAMPLES = 256;
  const topCtrl = [tl, ...mesh.edges.top, tr];
  const botCtrl = [bl, ...[...mesh.edges.bottom].reverse(), br]; // ordered left->right (u: 0->1)
  const leftCtrl = [tl, ...[...mesh.edges.left].reverse(), bl]; // ordered top->bottom (v: 0->1)
  const rightCtrl = [tr, ...mesh.edges.right, br]; // ordered top->bottom (v: 0->1)

  const topResX = new Float32Array(SAMPLES + 1);
  const topResY = new Float32Array(SAMPLES + 1);
  const botResX = new Float32Array(SAMPLES + 1);
  const botResY = new Float32Array(SAMPLES + 1);
  const leftResX = new Float32Array(SAMPLES + 1);
  const leftResY = new Float32Array(SAMPLES + 1);
  const rightResX = new Float32Array(SAMPLES + 1);
  const rightResY = new Float32Array(SAMPLES + 1);

  for (let i = 0; i <= SAMPLES; i++) {
    const t = i / SAMPLES;

    const cTop = evaluateCatmullRomCurve(topCtrl, t);
    const hTop = projectH(t, 0);
    topResX[i] = cTop.x - hTop.x;
    topResY[i] = cTop.y - hTop.y;

    const cBot = evaluateCatmullRomCurve(botCtrl, t);
    const hBot = projectH(t, 1);
    botResX[i] = cBot.x - hBot.x;
    botResY[i] = cBot.y - hBot.y;

    const cLeft = evaluateCatmullRomCurve(leftCtrl, t);
    const hLeft = projectH(0, t);
    leftResX[i] = cLeft.x - hLeft.x;
    leftResY[i] = cLeft.y - hLeft.y;

    const cRight = evaluateCatmullRomCurve(rightCtrl, t);
    const hRight = projectH(1, t);
    rightResX[i] = cRight.x - hRight.x;
    rightResY[i] = cRight.y - hRight.y;
  }

  for (let y = 0; y < outH; y++) {
    const v = y / (outH - 1);
    const vf = v * SAMPLES;
    const vi = Math.min(SAMPLES - 1, Math.floor(vf));
    const vt = vf - vi;

    const lx = leftResX[vi] + (leftResX[vi + 1] - leftResX[vi]) * vt;
    const ly = leftResY[vi] + (leftResY[vi + 1] - leftResY[vi]) * vt;
    const rx = rightResX[vi] + (rightResX[vi + 1] - rightResX[vi]) * vt;
    const ry = rightResY[vi] + (rightResY[vi + 1] - rightResY[vi]) * vt;

    for (let x = 0; x < outW; x++) {
      const u = x / (outW - 1);
      const uf = u * SAMPLES;
      const ui = Math.min(SAMPLES - 1, Math.floor(uf));
      const ut = uf - ui;

      const tx = topResX[ui] + (topResX[ui + 1] - topResX[ui]) * ut;
      const ty = topResY[ui] + (topResY[ui + 1] - topResY[ui]) * ut;
      const bx = botResX[ui] + (botResX[ui + 1] - botResX[ui]) * ut;
      const by = botResY[ui] + (botResY[ui + 1] - botResY[ui]) * ut;

      const denom = H[6] * u + H[7] * v + H[8];
      const baseX = (H[0] * u + H[1] * v + H[2]) / denom;
      const baseY = (H[3] * u + H[4] * v + H[5]) / denom;

      // Coons residual blend (corner residuals are 0, so no corner term needed)
      const normX = baseX + (1 - v) * tx + v * bx + (1 - u) * lx + u * rx;
      const normY = baseY + (1 - v) * ty + v * by + (1 - u) * ly + u * ry;

      const sx = normX * (sw - 1);
      const sy = normY * (sh - 1);

      const x0 = Math.max(0, Math.min(sw - 2, Math.floor(sx)));
      const y0 = Math.max(0, Math.min(sh - 2, Math.floor(sy)));
      const fx = Math.max(0, Math.min(1, sx - x0));
      const fy = Math.max(0, Math.min(1, sy - y0));

      const i00 = (y0 * sw + x0) * 4;
      const i10 = i00 + 4;
      const i01 = i00 + sw * 4;
      const i11 = i01 + 4;

      const w00 = (1 - fx) * (1 - fy);
      const w10 = fx * (1 - fy);
      const w01 = (1 - fx) * fy;
      const w11 = fx * fy;

      const dIdx = (y * outW + x) * 4;
      dstData[dIdx] = srcData[i00] * w00 + srcData[i10] * w10 + srcData[i01] * w01 + srcData[i11] * w11;
      dstData[dIdx + 1] =
        srcData[i00 + 1] * w00 + srcData[i10 + 1] * w10 + srcData[i01 + 1] * w01 + srcData[i11 + 1] * w11;
      dstData[dIdx + 2] =
        srcData[i00 + 2] * w00 + srcData[i10 + 2] * w10 + srcData[i01 + 2] * w01 + srcData[i11 + 2] * w11;
      dstData[dIdx + 3] = 255;
    }
  }

  dstCtx.putImageData(dstImg, 0, 0);
  return outCanvas;
}

/**
 * Builds an O(N) 2D summed-area table for fast local illumination estimation & Bradley adaptive thresholding.
 */
function buildIntegralImage(gray: Float32Array, w: number, h: number): Float64Array {
  const integral = new Float64Array((w + 1) * (h + 1));
  const stride = w + 1;
  for (let y = 1; y <= h; y++) {
    let rowSum = 0;
    const srcRow = (y - 1) * w;
    const dstRow = y * stride;
    const prevRow = (y - 1) * stride;
    for (let x = 1; x <= w; x++) {
      rowSum += gray[srcRow + x - 1];
      integral[dstRow + x] = integral[prevRow + x] + rowSum;
    }
  }
  return integral;
}

function queryWindowMean(
  integral: Float64Array,
  w: number,
  h: number,
  cx: number,
  cy: number,
  radius: number
): number {
  const stride = w + 1;
  const x1 = Math.max(0, cx - radius);
  const y1 = Math.max(0, cy - radius);
  const x2 = Math.min(w - 1, cx + radius);
  const y2 = Math.min(h - 1, cy + radius);
  const count = (x2 - x1 + 1) * (y2 - y1 + 1);
  const sum =
    integral[(y2 + 1) * stride + (x2 + 1)] -
    integral[y1 * stride + (x2 + 1)] -
    integral[(y2 + 1) * stride + x1] +
    integral[y1 * stride + x1];
  return sum / Math.max(1, count);
}

/**
 * Applies studio document processing filters (Magic Color, Bradley Adaptive B&W, Grayscale Clean, Ink Saver)
 * plus optional brightness, contrast, and unsharp-mask clarity.
 */
export function applyDocumentFilter(
  warpedCanvas: HTMLCanvasElement,
  mode: FilterMode,
  adjustments: FilterAdjustments
): HTMLCanvasElement {
  const w = warpedCanvas.width;
  const h = warpedCanvas.height;
  const out = document.createElement('canvas');
  out.width = w;
  out.height = h;

  const srcCtx = warpedCanvas.getContext('2d', { willReadFrequently: true });
  const dstCtx = out.getContext('2d');
  if (!srcCtx || !dstCtx) return out;

  const srcImg = srcCtx.getImageData(0, 0, w, h);
  const src = srcImg.data;
  const dstImg = dstCtx.createImageData(w, h);
  const dst = dstImg.data;

  const total = w * h;
  const gray = new Float32Array(total);
  for (let i = 0; i < total; i++) {
    const p = i * 4;
    gray[i] = 0.299 * src[p] + 0.587 * src[p + 1] + 0.114 * src[p + 2];
  }

  let integral: Float64Array | null = null;
  if (mode !== 'original') {
    integral = buildIntegralImage(gray, w, h);
  }

  const bgRadius = Math.max(18, Math.round(Math.min(w, h) * 0.055));
  const bwRadius = Math.max(12, Math.round(Math.min(w, h) * 0.032));
  const contrastFactor = (100 + adjustments.contrast) / 100;
  const brightOffset = adjustments.brightness * 1.4;

  const clampByte = (v: number) => (v < 0 ? 0 : v > 255 ? 255 : v);

  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      const p = i * 4;
      let r = src[p];
      let g = src[p + 1];
      let b = src[p + 2];

      if (mode === 'magic' && integral) {
        // Estimate local paper background illumination & flatten shadows while keeping ink colors vibrant
        const localBg = Math.max(70, queryWindowMean(integral, w, h, x, y, bgRadius));
        const gain = 246 / localBg;
        r = r * gain;
        g = g * gain;
        b = b * gain;

        const lum = 0.299 * r + 0.587 * g + 0.114 * b;
        // Boost saturation on ink/stamps, push bright paper cleanly toward white
        const satBoost = lum > 225 ? 0.9 : 1.32;
        r = lum + (r - lum) * satBoost;
        g = lum + (g - lum) * satBoost;
        b = lum + (b - lum) * satBoost;

        if (lum > 218) {
          const whiten = Math.min(1, (lum - 218) / 34);
          r = r + (254 - r) * whiten * 0.85;
          g = g + (254 - g) * whiten * 0.85;
          b = b + (254 - b) * whiten * 0.85;
        } else {
          // Deepen dark ink crispness
          r = (r - 128) * 1.18 + 122;
          g = (g - 128) * 1.18 + 122;
          b = (b - 128) * 1.18 + 122;
        }
      } else if (mode === 'bw' && integral) {
        // Bradley adaptive thresholding with anti-aliased transition for crisp readable text
        const localMean = queryWindowMean(integral, w, h, x, y, bwRadius);
        const ratio = gray[i] / Math.max(1, localMean);
        let val = 255;
        if (ratio < 0.86) {
          val = 14;
        } else if (ratio < 0.94) {
          val = ((ratio - 0.86) / 0.08) * 241 + 14;
        }
        r = val;
        g = val;
        b = val;
      } else if (mode === 'grayscale' && integral) {
        const localBg = Math.max(70, queryWindowMean(integral, w, h, x, y, bgRadius));
        let norm = (gray[i] / localBg) * 244;
        norm = (norm - 135) * 1.25 + 145;
        r = norm;
        g = norm;
        b = norm;
      } else if (mode === 'eco' && integral) {
        const localMean = queryWindowMean(integral, w, h, x, y, bwRadius);
        const ratio = gray[i] / Math.max(1, localMean);
        const val = ratio < 0.89 ? 76 : 254;
        r = val;
        g = val;
        b = val;
      }

      // User brightness & contrast tuning
      if (adjustments.contrast !== 0 || adjustments.brightness !== 0) {
        r = (r - 128) * contrastFactor + 128 + brightOffset;
        g = (g - 128) * contrastFactor + 128 + brightOffset;
        b = (b - 128) * contrastFactor + 128 + brightOffset;
      }

      dst[p] = clampByte(r);
      dst[p + 1] = clampByte(g);
      dst[p + 2] = clampByte(b);
      dst[p + 3] = 255;
    }
  }

  // Optional lightweight unsharp mask for crisp typography
  if (adjustments.sharpness > 5) {
    const amount = (adjustments.sharpness / 100) * 0.65;
    const copy = new Uint8ClampedArray(dst);
    for (let y = 1; y < h - 1; y++) {
      for (let x = 1; x < w - 1; x++) {
        const p = (y * w + x) * 4;
        for (let c = 0; c < 3; c++) {
          const avg =
            (copy[p - 4 + c] + copy[p + 4 + c] + copy[p - w * 4 + c] + copy[p + w * 4 + c]) * 0.25;
          dst[p + c] = clampByte(copy[p + c] + (copy[p + c] - avg) * amount);
        }
      }
    }
  }

  dstCtx.putImageData(dstImg, 0, 0);
  return out;
}

/**
 * Generates an A4 merged ID card page placing Front & Back scans vertically centered with crisp spacing.
 */
export async function mergeIdCardSides(frontDataUrl: string, backDataUrl: string): Promise<string> {
  const [frontImg, backImg] = await Promise.all([
    loadImageElement(frontDataUrl),
    loadImageElement(backDataUrl),
  ]);

  const pageW = 1240;
  const pageH = 1754; // A4 @ 150dpi
  const canvas = document.createElement('canvas');
  canvas.width = pageW;
  canvas.height = pageH;
  const ctx = canvas.getContext('2d');
  if (!ctx) return frontDataUrl;

  ctx.fillStyle = '#ffffff';
  ctx.fillRect(0, 0, pageW, pageH);

  const cardMaxW = 860;
  const cardMaxH = 560;

  const drawCentered = (img: HTMLImageElement, centerY: number) => {
    const scale = Math.min(cardMaxW / img.naturalWidth, cardMaxH / img.naturalHeight);
    const dw = img.naturalWidth * scale;
    const dh = img.naturalHeight * scale;
    const dx = (pageW - dw) * 0.5;
    const dy = centerY - dh * 0.5;
    ctx.drawImage(img, dx, dy, dw, dh);
    ctx.strokeStyle = '#e2e8f0';
    ctx.lineWidth = 2;
    ctx.strokeRect(dx, dy, dw, dh);
  };

  drawCentered(frontImg, pageH * 0.31);
  drawCentered(backImg, pageH * 0.69);

  return canvas.toDataURL('image/jpeg', 0.92);
}
