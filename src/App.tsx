import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Camera,
  CheckCircle2,
  Cloud,
  FileText,
  FolderOpen,
  Moon,
  Plus,
  Scan,
  Sun,
  Upload,
  X,
} from 'lucide-react';
import type { User } from 'firebase/auth';
import type {
  EdgeMesh,
  FilterMode,
  SavedDocument,
  ScanPage,
} from './types/scanner';
import {
  applyDocumentFilter,
  createRotatedSourceCanvas,
  detectDocumentEdges,
  loadImageElement,
  mergeIdCardSides,
  warpDocument,
} from './utils/imageProcessing';
import { importPdfToPageImages } from './utils/pdfExport';
import { SAMPLE_DOCUMENTS } from './utils/samples';
import {
  deleteDocumentFromLibrary,
  loadSavedDocuments,
  saveDocumentToLibrary,
} from './utils/storage';
import {
  ensureLumenScanFolder,
  initDriveAuth,
  signInToGoogleDrive,
  signOutFromDrive,
  uploadFileToDrive,
} from './services/googleDrive';
import { CameraModal } from './components/CameraModal';
import { CropEditorCanvas } from './components/CropEditorCanvas';
import { DocumentsLibrary } from './components/DocumentsLibrary';
import { DriveBrowser } from './components/DriveBrowser';
import { FilterStudioPanel } from './components/FilterStudioPanel';
import { GoogleSignInButton } from './components/GoogleSignInButton';

type ActiveTab = 'scanner' | 'library' | 'drive';
type StudioStage = 'capture' | 'crop' | 'enhance';

