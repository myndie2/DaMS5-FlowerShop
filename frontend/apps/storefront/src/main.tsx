import { auth } from "./lib/auth";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { colors } from "@flowershop/design-tokens";
import { BrowserRouter } from "react-router-dom";
import { App } from "./App";
import { getCatalogueClient } from "./features/catalogue/api";
import "./styles/global.css";
import "./features/catalogue/catalogue.css";
import { I18nextProvider } from "@flowershop/i18n";
import { storefrontLanguage } from "./lib/i18n";
// Stripe peut ajouter des paramètres sensibles à l’URL après une authentification.
const returnUrl = new URL(window.location.href);
if (returnUrl.searchParams.has("payment_intent_client_secret")) {
  sessionStorage.setItem("eden-stripe-return", "1");
  returnUrl.searchParams.delete("payment_intent_client_secret");
  returnUrl.searchParams.delete("payment_intent");
  returnUrl.searchParams.delete("redirect_status");
  window.history.replaceState(window.history.state, "", returnUrl.pathname + returnUrl.search + returnUrl.hash);
}
// Le contrôle de session Keycloak revient sur l’URL de base ; conserver la page ouverte.
const currentView = new URL(window.location.href).searchParams.get("view");
if (currentView && ["catalogue", "cart", "orders"].includes(currentView)) {
  sessionStorage.setItem("eden-restore-view", currentView);
}
Object.entries(colors).forEach(([key, value]) =>
  document.documentElement.style.setProperty(`--${key}`, value),
);
void Promise.all([storefrontLanguage.ready, auth.initialize()]).then(([i18n]) => {
  const view = sessionStorage.getItem("eden-restore-view");
  if (view && auth.getSnapshot().status === "authenticated" && !sessionStorage.getItem("eden-open-catalogue-after-login")) {
    const url = new URL(window.location.href);
    url.searchParams.set("view", view);
    window.history.replaceState(window.history.state, "", url.pathname + url.search + url.hash);
  }
  sessionStorage.removeItem("eden-restore-view");
  createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <I18nextProvider i18n={i18n}>
    <BrowserRouter basename={import.meta.env.BASE_URL}>
      <App client={getCatalogueClient()} />
    </BrowserRouter>
    </I18nextProvider>
  </StrictMode>,
);
});
