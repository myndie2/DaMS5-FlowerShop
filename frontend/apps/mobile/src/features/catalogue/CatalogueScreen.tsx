import { useCallback, useEffect, useState } from "react";
import { ActivityIndicator, Image, Pressable, StyleSheet, Text, TextInput, View } from "react-native";
import { createCatalogueClient, type ProductSearchItem, type VariantWithAttributes, type VariantOffer } from "@flowershop/api-client";
import { colors, spacing, radii } from "@flowershop/design-tokens";
import { useTranslation } from "@flowershop/i18n";
import { Page } from "../../components/Page";
import { getApiClient, getAuthenticatedApiClient } from "../../lib/api";
import { useMobileAuth } from "../auth/MobileAuth";

export function CatalogueScreen() {
  const { i18n } = useTranslation();
  const [products, setProducts] = useState<ProductSearchItem[]>([]);
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const [pages, setPages] = useState(0);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState(false);
  const [selected, setSelected] = useState<ProductSearchItem>();
  const [retry, setRetry] = useState(0);
  useEffect(() => { const timer = setTimeout(() => { setPage(0); setQuery(search.trim()); }, 350); return () => clearTimeout(timer); }, [search]);
  useEffect(() => {
    const controller = new AbortController(); setBusy(true); setError(false);
    try {
      void createCatalogueClient(getApiClient()).searchProducts({ search: query || undefined, page, size: 12 }, { signal: controller.signal, headers: { "Accept-Language": i18n.language } })
        .then((result) => { setProducts(result.products); setPages(result.totalPages); }).catch(() => { if (!controller.signal.aborted) setError(true); }).finally(() => { if (!controller.signal.aborted) setBusy(false); });
    } catch { setError(true); setBusy(false); }
    return () => controller.abort();
  }, [query, page, retry, i18n.language]);
  if (selected) return <ProductDetail product={selected} back={() => setSelected(undefined)} />;
  return <Page><Text style={styles.eyebrow}>EDEN · LA NATURE CHEZ VOUS</Text><Text accessibilityRole="header" style={styles.title}>Le catalogue</Text><Text style={styles.muted}>Des fleurs et de jolies attentions pour chaque occasion.</Text>
    <TextInput accessibilityLabel="Rechercher un produit" placeholder="Rechercher une fleur…" placeholderTextColor={colors.muted} value={search} onChangeText={setSearch} style={styles.search} />
    {busy && <ActivityIndicator color={colors.primary} accessibilityLabel="Chargement du catalogue" />}
    {error && <><Text accessibilityRole="alert" style={styles.muted}>Le catalogue est momentanément indisponible.</Text><Button label="Réessayer" onPress={() => setRetry((n) => n + 1)} /></>}
    {!busy && !error && products.length === 0 && <Text style={styles.muted}>Aucun produit trouvé.</Text>}
    {!error && products.map((product) => <Pressable accessibilityRole="button" accessibilityLabel={`Découvrir ${product.name}`} key={product.productId} onPress={() => setSelected(product)} style={styles.card}><View style={styles.flower}><Text style={styles.flowerText}>✿</Text></View><View style={styles.cardContent}><Text style={styles.name}>{product.name}</Text>{product.description && <Text style={styles.muted} numberOfLines={2}>{product.description}</Text>}<Text style={styles.price}>{product.fromPriceTtc == null ? "Prix indisponible" : `À partir de ${new Intl.NumberFormat(i18n.language, { style: "currency", currency: product.currency }).format(product.fromPriceTtc)}`}</Text><Text style={styles.link}>Découvrir →</Text></View></Pressable>)}
    {pages > 1 && <View style={styles.row}><Button label="← Précédent" disabled={page === 0 || busy} onPress={() => setPage(page - 1)} /><Text style={styles.muted}>{page + 1} / {pages}</Text><Button label="Suivant →" disabled={page + 1 >= pages || busy} onPress={() => setPage(page + 1)} /></View>}
  </Page>;
}
function Button({ label, onPress, disabled = false }: { label: string; onPress: () => void; disabled?: boolean }) { return <Pressable accessibilityRole="button" accessibilityState={{ disabled }} disabled={disabled} onPress={onPress} style={[styles.button, disabled && styles.disabled]}><Text style={styles.buttonText}>{label}</Text></Pressable>; }
function ProductDetail({ product, back }: { product: ProductSearchItem; back: () => void }) {
  const { i18n } = useTranslation();
  const session = useMobileAuth();
  const [variants, setVariants] = useState<VariantWithAttributes[]>([]);
  const [offers, setOffers] = useState<VariantOffer[]>([]);
  const [selected, setSelected] = useState("");
  const [image, setImage] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [adding, setAdding] = useState(false);
  const [message, setMessage] = useState("");
  useEffect(() => {
    const controller = new AbortController();
    try { const client = createCatalogueClient(getApiClient());
      void Promise.all([client.listProductVariantsWithAttributes(product.productId, { signal: controller.signal, headers: { "Accept-Language": i18n.language } }), client.listProductOffers(product.productId, { signal: controller.signal })])
        .then(([items, prices]) => { setVariants(items); setOffers(prices); setSelected(items[0]?.variantId || ""); }).catch(() => { if (!controller.signal.aborted) setError("Impossible de charger cet article."); }).finally(() => { if (!controller.signal.aborted) setLoading(false); });
    } catch { setError("Impossible de charger cet article."); setLoading(false); }
    return () => controller.abort();
  }, [product.productId, i18n.language]);
  useEffect(() => {
    if (!selected) return;
    const controller = new AbortController(); setImage("");
    try { void createCatalogueClient(getApiClient()).listVariantImages(selected, { signal: controller.signal }).then((items) => { if (items[0]) setImage(items[0].url); }).catch(() => undefined); } catch { /* Image facultative. */ }
    return () => controller.abort();
  }, [selected]);
  const add = useCallback(async () => {
    if (!selected || adding) return;
    setAdding(true); setMessage("");
    try {
      await getAuthenticatedApiClient(session.getAccessToken).request("cart/carts/me/items", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ variantId: selected, quantity: 1 }) });
      setMessage("Ajouté au panier ! Retrouvez-le dans l’onglet Panier.");
    } catch { setMessage("Ajout non confirmé. Vérifiez votre panier avant de réessayer."); }
    finally { setAdding(false); }
  }, [selected, adding, session.getAccessToken]);
  const offer = offers.find((item) => item.variantId === selected);
  return <Page><Pressable accessibilityRole="button" onPress={back}><Text style={styles.link}>← Retour au catalogue</Text></Pressable><View style={styles.detailImage}>{image ? <Image source={{ uri: image }} style={styles.image} resizeMode="cover" accessibilityLabel={product.name} /> : <Text style={styles.flowerText}>✿</Text>}</View><Text accessibilityRole="header" style={styles.title}>{product.name}</Text>{product.description && <Text style={styles.muted}>{product.description}</Text>}
    {loading && <ActivityIndicator accessibilityLabel="Chargement de l’article" color={colors.primary} />}{!!error && <Text accessibilityRole="alert">{error}</Text>}
    {variants.length > 1 && <><Text style={styles.heading}>Choisir une variante</Text><View style={styles.wrap}>{variants.map((variant) => <Pressable accessibilityRole="radio" accessibilityState={{ checked: variant.variantId === selected }} key={variant.variantId} onPress={() => { setSelected(variant.variantId); setMessage(""); }} style={[styles.choice, variant.variantId === selected && styles.choiceSelected]}><Text style={styles.link}>{variant.sku}</Text></Pressable>)}</View></>}
    {variants.find((variant) => variant.variantId === selected)?.attributes.map((attribute) => <Text key={attribute.attributeId} style={styles.muted}>{attribute.name} : {attribute.value}</Text>)}
    {offer && <><Text style={styles.price}>{offer.amountTtc == null ? "Prix indisponible" : new Intl.NumberFormat(i18n.language, { style: "currency", currency: offer.currency }).format(offer.amountTtc)}</Text><Text style={styles.muted}>{offer.available ? "Disponible" : "Indisponible"}</Text></>}
    <Button label={adding ? "Ajout en cours…" : "Ajouter au panier"} disabled={!offer?.available || adding} onPress={() => void add()} />{!!message && <Text accessibilityLiveRegion="polite" style={styles.muted}>{message}</Text>}
  </Page>;
}
const styles = StyleSheet.create({
  eyebrow: { color: colors.muted, fontSize: 11, letterSpacing: 2, fontWeight: "700" }, title: { color: colors.primary, fontSize: 34, fontWeight: "700" }, muted: { color: colors.muted, lineHeight: 22 }, heading: { color: colors.text, fontSize: 16, fontWeight: "700" }, search: { borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, borderRadius: radii.md, padding: spacing.md, color: colors.text }, card: { borderWidth: 1, borderColor: colors.border, borderRadius: radii.md, overflow: "hidden", backgroundColor: colors.surface }, flower: { height: 130, backgroundColor: "#e9efe4", justifyContent: "center", alignItems: "center" }, flowerText: { color: "#9eb398", fontSize: 64 }, cardContent: { padding: spacing.md, gap: spacing.sm }, name: { color: colors.primary, fontSize: 22, fontWeight: "700" }, price: { color: colors.primary, fontSize: 17, fontWeight: "700" }, link: { color: colors.primary, fontWeight: "600" }, row: { flexDirection: "row", justifyContent: "space-between", alignItems: "center", gap: spacing.sm }, wrap: { flexDirection: "row", flexWrap: "wrap", gap: spacing.sm }, button: { backgroundColor: colors.primary, borderRadius: radii.sm, padding: spacing.md, alignItems: "center" }, disabled: { opacity: .5 }, buttonText: { color: colors.surface, fontWeight: "700" }, detailImage: { height: 280, backgroundColor: "#e9efe4", borderRadius: radii.md, alignItems: "center", justifyContent: "center", overflow: "hidden" }, image: { width: "100%", height: "100%" }, choice: { padding: spacing.sm, borderWidth: 1, borderColor: colors.border, borderRadius: radii.sm }, choiceSelected: { borderColor: colors.primary, backgroundColor: "#edf3e9" },
});