export default function App() {
  const [darkMode, setDarkMode] = useState(true);
  const [activeTab, setActiveTab] = useState<ActiveTab>('scanner');
  const [studioStage, setStudioStage] = useState<StudioStage>('capture');

  // Active working document
  const [activeDocId, setActiveDocId] = useState<string>(() => `doc-${Date.now()}`);
  const [documentTitle, setDocumentTitle] = useState<string>('Scanned Document');
  const [pages, setPages] = useState<ScanPage[]>([]);
  const [activePageIndex, setActivePageIndex] = useState<number>(0);

  // Saved local library (IndexedDB)
  const [libraryDocs, setLibraryDocs] = useState<SavedDocument[]>([]);

  // Google Drive Auth state (token strictly in memory)
  const [driveUser, setDriveUser] = useState<User | null>(null);
  const [driveToken, setDriveToken] = useState<string | null>(null);
  const [signingInDrive, setSigningInDrive] = useState(false);
  const [driveUploading, setDriveUploading] = useState(false);

  // Modals & transient feedback
  const [cameraOpen, setCameraOpen] = useState(false);
  const [processingSource, setProcessingSource] = useState(false);
  const [banner, setBanner] = useState<{ kind: 'success' | 'error'; text: string } | null>(null);

  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // Sync Tailwind .dark class on <html>
  useEffect(() => {
    document.documentElement.classList.toggle('dark', darkMode);
  }, [darkMode]);

  // Load saved library & initialize Firebase Drive auth listener
  useEffect(() => {
    loadSavedDocuments().then(setLibraryDocs);
    const unsub = initDriveAuth(
      (user, token) => {
        setDriveUser(user);
        setDriveToken(token);
      },
      (user) => {
        setDriveUser(user);
        setDriveToken(null);
      }
    );
    return () => unsub();
  }, []);

  const showBanner = useCallback((kind: 'success' | 'error', text: string) => {
    setBanner({ kind, text });
  }, []);

  useEffect(() => {
    if (!banner) return;
    const t = setTimeout(() => setBanner(null), 5000);
    return () => clearTimeout(t);
  }, [banner]);

  /**
   * Builds a ScanPage with auto edge detection + default Magic Color preview.
   */
  const createScanPageFromDataUrl = async (
    dataUrl: string,
    pageName: string,
    initialFilter: FilterMode = 'magic'
  ): Promise<ScanPage> => {
    const img = await loadImageElement(dataUrl);
    const baseCanvas = createRotatedSourceCanvas(img, 0, 1500);
    const mesh = detectDocumentEdges(baseCanvas);
    const warped = warpDocument(baseCanvas, mesh, 1500);
    const adjustments = { brightness: 0, contrast: 0, sharpness: 25 };
    const filtered = applyDocumentFilter(warped, initialFilter, adjustments);

    return {
      id: `pg-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      name: pageName,
      sourceDataUrl: dataUrl,
      width: img.naturalWidth,
      height: img.naturalHeight,
      rotation: 0,
      mesh,
      filter: initialFilter,
      adjustments,
      processedDataUrl: filtered.toDataURL('image/jpeg', 0.92),
      createdAt: Date.now(),
    };
  };

  const ingestImages = async (
    dataUrls: string[],
    titleSuggestion?: string,
    openCropForSingle = true
  ) => {
    if (dataUrls.length === 0) return;
    setProcessingSource(true);
    try {
      const created: ScanPage[] = [];
      for (let i = 0; i < dataUrls.length; i++) {
        const page = await createScanPageFromDataUrl(
          dataUrls[i],
          `Page ${pages.length + i + 1}`
        );
        created.push(page);
      }

      if (pages.length === 0 && titleSuggestion) {
        setDocumentTitle(titleSuggestion);
        setActiveDocId(`doc-${Date.now()}`);
      }

      const nextIndex = pages.length;
      setPages((prev) => [...prev, ...created]);
      setActivePageIndex(nextIndex);
      setActiveTab('scanner');
      setStudioStage(openCropForSingle && created.length === 1 ? 'crop' : 'enhance');
    } catch (err) {
      showBanner(
        'error',
        err instanceof Error ? err.message : 'Unable to process the selected image.'
      );
    } finally {
      setProcessingSource(false);
    }
  };

  const handleFileInputChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (!files || files.length === 0) return;
    setProcessingSource(true);
    try {
      const collectedUrls: string[] = [];
      let firstTitle: string | undefined;

      for (let i = 0; i < files.length; i++) {
        const file = files[i];
        if (!firstTitle) {
          firstTitle = file.name.replace(/\.[^.]+$/, '');
        }
        if (file.type === 'application/pdf') {
          const buf = await file.arrayBuffer();
          const pdfPages = await importPdfToPageImages(buf, 12);
          collectedUrls.push(...pdfPages.map((p) => p.dataUrl));
        } else if (file.type.startsWith('image/')) {
          const url = await new Promise<string>((resolve, reject) => {
            const reader = new FileReader();
            reader.onload = () => resolve(String(reader.result));
            reader.onerror = () => reject(new Error('Failed to read image'));
            reader.readAsDataURL(file);
          });
          collectedUrls.push(url);
        }
      }
      await ingestImages(collectedUrls, firstTitle, collectedUrls.length === 1);
    } catch (err) {
      showBanner(
        'error',
        err instanceof Error ? err.message : 'Could not import selected file.'
      );
    } finally {
      e.target.value = '';
      setProcessingSource(false);
    }
  };

  const handleLoadSample = async (imageUrl: string, title: string) => {
    setProcessingSource(true);
    try {
      const res = await fetch(imageUrl);
      const blob = await res.blob();
      const dataUrl = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = () => reject(new Error('Failed to load sample'));
        reader.readAsDataURL(blob);
      });
      await ingestImages([dataUrl], title, true);
    } catch {
      showBanner('error', 'Failed to load sample document.');
    } finally {
      setProcessingSource(false);
    }
  };

  const handleApplyCrop = async () => {
    const active = pages[activePageIndex];
    if (!active) return;
    setProcessingSource(true);
    try {
      const img = await loadImageElement(active.sourceDataUrl);
      const rotated = createRotatedSourceCanvas(img, active.rotation, 1600);
      const warped = warpDocument(rotated, active.mesh, 1500);
      const filtered = applyDocumentFilter(warped, active.filter, active.adjustments);
      const processedDataUrl = filtered.toDataURL('image/jpeg', 0.92);

      setPages((prev) =>
        prev.map((p, i) => (i === activePageIndex ? { ...p, processedDataUrl } : p))
      );
      setStudioStage('enhance');
    } finally {
      setProcessingSource(false);
    }
  };

  const handleRotateActive = () => {
    const active = pages[activePageIndex];
    if (!active) return;
    const nextRot = ((active.rotation + 90) % 360) as 0 | 90 | 180 | 270;
    setPages((prev) =>
      prev.map((p, i) => (i === activePageIndex ? { ...p, rotation: nextRot } : p))
    );
  };

  const handleUpdateMesh = (mesh: EdgeMesh) => {
    setPages((prev) =>
      prev.map((p, i) => (i === activePageIndex ? { ...p, mesh } : p))
    );
  };

  const handleUpdatePage = (index: number, patch: Partial<ScanPage>) => {
    setPages((prev) => prev.map((p, i) => (i === index ? { ...p, ...patch } : p)));
  };

  const handleDeletePage = (index: number) => {
    setPages((prev) => {
      const next = prev.filter((_, i) => i !== index);
      if (next.length === 0) {
        setStudioStage('capture');
        setActivePageIndex(0);
      } else if (activePageIndex >= next.length) {
        setActivePageIndex(next.length - 1);
      }
      return next;
    });
  };

  const handleMergeIdCards = async () => {
    if (pages.length !== 2) return;
    setProcessingSource(true);
    try {
      const mergedUrl = await mergeIdCardSides(
        pages[0].processedDataUrl,
        pages[1].processedDataUrl
      );
      const mergedPage = await createScanPageFromDataUrl(mergedUrl, 'ID Card (Merged)', 'original');
      setPages([mergedPage]);
      setActivePageIndex(0);
      setDocumentTitle(`${documentTitle} — ID Merged`);
      showBanner('success', 'Front and back ID scans merged onto a single A4 page.');
    } finally {
      setProcessingSource(false);
    }
  };

  const handleStartNewScan = () => {
    setPages([]);
    setActivePageIndex(0);
    setActiveDocId(`doc-${Date.now()}`);
    setDocumentTitle('Scanned Document');
    setActiveTab('scanner');
    setStudioStage('capture');
  };

  const handleSignInDrive = async (): Promise<string | null> => {
    setSigningInDrive(true);
    try {
      const { user, accessToken } = await signInToGoogleDrive();
      setDriveUser(user);
      setDriveToken(accessToken);
      showBanner('success', `Connected Google Drive as ${user.email || user.displayName}.`);
      return accessToken;
    } catch (err) {
      showBanner(
        'error',
        err instanceof Error ? err.message : 'Google Drive sign-in was cancelled.'
      );
      return null;
    } finally {
      setSigningInDrive(false);
    }
  };

  const handleSignOutDrive = async () => {
    await signOutFromDrive();
    setDriveToken(null);
    setDriveUser(null);
    showBanner('success', 'Signed out of Google Drive.');
  };

  const handleSaveToDrive = async (pdfBlob: Blob, fileName: string) => {
    let token = driveToken;
    if (!token) {
      token = await handleSignInDrive();
      if (!token) return;
    }

    setDriveUploading(true);
    try {
      const folderId = await ensureLumenScanFolder(token);
      const uploaded = await uploadFileToDrive(token, {
        blob: pdfBlob,
        fileName,
        mimeType: 'application/pdf',
        folderId,
      });

      const docRecord: SavedDocument = {
        id: activeDocId,
        title: documentTitle.trim() || 'Scanned Document',
        pages,
        updatedAt: Date.now(),
        driveFileId: uploaded.id,
        driveWebLink: uploaded.webViewLink,
      };
      await saveDocumentToLibrary(docRecord);
      setLibraryDocs(await loadSavedDocuments());
      showBanner('success', `Exported "${uploaded.name}" to your Google Drive LumenScan folder.`);
    } catch (err) {
      if (err instanceof Error && err.message === 'AUTH_EXPIRED') {
        setDriveToken(null);
        showBanner('error', 'Your Google Drive session expired. Please sign in again.');
      } else {
        showBanner(
          'error',
          err instanceof Error ? err.message : 'Failed to upload PDF to Google Drive.'
        );
      }
    } finally {
      setDriveUploading(false);
    }
  };

  const handleSaveToLibrary = async () => {
    if (pages.length === 0) return;
    const docRecord: SavedDocument = {
      id: activeDocId,
      title: documentTitle.trim() || 'Scanned Document',
      pages,
      updatedAt: Date.now(),
    };
    await saveDocumentToLibrary(docRecord);
    setLibraryDocs(await loadSavedDocuments());
    showBanner('success', `Saved "${docRecord.title}" to your local library.`);
  };

  const handleImportFromDrive = async (title: string, pageDataUrls: string[]) => {
    setPages([]);
    setActivePageIndex(0);
    setActiveDocId(`doc-${Date.now()}`);
    setDocumentTitle(title || 'Imported from Drive');
    setProcessingSource(true);
    try {
      const created: ScanPage[] = [];
      for (let i = 0; i < pageDataUrls.length; i++) {
        const page = await createScanPageFromDataUrl(
          pageDataUrls[i],
          `Page ${i + 1}`,
          'original'
        );
        created.push(page);
      }
      setPages(created);
      setActivePageIndex(0);
      setActiveTab('scanner');
      setStudioStage(created.length === 1 ? 'crop' : 'enhance');
      showBanner('success', `Imported "${title}" (${created.length} page${created.length > 1 ? 's' : ''}) into the scanner.`);
    } finally {
      setProcessingSource(false);
    }
  };

  const currentPage = pages[activePageIndex];

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 transition-colors dark:bg-[#070A10] dark:text-slate-100">
      {/* Ambient dark-mode gloss background glow */}
      <div className="pointer-events-none fixed inset-0 overflow-hidden">
        <div className="absolute -top-40 left-1/4 h-96 w-96 rounded-full bg-sky-500/10 blur-[120px] dark:bg-sky-500/12" />
        <div className="absolute bottom-0 right-1/4 h-96 w-96 rounded-full bg-cyan-500/10 blur-[130px] dark:bg-cyan-500/10" />
      </div>

      {/* Top Navigation Bar (Strict 3-Zone Contract) */}
      <header className="sticky top-0 z-30 border-b border-slate-200/80 bg-white/80 backdrop-blur-xl dark:border-white/10 dark:bg-[#070A10]/85">
        <div className="mx-auto flex h-14 max-w-7xl items-center justify-between gap-8 px-4 sm:px-6">
          {/* Zone 1: Brand Wordmark */}
          <button
            type="button"
            onClick={() => setActiveTab('scanner')}
            className="font-display text-lg font-bold tracking-tight text-slate-900 dark:text-white whitespace-nowrap shrink-0"
          >
            LumenScan
          </button>

          {/* Zone 2: Clean Text Nav Links */}
          <nav className="hidden items-center gap-6 md:flex">
            <button
              type="button"
              onClick={() => setActiveTab('scanner')}
              className={`border-b-2 py-4 text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'scanner'
                  ? 'border-sky-500 text-slate-900 dark:text-white'
                  : 'border-transparent text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              }`}
            >
              Scanner Studio
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('library')}
              className={`border-b-2 py-4 text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'library'
                  ? 'border-sky-500 text-slate-900 dark:text-white'
                  : 'border-transparent text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              }`}
            >
              Saved Library
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('drive')}
              className={`border-b-2 py-4 text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'drive'
                  ? 'border-sky-500 text-slate-900 dark:text-white'
                  : 'border-transparent text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              }`}
            >
              Google Drive
            </button>
          </nav>

          {/* Zone 3: Single Primary Action */}
          <div className="flex items-center shrink-0">
            <button
              type="button"
              onClick={handleStartNewScan}
              className="gloss-button-primary inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-4 py-1.5 text-xs font-semibold text-white transition-transform active:scale-[0.98] whitespace-nowrap shrink-0"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>New Scan</span>
            </button>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main className="relative z-10 mx-auto max-w-7xl px-4 pb-24 pt-5 sm:px-6 md:pb-12">
        {/* Workspace Utility Row (Theme Toggle + Drive Connection) */}
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3 border-b border-slate-200/70 pb-4 dark:border-white/10">
          <div className="flex items-center gap-3 text-xs text-slate-500 dark:text-slate-400">
            <span>
              {activeTab === 'scanner' && studioStage === 'capture' && 'Capture or load a document'}
              {activeTab === 'scanner' &&
                studioStage === 'crop' &&
                'Multi-point edge mesh & curve unwarping'}
              {activeTab === 'scanner' &&
                studioStage === 'enhance' &&
                'Clarity filters & PDF export'}
              {activeTab === 'library' && `${libraryDocs.length} saved local scans`}
              {activeTab === 'drive' &&
                (driveToken
                  ? `Connected to Drive · ${driveUser?.email || ''}`
                  : 'Google Drive sync')}
            </span>
          </div>

          <div className="flex items-center gap-3">
            {!driveToken && activeTab !== 'drive' && (
              <GoogleSignInButton
                onClick={handleSignInDrive}
                loading={signingInDrive}
                label="Connect Drive"
              />
            )}

            <button
              type="button"
              onClick={() => setDarkMode((d) => !d)}
              aria-label={darkMode ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
              className="inline-flex min-h-[40px] items-center gap-2 rounded-xl border border-slate-300 bg-white/80 px-3.5 py-1.5 text-xs font-medium text-slate-700 transition-colors hover:bg-slate-100 dark:border-white/15 dark:bg-white/5 dark:text-slate-200 dark:hover:bg-white/10 whitespace-nowrap shrink-0"
            >
              {darkMode ? <Sun className="h-3.5 w-3.5 text-amber-400" /> : <Moon className="h-3.5 w-3.5" />}
              <span>{darkMode ? 'Light Mode' : 'Dark Mode'}</span>
            </button>
          </div>
        </div>

        {/* Transient Banner Feedback */}
        {banner && (
          <div
            role="status"
            className={`mb-5 flex items-center justify-between gap-3 rounded-xl border px-4 py-3 text-sm ${
              banner.kind === 'success'
                ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                : 'border-rose-500/30 bg-rose-500/10 text-rose-700 dark:text-rose-300'
            }`}
          >
            <div className="flex items-center gap-2">
              <CheckCircle2 className="h-4 w-4 shrink-0" />
              <span>{banner.text}</span>
            </div>
            <button
              type="button"
              onClick={() => setBanner(null)}
              aria-label="Dismiss notification"
              className="rounded-lg p-1 hover:bg-black/10 dark:hover:bg-white/10"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        )}

        {/* Hidden File Picker */}
        <input
          ref={fileInputRef}
          type="file"
          accept="image/*,application/pdf"
          multiple
          onChange={handleFileInputChange}
          className="hidden"
        />

        {/* Tab Views */}
        {activeTab === 'scanner' && (
          <>
            {studioStage === 'capture' && (
              <div className="flex flex-col gap-8">
                {/* Primary Capture Hero */}
                <div className="gloss-panel grid grid-cols-1 items-stretch gap-6 rounded-3xl border border-slate-200/80 p-6 sm:p-8 lg:grid-cols-12 dark:border-white/10">
                  <div className="flex flex-col justify-between gap-6 lg:col-span-7">
                    <div>
                      <h1 className="max-w-xl font-display text-3xl font-bold tracking-tight text-slate-900 sm:text-4xl dark:text-white [text-wrap:balance]">
                        Lightweight precision scanning without the bloat.
                      </h1>
                      <p className="mt-3 max-w-xl text-sm leading-relaxed text-slate-600 sm:text-base dark:text-slate-300">
                        Capture receipts, curved book spreads, or signed forms. Add unlimited custom edge points beyond standard 8-point grids, remove shadows with Magic Color or adaptive B&W, and sync directly to Google Drive.
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-3">
                      <button
                        type="button"
                        onClick={() => setCameraOpen(true)}
                        disabled={processingSource}
                        className="gloss-button-primary inline-flex min-h-[48px] items-center gap-2 rounded-xl px-6 py-3 text-sm font-semibold text-white transition-transform active:scale-[0.98] disabled:opacity-60 whitespace-nowrap"
                      >
                        <Camera className="h-4 w-4" />
                        <span>Open Camera</span>
                      </button>

                      <button
                        type="button"
                        onClick={() => fileInputRef.current?.click()}
                        disabled={processingSource}
                        className="inline-flex min-h-[48px] items-center gap-2 rounded-xl border border-slate-300 bg-white/80 px-5 py-3 text-sm font-semibold text-slate-800 transition-colors hover:bg-slate-100 disabled:opacity-60 dark:border-white/15 dark:bg-white/5 dark:text-slate-100 dark:hover:bg-white/10 whitespace-nowrap"
                      >
                        <Upload className="h-4 w-4 text-sky-500" />
                        <span>Upload Photo or PDF</span>
                      </button>

                      {pages.length > 0 && (
                        <button
                          type="button"
                          onClick={() => setStudioStage('enhance')}
                          className="inline-flex min-h-[48px] items-center gap-2 rounded-xl border border-sky-500/40 bg-sky-500/10 px-5 py-3 text-sm font-semibold text-sky-700 hover:bg-sky-500/20 dark:text-sky-300 whitespace-nowrap"
                        >
                          <FileText className="h-4 w-4" />
                          <span>Resume Current Scan ({pages.length})</span>
                        </button>
                      )}
                    </div>
                  </div>

                  {/* Quick Summary Capabilities */}
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:col-span-5">
                    <div className="rounded-2xl border border-slate-200/80 bg-white/60 p-4 dark:border-white/10 dark:bg-white/[0.03]">
                      <p className="font-display text-sm font-semibold text-slate-900 dark:text-white">
                        Custom Multi-Point Mesh
                      </p>
                      <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                        Start with 8 edge handles or click anywhere along a border to insert extra curve points for open books.
                      </p>
                    </div>
                    <div className="rounded-2xl border border-slate-200/80 bg-white/60 p-4 dark:border-white/10 dark:bg-white/[0.03]">
                      <p className="font-display text-sm font-semibold text-slate-900 dark:text-white">
                        Shadow-Free Filters
                      </p>
                      <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                        Real-time adaptive B&W, Magic Color, and Grayscale remove harsh desk shadows cleanly.
                      </p>
                    </div>
                    <div className="rounded-2xl border border-slate-200/80 bg-white/60 p-4 dark:border-white/10 dark:bg-white/[0.03]">
                      <p className="font-display text-sm font-semibold text-slate-900 dark:text-white">
                        Two-Way Drive Sync
                      </p>
                      <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                        Export multi-page PDFs to Google Drive, preview stored scans, or import existing Drive files to re-edit.
                      </p>
                    </div>
                    <div className="rounded-2xl border border-slate-200/80 bg-white/60 p-4 dark:border-white/10 dark:bg-white/[0.03]">
                      <p className="font-display text-sm font-semibold text-slate-900 dark:text-white">
                        ID Card Merge
                      </p>
                      <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                        Scan front and back sides of an ID and combine both onto a single printable A4 layout.
                      </p>
                    </div>
                  </div>
                </div>

                {/* Sample Documents for Instant Testing */}
                <div>
                  <div className="mb-3 flex items-baseline justify-between">
                    <h2 className="font-display text-lg font-semibold text-slate-900 dark:text-white">
                      Test Immediately with Sample Captures
                    </h2>
                    <span className="text-xs text-slate-500 dark:text-slate-400">
                      Click any sample to test edge detection and filters
                    </span>
                  </div>

                  <div className="grid grid-cols-1 gap-5 sm:grid-cols-3">
                    {SAMPLE_DOCUMENTS.map((sample) => (
                      <button
                        key={sample.id}
                        type="button"
                        onClick={() => handleLoadSample(sample.imageUrl, sample.title)}
                        disabled={processingSource}
                        className="gloss-panel group flex flex-col overflow-hidden rounded-2xl border border-slate-200/80 text-left transition-transform hover:-translate-y-0.5 disabled:opacity-60 dark:border-white/10"
                      >
                        <div className="h-52 w-full overflow-hidden bg-slate-900">
                          <img
                            src={sample.imageUrl}
                            alt={sample.title}
                            referrerPolicy="no-referrer"
                            className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.03]"
                          />
                        </div>
                        <div className="p-4">
                          <h3 className="font-display text-sm font-semibold text-slate-900 dark:text-white">
                            {sample.title}
                          </h3>
                          <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                            {sample.subtitle}
                          </p>
                          <p className="mt-2 text-xs leading-relaxed text-sky-600 dark:text-sky-400">
                            {sample.recommendedHint}
                          </p>
                        </div>
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            )}

            {studioStage === 'crop' && currentPage && (
              <CropEditorCanvas
                sourceDataUrl={currentPage.sourceDataUrl}
                rotation={currentPage.rotation}
                mesh={currentPage.mesh}
                onChangeMesh={handleUpdateMesh}
                onRotate={handleRotateActive}
                onApply={handleApplyCrop}
                applying={processingSource}
              />
            )}

            {studioStage === 'enhance' && currentPage && (
              <FilterStudioPanel
                pages={pages}
                activePageIndex={activePageIndex}
                documentTitle={documentTitle}
                onTitleChange={setDocumentTitle}
                onSelectPage={setActivePageIndex}
                onUpdatePage={handleUpdatePage}
                onDeletePage={handleDeletePage}
                onEditCrop={(idx) => {
                  setActivePageIndex(idx);
                  setStudioStage('crop');
                }}
                onAddPage={() => setStudioStage('capture')}
                onMergeIdCards={handleMergeIdCards}
                onSaveToDrive={handleSaveToDrive}
                onSaveToLibrary={handleSaveToLibrary}
                isDriveSignedIn={Boolean(driveToken)}
                driveUploading={driveUploading}
              />
            )}
          </>
        )}

        {activeTab === 'library' && (
          <DocumentsLibrary
            documents={libraryDocs}
            onOpenDocument={(doc) => {
              setActiveDocId(doc.id);
              setDocumentTitle(doc.title);
              setPages(doc.pages);
              setActivePageIndex(0);
              setActiveTab('scanner');
              setStudioStage('enhance');
            }}
            onDeleteDocument={async (id) => {
              await deleteDocumentFromLibrary(id);
              setLibraryDocs(await loadSavedDocuments());
              showBanner('success', 'Removed scan from local library.');
            }}
            onUploadDocumentToDrive={async (doc) => {
              const { exportPagesToPdf } = await import('./utils/pdfExport');
              const { blob } = await exportPagesToPdf(doc.pages, 'high');
              await handleSaveToDrive(blob, `${doc.title || 'LumenScan'}.pdf`);
            }}
            onStartNewScan={handleStartNewScan}
          />
        )}

        {activeTab === 'drive' && (
          <DriveBrowser
            user={driveUser}
            accessToken={driveToken}
            signingIn={signingInDrive}
            onSignIn={async () => {
              await handleSignInDrive();
            }}
            onSignOut={handleSignOutDrive}
            onTokenExpired={() => {
              setDriveToken(null);
              showBanner('error', 'Google Drive session expired. Please sign in again.');
            }}
            onImportPages={handleImportFromDrive}
          />
        )}
      </main>

      {/* Mobile Bottom Thumb Navigation (<15% sticky height) */}
      <nav
        aria-label="Mobile navigation"
        className="fixed bottom-0 left-0 right-0 z-30 grid h-14 grid-cols-3 border-t border-slate-200/80 bg-white/90 backdrop-blur-xl md:hidden dark:border-white/10 dark:bg-[#070A10]/90"
      >
        <button
          type="button"
          onClick={() => setActiveTab('scanner')}
          className={`flex flex-col items-center justify-center gap-0.5 text-[11px] font-medium ${
            activeTab === 'scanner'
              ? 'text-sky-500'
              : 'text-slate-500 dark:text-slate-400'
          }`}
        >
          <Scan className="h-5 w-5" />
          <span>Scanner</span>
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('library')}
          className={`flex flex-col items-center justify-center gap-0.5 text-[11px] font-medium ${
            activeTab === 'library'
              ? 'text-sky-500'
              : 'text-slate-500 dark:text-slate-400'
          }`}
        >
          <FolderOpen className="h-5 w-5" />
          <span>Library</span>
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('drive')}
          className={`flex flex-col items-center justify-center gap-0.5 text-[11px] font-medium ${
            activeTab === 'drive'
              ? 'text-sky-500'
              : 'text-slate-500 dark:text-slate-400'
          }`}
        >
          <Cloud className="h-5 w-5" />
          <span>Drive</span>
        </button>
      </nav>

      {/* Live Camera Modal */}
      <CameraModal
        open={cameraOpen}
        onClose={() => setCameraOpen(false)}
        onCapture={(dataUrl) => {
          setCameraOpen(false);
          ingestImages([dataUrl], `Scan ${new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`, true);
        }}
        onFallbackUpload={() => fileInputRef.current?.click()}
      />
    </div>
  );
}
