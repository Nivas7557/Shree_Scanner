import React, { useEffect, useMemo, useState } from 'react';
import {
  CloudUpload,
  Columns2,
  Crop,
  Download,
  Eye,
  FileDown,
  Loader2,
  Plus,
  SlidersHorizontal,
  Trash2,
} from 'lucide-react';
import type {
  FilterAdjustments,
  FilterMode,
  PdfQuality,
  ScanPage,
} from '../types/scanner';
import {
  applyDocumentFilter,
  createRotatedSourceCanvas,
  loadImageElement,
  warpDocument,
} from '../utils/imageProcessing';
import { exportPagesToPdf, formatBytes } from '../utils/pdfExport';

interface FilterStudioPanelProps {
  pages: ScanPage[];
  activePageIndex: number;
  documentTitle: string;
  onTitleChange: (title: string) => void;
  onSelectPage: (index: number) => void;
  onUpdatePage: (index: number, patch: Partial<ScanPage>) => void;
  onDeletePage: (index: number) => void;
  onEditCrop: (index: number) => void;
  onAddPage: () => void;
  onMergeIdCards: () => void;
  onSaveToDrive: (pdfBlob: Blob, fileName: string) => Promise<void>;
  onSaveToLibrary: () => Promise<void>;
  isDriveSignedIn: boolean;
  driveUploading: boolean;
}

const FILTER_OPTIONS: Array<{ id: FilterMode; label: string; hint: string }> = [
  { id: 'magic', label: 'Magic Color', hint: 'Removes shadows, boosts ink' },
  { id: 'bw', label: 'B&W Crisp', hint: 'Adaptive high-contrast text' },
  { id: 'grayscale', label: 'Grayscale', hint: 'Clean neutral monochrome' },
  { id: 'eco', label: 'Ink Saver', hint: 'Lightened print-friendly B&W' },
  { id: 'original', label: 'Original', hint: 'Uncorrected dewarped scan' },
];

