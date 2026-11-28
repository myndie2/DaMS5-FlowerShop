import { createApiClient, createOrdersClient, type OrderPage } from "@flowershop/api-client";
import { useEffect, useState } from "react";
import { ShopHeader } from "../../components/ShopHeader";
import { auth, useAuth } from "../../lib/auth";

const statusLabels: Record<string, string> = {
  PENDING_STOCK: "Réservation en cours", PENDING_PAYMENT: "En attente de paiement",
  PAID: "Paiement confirmé", CANCELLED: "Annulée", EXPIRED: "Expirée",
};

export function OrdersPage() {
  const session = useAuth();
  const [page, setPage] = useState(0);
  const [orders, setOrders] = useState<OrderPage>();
  const [error, setError] = useState(false);
  useEffect(() => {
    if (!session.isAuthenticated) return;
    const controller = new AbortController();
    const client = createOrdersClient(createApiClient({
      baseUrl: import.meta.env.VITE_API_URL || `${window.location.origin}/api/v1`,
      getAccessToken: auth.getAccessToken,
    }));
    setError(false);
    setOrders(undefined);
    void client.list(page, controller.signal).then(setOrders).catch(() => {
      if (!controller.signal.aborted) setError(true);
    });
    return () => controller.abort();
  }, [session.isAuthenticated, page]);
  return <><ShopHeader current="orders" /><main id="contenu" className="catalogue-shell">
    <div className="orders-intro"><p className="eyebrow">VOTRE ESPACE EDEN</p><h1>Mes commandes</h1><p>Retrouvez ici vos attentions fleuries et leur suivi.</p></div>
    {!session.isAuthenticated ? <button onClick={session.login}>Se connecter</button> :
      error ? <p role="alert">Impossible de charger vos commandes. Réessayez plus tard.</p> :
      !orders ? <p role="status">Chargement des commandes…</p> :
      orders.content.length === 0 ? <p>Vous n’avez pas encore de commande.</p> : <>
        <ul className="order-list">{orders.content.map((order) => <li className="order-card" key={order.id}>
          <div className="order-card-top"><span className="order-card-label">COMMANDE</span><span className={`order-status ${order.status === "PAID" ? "order-status-paid" : ""}`}>{statusLabels[order.status] || "Statut à vérifier"}</span></div>
          <div className="order-card-body"><div><h2>Votre commande EDEN</h2><p>Passée le {new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" }).format(new Date(order.createdAt))}</p><small>Référence : {order.id}</small></div><strong className="order-amount">{new Intl.NumberFormat("fr-FR", { style: "currency", currency: order.currency }).format(order.totalCents / 100)}</strong></div>
        </li>)}</ul>
        <nav className="catalogue-pagination" aria-label="Pages des commandes"><button disabled={page === 0} onClick={() => setPage(page - 1)}>Précédent</button><span>Page {page + 1} sur {orders.totalPages}</span><button disabled={page + 1 >= orders.totalPages} onClick={() => setPage(page + 1)}>Suivant</button></nav>
      </>}
  </main></>;
}
