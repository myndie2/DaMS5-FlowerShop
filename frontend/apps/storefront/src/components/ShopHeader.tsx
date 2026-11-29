import { Link } from "react-router-dom";
import { useAuth } from "../lib/auth";

export function ShopHeader({ current }: { current: "catalogue" | "cart" | "orders" }) {
  const session = useAuth();
  return <header className="site-header shop-header">
    <Link className="brand" to="?view=catalogue" aria-label="EDEN, catalogue">EDEN<span aria-hidden="true">✳</span></Link>
    <nav aria-label="Navigation boutique">
      <Link to="?view=catalogue" aria-current={current === "catalogue" ? "page" : undefined}>Catalogue</Link>
      <Link to="?view=cart" aria-current={current === "cart" ? "page" : undefined}>Panier</Link>
      <Link to="?view=orders" aria-current={current === "orders" ? "page" : undefined}>Mes commandes</Link>
      {session.isAuthenticated && session.isAdmin && <a href="/backoffice/">Administration</a>}
    </nav>
    <div className="shop-account">{session.isAuthenticated ? <><span>Bonjour, <strong>{session.username}</strong></span><button type="button" onClick={() => void session.logout()}>Se déconnecter</button></> : <button type="button" onClick={() => void session.login()}>Se connecter</button>}</div>
  </header>;
}
