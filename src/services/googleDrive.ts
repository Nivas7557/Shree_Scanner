import { initializeApp, getApps } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  type User,
} from 'firebase/auth';
import firebaseConfig from '../../firebase-applet-config.json';
import type { DriveFileItem } from '../types/scanner';

export const DRIVE_SCOPES = [
  'https://www.googleapis.com/auth/drive.file',
  'https://www.googleapis.com/auth/drive.readonly',
];

const app = getApps().length > 0 ? getApps()[0] : initializeApp(firebaseConfig);
const auth = getAuth(app);

const provider = new GoogleAuthProvider();
for (const scope of DRIVE_SCOPES) {
  provider.addScope(scope);
}
provider.setCustomParameters({ prompt: 'consent select_account' });

let isSigningIn = false;
let cachedAccessToken: string | null = null;

export function initDriveAuth(
  onAuthSuccess?: (user: User, token: string) => void,
  onAuthFailure?: (user: User | null) => void
) {
  return onAuthStateChanged(auth, (user) => {
    if (user) {
      if (cachedAccessToken) {
        onAuthSuccess?.(user, cachedAccessToken);
      } else if (!isSigningIn) {
        cachedAccessToken = null;
        onAuthFailure?.(user);
      }
    } else {
      cachedAccessToken = null;
      onAuthFailure?.(null);
    }
  });
}

export async function signInToGoogleDrive(): Promise<{ user: User; accessToken: string }> {
  try {
    isSigningIn = true;
    const result = await signInWithPopup(auth, provider);
    const credential = GoogleAuthProvider.credentialFromResult(result);
    if (!credential?.accessToken) {
      throw new Error('Could not obtain a Google Drive access token. Please try signing in again.');
    }
    cachedAccessToken = credential.accessToken;
    return { user: result.user, accessToken: cachedAccessToken };
  } finally {
    isSigningIn = false;
  }
}

export function getDriveAccessToken(): string | null {
  return cachedAccessToken;
}

export async function signOutFromDrive(): Promise<void> {
  await auth.signOut();
  cachedAccessToken = null;
}

const DRIVE_API = 'https://www.googleapis.com/drive/v3';
const DRIVE_UPLOAD_API = 'https://www.googleapis.com/upload/drive/v3';
const FOLDER_NAME = 'LumenScan';

async function driveFetch(url: string, token: string, init?: RequestInit): Promise<Response> {
  const res = await fetch(url, {
    ...init,
    headers: {
      Authorization: `Bearer ${token}`,
      ...(init?.headers || {}),
    },
  });
  if (res.status === 401) {
    cachedAccessToken = null;
    throw new Error('AUTH_EXPIRED');
  }
  if (!res.ok) {
    const errText = await res.text().catch(() => res.statusText);
    throw new Error(`Google Drive request failed (${res.status}): ${errText}`);
  }
  return res;
}

export async function ensureLumenScanFolder(token: string): Promise<string> {
  const q = encodeURIComponent(
    `name='${FOLDER_NAME}' and mimeType='application/vnd.google-apps.folder' and trashed=false`
  );
  const res = await driveFetch(`${DRIVE_API}/files?q=${q}&fields=files(id,name)&spaces=drive`, token);
  const data = (await res.json()) as { files?: Array<{ id: string; name: string }> };
  if (data.files && data.files.length > 0) {
    return data.files[0].id;
  }

  const createRes = await driveFetch(`${DRIVE_API}/files?fields=id,name`, token, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      name: FOLDER_NAME,
      mimeType: 'application/vnd.google-apps.folder',
    }),
  });
  const created = (await createRes.json()) as { id: string };
  return created.id;
}

export async function listDriveDocuments(
  token: string,
  options: { scope: 'folder' | 'all'; folderId?: string; searchQuery?: string }
): Promise<DriveFileItem[]> {
  const filters: string[] = [
    'trashed=false',
    "(mimeType='application/pdf' or mimeType contains 'image/')",
  ];

  if (options.scope === 'folder' && options.folderId) {
    filters.push(`'${options.folderId}' in parents`);
  }

  if (options.searchQuery && options.searchQuery.trim().length > 0) {
    const safeQuery = options.searchQuery.trim().replace(/'/g, "\\'");
    filters.push(`name contains '${safeQuery}'`);
  }

  const q = encodeURIComponent(filters.join(' and '));
  const fields = encodeURIComponent(
    'files(id,name,mimeType,size,modifiedTime,webViewLink,thumbnailLink,parents)'
  );
  const res = await driveFetch(
    `${DRIVE_API}/files?q=${q}&orderBy=modifiedTime desc&pageSize=30&fields=${fields}`,
    token
  );
  const data = (await res.json()) as { files?: DriveFileItem[] };
  return data.files || [];
}

export async function uploadFileToDrive(
  token: string,
  params: { blob: Blob; fileName: string; mimeType: string; folderId?: string }
): Promise<DriveFileItem> {
  const metadata: Record<string, unknown> = {
    name: params.fileName,
    mimeType: params.mimeType,
  };
  if (params.folderId) {
    metadata.parents = [params.folderId];
  }

  const form = new FormData();
  form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }));
  form.append('file', params.blob, params.fileName);

  const fields = encodeURIComponent('id,name,mimeType,size,modifiedTime,webViewLink');
  const res = await driveFetch(
    `${DRIVE_UPLOAD_API}/files?uploadType=multipart&fields=${fields}`,
    token,
    {
      method: 'POST',
      body: form,
    }
  );
  return (await res.json()) as DriveFileItem;
}

export async function downloadDriveFile(token: string, fileId: string): Promise<Blob> {
  const res = await driveFetch(`${DRIVE_API}/files/${encodeURIComponent(fileId)}?alt=media`, token);
  return await res.blob();
}

export async function deleteDriveFile(token: string, fileId: string): Promise<void> {
  await driveFetch(`${DRIVE_API}/files/${encodeURIComponent(fileId)}`, token, {
    method: 'DELETE',
  });
}
