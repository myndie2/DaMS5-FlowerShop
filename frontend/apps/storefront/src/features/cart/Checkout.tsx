import { useEffect, useMemo, useRef, useState } from "react";
import { Elements, PaymentElement, useElements, useStripe } from "@stripe/react-stripe-js";
import { loadStripe } from "@stripe/stripe-js";
import { createApiClient, createOrdersClient, type Cart } from "@flowershop/api-client";
import { auth } from "../../lib/auth";
import { clearConfirmedCart } from "./api";
import { Link } from "react-router-dom";

type Order = { id: string; status: string; totalCents: number; currency: string };
type ManualAddress = { recipient: string; addressLine: string; postalCode: string; city: string; countryCode: string };
const emptyAddress: ManualAddress = { recipient: "", addressLine: "", postalCode: "", city: "", countryCode: "FR" };
function readSavedAddress(key: string): ManualAddress {
  try {
    const value: unknown = JSON.parse(sessionStorage.getItem(key) || "null");
    if (value && typeof value === "object" && Object.keys(emptyAddress).every((field) => typeof (value as Record<string, unknown>)[field] === "string")) return value as ManualAddress;
  } catch { /* Une saisie invalide est ignorée. */ }
  return emptyAddress;
}
function orderClient() {
  return createOrdersClient(createApiClient({ baseUrl: import.meta.env.VITE_API_URL || `${window.location.origin}/api/v1`, getAccessToken: auth.getAccessToken }));
}
function Bloom({ text }: { text: string }) {
  return <div className="checkout-bloom" role="status"><span className="bloom-flower" aria-hidden="true">✿</span><span>{text}</span></div>;
}
function PaymentForm({ onSubmitted }: { onSubmitted: () => void }) {
  const stripe = useStripe(); const elements = useElements();
  const [busy, setBusy] = useState(false); const [error, setError] = useState("");
  const lock = useRef(false);
  async function submit(event: React.FormEvent) {
    event.preventDefault(); if (!stripe || !elements || lock.current) return; lock.current = true;
    setBusy(true); setError("");
    try {
      const result = await stripe.confirmPayment({ elements, confirmParams: { return_url: `${window.location.origin}${import.meta.env.BASE_URL}?view=cart` }, redirect: "if_required" });
      if (result.error) setError(result.error.message || "Le paiement n’a pas pu être confirmé.");
      else onSubmitted();
    } catch { setError("Impossible de confirmer le paiement. Vérifiez son statut avant de réessayer."); }
    finally { lock.current = false; setBusy(false); }
  }
  return <form onSubmit={(event) => void submit(event)}><PaymentElement /><button className="button" disabled={!stripe || !elements || busy} type="submit">{busy ? "Validation…" : "Payer avec Stripe"}</button>{busy && <Bloom text="Votre paiement est en cours de confirmation…" />}{error && <p role="alert">{error}</p>}</form>;
}

