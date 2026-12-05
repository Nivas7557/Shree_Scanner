import { jsPDF } from 'jspdf';
import * as pdfjsLib from 'pdfjs-dist';
import pdfWorkerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import type { PdfQuality, ScanPage } from '../types/scanner';
import { loadImageElement } from './imageProcessing';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorkerUrl;

const QUALITY_MAP: Record<PdfQuality, number> = {
  high: 0.92,
  medium: 0.72,
  compact: 0.45,
};

/**
 * Compiles one or more ScanPages into a real multi-page PDF Blob with adjustable JPEG compression.
 */
export async function exportPagesToPdf(
  pages: ScanPage[],
  quality: PdfQuality = 'high'
): Promise<{ blob: Blob; sizeBytes: number }> {
  if (pages.length === 0) {
    throw new Error('No pages to export');
  }

  const jpegQuality = QUALITY_MAP[quality];
  const scaleDown = quality === 'compact' ? 0.7 : quality === 'medium' ? 0.85 : 1;

  let doc: jsPDF | null = null;

  for (let i = 0; i < pages.length; i++) {
    const img = await loadImageElement(pages[i].processedDataUrl);
    const w = Math.max(100, Math.round(img.naturalWidth * scaleDown));
    const h = Math.max(100, Math.round(img.naturalHeight * scaleDown));

    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const ctx = c.getContext('2d');
    if (ctx) {
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, w, h);
      ctx.drawImage(img, 0, 0, w, h);
    }
    const compressedUrl = c.toDataURL('image/jpeg', jpegQuality);

    // Compute PDF page size in mm preserving aspect ratio around A4 width/height
    const isLandscape = w > h;
    const targetLongMm = 297;
    const targetShortMm = Math.round((Math.min(w, h) / Math.max(w, h)) * targetLongMm);
    const pageWmm = isLandscape ? targetLongMm : targetShortMm;
    const pageHmm = isLandscape ? targetShortMm : targetLongMm;

    if (!doc) {
      doc = new jsPDF({
        orientation: isLandscape ? 'landscape' : 'portrait',
        unit: 'mm',
        format: [pageWmm, pageHmm],
        compress: true,
      });
    } else {
      doc.addPage([pageWmm, pageHmm], isLandscape ? 'landscape' : 'portrait');
    }

    doc.addImage(compressedUrl, 'JPEG', 0, 0, pageWmm, pageHmm, undefined, 'FAST');
  }

  const blob = doc!.output('blob');
  return { blob, sizeBytes: blob.size };
}

/**
 * Renders every page of an imported PDF ArrayBuffer into data URL images so users can re-crop or re-filter them.
 */
export async function importPdfToPageImages(
  buffer: ArrayBuffer,
  maxPages = 12
): Promise<Array<{ dataUrl: string; width: number; height: number }>> {
  const loadingTask = pdfjsLib.getDocument({ data: new Uint8Array(buffer) });
  const pdf = await loadingTask.promise;
  const count = Math.min(pdf.numPages, maxPages);
  const results: Array<{ dataUrl: string; width: number; height: number }> = [];

  for (let pageNum = 1; pageNum <= count; pageNum++) {
    const page = await pdf.getPage(pageNum);
    const viewport = page.getViewport({ scale: 1.8 });
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(viewport.width);
    canvas.height = Math.round(viewport.height);
    const ctx = canvas.getContext('2d');
    if (!ctx) continue;

    await page.render({ canvasContext: ctx, viewport, canvas }).promise;
    results.push({
      dataUrl: canvas.toDataURL('image/jpeg', 0.92),
      width: canvas.width,
      height: canvas.height,
    });
  }

  return results;
}

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 KB';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
