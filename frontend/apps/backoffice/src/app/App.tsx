import { AuthControls } from "../features/authentication/AuthControls";
import { Link, NavLink, Outlet, Route, Routes } from "react-router-dom";
import { useEffect, useMemo } from "react";
import { availableLanguages, changeLanguage, useTranslation } from "@flowershop/i18n";
import { createPromotionAdminClient } from "@flowershop/api-client";
import { PromotionsPage } from "../features/promotions/PromotionsPage";
import { RequireAuth } from "../features/authentication/RequireAuth";
import { getApiClient } from "../lib/api";
import { HomePage } from "../features/dashboard/HomePage";
import { IndicatorsPage } from "../features/indicators/pages/IndicatorsPage";
import { createKpiClient } from "../features/indicators/services/kpi-client";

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
          <NavLink to="/promotions">{t("promotions.title")}</NavLink>
          <NavLink to="/indicateurs">{t("indicators.title")}</NavLink>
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
function PromotionsRoute() {
  const client = useMemo(() => createPromotionAdminClient(getApiClient()), []);
  return <PromotionsPage client={client} />;
}

function IndicatorsRoute() {
  const client = useMemo(() => createKpiClient(getApiClient()), []);
  return <IndicatorsPage client={client} />;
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
          <Route element={<RequireAuth roles={["ADMIN"]} />}>
            <Route path="promotions" element={<PromotionsRoute />} />
            <Route path="indicateurs" element={<IndicatorsRoute />} />
          </Route>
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
