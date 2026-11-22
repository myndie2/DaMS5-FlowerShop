import { auth } from "./lib/auth";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { colors } from "@flowershop/design-tokens";
import { HomePage } from "./features/home/HomePage";
import "./styles/global.css";
Object.entries(colors).forEach(([key, value]) =>
  document.documentElement.style.setProperty(`--${key}`, value),
);
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <HomePage />
  </StrictMode>,
);

// L’accueil public reste visible même si le fournisseur d’identité est indisponible.
void auth.initialize();
