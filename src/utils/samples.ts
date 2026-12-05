export interface SampleDocumentPreset {
  id: string;
  title: string;
  subtitle: string;
  imageUrl: string;
  recommendedHint: string;
}

export const SAMPLE_DOCUMENTS: SampleDocumentPreset[] = [
  {
    id: 'sample-invoice',
    title: 'Invoice with Desk Shadow',
    subtitle: 'Perspective tilt · Diagonal lighting',
    imageUrl: '/src/assets/images/sample_invoice_desk_1796462340255.jpg',
    recommendedHint: 'Try B&W Crisp or Magic Color to strip the diagonal shadow.',
  },
  {
    id: 'sample-book',
    title: 'Curved Book Spread',
    subtitle: 'Spine curvature · Multi-point mesh test',
    imageUrl: '/src/assets/images/sample_book_curve_1796462340237.jpg',
    recommendedHint: 'Add extra points along the top and bottom spine curves to flatten.',
  },
  {
    id: 'sample-contract',
    title: 'Signed Agreement',
    subtitle: 'Blue ink signature · Angled shot',
    imageUrl: '/src/assets/images/sample_contract_doc_1796462340786.jpg',
    recommendedHint: 'Magic Color preserves the blue ink signature on pure white paper.',
  },
];
