export interface Point {
  id: string;
  x: number; // Normalized 0..1 relative to image width
  y: number; // Normalized 0..1 relative to image height
}

export type EdgeSide = 'top' | 'right' | 'bottom' | 'left';

export interface EdgeMesh {
  // Ordered clockwise: [topLeft, topRight, bottomRight, bottomLeft]
  corners: [Point, Point, Point, Point];
  // Custom intermediate points ordered along each edge clockwise
  edges: Record<EdgeSide, Point[]>;
}

export type FilterMode = 'original' | 'magic' | 'bw' | 'grayscale' | 'eco';

export interface FilterAdjustments {
  brightness: number; // -40 .. 40
  contrast: number; // -40 .. 40
  sharpness: number; // 0 .. 100
}

export interface ScanPage {
  id: string;
  name: string;
  sourceDataUrl: string; // Original full-res image data URL
  width: number;
  height: number;
  rotation: 0 | 90 | 180 | 270;
  mesh: EdgeMesh;
  filter: FilterMode;
  adjustments: FilterAdjustments;
  processedDataUrl: string; // Cropped + filtered preview/export data URL
  createdAt: number;
}

export interface SavedDocument {
  id: string;
  title: string;
  pages: ScanPage[];
  updatedAt: number;
  driveFileId?: string;
  driveWebLink?: string;
}

export type PdfQuality = 'high' | 'medium' | 'compact';

export interface DriveFileItem {
  id: string;
  name: string;
  mimeType: string;
  size?: string;
  modifiedTime?: string;
  webViewLink?: string;
  thumbnailLink?: string;
  parents?: string[];
}
