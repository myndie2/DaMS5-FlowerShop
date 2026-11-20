import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import { colors } from "@flowershop/design-tokens";
import { I18nextProvider } from "@flowershop/i18n";
import { App } from "./app/App";
import { backofficeLanguage } from "./lib/i18n";
import "./styles/global.css";

Object.entries(colors).forEach(([key, value]) =>
  document.documentElement.style.setProperty(`--${key}`, value),
);
void backofficeLanguage.ready.then((i18n) => {
  createRoot(document.getElementById("root")!).render(
    <StrictMode>
      <I18nextProvider i18n={i18n}>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </I18nextProvider>
    </StrictMode>,
  );
});
