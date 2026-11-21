export interface VariantImage {
  imageId: string;
  variantId: string;
  url: string;
  position: number;
  contentType: string;
  sizeBytes: number;
  /** ISO 8601 timestamp serialized by the backend. */
  createdAt: string;
}
