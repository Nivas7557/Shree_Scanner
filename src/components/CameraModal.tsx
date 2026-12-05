import React, { useEffect, useRef, useState } from 'react';
import { Camera, SwitchCamera, Upload, X } from 'lucide-react';

interface CameraModalProps {
  open: boolean;
  onClose: () => void;
  onCapture: (dataUrl: string) => void;
  onFallbackUpload: () => void;
}

export const CameraModal: React.FC<CameraModalProps> = ({
  open,
  onClose,
  onCapture,
  onFallbackUpload,
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [facingMode, setFacingMode] = useState<'environment' | 'user'>('environment');
  const [error, setError] = useState<string | null>(null);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    if (!open) return;

    let cancelled = false;
    setError(null);
    setReady(false);

    const startCamera = async () => {
      try {
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
          throw new Error('Camera access is not supported in this browser.');
        }
        const stream = await navigator.mediaDevices.getUserMedia({
          video: {
            facingMode: { ideal: facingMode },
            width: { ideal: 1920 },
            height: { ideal: 1080 },
          },
          audio: false,
        });
        if (cancelled) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        streamRef.current = stream;
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          await videoRef.current.play();
          setReady(true);
        }
      } catch (err) {
        if (!cancelled) {
          setError(
            err instanceof Error
              ? err.message
              : 'Unable to access camera. You can upload a document photo instead.'
          );
        }
      }
    };

    startCamera();

    return () => {
      cancelled = true;
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
    };
  }, [open, facingMode]);

  if (!open) return null;

  const handleSnap = () => {
    const video = videoRef.current;
    if (!video || !video.videoWidth || !video.videoHeight) return;

    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const dataUrl = canvas.toDataURL('image/jpeg', 0.94);
    onCapture(dataUrl);
  };

  return (
    <div
      className="fixed inset-0 z-50 flex flex-col bg-black/95 text-white"
      role="dialog"
      aria-modal="true"
      aria-label="Document camera viewfinder"
    >
      <div className="flex items-center justify-between border-b border-white/10 px-4 py-3">
        <span className="font-display text-base font-semibold">Camera Capture</span>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setFacingMode((m) => (m === 'environment' ? 'user' : 'environment'))}
            className="flex min-h-[44px] items-center gap-2 rounded-xl border border-white/15 px-3 py-2 text-xs font-medium text-slate-200 hover:bg-white/10 whitespace-nowrap shrink-0"
          >
            <SwitchCamera className="h-4 w-4" />
            <span>Flip</span>
          </button>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close camera"
            className="flex h-11 w-11 items-center justify-center rounded-xl border border-white/15 text-slate-200 hover:bg-white/10"
          >
            <X className="h-5 w-5" />
          </button>
        </div>
      </div>

      <div className="relative flex flex-1 items-center justify-center overflow-hidden p-4">
        {error ? (
          <div className="gloss-panel max-w-md rounded-2xl border border-white/15 p-6 text-center">
            <p className="text-sm text-slate-200">{error}</p>
            <button
              type="button"
              onClick={() => {
                onClose();
                onFallbackUpload();
              }}
              className="gloss-button-primary mt-5 inline-flex min-h-[44px] items-center gap-2 rounded-xl px-5 py-2.5 text-sm font-semibold text-white"
            >
              <Upload className="h-4 w-4" />
              <span>Upload Image Instead</span>
            </button>
          </div>
        ) : (
          <div className="relative flex h-full w-full max-w-3xl items-center justify-center">
            <video
              ref={videoRef}
              playsInline
              muted
              className="max-h-full max-w-full rounded-2xl object-contain"
            />
            {ready && (
              <div className="pointer-events-none absolute inset-6 rounded-2xl border border-sky-400/50 shadow-[inset_0_0_0_1px_rgba(255,255,255,0.12)]" />
            )}
          </div>
        )}
      </div>

      {!error && (
        <div className="flex items-center justify-center border-t border-white/10 bg-black/60 px-6 py-4">
          <button
            type="button"
            onClick={handleSnap}
            disabled={!ready}
            className="gloss-button-primary flex min-h-[52px] items-center gap-2.5 rounded-2xl px-8 py-3 text-sm font-semibold text-white transition-transform active:scale-[0.97] disabled:opacity-50"
          >
            <Camera className="h-5 w-5" />
            <span>Capture Document</span>
          </button>
        </div>
      )}
    </div>
  );
};
