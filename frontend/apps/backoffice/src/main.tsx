import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import { colors } from "@flowershop/design-tokens";
import { App } from "./app/App";
import "./styles/global.css";

Object.entries(colors).forEach(([key, value]) =>
  document.documentElement.style.setProperty(`--${key}`, value),
);
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <BrowserRouter>
      <App />
    </BrowserRouter>
  </StrictMode>,
);