export function Checkout({ cart, disabled, onActive, onPaid }: { cart: Cart; disabled: boolean; onActive: (active: boolean) => void; onPaid: (cart: Cart) => void }) {
  const publicKey = import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY || "";
  const stripe = useMemo(() => /^pk_test_[A-Za-z0-9]{16,}$/.test(publicKey) ? loadStripe(publicKey) : null, [publicKey]);
  const storageKey = `eden-checkout:${cart.cartId}:${cart.version}`;
  const [order, setOrder] = useState<Order>(); const [paymentSecret, setPaymentSecret] = useState("");
  const [busy, setBusy] = useState(false); const [error, setError] = useState("");
  const [submitted, setSubmitted] = useState(false); const lock = useRef(false);
  const [clearError, setClearError] = useState(false); const [clearAttempt, setClearAttempt] = useState(0);
  const clearStarted = useRef(false);
  const [deliveryMode, setDeliveryMode] = useState<"STORE_PICKUP" | "HOME_DELIVERY">(() => sessionStorage.getItem(`${storageKey}:delivery`) === "HOME_DELIVERY" ? "HOME_DELIVERY" : "STORE_PICKUP");
  const [manualAddress, setManualAddress] = useState<ManualAddress>(() => readSavedAddress(`${storageKey}:manual-address`));
  const [legacyAddressId] = useState(() => sessionStorage.getItem(`${storageKey}:create`) ? sessionStorage.getItem(`${storageKey}:address`) || "" : "");
  const [selectionLocked, setSelectionLocked] = useState(() => Boolean(sessionStorage.getItem(`${storageKey}:create`)));
  const deliverySupported = manualAddress.city.trim().toLocaleLowerCase("fr-FR") === "montpellier" && /^34(000|070|080|090)$/.test(manualAddress.postalCode.trim());
  const addressComplete = Boolean(manualAddress.recipient.trim() && manualAddress.addressLine.trim() && deliverySupported);
  const setAddressField = (field: keyof ManualAddress, value: string) => setManualAddress((current) => ({ ...current, [field]: value }));
  useEffect(() => {
    if (sessionStorage.getItem(`${storageKey}:create`)) onActive(true);
    const id = sessionStorage.getItem(`${storageKey}:order`); if (!id) return; onActive(true);
    if (sessionStorage.getItem("eden-stripe-return") === "1") { sessionStorage.removeItem("eden-stripe-return"); setSubmitted(true); }
    const controller = new AbortController();
    void orderClient().get(id, controller.signal).then((value) => { if (value) setOrder(value); }).catch(() => { if (!controller.signal.aborted) setError("Impossible de retrouver votre commande. Réessayez plus tard."); });
    return () => controller.abort();
  }, [storageKey, onActive]);
  useEffect(() => {
    if (!order || (order.status !== "PENDING_STOCK" && !(submitted && order.status === "PENDING_PAYMENT"))) return;
    const timer = window.setInterval(() => { const controller = new AbortController(); void orderClient().get(order.id, controller.signal).then((value) => { if (value) setOrder(value); }).catch(() => setError("Le suivi est momentanément indisponible.")); }, 3000);
    return () => window.clearInterval(timer);
  }, [order, submitted]);
  useEffect(() => {
    if (order?.status !== "PAID" || clearStarted.current) return;
    clearStarted.current = true;
    const controller = new AbortController();
    void clearConfirmedCart(cart, controller.signal).then((value) => {
      if (value) onPaid(value); else setClearError(true);
    }).catch(() => { if (!controller.signal.aborted) setClearError(true); });
  }, [order?.status, cart, onPaid, clearAttempt]);
  async function create() {
    if (lock.current || !stripe) return; lock.current = true; setBusy(true); setError("");
    const keyName = `${storageKey}:create`; let key = sessionStorage.getItem(keyName);
    if (!key) { key = crypto.randomUUID(); sessionStorage.setItem(keyName, key); sessionStorage.setItem(`${storageKey}:delivery`, deliveryMode); sessionStorage.removeItem(`${storageKey}:address`); if (deliveryMode === "HOME_DELIVERY") sessionStorage.setItem(`${storageKey}:manual-address`, JSON.stringify(manualAddress)); } setSelectionLocked(true); onActive(true);
    try {
      const value = await orderClient().create({ cartId: cart.cartId, cartVersion: cart.version, deliveryMode, ...(deliveryMode === "HOME_DELIVERY" ? (legacyAddressId ? { deliveryAddressId: legacyAddressId } : { deliveryAddress: manualAddress }) : {}), ...(cart.promotionCode ? { promotionCode: cart.promotionCode } : {}) }, key, new AbortController().signal);
      if (!value) throw new Error("empty"); sessionStorage.setItem(`${storageKey}:order`, value.id); sessionStorage.removeItem(`${storageKey}:manual-address`); onActive(true); setOrder(value);
    } catch { setError("La création n’a pas pu être confirmée. Réessayez sans modifier votre panier ou consultez vos commandes."); }
    finally { lock.current = false; setBusy(false); }
  }
  async function prepare() {
    if (!order || lock.current) return; lock.current = true; setBusy(true); setError("");
    const keyName = `${storageKey}:payment`; let key = sessionStorage.getItem(keyName);
    if (!key) { key = crypto.randomUUID(); sessionStorage.setItem(keyName, key); }
    try { const payment = await orderClient().preparePayment(order.id, key, new AbortController().signal); if (!payment) throw new Error("empty"); setPaymentSecret(payment.clientSecret); }
    catch { setError("Impossible de préparer le paiement. Réessayez avec cette commande."); }
    finally { lock.current = false; setBusy(false); }
  }
  return <section className="checkout"><div className="checkout-heading"><div><h3>Finaliser ma commande</h3><p>Comment souhaitez-vous recevoir vos fleurs ?</p></div></div>
    {!order && <fieldset className="delivery-options" disabled={disabled || busy || selectionLocked}><legend>Mode de réception</legend>
      <label className={deliveryMode === "STORE_PICKUP" ? "delivery-choice selected" : "delivery-choice"}><input type="radio" name="deliveryMode" checked={deliveryMode === "STORE_PICKUP"} onChange={() => setDeliveryMode("STORE_PICKUP")} /><span><strong>Retrait en magasin</strong><small>Polytech Montpellier · Gratuit</small></span><span aria-hidden="true">✿</span></label>
      <label className={deliveryMode === "HOME_DELIVERY" ? "delivery-choice selected" : "delivery-choice"}><input type="radio" name="deliveryMode" checked={deliveryMode === "HOME_DELIVERY"} onChange={() => setDeliveryMode("HOME_DELIVERY")} /><span><strong>Livraison à domicile</strong><small>Montpellier · 3,00 €</small></span><span aria-hidden="true">↗</span></label>
    </fieldset>}
    {!order && deliveryMode === "HOME_DELIVERY" && <fieldset className="delivery-address address-form" disabled={disabled || busy || selectionLocked}>
      <legend>Adresse de livraison</legend>
      {legacyAddressId ? <p>Votre adresse enregistrée sera utilisée pour reprendre cette commande.</p> : <>
        <label>Nom du destinataire<input value={manualAddress.recipient} maxLength={200} autoComplete="name" onChange={(event) => setAddressField("recipient", event.target.value)} /></label>
        <label>Adresse complète<input value={manualAddress.addressLine} maxLength={300} autoComplete="street-address" placeholder="Numéro et nom de rue, bâtiment…" onChange={(event) => setAddressField("addressLine", event.target.value)} /></label>
        <div><label>Code postal<input value={manualAddress.postalCode} maxLength={5} autoComplete="postal-code" inputMode="numeric" onChange={(event) => setAddressField("postalCode", event.target.value)} /></label>
        <label>Ville<input value={manualAddress.city} maxLength={120} autoComplete="address-level2" onChange={(event) => setAddressField("city", event.target.value)} /></label></div>
        <p>France · Cette adresse sera utilisée uniquement pour cette commande.</p>
        {manualAddress.city && manualAddress.postalCode && !deliverySupported && <p role="alert">La livraison est disponible uniquement à Montpellier (34000, 34070, 34080 ou 34090). Vous pouvez aussi choisir le retrait gratuit.</p>}
        {addressComplete && <p>Livraison à Montpellier : 3,00 € ajoutés au total de votre commande.</p>}
      </>}
    </fieldset>}
    {order && <p className="checkout-caption">Le montant et le mode de réception sont confirmés par votre commande.</p>}
    {!stripe && <p role="alert">Le paiement de test n’est pas encore configuré.</p>}
    {!order && <button className="button" disabled={disabled || busy || !stripe || (deliveryMode === "HOME_DELIVERY" && !legacyAddressId && !addressComplete)} onClick={() => void create()}>{busy ? "Création…" : "Créer la commande"}</button>}
    {order && <>{order.status === "PAID" ? <div className="checkout-success" role="status"><span aria-hidden="true">✓</span><div><h3>Merci pour votre commande !</h3><p>Votre paiement est confirmé. Nous avons bien reçu votre commande.</p><Link to="?view=orders">Voir mes commandes →</Link></div></div> : <><p>Commande : {order.status === "PENDING_STOCK" ? "réservation du stock en cours" : order.status === "PENDING_PAYMENT" ? "en attente de paiement" : order.status}</p><p>Total de la commande : {new Intl.NumberFormat("fr-FR", { style: "currency", currency: order.currency }).format(order.totalCents / 100)}</p></>}
      {order.status === "PENDING_PAYMENT" && !paymentSecret && !submitted && <button className="button" disabled={busy} onClick={() => void prepare()}>{busy ? "Préparation…" : "Passer au paiement"}</button>}
      {order.status === "PENDING_PAYMENT" && paymentSecret && !submitted && stripe && <Elements stripe={stripe} options={{ clientSecret: paymentSecret }}><PaymentForm onSubmitted={() => { setPaymentSecret(""); setSubmitted(true); }} /></Elements>}
      {(busy || (order.status === "PENDING_STOCK") || (submitted && order.status !== "PAID")) && <Bloom text={submitted ? "Votre paiement prend racine… Confirmation en cours." : "Nous préparons votre commande…"} />}
      {clearError && <p role="alert">Votre paiement est confirmé, mais le panier n’a pas pu être vidé automatiquement. Vérifiez-le avant de commander à nouveau. <button type="button" onClick={() => { clearStarted.current = false; setClearError(false); setClearAttempt((n) => n + 1); }}>Réessayer</button></p>}</>}
    {busy && !order && <Bloom text="Nous préparons votre commande…" />}
    {error && <p role="alert">{error}</p>}
  </section>;
}
