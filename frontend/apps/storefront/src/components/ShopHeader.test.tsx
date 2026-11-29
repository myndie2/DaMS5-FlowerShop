import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ShopHeader } from "./ShopHeader";

const { session } = vi.hoisted(() => ({
  session: { isAuthenticated: false, isAdmin: false, username: "", login: vi.fn(), logout: vi.fn() },
}));
vi.mock("../lib/auth", () => ({ useAuth: () => session }));
beforeEach(() => Object.assign(session, { isAuthenticated: false, isAdmin: false, username: "" }));
afterEach(cleanup);

it("affiche l’administration et les liens de boutique pour un administrateur connecté", () => {
  Object.assign(session, { isAuthenticated: true, isAdmin: true, username: "Admin" });
  render(<MemoryRouter><ShopHeader current="catalogue" /></MemoryRouter>);
  expect(screen.getByRole("link", { name: "Administration" }).getAttribute("href")).toBe("/backoffice/");
  expect(screen.getByRole("link", { name: "Panier" })).toBeTruthy();
  expect(screen.getByRole("link", { name: "Mes commandes" })).toBeTruthy();
});

it.each([
  { isAuthenticated: true, isAdmin: false },
  { isAuthenticated: false, isAdmin: false },
  { isAuthenticated: false, isAdmin: true },
])("ne montre pas l’administration sans session administrateur : %j", (auth) => {
  Object.assign(session, auth);
  render(<MemoryRouter><ShopHeader current="catalogue" /></MemoryRouter>);
  expect(screen.queryByRole("link", { name: "Administration" })).toBeNull();
});
