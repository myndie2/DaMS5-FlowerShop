import { afterEach, expect, it } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { App } from "./App";
afterEach(cleanup);
it("navigue entre le tableau de bord et la présentation", () => {
  render(
    <MemoryRouter>
      <App />
    </MemoryRouter>,
  );
  expect(
    screen.getByRole("heading", { name: "Tableau de bord" }),
  ).toBeTruthy();
  fireEvent.click(screen.getByRole("link", { name: "À propos" }));
  expect(
    screen.getByRole("heading", { name: "À propos" }),
  ).toBeTruthy();
});
it("affiche une page inconnue avec un retour utilisable", () => {
  render(
    <MemoryRouter initialEntries={["/inconnue"]}>
      <App />
    </MemoryRouter>,
  );
  expect(
    screen.getByRole("heading", { name: "Page introuvable" }),
  ).toBeTruthy();
  fireEvent.click(
    screen.getByRole("link", { name: "Retour au tableau de bord" }),
  );
  expect(
    screen.getByRole("heading", { name: "Tableau de bord" }),
  ).toBeTruthy();
});
