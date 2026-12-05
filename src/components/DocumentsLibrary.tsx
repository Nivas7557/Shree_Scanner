import React, { useState } from 'react';
import { CloudUpload, FileDown, FolderOpen, Pencil, Trash2 } from 'lucide-react';
import type { SavedDocument } from '../types/scanner';
import { exportPagesToPdf } from '../utils/pdfExport';
import { ConfirmDialog } from './ConfirmDialog';

interface DocumentsLibraryProps {
  documents: SavedDocument[];
  onOpenDocument: (doc: SavedDocument) => void;
  onDeleteDocument: (id: string) => Promise<void>;
  onUploadDocumentToDrive: (doc: SavedDocument) => Promise<void>;
  onStartNewScan: () => void;
}

export const DocumentsLibrary: React.FC<DocumentsLibraryProps> = ({
  documents,
  onOpenDocument,
  onDeleteDocument,
  onUploadDocumentToDrive,
  onStartNewScan,
}) => {
  const [deletingDoc, setDeletingDoc] = useState<SavedDocument | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const handleDownload = async (doc: SavedDocument) => {
    setBusyId(doc.id);
    try {
      const { blob } = await exportPagesToPdf(doc.pages, 'high');
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `${doc.title || 'LumenScan-Document'}.pdf`;
      a.click();
      URL.revokeObjectURL(url);
    } finally {
      setBusyId(null);
    }
  };

  if (documents.length === 0) {
    return (
      <div className="gloss-panel mx-auto flex max-w-2xl flex-col items-center rounded-2xl border border-slate-200/80 px-6 py-12 text-center dark:border-white/10">
        <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-sky-500/15 text-sky-500">
          <FolderOpen className="h-7 w-7" />
        </div>
        <h2 className="mt-5 font-display text-2xl font-semibold text-slate-900 dark:text-slate-100">
          Your Saved Scans Appear Here
        </h2>
        <p className="mt-2 max-w-md text-sm leading-relaxed text-slate-600 dark:text-slate-400">
          Scan a document from your camera, upload an image or PDF, or load one of the sample documents in the Scanner tab and click Save to Local Library.
        </p>
        <button
          type="button"
          onClick={onStartNewScan}
          className="gloss-button-primary mt-6 min-h-[44px] rounded-xl px-6 py-2.5 text-sm font-semibold text-white"
        >
          Open Scanner Studio
        </button>
      </div>
    );
  }

  return (
    <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
      {documents.map((doc) => {
        const cover = doc.pages[0]?.processedDataUrl;
        const isBusy = busyId === doc.id;
        return (
          <div
            key={doc.id}
            className="gloss-panel flex flex-col overflow-hidden rounded-2xl border border-slate-200/80 dark:border-white/10"
          >
            <button
              type="button"
              onClick={() => onOpenDocument(doc)}
              className="group relative flex h-52 w-full items-center justify-center overflow-hidden bg-slate-950/90 p-4 text-left"
            >
              {cover && (
                <img
                  src={cover}
                  alt={doc.title}
                  className="h-full w-auto rounded-md object-contain shadow-lg transition-transform duration-200 group-hover:scale-[1.03]"
                />
              )}
            </button>

            <div className="flex flex-1 flex-col justify-between p-4">
              <div>
                <h3 className="truncate font-display text-base font-semibold text-slate-900 dark:text-slate-100">
                  {doc.title}
                </h3>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                  {doc.pages.length} {doc.pages.length === 1 ? 'page' : 'pages'} ·{' '}
                  {new Date(doc.updatedAt).toLocaleDateString()}
                  {doc.driveFileId ? ' · Synced to Drive' : ''}
                </p>
              </div>

              <div className="mt-4 flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => onOpenDocument(doc)}
                  className="inline-flex min-h-[40px] flex-1 items-center justify-center gap-1.5 rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
                >
                  <Pencil className="h-3.5 w-3.5" />
                  <span>Edit</span>
                </button>

                <button
                  type="button"
                  onClick={() => handleDownload(doc)}
                  disabled={isBusy}
                  aria-label={`Download ${doc.title} PDF`}
                  className="flex h-10 w-10 items-center justify-center rounded-xl border border-slate-300 text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10"
                >
                  <FileDown className="h-4 w-4" />
                </button>

                <button
                  type="button"
                  onClick={async () => {
                    setBusyId(doc.id);
                    try {
                      await onUploadDocumentToDrive(doc);
                    } finally {
                      setBusyId(null);
                    }
                  }}
                  disabled={isBusy}
                  aria-label={`Export ${doc.title} to Google Drive`}
                  className="flex h-10 w-10 items-center justify-center rounded-xl border border-slate-300 text-sky-600 hover:bg-sky-500/10 dark:border-white/15 dark:text-sky-400"
                >
                  <CloudUpload className="h-4 w-4" />
                </button>

                <button
                  type="button"
                  onClick={() => setDeletingDoc(doc)}
                  aria-label={`Delete ${doc.title}`}
                  className="flex h-10 w-10 items-center justify-center rounded-xl border border-slate-300 text-slate-500 hover:border-rose-500/40 hover:bg-rose-500/10 hover:text-rose-500 dark:border-white/15 dark:text-slate-400 dark:hover:text-rose-400"
                >
                  <Trash2 className="h-4 w-4" />
                </button>
              </div>
            </div>
          </div>
        );
      })}

      <ConfirmDialog
        open={Boolean(deletingDoc)}
        title="Delete saved scan?"
        description={
          deletingDoc
            ? `Remove "${deletingDoc.title}" from your local library? Files already exported to Google Drive will not be affected.`
            : ''
        }
        confirmLabel="Delete Scan"
        onConfirm={async () => {
          if (!deletingDoc) return;
          await onDeleteDocument(deletingDoc.id);
          setDeletingDoc(null);
        }}
        onCancel={() => setDeletingDoc(null)}
      />
    </div>
  );
};
