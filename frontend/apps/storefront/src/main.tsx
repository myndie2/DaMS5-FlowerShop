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
Object.entries(colors).forEach(([key, value]) =>
  document.documentElement.style.setProperty(`--${key}`, value),
);
void storefrontLanguage.ready.then((i18n) => createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <I18nextProvider i18n={i18n}>
    <BrowserRouter basename={import.meta.env.BASE_URL}>
      <App client={getCatalogueClient()} />
    </BrowserRouter>
    </I18nextProvider>
  </StrictMode>,
));

// L’accueil public reste visible même si le fournisseur d’identité est indisponible.
void auth.initialize();
