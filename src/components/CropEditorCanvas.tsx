import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  Maximize2,
  Plus,
  RotateCw,
  ScanLine,
  Trash2,
} from 'lucide-react';
import type { EdgeMesh, EdgeSide, Point } from '../types/scanner';
import {
  countMeshPoints,
  createDefaultMesh,
  createRotatedSourceCanvas,
  detectDocumentEdges,
  getEdgeCurvePoints,
  loadImageElement,
  nextPointId,
} from '../utils/imageProcessing';

interface CropEditorCanvasProps {
  sourceDataUrl: string;
  rotation: 0 | 90 | 180 | 270;
  mesh: EdgeMesh;
  onChangeMesh: (mesh: EdgeMesh) => void;
  onRotate: () => void;
  onApply: () => void;
  applying?: boolean;
}

type DragTarget =
  | { kind: 'corner'; index: 0 | 1 | 2 | 3 }
  | { kind: 'edge'; side: EdgeSide; id: string };

const SIDE_CORNER_PAIRS: Record<EdgeSide, [0 | 1 | 2 | 3, 0 | 1 | 2 | 3]> = {
  top: [0, 1],
  right: [1, 2],
  bottom: [2, 3],
  left: [3, 0],
};

export const CropEditorCanvas: React.FC<CropEditorCanvasProps> = ({
  sourceDataUrl,
  rotation,
  mesh,
  onChangeMesh,
  onRotate,
  onApply,
  applying = false,
}) => {
  const stageRef = useRef<HTMLDivElement | null>(null);
  const displayCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const loupeCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const rotatedCanvasRef = useRef<HTMLCanvasElement | null>(null);

  const [canvasDims, setCanvasDims] = useState<{ w: number; h: number }>({ w: 800, h: 1000 });
  const [dragTarget, setDragTarget] = useState<DragTarget | null>(null);
  const [selectedEdgePoint, setSelectedEdgePoint] = useState<{ side: EdgeSide; id: string } | null>(
    null
  );
  const [addPointMode, setAddPointMode] = useState(false);
  const [loupePos, setLoupePos] = useState<{ normX: number; normY: number } | null>(null);

  // Render rotated source photo onto display canvas
  useEffect(() => {
    let cancelled = false;
    loadImageElement(sourceDataUrl).then((img) => {
      if (cancelled) return;
      const rotated = createRotatedSourceCanvas(img, rotation, 1500);
      rotatedCanvasRef.current = rotated;
      setCanvasDims({ w: rotated.width, h: rotated.height });

      const display = displayCanvasRef.current;
      if (display) {
        display.width = rotated.width;
        display.height = rotated.height;
        const ctx = display.getContext('2d');
        ctx?.drawImage(rotated, 0, 0);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [sourceDataUrl, rotation]);

  // Draw zoomed circular magnifier loupe while dragging
  useEffect(() => {
    if (!loupePos || !loupeCanvasRef.current || !rotatedCanvasRef.current) return;
    const loupe = loupeCanvasRef.current;
    const src = rotatedCanvasRef.current;
    const ctx = loupe.getContext('2d');
    if (!ctx) return;

    const size = loupe.width;
    const zoom = 2.6;
    const sampleSize = size / zoom;
    const cx = loupePos.normX * src.width;
    const cy = loupePos.normY * src.height;

    ctx.clearRect(0, 0, size, size);
    ctx.fillStyle = '#070A10';
    ctx.fillRect(0, 0, size, size);

    ctx.drawImage(
      src,
      cx - sampleSize / 2,
      cy - sampleSize / 2,
      sampleSize,
      sampleSize,
      0,
      0,
      size,
      size
    );
  }, [loupePos]);

  const toNormalized = useCallback((clientX: number, clientY: number) => {
    const el = displayCanvasRef.current;
    if (!el) return { x: 0.5, y: 0.5 };
    const rect = el.getBoundingClientRect();
    const x = Math.max(0.01, Math.min(0.99, (clientX - rect.left) / Math.max(1, rect.width)));
    const y = Math.max(0.01, Math.min(0.99, (clientY - rect.top) / Math.max(1, rect.height)));
    return { x, y };
  }, []);

  const handleAutoDetect = () => {
    if (!rotatedCanvasRef.current) return;
    const detected = detectDocumentEdges(rotatedCanvasRef.current);
    setSelectedEdgePoint(null);
    onChangeMesh(detected);
  };

  const handleReset4Corners = () => {
    setSelectedEdgePoint(null);
    onChangeMesh(createDefaultMesh(false));
  };

  const insertPointOnEdge = (side: EdgeSide, norm: { x: number; y: number }) => {
    const [startIdx, endIdx] = SIDE_CORNER_PAIRS[side];
    const startPt = mesh.corners[startIdx];
    const endPt = mesh.corners[endIdx];
    const vx = endPt.x - startPt.x;
    const vy = endPt.y - startPt.y;
    const lenSq = vx * vx + vy * vy || 1;
    const projT = (pt: Point) => ((pt.x - startPt.x) * vx + (pt.y - startPt.y) * vy) / lenSq;

    const newPt: Point = { id: nextPointId('e'), x: norm.x, y: norm.y };
    const updatedEdge = [...mesh.edges[side], newPt].sort((a, b) => projT(a) - projT(b));

    onChangeMesh({
      ...mesh,
      edges: {
        ...mesh.edges,
        [side]: updatedEdge,
      },
    });
    setSelectedEdgePoint({ side, id: newPt.id });
    setAddPointMode(false);
    return newPt.id;
  };

  const handleRemoveSelected = useCallback(() => {
    if (!selectedEdgePoint) return;
    const { side, id } = selectedEdgePoint;
    onChangeMesh({
      ...mesh,
      edges: {
        ...mesh.edges,
        [side]: mesh.edges[side].filter((p) => p.id !== id),
      },
    });
    setSelectedEdgePoint(null);
  }, [mesh, onChangeMesh, selectedEdgePoint]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.key === 'Delete' || e.key === 'Backspace') && selectedEdgePoint) {
        if (document.activeElement?.tagName === 'INPUT') return;
        e.preventDefault();
        handleRemoveSelected();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [handleRemoveSelected, selectedEdgePoint]);

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!dragTarget) return;
    const norm = toNormalized(e.clientX, e.clientY);
    setLoupePos({ normX: norm.x, normY: norm.y });

    if (dragTarget.kind === 'corner') {
      const nextCorners = [...mesh.corners] as [Point, Point, Point, Point];
      nextCorners[dragTarget.index] = {
        ...nextCorners[dragTarget.index],
        x: norm.x,
        y: norm.y,
      };
      onChangeMesh({ ...mesh, corners: nextCorners });
    } else {
      const side = dragTarget.side;
      const nextSidePts = mesh.edges[side].map((p) =>
        p.id === dragTarget.id ? { ...p, x: norm.x, y: norm.y } : p
      );
      onChangeMesh({
        ...mesh,
        edges: {
          ...mesh.edges,
          [side]: nextSidePts,
        },
      });
    }
  };

  const handlePointerUp = () => {
    setDragTarget(null);
    setLoupePos(null);
  };

  // Compute SVG curves for the 4 edges + full closed polygon path for outer dim mask
  const svgPaths = useMemo(() => {
    const sides: EdgeSide[] = ['top', 'right', 'bottom', 'left'];
    const curves: Record<EdgeSide, string> = { top: '', right: '', bottom: '', left: '' };
    const allPts: Array<{ x: number; y: number }> = [];

    for (const side of sides) {
      const pts = getEdgeCurvePoints(mesh, side, 20);
      curves[side] = pts
        .map((p, idx) => `${idx === 0 ? 'M' : 'L'} ${(p.x * 1000).toFixed(1)} ${(p.y * 1000).toFixed(1)}`)
        .join(' ');
      allPts.push(...pts.slice(0, -1));
    }

    const polygonStr = allPts
      .map((p, idx) => `${idx === 0 ? 'M' : 'L'} ${(p.x * 1000).toFixed(1)} ${(p.y * 1000).toFixed(1)}`)
      .join(' ') + ' Z';

    return { curves, polygonStr };
  }, [mesh]);

  const totalPoints = countMeshPoints(mesh);
  const customCount = totalPoints - 4;

  // Compute smart nearest edge if user clicks canvas in Add Point mode
  const handleSvgClick = (e: React.MouseEvent<SVGSVGElement>) => {
    if (!addPointMode) return;
    const norm = toNormalized(e.clientX, e.clientY);

    const sides: EdgeSide[] = ['top', 'right', 'bottom', 'left'];
    let bestSide: EdgeSide = 'top';
    let bestDist = Infinity;

    for (const side of sides) {
      const curvePts = getEdgeCurvePoints(mesh, side, 16);
      for (const p of curvePts) {
        const d = Math.hypot(p.x - norm.x, p.y - norm.y);
        if (d < bestDist) {
          bestDist = d;
          bestSide = side;
        }
      }
    }
    insertPointOnEdge(bestSide, norm);
  };

  return (
    <div className="flex flex-col gap-4">
      {/* Toolbar */}
      <div className="gloss-panel flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200/80 px-4 py-3 dark:border-white/10">
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleAutoDetect}
            className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-1.5 text-xs font-medium text-slate-700 transition-colors hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap shrink-0"
          >
            <ScanLine className="h-3.5 w-3.5 text-sky-500" />
            <span>Auto Edges</span>
          </button>

          <button
            type="button"
            onClick={() => setAddPointMode((v) => !v)}
            className={`inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
              addPointMode
                ? 'border-sky-500 bg-sky-500/20 text-sky-700 dark:text-sky-300'
                : 'border-slate-300 bg-white/80 text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10'
            }`}
          >
            <Plus className="h-3.5 w-3.5" />
            <span>{addPointMode ? 'Tap Any Edge…' : 'Add Custom Point'}</span>
          </button>

          {selectedEdgePoint && (
            <button
              type="button"
              onClick={handleRemoveSelected}
              className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-rose-500/40 bg-rose-500/10 px-3 py-1.5 text-xs font-medium text-rose-600 transition-colors hover:bg-rose-500/20 dark:text-rose-300 whitespace-nowrap shrink-0"
            >
              <Trash2 className="h-3.5 w-3.5" />
              <span>Remove Point</span>
            </button>
          )}

          <button
            type="button"
            onClick={handleReset4Corners}
            className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-1.5 text-xs font-medium text-slate-700 transition-colors hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap shrink-0"
          >
            <Maximize2 className="h-3.5 w-3.5" />
            <span>4-Corner Reset</span>
          </button>

          <button
            type="button"
            onClick={onRotate}
            className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-1.5 text-xs font-medium text-slate-700 transition-colors hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap shrink-0"
          >
            <RotateCw className="h-3.5 w-3.5" />
            <span>Rotate</span>
          </button>
        </div>

        <div className="flex items-center gap-4">
          <span className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
            {totalPoints} points · 4 corners, {customCount} edge nodes
          </span>
          <button
            type="button"
            onClick={onApply}
            disabled={applying}
            className="gloss-button-primary inline-flex min-h-[44px] items-center gap-2 rounded-xl px-5 py-2 text-sm font-semibold text-white transition-transform active:scale-[0.98] disabled:opacity-50 whitespace-nowrap shrink-0"
          >
            <Check className="h-4 w-4" />
            <span>{applying ? 'Processing…' : 'Dewarp & Enhance'}</span>
          </button>
        </div>
      </div>

      {/* Interactive Crop Canvas Stage */}
      <div
        ref={stageRef}
        className="relative flex min-h-[420px] items-center justify-center overflow-hidden rounded-2xl border border-slate-200/80 bg-slate-950/95 p-3 sm:p-5 dark:border-white/10"
      >
        <div
          className="relative select-none"
          style={{
            aspectRatio: `${canvasDims.w} / ${canvasDims.h}`,
            maxHeight: '64vh',
            width: canvasDims.w >= canvasDims.h ? '100%' : 'auto',
            height: canvasDims.h > canvasDims.w ? '64vh' : 'auto',
            maxWidth: '100%',
          }}
        >
          <canvas
            ref={displayCanvasRef}
            className="block h-full w-full rounded-lg object-contain shadow-2xl"
          />

          {/* SVG Multi-Point Mesh Overlay */}
          <svg
            viewBox="0 0 1000 1000"
            preserveAspectRatio="none"
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            onClick={handleSvgClick}
            className={`absolute inset-0 h-full w-full touch-none ${
              addPointMode ? 'cursor-crosshair' : ''
            }`}
          >
            <defs>
              <mask id="doc-crop-mask">
                <rect x="0" y="0" width="1000" height="1000" fill="white" />
                <path d={svgPaths.polygonStr} fill="black" />
              </mask>
            </defs>

            {/* Dimmed area outside document selection */}
            <rect
              x="0"
              y="0"
              width="1000"
              height="1000"
              fill="rgba(5, 8, 15, 0.56)"
              mask="url(#doc-crop-mask)"
            />

            {/* Clickable edge curves (click directly on any curve to insert a custom point!) */}
            {(['top', 'right', 'bottom', 'left'] as EdgeSide[]).map((side) => (
              <g key={side}>
                <path
                  d={svgPaths.curves[side]}
                  fill="none"
                  stroke="#38bdf8"
                  strokeWidth="4"
                  vectorEffect="non-scaling-stroke"
                />
                <path
                  d={svgPaths.curves[side]}
                  fill="none"
                  stroke="transparent"
                  strokeWidth="24"
                  vectorEffect="non-scaling-stroke"
                  className="cursor-copy"
                  onPointerDown={(e) => {
                    if (dragTarget) return;
                    e.stopPropagation();
                    const norm = toNormalized(e.clientX, e.clientY);
                    const id = insertPointOnEdge(side, norm);
                    (e.currentTarget as Element).closest('svg')?.setPointerCapture(e.pointerId);
                    setDragTarget({ kind: 'edge', side, id });
                    setLoupePos({ normX: norm.x, normY: norm.y });
                  }}
                />
              </g>
            ))}

            {/* Custom intermediate edge nodes */}
            {(['top', 'right', 'bottom', 'left'] as EdgeSide[]).map((side) =>
              mesh.edges[side].map((pt) => {
                const isSelected =
                  selectedEdgePoint?.side === side && selectedEdgePoint?.id === pt.id;
                return (
                  <g
                    key={pt.id}
                    transform={`translate(${pt.x * 1000}, ${pt.y * 1000})`}
                    onPointerDown={(e) => {
                      e.stopPropagation();
                      (e.currentTarget as Element).closest('svg')?.setPointerCapture(e.pointerId);
                      setSelectedEdgePoint({ side, id: pt.id });
                      setDragTarget({ kind: 'edge', side, id: pt.id });
                      setLoupePos({ normX: pt.x, normY: pt.y });
                    }}
                    className="cursor-grab active:cursor-grabbing"
                  >
                    <circle r="28" fill="transparent" />
                    <circle
                      r={isSelected ? '13' : '10'}
                      fill={isSelected ? '#f43f5e' : '#22d3ee'}
                      stroke="#ffffff"
                      strokeWidth="3"
                    />
                  </g>
                );
              })
            )}

            {/* 4 Primary Corner Handles */}
            {mesh.corners.map((pt, index) => (
              <g
                key={pt.id}
                transform={`translate(${pt.x * 1000}, ${pt.y * 1000})`}
                onPointerDown={(e) => {
                  e.stopPropagation();
                  (e.currentTarget as Element).closest('svg')?.setPointerCapture(e.pointerId);
                  setSelectedEdgePoint(null);
                  setDragTarget({ kind: 'corner', index: index as 0 | 1 | 2 | 3 });
                  setLoupePos({ normX: pt.x, normY: pt.y });
                }}
                className="cursor-grab active:cursor-grabbing"
              >
                <circle r="32" fill="transparent" />
                <circle r="15" fill="#0284c7" stroke="#ffffff" strokeWidth="3.5" />
                <circle r="4" fill="#ffffff" />
              </g>
            ))}
          </svg>

          {/* Circular Magnifier Loupe (stays clear of pointer/thumb) */}
          {loupePos && (
            <div
              className="pointer-events-none absolute z-30 h-28 w-28 overflow-hidden rounded-full border-2 border-sky-400 bg-slate-950 shadow-2xl"
              style={{
                left: loupePos.normX < 0.35 && loupePos.normY < 0.35 ? 'auto' : '14px',
                right: loupePos.normX < 0.35 && loupePos.normY < 0.35 ? '14px' : 'auto',
                top: '14px',
              }}
            >
              <canvas ref={loupeCanvasRef} width={112} height={112} className="h-full w-full" />
              <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                <div className="h-4 w-[1.5px] bg-sky-400/90" />
              </div>
              <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                <div className="h-[1.5px] w-4 bg-sky-400/90" />
              </div>
            </div>
          )}
        </div>
      </div>

      <p className="text-xs text-slate-500 dark:text-slate-400">
        Tip: Drag any corner or edge handle. Tap or click anywhere along a blue edge line to insert extra points for curved book spines or folded pages.
      </p>
    </div>
  );
};
