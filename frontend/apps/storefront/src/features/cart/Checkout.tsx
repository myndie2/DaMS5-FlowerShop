import { useEffect, useMemo, useRef, useState } from "react";
import { Elements, PaymentElement, useElements, useStripe } from "@stripe/react-stripe-js";
import { loadStripe } from "@stripe/stripe-js";
import { createApiClient, createOrdersClient, type Cart } from "@flowershop/api-client";
import { auth } from "../../lib/auth";
import { addAddress, clearConfirmedCart, getAddresses, type DeliveryAddress } from "./api";
import { Link } from "react-router-dom";

type Order = { id: string; status: string; totalCents: number; currency: string };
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
  const [addresses, setAddresses] = useState<DeliveryAddress[]>();
  const [addressId, setAddressId] = useState(() => sessionStorage.getItem(`${storageKey}:address`) || "");
  const [addressError, setAddressError] = useState("");
  const selectedAddress = addresses?.find((address) => address.id === addressId);
  const deliverySupported = selectedAddress && selectedAddress.country === "FR" && selectedAddress.city.trim().toLocaleLowerCase("fr-FR") === "montpellier" && /^34(000|070|080|090)$/.test(selectedAddress.postalCode.trim());
  const [addingAddress, setAddingAddress] = useState(false);
  const [selectionLocked, setSelectionLocked] = useState(() => Boolean(sessionStorage.getItem(`${storageKey}:create`)));
  const [savingAddress, setSavingAddress] = useState(false);
  useEffect(() => {
    if (deliveryMode !== "HOME_DELIVERY" || order) return;
    const controller = new AbortController();
    setAddressError("");
    void getAddresses(controller.signal).then((items) => { setAddresses(items || []); }).catch(() => { if (!controller.signal.aborted) setAddressError("Impossible de charger vos adresses. Réessayez plus tard."); });
    return () => controller.abort();
  }, [deliveryMode, order]);
  async function saveAddress(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    setSavingAddress(true); setAddressError("");
    try {
      const value = await addAddress({ address: String(data.get("address") || "").trim(), addressLine2: String(data.get("addressLine2") || "").trim(), postalCode: String(data.get("postalCode") || "").trim(), city: String(data.get("city") || "").trim(), country: "FR" });
      if (!value) throw new Error("empty");
      setAddresses((current) => [...(current || []), value]); setAddressId(value.id); setAddingAddress(false);
    } catch { setAddressError("Impossible d’enregistrer cette adresse. Vérifiez votre profil et réessayez."); }
    finally { setSavingAddress(false); }
  }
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
    if (!key) { key = crypto.randomUUID(); sessionStorage.setItem(keyName, key); sessionStorage.setItem(`${storageKey}:delivery`, deliveryMode); sessionStorage.setItem(`${storageKey}:address`, addressId); } setSelectionLocked(true); onActive(true);
    try {
      const value = await orderClient().create({ cartId: cart.cartId, cartVersion: cart.version, deliveryMode, ...(deliveryMode === "HOME_DELIVERY" ? { deliveryAddressId: addressId } : {}), ...(cart.promotionCode ? { promotionCode: cart.promotionCode } : {}) }, key, new AbortController().signal);
      if (!value) throw new Error("empty"); sessionStorage.setItem(`${storageKey}:order`, value.id); onActive(true); setOrder(value);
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
    {!order && deliveryMode === "HOME_DELIVERY" && <div className="delivery-address"><label htmlFor="delivery-address">Adresse de livraison</label>
      {addresses && addresses.length > 0 && <select disabled={selectionLocked} id="delivery-address" value={addressId} onChange={(e) => setAddressId(e.target.value)}><option value="">Choisir une adresse</option>{addresses.map((a) => <option key={a.id} value={a.id}>{a.address}, {a.postalCode} {a.city}</option>)}</select>}
      {addresses && addresses.length === 0 && <p>Vous n’avez pas encore d’adresse enregistrée.</p>}
      {selectedAddress && !deliverySupported && <p role="alert">La livraison est disponible uniquement à Montpellier (34000, 34070, 34080 ou 34090). Choisissez une autre adresse ou le retrait gratuit.</p>}
      {deliverySupported && <p>Livraison à Montpellier : 3,00 € ajoutés au total de votre commande.</p>}
      {addresses && !addingAddress && !selectionLocked && <button type="button" className="address-add" onClick={() => setAddingAddress(true)}>+ Ajouter une adresse</button>}
      {addingAddress && <form className="address-form" onSubmit={(e) => void saveAddress(e)}><label>Adresse<input name="address" required autoComplete="address-line1" /></label><label>Complément <span>(facultatif)</span><input name="addressLine2" autoComplete="address-line2" /></label><div><label>Code postal<input name="postalCode" required minLength={4} maxLength={10} autoComplete="postal-code" /></label><label>Ville<input name="city" required autoComplete="address-level2" /></label></div><p>France</p><button type="submit" disabled={savingAddress}>{savingAddress ? "Enregistrement…" : "Enregistrer l’adresse"}</button></form>}
      {addressError && <p role="alert">{addressError}</p>}</div>}
    {order && <p className="checkout-caption">Le montant et le mode de réception sont confirmés par votre commande.</p>}
    {!stripe && <p role="alert">Le paiement de test n’est pas encore configuré.</p>}
    {!order && <button className="button" disabled={disabled || busy || !stripe || (deliveryMode === "HOME_DELIVERY" && !deliverySupported)} onClick={() => void create()}>{busy ? "Création…" : "Créer la commande"}</button>}
    {order && <>{order.status === "PAID" ? <div className="checkout-success" role="status"><span aria-hidden="true">✓</span><div><h3>Merci pour votre commande !</h3><p>Votre paiement est confirmé. Nous avons bien reçu votre commande.</p><Link to="?view=orders">Voir mes commandes →</Link></div></div> : <><p>Commande : {order.status === "PENDING_STOCK" ? "réservation du stock en cours" : order.status === "PENDING_PAYMENT" ? "en attente de paiement" : order.status}</p><p>Total de la commande : {new Intl.NumberFormat("fr-FR", { style: "currency", currency: order.currency }).format(order.totalCents / 100)}</p></>}
      {order.status === "PENDING_PAYMENT" && !paymentSecret && !submitted && <button className="button" disabled={busy} onClick={() => void prepare()}>{busy ? "Préparation…" : "Passer au paiement"}</button>}
      {order.status === "PENDING_PAYMENT" && paymentSecret && !submitted && stripe && <Elements stripe={stripe} options={{ clientSecret: paymentSecret }}><PaymentForm onSubmitted={() => { setPaymentSecret(""); setSubmitted(true); }} /></Elements>}
      {(busy || (order.status === "PENDING_STOCK") || (submitted && order.status !== "PAID")) && <Bloom text={submitted ? "Votre paiement prend racine… Confirmation en cours." : "Nous préparons votre commande…"} />}
      {clearError && <p role="alert">Votre paiement est confirmé, mais le panier n’a pas pu être vidé automatiquement. Vérifiez-le avant de commander à nouveau. <button type="button" onClick={() => { clearStarted.current = false; setClearError(false); setClearAttempt((n) => n + 1); }}>Réessayer</button></p>}</>}
    {busy && !order && <Bloom text="Nous préparons votre commande…" />}
    {error && <p role="alert">{error}</p>}
  </section>;
}
