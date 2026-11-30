import { createApiClient, createOrdersClient, type OrderDetail, type OrderPage, type OrderSummary } from "@flowershop/api-client";
import { useEffect, useRef, useState } from "react";
import { ShopHeader } from "../../components/ShopHeader";
import { auth, useAuth } from "../../lib/auth";

const statusLabels: Record<string, string> = {
  PENDING_STOCK: "Réservation en cours", PENDING_PAYMENT: "En attente de paiement",
  PAID: "Paiement confirmé", CANCELLED: "Annulée", EXPIRED: "Expirée",
};
const paymentLabels: Record<string, string> = {
  SUCCEEDED: "Paiement confirmé", PENDING: "Paiement en attente", FAILED: "Paiement échoué",
  CREATED: "Paiement en attente", REQUIRES_ACTION: "Action nécessaire pour le paiement",
  PROCESSING: "Paiement en cours", CANCELED: "Paiement annulé", CANCELLED: "Paiement annulé",
};
const deliveryLabels: Record<string, string> = {
  PENDING: "En attente", TO_PREPARE: "À préparer", RETURNED: "Retournée", PREPARING: "En préparation", SHIPPED: "Expédiée", DELIVERED: "Livrée",
  READY_FOR_PICKUP: "Prête pour le retrait", PICKED_UP: "Retirée", FAILED: "Livraison impossible",
};
const money = (cents: number, currency: string) => new Intl.NumberFormat("fr-FR", { style: "currency", currency }).format(cents / 100);
const date = (value: string) => new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" }).format(new Date(value));
function client() {
  return createOrdersClient(createApiClient({ baseUrl: import.meta.env.VITE_API_URL || `${window.location.origin}/api/v1`, getAccessToken: auth.getAccessToken }));
}

/** Récapitulatif imprimable : ce document n'est pas une facture fiscale. */
function printSummary(order: OrderDetail): boolean {
  const printWindow = window.open("", "_blank");
  if (!printWindow) return false;
  printWindow.opener = null;
  const doc = printWindow.document;
  doc.title = "Récapitulatif de commande EDEN";
  const style = doc.createElement("style");
  style.textContent = "body{font-family:Arial,sans-serif;color:#203d31;line-height:1.5;margin:32px}main{max-width:720px;margin:auto}h1,h2{font-family:Georgia,serif}h2{margin-top:24px;border-bottom:1px solid #d9e3d5;padding-bottom:6px}p{margin:8px 0}";
  doc.head.appendChild(style);
  const root = doc.createElement("main");
  const add = (tag: string, value: string) => { const node = doc.createElement(tag); node.textContent = value; root.appendChild(node); };
  add("h1", "EDEN · Récapitulatif de commande");
  add("p", "Ce document est un récapitulatif de commande, pas une facture.");
  add("p", `Référence : ${order.id} · ${date(order.createdAt)}`);
  add("p", `Statut : ${statusLabels[order.status] || "Statut à vérifier"}`);
  add("h2", "Articles");
  for (const item of order.items) add("p", `${item.label} · ${item.quantity} × ${money(item.unitPriceCents, order.currency)} — ${money(item.totalCents, order.currency)}`);
  add("p", `Articles : ${money(order.itemsTotalCents, order.currency)}`);
  add("p", `Livraison : ${money(order.shippingCents, order.currency)}`);
  add("p", `Total : ${money(order.totalCents, order.currency)}`);
  add("h2", "Paiement");
  if (order.payments.length === 0) add("p", "Aucun paiement enregistré pour le moment.");
  for (const payment of order.payments) add("p", `${paymentLabels[payment.status] || "Statut à vérifier"} · ${money(payment.amountCents, payment.currency)} · ${date(payment.createdAt)}`);
  for (const refund of order.refunds) if (refund.status === "SUCCEEDED") add("p", `Remboursement enregistré : ${money(refund.amountCents, order.currency)}`);
  const address = order.deliveryAddress || order.pickupAddress;
  if (address) { add("h2", order.deliveryMode === "STORE_PICKUP" ? "Retrait" : "Adresse de livraison"); add("p", `${address.recipient}, ${address.addressLine}, ${address.postalCode} ${address.city}, ${address.countryCode}`); }
  doc.body.appendChild(root);
  printWindow.focus();
  printWindow.print();
  return true;
}

