import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { createBrowserRouter, RouterProvider } from "react-router-dom";
import { colors } from "@flowershop/design-tokens";
import { I18nextProvider } from "@flowershop/i18n";
import { App } from "./app/App";
import { backofficeLanguage } from "./lib/i18n";
import "./styles/global.css";
import { auth } from "./lib/auth";
import { rememberReturnPath, restoreReturnPath } from "./features/authentication/navigation";

Object.entries(colors).forEach(([key, value]) =>
  document.documentElement.style.setProperty(`--${key}`, value),
);
// check-sso peut rediriger dès le chargement : conserver aussi un lien profond.
if (window.location.pathname !== `${import.meta.env.BASE_URL}auth/callback`) {
  rememberReturnPath(import.meta.env.BASE_URL);
}
void Promise.all([backofficeLanguage.ready, auth.initialize()]).then(([i18n]) => {
  restoreReturnPath(import.meta.env.BASE_URL);
  const router = createBrowserRouter([{ path: "*", element: <App /> }], { basename: import.meta.env.BASE_URL });
  createRoot(document.getElementById("root")!).render(
    <StrictMode>
      <I18nextProvider i18n={i18n}>
        <RouterProvider router={router} />
      </I18nextProvider>
    </StrictMode>,
  );
});
