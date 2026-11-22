import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { HomePage } from "./HomePage";
import { MemoryRouter } from "react-router-dom";
const { session } = vi.hoisted(() => ({
  session: {
    status: "anonymous",
    isAuthenticated: false,
    username: "",
    isAdmin: false,
    error: undefined as string | undefined,
    login: vi.fn().mockResolvedValue(undefined),
    logout: vi.fn().mockResolvedValue(undefined),
  },
}));
vi.mock("../../lib/auth", () => ({ useAuth: () => session }));
beforeEach(() => {
  Object.assign(session, {
    status: "anonymous",
    isAuthenticated: false,
    username: "",
    isAdmin: false,
    error: undefined,
  });
  vi.clearAllMocks();
});
afterEach(cleanup);
function renderHome() {
  return render(<MemoryRouter><HomePage /></MemoryRouter>);
}
it("permet de découvrir chaque univers sans dépendre du backend", () => {
  renderHome();
  expect(
    screen.getByRole("heading", { name: "Un intérieur qui respire." }),
  ).toBeTruthy();
  const flowers = screen.getByRole("button", { name: /Fleurs & bouquets/ });
  fireEvent.click(flowers);
  expect(flowers.getAttribute("aria-pressed")).toBe("true");
  expect(
    screen.getByRole("heading", {
      name: "Les petites attentions fleurissent.",
    }),
  ).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: /Pots & accessoires/ }));
  expect(
    screen.getByRole("heading", { name: "Le détail qui change tout." }),
  ).toBeTruthy();
});

it("remplace le lien inspiration par la connexion à Keycloak", () => {
  renderHome();
  fireEvent.click(screen.getByRole("button", { name: /Se connecter/ }));
  expect(session.login).toHaveBeenCalledOnce();
  expect(screen.queryByText(/Trouver l’inspiration/)).toBeNull();
});
it("accueille un utilisateur connecté sur la même page EDEN", () => {
  Object.assign(session, {
    status: "authenticated",
    isAuthenticated: true,
    username: "Lysa",
  });
  renderHome();
  expect(screen.getByText("Bienvenue chez EDEN, Lysa.")).toBeTruthy();
  expect(screen.queryByLabelText("Rôle administrateur")).toBeNull();
  expect(screen.getByRole("heading", { name: /La nature/ })).toBeTruthy();
  expect(screen.getByRole("link", { name: "Catalogue" }).getAttribute("href")).toBe("/?view=catalogue");
  fireEvent.click(screen.getByRole("button", { name: "Se déconnecter" }));
  expect(session.logout).toHaveBeenCalledOnce();
});
it("affiche ADMIN uniquement pour la session possédant ce rôle", () => {
  Object.assign(session, {
    status: "authenticated",
    isAuthenticated: true,
    username: "Tom",
    isAdmin: true,
  });
  renderHome();
  expect(screen.getByLabelText("Rôle administrateur").textContent).toBe(
    "ADMIN",
  );
});
it("conserve l'accueil public quand Keycloak est indisponible", () => {
  session.status = "error";
  renderHome();
  expect(screen.getByRole("alert").textContent).toContain(
    "Connexion indisponible",
  );
  expect(screen.getByRole("heading", { name: /La nature/ })).toBeTruthy();
});
