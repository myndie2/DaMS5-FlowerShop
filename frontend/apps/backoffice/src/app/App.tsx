import { AuthControls } from "../features/authentication/AuthControls";
import { Link, NavLink, Outlet, Route, Routes } from "react-router-dom";
import { useEffect } from "react";
import { availableLanguages, changeLanguage, useTranslation } from "@flowershop/i18n";
import { HomePage } from "../features/dashboard/HomePage";

function AdminLayout() {
  const { t, i18n } = useTranslation();
  return (
    <div className="shell">
      <aside>
        <Link className="brand" to="/">
          EDEN
        </Link>
        <nav aria-label={t("backoffice.navigation")}>
          <NavLink to="/" end>
            {t("backoffice.dashboard")}
          </NavLink>
          <NavLink to="/about">{t("backoffice.about")}</NavLink>
        </nav>
        <label>
          {t("common.language")}{" "}
          <select value={i18n.language} onChange={(event) => void changeLanguage(i18n, event.target.value)}>
            {availableLanguages.map(({ code, nativeName }) => (
              <option key={code} value={code} lang={code}>{nativeName}</option>
            ))}
          </select>
        </label>
        <AuthControls />
      </aside>
      <main id="main-content">
        <Outlet />
      </main>
    </div>
  );
}
export function App() {
  const { t, i18n } = useTranslation();
  const language = i18n.language;
  useEffect(() => {
    document.documentElement.lang = language;
  }, [language]);
  return (
    <>
      <a className="skip-link" href="#main-content">
        {t("backoffice.skip")}
      </a>
      <Routes>
        <Route element={<AdminLayout />}>
          <Route index element={<HomePage />} />
          <Route path="about" element={<h1>{t("backoffice.about")}</h1>} />
          <Route
            path="*"
            element={
              <>
                <h1>{t("notFound.title")}</h1>
                <p>{t("notFound.description")}</p>
                <Link to="/">{t("notFound.back")}</Link>
              </>
            }
          />
        </Route>
      </Routes>
    </>
  );
}
