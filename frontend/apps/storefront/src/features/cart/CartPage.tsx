import { useCallback, useEffect, useState } from "react";
import { ShopHeader } from "../../components/ShopHeader";
import type { Cart } from "@flowershop/api-client";
import { useAuth } from "../../lib/auth";
import { getCart, updateCartItem } from "./api";
import { Checkout } from "./Checkout";
import { Link } from "react-router-dom";

export function CartPage() {
  const session = useAuth();
  const [cart, setCart] = useState<Cart>();
  const [error, setError] = useState(false);
  const [busy, setBusy] = useState(false);
  const [checkoutActive, setCheckoutActive] = useState(false);
  const [completed, setCompleted] = useState(false);
  const handlePaid = useCallback((next: Cart) => { setCart(next); setCheckoutActive(false); setCompleted(true); }, []);
  const [actionError, setActionError] = useState(false);
  useEffect(() => {
    if (!session.isAuthenticated) return;
    const controller = new AbortController();
    void getCart(controller.signal).then(setCart).catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [session.isAuthenticated]);
  async function update(variantId: string, quantity: number) {
    setBusy(true); setActionError(false);
    try { const result = await updateCartItem(variantId, quantity); if (result) setCart(result); }
    catch { setActionError(true); }
    finally { setBusy(false); }
  }
  return <><ShopHeader current="cart" /><main className="catalogue-shell cart-page">
    <h1>Mon panier</h1>
    {completed && <div className="checkout-success" role="status"><span aria-hidden="true">✓</span><div><h2>Merci pour votre commande !</h2><p>Votre paiement est confirmé et votre panier a été vidé.</p><Link to="?view=orders">Voir mes commandes →</Link></div></div>}
    {!session.isAuthenticated ? <button onClick={session.login}>Se connecter</button> : error ? <p role="alert">Impossible de charger le panier.</p> : !cart ? <p role="status">Chargement…</p> : cart.items.length === 0 ? <section className="cart-empty"><p>Votre panier est vide.</p><Link to="?view=catalogue">Découvrir les fleurs →</Link></section> : <div className="cart-layout"><section aria-label="Articles du panier"><ul className="cart-items">{cart.items.map((item) => <li className="cart-item" key={item.variantId}><div><Link to={`?view=catalogue&product=${encodeURIComponent(item.productId)}`}>Voir cet article</Link><p>{new Intl.NumberFormat("fr-FR", { style: "currency", currency: item.currency }).format(item.unitPrice)} / unité</p><div className="cart-quantity"><button disabled={busy || checkoutActive} aria-label="Diminuer la quantité" onClick={() => void update(item.variantId, item.quantity - 1)}>−</button><span>{item.quantity}</span><button disabled={busy || checkoutActive} aria-label="Augmenter la quantité" onClick={() => void update(item.variantId, item.quantity + 1)}>+</button><button disabled={busy || checkoutActive} onClick={() => void update(item.variantId, 0)}>Retirer</button></div></div><strong>{new Intl.NumberFormat("fr-FR", { style: "currency", currency: item.currency }).format(item.subtotal)}</strong></li>)}</ul>{actionError && <p role="alert">La modification n’a pas pu être enregistrée. Réessayez.</p>}</section><aside className="cart-summary"><h2>Votre panier</h2><p><span>Sous-total</span><strong>{new Intl.NumberFormat("fr-FR", { style: "currency", currency: cart.currency }).format(cart.subtotal)}</strong></p><p><span>Réduction</span><span>− {new Intl.NumberFormat("fr-FR", { style: "currency", currency: cart.currency }).format(cart.discount)}</span></p><p className="cart-total"><span>Total du panier</span><strong>{new Intl.NumberFormat("fr-FR", { style: "currency", currency: cart.currency }).format(cart.total)}</strong></p><Checkout cart={cart} disabled={busy} onActive={setCheckoutActive} onPaid={handlePaid} /><Link to="?view=catalogue">Continuer mes achats →</Link></aside></div>}
  </main></>;
}