function OrderCard({ order }: { order: OrderSummary }) {
  const [open, setOpen] = useState(false);
  const [detail, setDetail] = useState<OrderDetail>();
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const controller = useRef<AbortController | null>(null);
  useEffect(() => () => controller.current?.abort(), []);
  function toggle() {
    if (open) { setOpen(false); return; }
    setOpen(true);
    if (detail || loading) return;
    controller.current?.abort();
    const request = new AbortController(); controller.current = request;
    setLoading(true); setError("");
    void client().get(order.id, request.signal).then((value) => {
      if (!request.signal.aborted) { if (value) setDetail(value); else setError("Impossible de charger les détails."); }
    }).catch(() => { if (!request.signal.aborted) setError("Impossible de charger les détails. Réessayez."); })
      .finally(() => { if (!request.signal.aborted) setLoading(false); });
  }
  const address = detail?.deliveryMode === "STORE_PICKUP" ? detail.pickupAddress : detail?.deliveryAddress;
  return <li className="order-card">
    <div className="order-card-top"><span className="order-card-label">COMMANDE</span><span className={`order-status ${order.status === "PAID" ? "order-status-paid" : ""}`}>{statusLabels[order.status] || "Statut à vérifier"}</span></div>
    <div className="order-card-body"><div><h2>Votre commande EDEN</h2><p>Passée le {date(order.createdAt)}</p><small>Référence : {order.id}</small></div><strong className="order-amount">{money(order.totalCents, order.currency)}</strong></div>
    <button className="order-details-toggle" type="button" aria-expanded={open} onClick={toggle}>{open ? "Masquer les détails ↑" : "Voir les détails ↓"}</button>
    {open && <div className="order-details">
      {loading && <p role="status">Chargement des détails…</p>}
      {error && <p role="alert">{error} <button type="button" onClick={() => { setOpen(false); setError(""); }}>Fermer</button></p>}
      {detail && <>
        <div className="order-details-grid"><section><h3>Vos articles</h3><ul className="order-items">{detail.items.map((item) => <li key={item.variantId}><div><strong>{item.label}</strong><span>{item.quantity} × {money(item.unitPriceCents, detail.currency)}</span>{item.discountCents > 0 && <span>Réduction : −{money(item.discountCents, detail.currency)}</span>}</div><strong>{money(item.totalCents, detail.currency)}</strong></li>)}</ul></section>
          <section><h3>{detail.deliveryMode === "STORE_PICKUP" ? "Retrait en magasin" : detail.deliveryMode === "HOME_DELIVERY" ? "Livraison à domicile" : "Adresse de la commande"}</h3>
            {address ? <address>{address.recipient}<br />{address.addressLine}<br />{address.postalCode} {address.city}<br />{address.countryCode}</address> : <p>Adresse indisponible pour cette commande.</p>}
            {detail.delivery && <p>Suivi : {deliveryLabels[detail.delivery.status] || "Statut à vérifier"}{detail.delivery.trackingNumber && <> · {detail.delivery.trackingNumber}</>}</p>}
          </section></div>
        <div className="order-details-grid order-details-bottom"><section><h3>Paiement</h3>{detail.payments.length ? detail.payments.map((payment, index) => <p key={`${payment.createdAt}-${index}`}>{paymentLabels[payment.status] || "Statut à vérifier"} · {money(payment.amountCents, payment.currency)}<br /><small>{date(payment.createdAt)}</small></p>) : <p>Aucun paiement enregistré pour le moment.</p>}{detail.refunds.some((refund) => refund.status === "SUCCEEDED") && <p>Un remboursement a été enregistré.</p>}</section>
          <section className="order-totals"><h3>Récapitulatif</h3><p><span>Articles</span><strong>{money(detail.itemsTotalCents, detail.currency)}</strong></p><p><span>Livraison</span><strong>{detail.shippingCents === 0 ? "Offerte" : money(detail.shippingCents, detail.currency)}</strong></p><p className="order-total"><span>Total</span><strong>{money(detail.totalCents, detail.currency)}</strong></p></section></div>
        <button type="button" className="order-document" onClick={() => { if (!printSummary(detail)) setError("Autorisez les fenêtres contextuelles pour imprimer le récapitulatif."); }}>Imprimer / enregistrer le récapitulatif en PDF</button>
        <p className="order-document-note">Récapitulatif de commande, non valable comme facture.</p>
      </>}
    </div>}
  </li>;
}

export function OrdersPage() {
  const session = useAuth();
  const [page, setPage] = useState(0);
  const [orders, setOrders] = useState<OrderPage>();
  const [error, setError] = useState(false);
  useEffect(() => {
    if (!session.isAuthenticated) return;
    const controller = new AbortController(); setError(false); setOrders(undefined);
    void client().list(page, controller.signal).then(setOrders).catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [session.isAuthenticated, page]);
  return <><ShopHeader current="orders" /><main id="contenu" className="catalogue-shell">
    <div className="orders-intro"><p className="eyebrow">VOTRE ESPACE EDEN</p><h1>Mes commandes</h1><p>Retrouvez ici vos attentions fleuries et leur suivi.</p></div>
    {!session.isAuthenticated ? <button onClick={session.login}>Se connecter</button> : error ? <p role="alert">Impossible de charger vos commandes. Réessayez plus tard.</p> : !orders ? <p role="status">Chargement des commandes…</p> : orders.content.length === 0 ? <p>Vous n’avez pas encore de commande.</p> : <>
      <ul className="order-list">{orders.content.map((order) => <OrderCard key={order.id} order={order} />)}</ul>
      <nav className="catalogue-pagination" aria-label="Pages des commandes"><button disabled={page === 0} onClick={() => setPage(page - 1)}>Précédent</button><span>Page {page + 1} sur {orders.totalPages}</span><button disabled={page + 1 >= orders.totalPages} onClick={() => setPage(page + 1)}>Suivant</button></nav>
    </>}
  </main></>;
}