export const FilterStudioPanel: React.FC<FilterStudioPanelProps> = ({
  pages,
  activePageIndex,
  documentTitle,
  onTitleChange,
  onSelectPage,
  onUpdatePage,
  onDeletePage,
  onEditCrop,
  onAddPage,
  onMergeIdCards,
  onSaveToDrive,
  onSaveToLibrary,
  isDriveSignedIn,
  driveUploading,
}) => {
  const activePage = pages[activePageIndex];
  const [pdfQuality, setPdfQuality] = useState<PdfQuality>('high');
  const [estimatedPdfSize, setEstimatedPdfSize] = useState<number>(0);
  const [exportingPdf, setExportingPdf] = useState(false);
  const [comparingOriginal, setComparingOriginal] = useState(false);
  const [warpedPreviewUrl, setWarpedPreviewUrl] = useState<string>('');
  const [filterThumbs, setFilterThumbs] = useState<Record<FilterMode, string>>({
    original: '',
    magic: '',
    bw: '',
    grayscale: '',
    eco: '',
  });
  const [processingFilter, setProcessingFilter] = useState(false);

  // Re-generate miniature filter thumbnails whenever active page crop/rotation changes
  useEffect(() => {
    if (!activePage) return;
    let cancelled = false;

    const buildThumbnails = async () => {
      const img = await loadImageElement(activePage.sourceDataUrl);
      if (cancelled) return;
      const rotated = createRotatedSourceCanvas(img, activePage.rotation, 600);
      const warpedSmall = warpDocument(rotated, activePage.mesh, 220);
      setWarpedPreviewUrl(warpedSmall.toDataURL('image/jpeg', 0.85));

      const nextThumbs = {} as Record<FilterMode, string>;
      for (const opt of FILTER_OPTIONS) {
        const filtered = applyDocumentFilter(warpedSmall, opt.id, {
          brightness: 0,
          contrast: 0,
          sharpness: 15,
        });
        nextThumbs[opt.id] = filtered.toDataURL('image/jpeg', 0.75);
      }
      if (!cancelled) {
        setFilterThumbs(nextThumbs);
      }
    };

    buildThumbnails();
    return () => {
      cancelled = true;
    };
  }, [activePage?.id, activePage?.sourceDataUrl, activePage?.rotation, activePage?.mesh]);

  // Estimate real PDF byte size whenever pages or quality preset changes
  useEffect(() => {
    if (pages.length === 0) return;
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const { sizeBytes } = await exportPagesToPdf(pages, pdfQuality);
        if (!cancelled) setEstimatedPdfSize(sizeBytes);
      } catch {
        // Ignore transient estimation errors
      }
    }, 250);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [pages, pdfQuality]);

  const applyFilterToActivePage = async (
    mode: FilterMode,
    adjustments: FilterAdjustments
  ) => {
    if (!activePage) return;
    setProcessingFilter(true);
    try {
      const img = await loadImageElement(activePage.sourceDataUrl);
      const rotated = createRotatedSourceCanvas(img, activePage.rotation, 1600);
      const warped = warpDocument(rotated, activePage.mesh, 1500);
      const filtered = applyDocumentFilter(warped, mode, adjustments);
      const processedDataUrl = filtered.toDataURL('image/jpeg', 0.92);
      onUpdatePage(activePageIndex, {
        filter: mode,
        adjustments,
        processedDataUrl,
      });
    } finally {
      setProcessingFilter(false);
    }
  };

  const handleDownloadPdf = async () => {
    if (pages.length === 0) return;
    setExportingPdf(true);
    try {
      const { blob } = await exportPagesToPdf(pages, pdfQuality);
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `${documentTitle.trim() || 'LumenScan-Document'}.pdf`;
      a.click();
      URL.revokeObjectURL(url);
    } finally {
      setExportingPdf(false);
    }
  };

  const handleDownloadPng = () => {
    if (!activePage) return;
    const a = document.createElement('a');
    a.href = activePage.processedDataUrl;
    a.download = `${documentTitle.trim() || 'LumenScan'}-page-${activePageIndex + 1}.jpg`;
    a.click();
  };

  const handleUploadDrive = async () => {
    if (pages.length === 0) return;
    setExportingPdf(true);
    try {
      const { blob } = await exportPagesToPdf(pages, pdfQuality);
      const fileName = `${documentTitle.trim() || 'LumenScan-Document'}.pdf`;
      await onSaveToDrive(blob, fileName);
    } finally {
      setExportingPdf(false);
    }
  };

  const safeAdjustments = useMemo(
    () => activePage?.adjustments || { brightness: 0, contrast: 0, sharpness: 25 },
    [activePage?.adjustments]
  );

  if (!activePage) return null;

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
      {/* Left/Center Main Preview Stage */}
      <div className="flex flex-col gap-4 lg:col-span-7 xl:col-span-8">
        <div className="gloss-panel flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200/80 px-4 py-3 dark:border-white/10">
          <input
            type="text"
            value={documentTitle}
            onChange={(e) => onTitleChange(e.target.value)}
            aria-label="Document title"
            placeholder="Untitled Scan"
            className="min-w-0 flex-1 bg-transparent font-display text-base font-semibold text-slate-900 outline-none placeholder:text-slate-400 dark:text-slate-100"
          />

          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              onMouseDown={() => setComparingOriginal(true)}
              onMouseUp={() => setComparingOriginal(false)}
              onMouseLeave={() => setComparingOriginal(false)}
              onTouchStart={() => setComparingOriginal(true)}
              onTouchEnd={() => setComparingOriginal(false)}
              className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
            >
              <Eye className="h-3.5 w-3.5" />
              <span>{comparingOriginal ? 'Showing Original' : 'Hold to Compare'}</span>
            </button>

            <button
              type="button"
              onClick={() => onEditCrop(activePageIndex)}
              className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
            >
              <Crop className="h-3.5 w-3.5 text-sky-500" />
              <span>Edit Points</span>
            </button>
          </div>
        </div>

        {/* Rendered Document Viewport */}
        <div className="relative flex min-h-[420px] items-center justify-center rounded-2xl border border-slate-200/80 bg-slate-900/95 p-4 sm:p-6 dark:border-white/10 dark:bg-black/60">
          {processingFilter && (
            <div className="absolute right-4 top-4 z-10 inline-flex items-center gap-2 rounded-xl bg-black/75 px-3 py-1.5 text-xs font-medium text-white backdrop-blur-md">
              <Loader2 className="h-3.5 w-3.5 animate-spin text-sky-400" />
              <span>Applying filter…</span>
            </div>
          )}

          <img
            src={comparingOriginal && warpedPreviewUrl ? warpedPreviewUrl : activePage.processedDataUrl}
            alt={`${documentTitle} page ${activePageIndex + 1}`}
            className="max-h-[58vh] w-auto rounded-lg object-contain shadow-2xl"
          />
        </div>

        {/* Multi-page Strip */}
        <div className="gloss-panel flex items-center gap-3 overflow-x-auto rounded-2xl border border-slate-200/80 p-3 dark:border-white/10">
          {pages.map((p, idx) => {
            const active = idx === activePageIndex;
            return (
              <div key={p.id} className="relative shrink-0">
                <button
                  type="button"
                  onClick={() => onSelectPage(idx)}
                  className={`group flex flex-col items-center gap-1.5 rounded-xl border p-1.5 transition-all ${
                    active
                      ? 'border-sky-500 bg-sky-500/15'
                      : 'border-slate-200 bg-white/60 hover:border-slate-300 dark:border-white/10 dark:bg-white/5 dark:hover:border-white/25'
                  }`}
                >
                  <img
                    src={p.processedDataUrl}
                    alt={`Page ${idx + 1}`}
                    className="h-16 w-12 rounded-md object-cover"
                  />
                  <span className="text-[11px] font-medium text-slate-600 dark:text-slate-300 tabular-nums">
                    Page {idx + 1}
                  </span>
                </button>
                {pages.length > 1 && (
                  <button
                    type="button"
                    onClick={() => onDeletePage(idx)}
                    aria-label={`Remove page ${idx + 1}`}
                    className="absolute -right-1.5 -top-1.5 flex h-6 w-6 items-center justify-center rounded-full bg-slate-900 text-white shadow hover:bg-rose-600"
                  >
                    <Trash2 className="h-3 w-3" />
                  </button>
                )}
              </div>
            );
          })}

          <button
            type="button"
            onClick={onAddPage}
            className="flex h-[86px] w-16 shrink-0 flex-col items-center justify-center gap-1 rounded-xl border border-dashed border-slate-300 text-xs font-medium text-slate-600 transition-colors hover:border-sky-500 hover:text-sky-600 dark:border-white/20 dark:text-slate-300 dark:hover:border-sky-400 dark:hover:text-sky-400"
          >
            <Plus className="h-4 w-4" />
            <span>Add</span>
          </button>

          {pages.length === 2 && (
            <button
              type="button"
              onClick={onMergeIdCards}
              className="flex h-[86px] shrink-0 flex-col items-center justify-center gap-1 rounded-xl border border-sky-500/30 bg-sky-500/10 px-3 text-xs font-medium text-sky-700 transition-colors hover:bg-sky-500/20 dark:text-sky-300 whitespace-nowrap"
            >
              <Columns2 className="h-4 w-4" />
              <span>Merge ID Card</span>
            </button>
          )}
        </div>
      </div>

      {/* Right Control Rail: Filters, Sliders, Export */}
      <div className="flex flex-col gap-4 lg:col-span-5 xl:col-span-4">
        {/* Processing Modes */}
        <div className="gloss-panel rounded-2xl border border-slate-200/80 p-4 dark:border-white/10">
          <div className="flex items-center justify-between">
            <h3 className="font-display text-sm font-semibold text-slate-900 dark:text-slate-100">
              Clarity Filters
            </h3>
            <span className="text-xs text-slate-500 dark:text-slate-400">
              {FILTER_OPTIONS.find((f) => f.id === activePage.filter)?.hint}
            </span>
          </div>

          <div className="mt-3 grid grid-cols-5 gap-2">
            {FILTER_OPTIONS.map((opt) => {
              const selected = activePage.filter === opt.id;
              const thumb = filterThumbs[opt.id] || activePage.processedDataUrl;
              return (
                <button
                  key={opt.id}
                  type="button"
                  onClick={() => applyFilterToActivePage(opt.id, safeAdjustments)}
                  className={`flex flex-col items-center gap-1.5 rounded-xl border p-1.5 transition-all ${
                    selected
                      ? 'border-sky-500 bg-sky-500/15 shadow-sm'
                      : 'border-slate-200 bg-white/60 hover:border-slate-300 dark:border-white/10 dark:bg-white/5 dark:hover:border-white/20'
                  }`}
                >
                  <img
                    src={thumb}
                    alt={opt.label}
                    className="h-14 w-full rounded-lg object-cover"
                  />
                  <span className="w-full truncate text-center text-[11px] font-medium text-slate-700 dark:text-slate-200">
                    {opt.label}
                  </span>
                </button>
              );
            })}
          </div>
        </div>

        {/* Fine-tune Sliders */}
        <div className="gloss-panel rounded-2xl border border-slate-200/80 p-4 dark:border-white/10">
          <div className="flex items-center gap-2">
            <SlidersHorizontal className="h-4 w-4 text-sky-500" />
            <h3 className="font-display text-sm font-semibold text-slate-900 dark:text-slate-100">
              Fine Adjustments
            </h3>
          </div>

          <div className="mt-4 flex flex-col gap-3.5">
            <label className="flex flex-col gap-1">
              <div className="flex justify-between text-xs text-slate-600 dark:text-slate-300 tabular-nums">
                <span>Contrast</span>
                <span>{safeAdjustments.contrast > 0 ? `+${safeAdjustments.contrast}` : safeAdjustments.contrast}</span>
              </div>
              <input
                type="range"
                min={-35}
                max={35}
                value={safeAdjustments.contrast}
                onChange={(e) => {
                  const next = { ...safeAdjustments, contrast: Number(e.target.value) };
                  applyFilterToActivePage(activePage.filter, next);
                }}
                className="accent-sky-500"
              />
            </label>

            <label className="flex flex-col gap-1">
              <div className="flex justify-between text-xs text-slate-600 dark:text-slate-300 tabular-nums">
                <span>Brightness</span>
                <span>{safeAdjustments.brightness > 0 ? `+${safeAdjustments.brightness}` : safeAdjustments.brightness}</span>
              </div>
              <input
                type="range"
                min={-35}
                max={35}
                value={safeAdjustments.brightness}
                onChange={(e) => {
                  const next = { ...safeAdjustments, brightness: Number(e.target.value) };
                  applyFilterToActivePage(activePage.filter, next);
                }}
                className="accent-sky-500"
              />
            </label>

            <label className="flex flex-col gap-1">
              <div className="flex justify-between text-xs text-slate-600 dark:text-slate-300 tabular-nums">
                <span>Sharpness</span>
                <span>{safeAdjustments.sharpness}%</span>
              </div>
              <input
                type="range"
                min={0}
                max={100}
                value={safeAdjustments.sharpness}
                onChange={(e) => {
                  const next = { ...safeAdjustments, sharpness: Number(e.target.value) };
                  applyFilterToActivePage(activePage.filter, next);
                }}
                className="accent-sky-500"
              />
            </label>
          </div>
        </div>

        {/* Export & Cloud Sync */}
        <div className="gloss-panel rounded-2xl border border-slate-200/80 p-4 dark:border-white/10">
          <div className="flex items-center justify-between">
            <h3 className="font-display text-sm font-semibold text-slate-900 dark:text-slate-100">
              Export & Cloud Sync
            </h3>
            <span className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
              {pages.length} {pages.length === 1 ? 'page' : 'pages'} · {formatBytes(estimatedPdfSize)}
            </span>
          </div>

          <div className="mt-3 grid grid-cols-3 gap-1 rounded-xl bg-slate-200/70 p-1 dark:bg-white/5">
            {(['high', 'medium', 'compact'] as PdfQuality[]).map((q) => (
              <button
                key={q}
                type="button"
                onClick={() => setPdfQuality(q)}
                className={`min-h-[36px] rounded-lg px-2 py-1 text-xs font-medium capitalize transition-colors whitespace-nowrap ${
                  pdfQuality === q
                    ? 'bg-white text-slate-900 shadow-sm dark:bg-slate-800 dark:text-white'
                    : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
                }`}
              >
                {q}
              </button>
            ))}
          </div>

          <div className="mt-4 flex flex-col gap-2.5">
            <button
              type="button"
              onClick={handleUploadDrive}
              disabled={exportingPdf || driveUploading}
              className="gloss-button-primary flex min-h-[46px] w-full items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold text-white transition-transform active:scale-[0.98] disabled:opacity-60"
            >
              {driveUploading ? (
                <Loader2 className="h-4 w-4 animate-spin" />
              ) : (
                <CloudUpload className="h-4 w-4" />
              )}
              <span>
                {driveUploading
                  ? 'Uploading to Drive…'
                  : isDriveSignedIn
                    ? 'Export PDF to Google Drive'
                    : 'Connect Google Drive & Export'}
              </span>
            </button>

            <div className="grid grid-cols-2 gap-2.5">
              <button
                type="button"
                onClick={handleDownloadPdf}
                disabled={exportingPdf}
                className="flex min-h-[44px] items-center justify-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-2 text-xs font-semibold text-slate-800 transition-colors hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-100 dark:hover:bg-white/10 whitespace-nowrap"
              >
                <FileDown className="h-4 w-4 text-sky-500" />
                <span>Download PDF</span>
              </button>

              <button
                type="button"
                onClick={handleDownloadPng}
                className="flex min-h-[44px] items-center justify-center gap-1.5 rounded-xl border border-slate-300 bg-white/80 px-3 py-2 text-xs font-semibold text-slate-800 transition-colors hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-100 dark:hover:bg-white/10 whitespace-nowrap"
              >
                <Download className="h-4 w-4 text-sky-500" />
                <span>Save Image</span>
              </button>
            </div>

            <button
              type="button"
              onClick={onSaveToLibrary}
              className="flex min-h-[40px] w-full items-center justify-center rounded-xl border border-slate-200 px-3 py-2 text-xs font-medium text-slate-600 transition-colors hover:bg-slate-100 dark:border-white/10 dark:text-slate-300 dark:hover:bg-white/10"
            >
              Save to Local Library
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
