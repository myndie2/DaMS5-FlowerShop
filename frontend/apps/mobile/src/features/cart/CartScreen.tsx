import { useFocusEffect } from "expo-router";
import { useCallback, useEffect, useRef, useState } from "react";
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View } from "react-native";
import { ApiError, createCatalogueClient, type Cart } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { colors, radii, spacing } from "@flowershop/design-tokens";
import { Page } from "../../components/Page";
import { getApiClient } from "../../lib/api";
import { useMobileAuth } from "../auth/MobileAuth";
import { authenticatedCart, mergeAnonymousCart } from "./client";
import { Checkout } from "./Checkout";

type CartOperation = (
  client: ReturnType<typeof authenticatedCart>,
  signal: AbortSignal,
) => Promise<Cart>;

function errorKey(error: unknown, action: "load" | "update" | "promotion") {
  if (error instanceof ApiError) {
    if (error.status === 409 && action === "promotion") return "cart.ineligible";
    if (error.status === 404 && action === "promotion") return "cart.unknownCode";
    if (error.status === 404 && action === "load") return "cart.unavailable";
    if (error.status === 429) return "cart.rateLimited";
  }
  return action === "load"
    ? "cart.loadError"
    : "cart.updateError";
}

function CartButton({ label, onPress, disabled = false, primary = false, accessibilityLabel }: {
  label: string;
  onPress: () => void;
  disabled?: boolean;
  primary?: boolean;
  accessibilityLabel?: string;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? label}
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      style={[styles.button, primary && styles.primaryButton, disabled && styles.disabled]}
    >
      <Text style={[styles.buttonText, primary && styles.primaryButtonText]}>{label}</Text>
    </Pressable>
  );
}

