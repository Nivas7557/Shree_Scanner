import React, { useEffect, useState } from 'react';
import { Download, ExternalLink, FileUp, Loader2, X } from 'lucide-react';
import type { DriveFileItem } from '../types/scanner';
import { downloadDriveFile } from '../services/googleDrive';
import { importPdfToPageImages, formatBytes } from '../utils/pdfExport';

interface DriveFileViewerModalProps {
  file: DriveFileItem | null;
  accessToken: string | null;
  onClose: () => void;
  onImportPages: (title: string, pageImages: string[]) => void;
}

export const DriveFileViewerModal: React.FC<DriveFileViewerModalProps> = ({
  file,
  accessToken,
  onClose,
  onImportPages,
}) => {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [previewUrls, setPreviewUrls] = useState<string[]>([]);

  useEffect(() => {
    if (!file || !accessToken) return;
    let cancelled = false;
    const objectUrls: string[] = [];

    const loadPreview = async () => {
      setLoading(true);
      setError(null);
      setPreviewUrls([]);
      try {
        const blob = await downloadDriveFile(accessToken, file.id);
        if (cancelled) return;

        if (file.mimeType === 'application/pdf') {
          const buffer = await blob.arrayBuffer();
          const pages = await importPdfToPageImages(buffer, 10);
          if (!cancelled) {
            setPreviewUrls(pages.map((p) => p.dataUrl));
          }
        } else {
          const url = URL.createObjectURL(blob);
          objectUrls.push(url);
          if (!cancelled) {
            setPreviewUrls([url]);
          }
        }
      } catch (err) {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Unable to preview this file.');
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    };

    loadPreview();

    return () => {
      cancelled = true;
      objectUrls.forEach((u) => URL.revokeObjectURL(u));
    };
  }, [file, accessToken]);

  if (!file) return null;

  const handleImport = () => {
    if (previewUrls.length === 0) return;
    const cleanTitle = file.name.replace(/\.(pdf|png|jpg|jpeg|webp)$/i, '');
    onImportPages(cleanTitle, previewUrls);
    onClose();
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-md"
      role="dialog"
      aria-modal="true"
      aria-label={`Viewing ${file.name}`}
    >
      <div className="gloss-panel flex max-h-[90vh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-slate-200/80 dark:border-white/10">
        <div className="flex items-center justify-between gap-4 border-b border-slate-200/80 px-5 py-4 dark:border-white/10">
          <div className="min-w-0">
            <h2 className="truncate font-display text-base font-semibold text-slate-900 dark:text-slate-100">
              {file.name}
            </h2>
            <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 tabular-nums">
              {file.mimeType === 'application/pdf' ? 'PDF Document' : 'Image'}
              {file.size ? ` · ${formatBytes(Number(file.size))}` : ''}
            </p>
          </div>
          <div className="flex items-center gap-2 shrink-0">
            {file.webViewLink && (
              <a
                href={file.webViewLink}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
              >
                <ExternalLink className="h-3.5 w-3.5" />
                <span>Open in Drive</span>
              </a>
            )}
            <button
              type="button"
              onClick={handleImport}
              disabled={loading || previewUrls.length === 0}
              className="gloss-button-primary inline-flex min-h-[40px] items-center gap-1.5 rounded-xl px-4 py-1.5 text-xs font-semibold text-white disabled:opacity-50 whitespace-nowrap"
            >
              <FileUp className="h-3.5 w-3.5" />
              <span>Import to Scanner</span>
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close preview"
              className="flex h-10 w-10 items-center justify-center rounded-xl text-slate-500 hover:bg-slate-200/60 dark:text-slate-400 dark:hover:bg-white/10"
            >
              <X className="h-5 w-5" />
            </button>
          </div>
        </div>

        <div className="flex-1 overflow-y-auto bg-slate-100/70 p-6 dark:bg-black/40">
          {loading && (
            <div className="flex h-64 flex-col items-center justify-center gap-3 text-sm text-slate-500 dark:text-slate-400">
              <Loader2 className="h-6 w-6 animate-spin text-sky-500" />
              <span>Loading document from Google Drive…</span>
            </div>
          )}

          {error && (
            <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-600 dark:text-rose-300">
              {error}
            </div>
          )}

          {!loading && !error && previewUrls.length > 0 && (
            <div className="flex flex-col items-center gap-6">
              {previewUrls.map((url, idx) => (
                <div key={idx} className="w-full max-w-2xl overflow-hidden rounded-xl border border-slate-200 bg-white shadow-lg dark:border-white/10">
                  <div className="flex items-center justify-between border-b border-slate-100 px-4 py-2 text-xs text-slate-500 dark:border-white/10 dark:bg-slate-900 dark:text-slate-400 tabular-nums">
                    <span>Page {idx + 1} of {previewUrls.length}</span>
                    <a
                      href={url}
                      download={`${file.name.replace(/\.[^.]+$/, '')}-p${idx + 1}.jpg`}
                      className="inline-flex items-center gap-1 font-medium text-sky-600 hover:underline dark:text-sky-400"
                    >
                      <Download className="h-3.5 w-3.5" />
                      <span>Save Image</span>
                    </a>
                  </div>
                  <img
                    src={url}
                    alt={`${file.name} page ${idx + 1}`}
                    referrerPolicy="no-referrer"
                    className="w-full object-contain"
                  />
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
