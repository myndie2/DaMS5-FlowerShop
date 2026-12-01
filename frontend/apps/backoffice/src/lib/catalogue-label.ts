export function formatCatalogueLabel(label: string): string {
  return label.replace(/^\[DEMO87\]\s*/u, "");
}

export function formatCatalogueAttributes(attributes: readonly { name: string; value: string }[]): string {
  return attributes.map(({ name, value }) => `${formatCatalogueLabel(name)} : ${value}`).join(" · ");
}
