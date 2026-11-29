import { afterEach, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { HomePage } from "./HomePage";

vi.mock("@flowershop/i18n", () => ({ useTranslation: () => ({ t: (key: string) => key }) }));
afterEach(cleanup);
it("propose les accès de gestion et le retour à la boutique", () => {
  render(<MemoryRouter><HomePage /></MemoryRouter>);
  expect(screen.getByRole("link", { name: /products.title/ }).getAttribute("href")).toBe("/products");
  expect(screen.getByRole("link", { name: /inventory.title/ }).getAttribute("href")).toBe("/inventory");
  expect(screen.getByRole("link", { name: /promotions.title/ }).getAttribute("href")).toBe("/promotions");
  expect(screen.getByRole("link", { name: /indicators.title/ }).getAttribute("href")).toBe("/indicateurs");
  expect(screen.getByRole("link", { name: /dashboardHome.store/ }).getAttribute("href")).toBe("/hello/?view=catalogue");
});
