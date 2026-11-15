import { Link, NavLink, Outlet, Route, Routes } from "react-router-dom";
import { HomePage } from "../features/dashboard/HomePage";

function AdminLayout() {
  return (
    <div className="shell">
      <aside>
        <Link className="brand" to="/">
          EDEN
        </Link>
        <nav aria-label="Navigation principale">
          <NavLink to="/" end>
            Tableau de bord
          </NavLink>
          <NavLink to="/about">À propos</NavLink>
        </nav>
      </aside>
      <main id="main-content">
        <Outlet />
      </main>
    </div>
  );
}
export function App() {
  return (
    <>
      <a className="skip-link" href="#main-content">
        Aller au contenu
      </a>
      <Routes>
        <Route element={<AdminLayout />}>
          <Route index element={<HomePage />} />
          <Route path="about" element={<h1>À propos</h1>} />
          <Route
            path="*"
            element={
              <>
                <h1>Page introuvable</h1>
                <p>Cette adresse ne correspond à aucune page.</p>
                <Link to="/">Retour au tableau de bord</Link>
              </>
            }
          />
        </Route>
      </Routes>
    </>
  );
}