export function CartScreen() {
  const { t, i18n } = useTranslation();
  const session = useMobileAuth();
  const mergeDone = useRef(false);
  const language = i18n.resolvedLanguage ?? i18n.language;
  function formatPrice(amount: number, currency: string) {
    return new Intl.NumberFormat(language, { style: "currency", currency }).format(amount);
  }
  const [cart, setCart] = useState<Cart>();
  const [busy, setBusy] = useState(true);
  const [checkoutActive, setCheckoutActive] = useState(false);
  const [completed, setCompleted] = useState(false);
  const handlePaid = useCallback((value: Cart) => { setCart(value); setCheckoutActive(false); setCompleted(true); }, []);
  const [error, setError] = useState<ReturnType<typeof errorKey>>();
  const [code, setCode] = useState("");
  const [names, setNames] = useState<Record<string, string>>({});
  const active = useRef<AbortController | null>(null);

  const run = useCallback(async (operation: CartOperation, action: "load" | "update" | "promotion" = "update") => {
    if (active.current) return false;
    const controller = new AbortController();
    active.current = controller;
    setBusy(true);
    setError(undefined);
    try {
      const next = await operation(authenticatedCart(session.getAccessToken), controller.signal);
      if (controller.signal.aborted) return false;
      setCart(next);
      return true;
    } catch (failure) {
      if (!controller.signal.aborted) setError(errorKey(failure, action));
      return false;
    } finally {
      if (active.current === controller) {
        active.current = null;
        setBusy(false);
      }
    }
  }, [session.getAccessToken]);

  const load = useCallback(() => run(async (client, signal) => {
    if (!mergeDone.current) { await mergeAnonymousCart(session.getAccessToken, signal); mergeDone.current = true; }
    return client.load(signal);
  }, "load"), [run, session.getAccessToken]);

  useFocusEffect(useCallback(() => {
    void load();
    return () => {
      active.current?.abort();
      active.current = null;
    };
  }, [load]));

  const productIds = [...new Set(cart?.items.map((item) => item.productId))].sort().join(",");
  useEffect(() => {
    if (!productIds) return;
    const controller = new AbortController();
    async function loadNames() {
      const catalogue = createCatalogueClient(getApiClient());
      const products = await Promise.allSettled(productIds.split(",").map(async (id) => {
        const product = await catalogue.getProduct(id, { signal: controller.signal, headers: { "Accept-Language": language } });
        return [id, product.name] as const;
      }));
      if (controller.signal.aborted) return;
      const next: Record<string, string> = {};
      for (const product of products) {
        if (product.status === "fulfilled" && product.value[1]) {
          next[product.value[0]] = product.value[1];
        }
      }
      setNames(next);
    }
    void loadNames().catch(() => {
      // Les libellés du catalogue sont facultatifs pour afficher et modifier le panier.
    });
    return () => controller.abort();
  }, [productIds, language]);

  async function applyPromotion() {
    const applied = await run((client, signal) => client.applyPromotion(code.trim(), signal), "promotion");
    if (applied) setCode("");
  }

  return (
    <Page>
      <Text accessibilityRole="header" style={styles.title}>{t("cart.title")}</Text>
      {completed && <View style={styles.card}><Text style={styles.heading}>Merci pour votre commande !</Text><Text style={styles.muted}>Votre paiement est confirmé et votre panier a été vidé.</Text></View>}
      {busy && <ActivityIndicator accessibilityLabel={t("cart.loading")} color={colors.primary} />}
      {error && <Text accessibilityRole="alert" style={styles.error}>{t(error)}</Text>}
      {!cart && !busy && <CartButton label={t("cart.retry")} onPress={() => { void load(); }} />}
      {cart && cart.items.length === 0 && (
        <View style={styles.card}>
          <Text style={styles.heading}>{t("cart.empty")}</Text>
        </View>
      )}
      {cart && cart.items.length > 0 && (
        <>
          {cart.items.map((item) => {
            const name = names[item.productId] ?? t("cart.item");
            return (
              <View key={item.variantId} style={styles.card}>
                <Text style={styles.heading}>{name}</Text>
                <Text style={styles.muted}>{t("cart.variantPrice", { variant: item.variantId.slice(0, 8), price: formatPrice(item.unitPrice, item.currency) })}</Text>
                <View style={styles.row}>
                  <CartButton label="−" accessibilityLabel={t("cart.decrease", { name })} disabled={busy || checkoutActive || item.quantity === 1}
                    onPress={() => { void run((client, signal) => client.updateQuantity(item.variantId, item.quantity - 1, signal)); }} />
                  <Text accessibilityLabel={t("cart.quantity", { count: item.quantity })} style={styles.amount}>{item.quantity}</Text>
                  <CartButton label="+" accessibilityLabel={t("cart.increase", { name })} disabled={busy || checkoutActive || item.quantity === 99}
                    onPress={() => { void run((client, signal) => client.updateQuantity(item.variantId, item.quantity + 1, signal)); }} />
                  <Text style={styles.linePrice}>{formatPrice(item.subtotal, item.currency)}</Text>
                </View>
                <CartButton label={t("cart.remove")} accessibilityLabel={t("cart.removeItem", { name })} disabled={busy || checkoutActive}
                  onPress={() => { void run((client, signal) => client.removeItem(item.variantId, signal)); }} />
              </View>
            );
          })}
          <View style={styles.card}>
            <Text accessibilityRole="header" style={styles.heading}>{t("cart.code")}</Text>
            {cart.promotionCode ? (
              <View style={styles.row}>
                <Text style={styles.amount}>{cart.promotionCode}</Text>
                <CartButton label={t("cart.removeCode")} disabled={busy || checkoutActive}
                  onPress={() => { void run((client, signal) => client.removePromotion(signal)); }} />
              </View>
            ) : (
              <View style={styles.row}>
                <TextInput
                  accessibilityLabel={t("cart.code")}
                  autoCapitalize="characters"
                  autoCorrect={false}
                  editable={!busy && !checkoutActive}
                  maxLength={50}
                  onChangeText={setCode}
                  placeholder={t("cart.codePlaceholder")}
                  placeholderTextColor={colors.muted}
                  style={styles.input}
                  value={code}
                />
                <CartButton label={t("cart.apply")} primary disabled={busy || checkoutActive || !code.trim()}
                  onPress={() => { void applyPromotion(); }} />
              </View>
            )}
          </View>
          <View style={styles.card}>
            <View style={styles.totalRow}>
              <Text style={styles.muted}>{t("cart.subtotal")}</Text>
              <Text style={styles.amount}>{formatPrice(cart.subtotal, cart.currency)}</Text>
            </View>
            <View style={styles.totalRow}>
              <Text style={styles.muted}>{t("cart.discount")}</Text>
              <Text style={styles.amount}>{formatPrice(cart.discount > 0 ? -cart.discount : 0, cart.currency)}</Text>
            </View>
            <View style={styles.totalRow}>
              <Text style={styles.heading}>{t("cart.total")}</Text>
              <Text style={styles.heading}>{formatPrice(cart.total, cart.currency)}</Text>
            </View>
            <Checkout cart={cart} getAccessToken={session.getAccessToken} onActive={setCheckoutActive} onPaid={handlePaid} />
          </View>
        </>
      )}
    </Page>
  );
}

const styles = StyleSheet.create({
  title: { color: colors.primary, fontSize: 28, fontWeight: "700" },
  card: { backgroundColor: colors.surface, borderColor: colors.border, borderWidth: 1, borderRadius: radii.md, padding: spacing.md, gap: spacing.sm },
  heading: { color: colors.text, fontSize: 18, fontWeight: "700" },
  muted: { color: colors.muted },
  error: { color: colors.text, borderLeftColor: colors.accent, borderLeftWidth: 3, padding: spacing.sm },
  row: { flexDirection: "row", alignItems: "center", flexWrap: "wrap", gap: spacing.sm },
  totalRow: { flexDirection: "row", justifyContent: "space-between", gap: spacing.sm },
  amount: { color: colors.text, fontWeight: "600" },
  linePrice: { marginLeft: "auto", color: colors.text, fontWeight: "600" },
  input: { flex: 1, minWidth: 140, minHeight: 44, paddingHorizontal: spacing.sm, color: colors.text, borderColor: colors.border, borderWidth: 1, borderRadius: radii.sm },
  button: { minWidth: 44, minHeight: 44, alignSelf: "flex-start", alignItems: "center", justifyContent: "center", paddingHorizontal: spacing.sm, borderRadius: radii.sm, borderWidth: 1, borderColor: colors.border },
  primaryButton: { backgroundColor: colors.primary, borderColor: colors.primary },
  buttonText: { color: colors.primary, fontWeight: "600" },
  primaryButtonText: { color: colors.surface },
  disabled: { opacity: 0.5 },
});
