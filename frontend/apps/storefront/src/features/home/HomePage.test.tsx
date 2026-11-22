import { afterEach, expect, it } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { HomePage } from "./HomePage";
import { MemoryRouter } from "react-router-dom";
afterEach(cleanup);
it("permet de découvrir chaque univers sans dépendre du backend", () => {
  render(<MemoryRouter><HomePage /></MemoryRouter>);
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
