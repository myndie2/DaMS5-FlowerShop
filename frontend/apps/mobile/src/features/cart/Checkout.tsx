import { useEffect, useRef, useState } from "react";
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View } from "react-native";
import AsyncStorage from "@react-native-async-storage/async-storage";
import { randomUUID } from "expo-crypto";
import { useStripe } from "@stripe/stripe-react-native";
import { createOrdersClient, type Cart } from "@flowershop/api-client";
import { colors, radii, spacing } from "@flowershop/design-tokens";
import { getAuthenticatedApiClient } from "../../lib/api";

type OrderView = { id: string; status: string; currency: string; totalCents: number };
type DeliveryMode = "STORE_PICKUP" | "HOME_DELIVERY";
type Address = { id: string; address: string; postalCode: string; city: string; country: string };
type StoredCheckout = { key: string; orderId?: string; paymentKey?: string; deliveryMode?: DeliveryMode; deliveryAddressId?: string };
export function Checkout({ cart, getAccessToken, onActive, onPaid }: { cart: Cart; getAccessToken: () => Promise<string>; onActive: (value: boolean) => void; onPaid: (cart: Cart) => void }) {
  const storageKey = `eden:checkout:${cart.cartId}:${cart.version}`;
  const [order, setOrder] = useState<OrderView>();
  const [submitted, setSubmitted] = useState(false);
  const { initPaymentSheet, presentPaymentSheet } = useStripe();
  const [busy, setBusy] = useState(false);
  const [deliveryMode, setDeliveryMode] = useState<DeliveryMode>("STORE_PICKUP");
  const [addressId, setAddressId] = useState("");
  const [addresses, setAddresses] = useState<Address[]>();
  const [addressError, setAddressError] = useState("");
  const [addressAttempt, setAddressAttempt] = useState(0);
  const [address, setAddress] = useState(""); const [postalCode, setPostalCode] = useState(""); const [city, setCity] = useState("");
  const [addingAddress, setAddingAddress] = useState(false);
  const [selectionLocked, setSelectionLocked] = useState(false);
  const [restoring, setRestoring] = useState(true);
  const [error, setError] = useState("");
  const lock = useRef(false);
  const cleared = useRef(false);
  const [clearAttempt, setClearAttempt] = useState(0);
  const [clearError, setClearError] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    setRestoring(true); setOrder(undefined); setError("");
    void (async () => {
      try {
        const raw = await AsyncStorage.getItem(storageKey);
        const stored = raw ? JSON.parse(raw) as StoredCheckout : undefined;
        if (stored?.key) { onActive(true); setSelectionLocked(true); setDeliveryMode(stored.deliveryMode || "STORE_PICKUP"); setAddressId(stored.deliveryAddressId || ""); }
        if (stored?.orderId) {
          const result = await createOrdersClient(getAuthenticatedApiClient(getAccessToken)).get(stored.orderId, controller.signal);
          if (result && !controller.signal.aborted) setOrder(result);
        }
      } catch { if (!controller.signal.aborted) setError("Impossible de retrouver votre commande. Réessayez plus tard."); }
      finally { if (!controller.signal.aborted) setRestoring(false); }
    })();
    return () => controller.abort();
  }, [storageKey, getAccessToken, onActive]);
  useEffect(() => {
    if (!order || (order.status !== "PENDING_STOCK" && !(submitted && order.status === "PENDING_PAYMENT"))) return;
    const timer = setInterval(() => {
      void createOrdersClient(getAuthenticatedApiClient(getAccessToken)).get(order.id, new AbortController().signal).then((value) => { if (value) setOrder(value); }).catch(() => setError("Suivi momentanément indisponible."));
    }, 4000);
    return () => clearInterval(timer);
  }, [order, submitted, getAccessToken]);
  useEffect(() => {
    if (deliveryMode !== "HOME_DELIVERY" || order || selectionLocked) return;
    const controller = new AbortController(); setAddressError("");
    void getAuthenticatedApiClient(getAccessToken).request<Address[]>("users/addresses", { signal: controller.signal }).then((items) => { if (!controller.signal.aborted) setAddresses(items || []); }).catch(() => { if (!controller.signal.aborted) setAddressError("Impossible de charger vos adresses."); });
    return () => controller.abort();
  }, [deliveryMode, order, selectionLocked, getAccessToken, addressAttempt]);
  async function saveAddress() {
    if (!address.trim() || !city.trim() || postalCode.trim().length < 4 || addingAddress) return;
    setAddingAddress(true); setAddressError("");
    try {
      const result = await getAuthenticatedApiClient(getAccessToken).request<Address>("users/addresses", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ address: address.trim(), postalCode: postalCode.trim(), city: city.trim(), country: "FR" }) });
      if (!result) throw new Error("Adresse absente");
      setAddresses((items) => [...(items || []), result]); setAddressId(result.id); setAddress(""); setPostalCode(""); setCity("");
    } catch { setAddressError("Impossible d’enregistrer cette adresse. Vérifiez votre profil et réessayez."); }
    finally { setAddingAddress(false); }
  }
  useEffect(() => {
    if (order?.status !== "PAID" || cleared.current) return;
    cleared.current = true;
    const controller = new AbortController();
    const query = new URLSearchParams({ expectedCartId: cart.cartId, expectedVersion: String(cart.version) });
    void getAuthenticatedApiClient(getAccessToken).request<Cart>(`cart/carts/me/clear-if-unchanged?${query}`, { method: "DELETE", signal: controller.signal }).then((value) => { if (value && !controller.signal.aborted) onPaid(value); else if (!controller.signal.aborted) setClearError(true); }).catch(() => { if (!controller.signal.aborted) setClearError(true); });
  }, [order?.status, cart.cartId, cart.version, getAccessToken, onPaid, clearAttempt]);
  async function createOrder() {
    if (lock.current || (deliveryMode === "HOME_DELIVERY" && !addressId)) return;
    lock.current = true; onActive(true); setSelectionLocked(true); setBusy(true); setError("");
    try {
      const raw = await AsyncStorage.getItem(storageKey);
      const stored: StoredCheckout = raw ? JSON.parse(raw) as StoredCheckout : { key: randomUUID(), deliveryMode, ...(deliveryMode === "HOME_DELIVERY" ? { deliveryAddressId: addressId } : {}) };
      if (!stored.key) throw new Error("Clé de commande absente");
      await AsyncStorage.setItem(storageKey, JSON.stringify(stored));
      const client = createOrdersClient(getAuthenticatedApiClient(getAccessToken));
      const result = stored.orderId ? await client.get(stored.orderId, new AbortController().signal) : await client.create({ cartId: cart.cartId, cartVersion: cart.version, deliveryMode: stored.deliveryMode || "STORE_PICKUP", ...(stored.deliveryMode === "HOME_DELIVERY" ? { deliveryAddressId: stored.deliveryAddressId } : {}), ...(cart.promotionCode ? { promotionCode: cart.promotionCode } : {}) }, stored.key, new AbortController().signal);
      if (!result) throw new Error("Commande non confirmée");
      await AsyncStorage.setItem(storageKey, JSON.stringify({ ...stored, orderId: result.id }));
      setOrder(result);
    } catch { setError("La commande n’a pas pu être confirmée. Réessayez sans modifier le panier pour éviter un doublon."); }
    finally { setBusy(false); lock.current = false; }
  }
  async function pay() {
    if (!order || lock.current) return;
    const publicKey = process.env.EXPO_PUBLIC_STRIPE_PUBLISHABLE_KEY || "";
    if (!publicKey.startsWith("pk_test_")) { setError("La clé publique Stripe de test n’est pas configurée."); return; }
    lock.current = true; setBusy(true); setError("");
    try {
      const raw = await AsyncStorage.getItem(storageKey);
      const stored = raw ? JSON.parse(raw) as StoredCheckout : undefined;
      if (!stored?.orderId || stored.orderId !== order.id) throw new Error("Commande absente");
      const paymentKey = stored.paymentKey || randomUUID();
      if (!stored.paymentKey) await AsyncStorage.setItem(storageKey, JSON.stringify({ ...stored, paymentKey }));
      const client = createOrdersClient(getAuthenticatedApiClient(getAccessToken));
      const payment = await client.preparePayment(order.id, paymentKey, new AbortController().signal);
      if (!payment?.clientSecret) throw new Error("Paiement indisponible");
      const initialized = await initPaymentSheet({ merchantDisplayName: "EDEN", paymentIntentClientSecret: payment.clientSecret, returnURL: "flowershop://stripe-redirect" });
      if (initialized.error) throw new Error("Initialisation impossible");
      const result = await presentPaymentSheet();
      if (result.error?.code === "Canceled") return;
      if (result.error) { setError("Le paiement n’a pas pu être confirmé. Vous pouvez réessayer."); return; }
      setSubmitted(true);
      const latest = await client.get(order.id, new AbortController().signal);
      if (latest) setOrder(latest);
    } catch { setError("Impossible de préparer ou de vérifier le paiement. Consultez le statut avant de réessayer."); }
    finally { setBusy(false); lock.current = false; }
  }
  return <View style={styles.box}><Text style={styles.title}>Finaliser ma commande</Text>
    {!order && !restoring && <View style={styles.options}><Text style={styles.text}>Comment souhaitez-vous recevoir votre commande ?</Text><Pressable accessibilityRole="radio" accessibilityState={{ checked: deliveryMode === "STORE_PICKUP", disabled: selectionLocked }} disabled={selectionLocked} onPress={() => setDeliveryMode("STORE_PICKUP")} style={[styles.choice, deliveryMode === "STORE_PICKUP" && styles.selected]}><Text style={styles.text}>Retrait à Polytech Montpellier · Gratuit</Text></Pressable><Pressable accessibilityRole="radio" accessibilityState={{ checked: deliveryMode === "HOME_DELIVERY", disabled: selectionLocked }} disabled={selectionLocked} onPress={() => setDeliveryMode("HOME_DELIVERY")} style={[styles.choice, deliveryMode === "HOME_DELIVERY" && styles.selected]}><Text style={styles.text}>Livraison à domicile · Frais calculés à la commande</Text></Pressable>
    {deliveryMode === "HOME_DELIVERY" && !selectionLocked && <View style={styles.options}><Text style={styles.title}>Votre adresse</Text>{addresses?.map((item) => <Pressable key={item.id} accessibilityRole="radio" accessibilityState={{ checked: item.id === addressId }} onPress={() => setAddressId(item.id)} style={[styles.choice, item.id === addressId && styles.selected]}><Text style={styles.text}>{item.address}, {item.postalCode} {item.city}</Text></Pressable>)}{addresses && <><Text style={styles.text}>Ajouter une adresse en France</Text><TextInput accessibilityLabel="Adresse" placeholder="Adresse" value={address} onChangeText={setAddress} style={styles.input} /><TextInput accessibilityLabel="Code postal" placeholder="Code postal" value={postalCode} onChangeText={setPostalCode} keyboardType="numeric" style={styles.input} /><TextInput accessibilityLabel="Ville" placeholder="Ville" value={city} onChangeText={setCity} style={styles.input} /><Pressable accessibilityRole="button" disabled={addingAddress || !address.trim() || !city.trim() || postalCode.trim().length < 4} onPress={() => void saveAddress()} style={styles.choice}><Text style={styles.text}>{addingAddress ? "Enregistrement…" : "Enregistrer l’adresse"}</Text></Pressable></>}{!!addressError && <><Text accessibilityRole="alert" style={styles.text}>{addressError}</Text><Pressable accessibilityRole="button" onPress={() => setAddressAttempt((n) => n + 1)}><Text style={styles.text}>Réessayer</Text></Pressable></>}</View>}</View>}
    {restoring ? <ActivityIndicator accessibilityLabel="Vérification de la commande" color={colors.primary} /> : order ? <><Text style={styles.text}>Commande : {order.status === "PENDING_STOCK" ? "réservation du stock en cours" : order.status === "PENDING_PAYMENT" ? "en attente de paiement" : order.status === "PAID" ? "paiement confirmé" : order.status === "CANCELLED" ? "annulée" : order.status === "EXPIRED" ? "expirée" : "statut en cours de vérification"}</Text><Text style={styles.text}>Total : {new Intl.NumberFormat("fr-FR", { style: "currency", currency: order.currency }).format(order.totalCents / 100)}</Text>{order.status === "PENDING_PAYMENT" && !submitted && <Pressable accessibilityRole="button" disabled={busy} onPress={() => void pay()} style={[styles.button, busy && styles.disabled]}><Text style={styles.buttonText}>{busy ? "Préparation du paiement…" : "Payer avec Stripe"}</Text></Pressable>}{submitted && order.status !== "PAID" && <Text accessibilityLiveRegion="polite" style={styles.text}>Paiement envoyé. Confirmation par le serveur en cours…</Text>}</> : <Pressable accessibilityRole="button" disabled={busy || (deliveryMode === "HOME_DELIVERY" && !addressId) || !!error && error.startsWith("Impossible de retrouver")} onPress={() => void createOrder()} style={[styles.button, busy && styles.disabled]}><Text style={styles.buttonText}>{busy ? "Création de la commande…" : "Commander"}</Text></Pressable>}
    {clearError && <><Text accessibilityRole="alert" style={styles.text}>Paiement confirmé, mais le panier n’a pas pu être vidé automatiquement. Vérifiez son contenu avant de commander à nouveau.</Text><Pressable accessibilityRole="button" onPress={() => { cleared.current = false; setClearError(false); setClearAttempt((n) => n + 1); }}><Text style={styles.text}>Réessayer de vider le panier</Text></Pressable></>}
    {!!error && <Text accessibilityRole="alert" style={styles.text}>{error}</Text>}
  </View>;
}
const styles = StyleSheet.create({ options: { gap: spacing.sm }, choice: { padding: spacing.sm, borderWidth: 1, borderColor: colors.border, borderRadius: radii.sm }, selected: { backgroundColor: "#edf3e9", borderColor: colors.primary }, input: { minHeight: 44, padding: spacing.sm, borderWidth: 1, borderColor: colors.border, borderRadius: radii.sm, color: colors.text }, box: { gap: spacing.sm, borderTopWidth: 1, borderColor: colors.border, paddingTop: spacing.md }, title: { color: colors.primary, fontSize: 19, fontWeight: "700" }, text: { color: colors.text, lineHeight: 21 }, button: { backgroundColor: colors.primary, padding: spacing.md, borderRadius: radii.sm, alignItems: "center" }, buttonText: { color: colors.surface, fontWeight: "700" }, disabled: { opacity: .5 } });
