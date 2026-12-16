// T-5.1  Phone cameras give 5-12 MB photos but the backend accepts 5 MB. Photos are shrunk in the browser first.
// PDFs and small images are returned unchanged.
export async function prepareReceipt(file, { maxBytes = 5 * 1024 * 1024, maxSide = 1800 } = {}) {
  if (!file || !file.type.startsWith("image/") || typeof document === "undefined") return file;
  if (file.size <= 1024 * 1024 && /jpeg|png|webp/.test(file.type)) return file;
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext("2d").drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close?.();
    for (const q of [0.85, 0.7, 0.55, 0.4]) {
      const blob = await new Promise((r) => canvas.toBlob(r, "image/jpeg", q));
      if (blob && blob.size <= maxBytes) {
        return new File([blob], `${file.name.replace(/\.[^.]+$/, "") || "receipt"}.jpg`, { type: "image/jpeg" });
      }
    }
  } catch {
    /* HEIC or unsupported: fall through and let validation explain */
  }
  return file;
}
