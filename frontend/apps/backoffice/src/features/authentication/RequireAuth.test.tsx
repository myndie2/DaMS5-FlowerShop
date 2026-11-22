import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { I18nextProvider } from "@flowershop/i18n";
import { createBackofficeLanguageSession } from "../../lib/i18n";
import { RequireAuth } from "./RequireAuth";
import { AuthControls } from "./AuthControls";
const mocks = vi.hoisted(() => ({
  state: {
    status: "anonymous",
    isAuthenticated: false,
    username: "",
    roles: [] as string[],
    error: undefined as string | undefined,
  },
  login: vi.fn().mockResolvedValue(undefined),
  logout: vi.fn().mockResolvedValue(undefined),
}));
vi.mock("./useAuth", () => ({
  useAuth: () => ({
    ...mocks.state,
    hasRole: (role: string) => mocks.state.roles.includes(role),
    login: mocks.login,
    logout: mocks.logout,
  }),
}));
beforeEach(() => {
  mocks.state = {
    status: "anonymous",
    isAuthenticated: false,
    username: "",
    roles: [],
    error: undefined,
  };
  vi.clearAllMocks();
});
afterEach(cleanup);
async function show(element: React.ReactNode) {
  const i18n = await createBackofficeLanguageSession().ready;
  render(<I18nextProvider i18n={i18n}>{element}</I18nextProvider>);
}
it("propose la connexion sans afficher l’écran protégé à un utilisateur anonyme", async () => {
  await show(
    <RequireAuth roles={["ADMIN"]}>
      <h1>Gestion privée des promotions</h1>
    </RequireAuth>,
  );
  expect(screen.queryByText("Gestion privée des promotions")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Se connecter" }));
  expect(mocks.login).toHaveBeenCalledWith("fr");
});
it("refuse le rôle USER sur un écran ADMIN", async () => {
  mocks.state = {
    ...mocks.state,
    status: "authenticated",
    isAuthenticated: true,
    roles: ["USER"],
  };
  await show(
    <RequireAuth roles={["ADMIN"]}>
      <h1>Gestion privée des promotions</h1>
    </RequireAuth>,
  );
  expect(screen.getByRole("heading", { name: "Accès refusé" })).toBeTruthy();
  expect(screen.queryByText("Gestion privée des promotions")).toBeNull();
});
it("ouvre l’écran pour un ADMIN", async () => {
  mocks.state = {
    ...mocks.state,
    status: "authenticated",
    isAuthenticated: true,
    roles: ["ADMIN"],
  };
  await show(
    <RequireAuth roles={["ADMIN"]}>
      <h1>Gestion privée des promotions</h1>
    </RequireAuth>,
  );
  expect(
    screen.getByRole("heading", { name: "Gestion privée des promotions" }),
  ).toBeTruthy();
});
it("propose une reconnexion explicite après expiration", async () => {
  mocks.state.error = "expired";
  await show(<AuthControls />);
  expect(screen.getByRole("alert").textContent).toContain("expiré");
  expect(screen.getByRole("button", { name: "Se connecter" })).toBeTruthy();
});
it("affiche le compte sans jeton et permet la déconnexion", async () => {
  mocks.state = {
    ...mocks.state,
    status: "authenticated",
    isAuthenticated: true,
    username: "alice",
    roles: ["ADMIN"],
  };
  await show(<AuthControls />);
  expect(screen.getByText("Connecté : alice")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Se déconnecter" }));
  expect(mocks.logout).toHaveBeenCalledTimes(1);
});
