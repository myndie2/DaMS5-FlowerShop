import { afterEach, expect, it } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router-dom";
import { I18nextProvider, LANGUAGE_STORAGE_KEY } from "@flowershop/i18n";
import { createBackofficeLanguageSession } from "../lib/i18n";
import { App } from "./App";
afterEach(() => {
  cleanup();
  localStorage.clear();
  document.documentElement.lang = "fr";
});

async function renderApp(path = "/") {
  const i18n = await createBackofficeLanguageSession().ready;
  const router = createMemoryRouter([{ path: "*", element: <App /> }], { initialEntries: [path] });
  return render(
    <I18nextProvider i18n={i18n}>
      <RouterProvider router={router} />
    </I18nextProvider>,
  );
}

it("navigue entre le tableau de bord et la présentation", async () => {
  await renderApp();
  expect(
    screen.getByRole("heading", { name: "Tableau de bord" }),
  ).toBeTruthy();
  fireEvent.click(screen.getByRole("link", { name: "À propos" }));
  expect(
    screen.getByRole("heading", { name: "À propos" }),
  ).toBeTruthy();
});
it("affiche une page inconnue avec un retour utilisable", async () => {
  await renderApp("/inconnue");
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

it("change la langue sur place, la sauvegarde et la restaure au démarrage suivant", async () => {
  const app = await renderApp("/about");
  const picker = screen.getByRole("combobox", { name: "Langue" });
  expect(screen.getAllByRole("option").map((option) => option.textContent))
    .toEqual(["Français", "English", "Español", "Italiano"]);

  fireEvent.change(picker, { target: { value: "en" } });
  expect(await screen.findByRole("heading", { name: "About" })).toBeTruthy();
  expect(screen.getByRole("combobox", { name: "Language" })).toBe(picker);
  expect(document.documentElement.lang).toBe("en");
  await waitFor(() => expect(localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe("en"));
  app.unmount();

  await renderApp();
  expect(screen.getByRole("heading", { name: "Dashboard" })).toBeTruthy();
});

it("revient au français si la préférence locale est invalide", async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, "de");
  await renderApp();
  expect(screen.getByRole("heading", { name: "Tableau de bord" })).toBeTruthy();
});
