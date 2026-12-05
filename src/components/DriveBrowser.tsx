import React, { useCallback, useEffect, useState } from 'react';
import {
  Cloud,
  Eye,
  FileText,
  FileUp,
  FolderOpen,
  Image as ImageIcon,
  Loader2,
  LogOut,
  RefreshCw,
  Search,
  Trash2,
} from 'lucide-react';
import type { User } from 'firebase/auth';
import type { DriveFileItem } from '../types/scanner';
import {
  deleteDriveFile,
  downloadDriveFile,
  ensureLumenScanFolder,
  listDriveDocuments,
} from '../services/googleDrive';
import { formatBytes, importPdfToPageImages } from '../utils/pdfExport';
import { GoogleSignInButton } from './GoogleSignInButton';
import { ConfirmDialog } from './ConfirmDialog';
import { DriveFileViewerModal } from './DriveFileViewerModal';

interface DriveBrowserProps {
  user: User | null;
  accessToken: string | null;
  signingIn: boolean;
  onSignIn: () => Promise<void>;
  onSignOut: () => Promise<void>;
  onTokenExpired: () => void;
  onImportPages: (title: string, pageDataUrls: string[]) => void;
}

export const DriveBrowser: React.FC<DriveBrowserProps> = ({
  user,
  accessToken,
  signingIn,
  onSignIn,
  onSignOut,
  onTokenExpired,
  onImportPages,
}) => {
  const [scope, setScope] = useState<'folder' | 'all'>('folder');
  const [folderId, setFolderId] = useState<string | null>(null);
  const [files, setFiles] = useState<DriveFileItem[]>([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [loading, setLoading] = useState(false);
  const [importingId, setImportingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const [viewingFile, setViewingFile] = useState<DriveFileItem | null>(null);
  const [deletingFile, setDeletingFile] = useState<DriveFileItem | null>(null);
  const [deletingBusy, setDeletingBusy] = useState(false);

  const fetchFiles = useCallback(async () => {
    if (!accessToken) return;
    setLoading(true);
    setError(null);
    try {
      let targetFolderId = folderId;
      if (scope === 'folder' && !targetFolderId) {
        targetFolderId = await ensureLumenScanFolder(accessToken);
        setFolderId(targetFolderId);
      }
      const list = await listDriveDocuments(accessToken, {
        scope,
        folderId: targetFolderId || undefined,
        searchQuery,
      });
      setFiles(list);
    } catch (err) {
      if (err instanceof Error && err.message === 'AUTH_EXPIRED') {
        onTokenExpired();
      } else {
        setError(err instanceof Error ? err.message : 'Unable to load files from Google Drive.');
      }
    } finally {
      setLoading(false);
    }
  }, [accessToken, folderId, onTokenExpired, scope, searchQuery]);

  useEffect(() => {
    if (accessToken) {
      fetchFiles();
    } else {
      setFiles([]);
      setFolderId(null);
    }
  }, [accessToken, scope, fetchFiles]);

  const handleImportFile = async (file: DriveFileItem) => {
    if (!accessToken) return;
    setImportingId(file.id);
    setError(null);
    try {
      const blob = await downloadDriveFile(accessToken, file.id);
      const cleanTitle = file.name.replace(/\.(pdf|png|jpg|jpeg|webp)$/i, '');

      if (file.mimeType === 'application/pdf') {
        const buffer = await blob.arrayBuffer();
        const pages = await importPdfToPageImages(buffer, 10);
        if (pages.length === 0) {
          throw new Error('This PDF did not contain any readable pages.');
        }
        onImportPages(
          cleanTitle,
          pages.map((p) => p.dataUrl)
        );
      } else {
        const dataUrl = await new Promise<string>((resolve, reject) => {
          const reader = new FileReader();
          reader.onload = () => resolve(String(reader.result));
          reader.onerror = () => reject(new Error('Failed to read image file'));
          reader.readAsDataURL(blob);
        });
        onImportPages(cleanTitle, [dataUrl]);
      }
    } catch (err) {
      if (err instanceof Error && err.message === 'AUTH_EXPIRED') {
        onTokenExpired();
      } else {
        setError(err instanceof Error ? err.message : 'Failed to import file from Google Drive.');
      }
    } finally {
      setImportingId(null);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deletingFile || !accessToken) return;
    setDeletingBusy(true);
    try {
      await deleteDriveFile(accessToken, deletingFile.id);
      setFiles((prev) => prev.filter((f) => f.id !== deletingFile.id));
      setDeletingFile(null);
    } catch (err) {
      if (err instanceof Error && err.message === 'AUTH_EXPIRED') {
        onTokenExpired();
      } else {
        setError(err instanceof Error ? err.message : 'Failed to delete file from Google Drive.');
      }
    } finally {
      setDeletingBusy(false);
    }
  };

  if (!accessToken) {
    return (
      <div className="gloss-panel mx-auto flex max-w-2xl flex-col items-center rounded-2xl border border-slate-200/80 px-6 py-12 text-center dark:border-white/10">
        <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-sky-500/15 text-sky-500">
          <Cloud className="h-7 w-7" />
        </div>
        <h2 className="mt-5 font-display text-2xl font-semibold text-slate-900 dark:text-slate-100">
          Sync with Google Drive
        </h2>
        <p className="mt-2 max-w-md text-sm leading-relaxed text-slate-600 dark:text-slate-400">
          Connect your Google account to export scanned PDFs directly into a dedicated LumenScan folder, view stored documents, and import existing PDFs or photos back into the crop & filter studio.
        </p>
        <div className="mt-6">
          <GoogleSignInButton onClick={onSignIn} loading={signingIn} />
        </div>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-5">
      {/* Drive Account & Filter Bar */}
      <div className="gloss-panel flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200/80 p-4 dark:border-white/10">
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center gap-1 rounded-xl bg-slate-200/70 p-1 dark:bg-white/5">
            <button
              type="button"
              onClick={() => setScope('folder')}
              className={`min-h-[38px] rounded-lg px-3 py-1.5 text-xs font-medium transition-colors whitespace-nowrap ${
                scope === 'folder'
                  ? 'bg-white text-slate-900 shadow-sm dark:bg-slate-800 dark:text-white'
                  : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              }`}
            >
              LumenScan Folder
            </button>
            <button
              type="button"
              onClick={() => setScope('all')}
              className={`min-h-[38px] rounded-lg px-3 py-1.5 text-xs font-medium transition-colors whitespace-nowrap ${
                scope === 'all'
                  ? 'bg-white text-slate-900 shadow-sm dark:bg-slate-800 dark:text-white'
                  : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              }`}
            >
              All Drive PDFs & Images
            </button>
          </div>

          <form
            onSubmit={(e) => {
              e.preventDefault();
              fetchFiles();
            }}
            className="flex items-center gap-2 rounded-xl border border-slate-300 bg-white/80 px-3 py-1.5 dark:border-white/15 dark:bg-white/5"
          >
            <Search className="h-4 w-4 text-slate-400" />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search Drive files…"
              className="w-40 bg-transparent text-xs text-slate-800 outline-none placeholder:text-slate-400 sm:w-56 dark:text-slate-100"
            />
          </form>

          <button
            type="button"
            onClick={fetchFiles}
            disabled={loading}
            aria-label="Refresh Google Drive files"
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            <span>Refresh</span>
          </button>
        </div>

        <div className="flex items-center gap-3">
          {user && (
            <span className="text-xs text-slate-500 dark:text-slate-400">
              {user.displayName || user.email}
            </span>
          )}
          <button
            type="button"
            onClick={onSignOut}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
          >
            <LogOut className="h-3.5 w-3.5" />
            <span>Sign out</span>
          </button>
        </div>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-600 dark:text-rose-300">
          {error}
        </div>
      )}

      {/* File List */}
      <div className="gloss-panel overflow-hidden rounded-2xl border border-slate-200/80 dark:border-white/10">
        {loading && files.length === 0 ? (
          <div className="flex h-52 flex-col items-center justify-center gap-3 text-sm text-slate-500 dark:text-slate-400">
            <Loader2 className="h-6 w-6 animate-spin text-sky-500" />
            <span>Loading Google Drive files…</span>
          </div>
        ) : files.length === 0 ? (
          <div className="flex h-52 flex-col items-center justify-center gap-2 px-6 text-center">
            <FolderOpen className="h-8 w-8 text-slate-400" />
            <p className="font-display text-base font-medium text-slate-700 dark:text-slate-200">
              No matching documents found
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              {scope === 'folder'
                ? 'Export a scanned PDF from the Scanner tab or switch to All Drive PDFs & Images.'
                : 'Try clearing your search filter to see your PDFs and images.'}
            </p>
          </div>
        ) : (
          <div className="divide-y divide-slate-200/80 dark:divide-white/10">
            {files.map((file) => {
              const isPdf = file.mimeType === 'application/pdf';
              const isImporting = importingId === file.id;
              return (
                <div
                  key={file.id}
                  className="flex flex-wrap items-center justify-between gap-4 px-5 py-3.5 transition-colors hover:bg-slate-100/70 dark:hover:bg-white/5"
                >
                  <div className="flex min-w-0 flex-1 items-center gap-3.5">
                    <div
                      className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl ${
                        isPdf
                          ? 'bg-rose-500/15 text-rose-500 dark:text-rose-400'
                          : 'bg-sky-500/15 text-sky-500 dark:text-sky-400'
                      }`}
                    >
                      {isPdf ? (
                        <FileText className="h-5 w-5" />
                      ) : (
                        <ImageIcon className="h-5 w-5" />
                      )}
                    </div>
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium text-slate-900 dark:text-slate-100">
                        {file.name}
                      </p>
                      <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                        {isPdf ? 'PDF' : 'Image'}
                        {file.size ? ` · ${formatBytes(Number(file.size))}` : ''}
                        {file.modifiedTime
                          ? ` · ${new Date(file.modifiedTime).toLocaleDateString()}`
                          : ''}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-2 shrink-0">
                    <button
                      type="button"
                      onClick={() => setViewingFile(file)}
                      className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap"
                    >
                      <Eye className="h-3.5 w-3.5" />
                      <span>View</span>
                    </button>

                    <button
                      type="button"
                      onClick={() => handleImportFile(file)}
                      disabled={isImporting}
                      className="gloss-button-primary inline-flex min-h-[40px] items-center gap-1.5 rounded-xl px-3.5 py-1.5 text-xs font-semibold text-white disabled:opacity-50 whitespace-nowrap"
                    >
                      {isImporting ? (
                        <Loader2 className="h-3.5 w-3.5 animate-spin" />
                      ) : (
                        <FileUp className="h-3.5 w-3.5" />
                      )}
                      <span>{isImporting ? 'Importing…' : 'Import'}</span>
                    </button>

                    <button
                      type="button"
                      onClick={() => setDeletingFile(file)}
                      aria-label={`Delete ${file.name} from Google Drive`}
                      className="flex h-10 w-10 items-center justify-center rounded-xl border border-slate-300 text-slate-500 transition-colors hover:border-rose-500/40 hover:bg-rose-500/10 hover:text-rose-500 dark:border-white/15 dark:text-slate-400 dark:hover:text-rose-400"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      <DriveFileViewerModal
        file={viewingFile}
        accessToken={accessToken}
        onClose={() => setViewingFile(null)}
        onImportPages={onImportPages}
      />

      <ConfirmDialog
        open={Boolean(deletingFile)}
        title="Delete file from Google Drive?"
        description={
          deletingFile
            ? `Are you sure you want to permanently delete "${deletingFile.name}" from your Google Drive? This action cannot be undone.`
            : ''
        }
        confirmLabel="Delete from Drive"
        busy={deletingBusy}
        onConfirm={handleConfirmDelete}
        onCancel={() => setDeletingFile(null)}
      />
    </div>
  );
};
