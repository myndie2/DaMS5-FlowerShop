// Validate quantity and HT price inputs before converting them.
export function readValue(text: string, kind: "stock" | "price") {
  const input = text.trim();
  if (kind === "stock") {
    if (!/^\d+$/.test(input)) return undefined;
    const value = Number(input);
    return Number.isSafeInteger(value) && value <= 2147483647 ? value : undefined;
  }
  if (!/^\d+(?:[.,]\d{1,2})?$/.test(input)) return undefined;
  const [whole] = input.split(/[.,]/);
  if (whole!.replace(/^0+(?=\d)/, "").length > 10) return undefined;
  return Number(input.replace(",", "."));
}
