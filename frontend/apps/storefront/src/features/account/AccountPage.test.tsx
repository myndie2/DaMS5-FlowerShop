import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError, createApiClient, createUserClient } from "@flowershop/api-client";
import { AccountPage, type UserFeatureClient } from "./AccountPage";
import * as authModule from "../../lib/auth";

function createMockUserClient() {
  const fetcher = vi.fn<typeof fetch>();
  const api = createApiClient({
    baseUrl: "https://gateway.test/api/v1",
    fetcher,
    getAccessToken: vi.fn().mockResolvedValue("token-test"),
    getLanguage: () => "fr",
  });
  return { client: createUserClient(api) as UserFeatureClient, fetcher };
}

describe("AccountPage", () => {
  beforeEach(() => {
    vi.spyOn(authModule, "useAuth").mockReturnValue({
      status: "authenticated",
      username: "yassine",
      roles: ["USER"],
      isAuthenticated: true,
      isAdmin: false,
      login: vi.fn().mockResolvedValue(undefined),
      logout: vi.fn().mockResolvedValue(undefined),
    });
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("affiche le bouton de connexion lorsque l'utilisateur n'est pas authentifié", () => {
    const login = vi.fn().mockResolvedValue(undefined);
    vi.spyOn(authModule, "useAuth").mockReturnValue({
      status: "anonymous",
      username: "",
      roles: [],
      isAuthenticated: false,
      isAdmin: false,
      login,
      logout: vi.fn().mockResolvedValue(undefined),
    });

    const { client } = createMockUserClient();
    render(<AccountPage client={client} />);

    fireEvent.click(screen.getByRole("button", { name: "Se connecter" }));
    expect(login).toHaveBeenCalledTimes(1);
  });

  it("charge le profil et les adresses puis permet l'ajout et la suppression d'une adresse", async () => {
    const { client, fetcher } = createMockUserClient();
    const profile = {
      id: "11111111-1111-1111-1111-111111111111",
      firstName: "Yassine",
      lastName: "Daanoun",
      email: "yassine@example.test",
      phone: "+33600000000",
    };
    const createdAddress = {
      id: "22222222-2222-2222-2222-222222222222",
      address: "570 Route de Ganges",
      addressLine2: null,
      postalCode: "34090",
      city: "Montpellier",
      country: "France",
    };

    fetcher
      .mockResolvedValueOnce(new Response(JSON.stringify([]), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(profile), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(createdAddress), { status: 201 }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }));

    render(<AccountPage client={client} />);

    await waitFor(() => {
      expect(screen.getByText(/Yassine Daanoun/)).toBeTruthy();
    });
    expect(screen.getByText("Aucune adresse enregistrée.")).toBeTruthy();

    fireEvent.change(screen.getByLabelText("Adresse"), {
      target: { value: "570 Route de Ganges" },
    });
    fireEvent.change(screen.getByLabelText("Code postal"), {
      target: { value: "34090" },
    });
    fireEvent.change(screen.getByLabelText("Ville"), {
      target: { value: "Montpellier" },
    });
    fireEvent.change(screen.getByLabelText("Pays"), {
      target: { value: "France" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Ajouter l'adresse" }));

    await waitFor(() => {
      expect(screen.getByText("570 Route de Ganges")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Supprimer" }));

    await waitFor(() => {
      expect(screen.getByText("Adresse supprimée.")).toBeTruthy();
    });
  });

  it("affiche un message d'erreur explicite si le chargement échoue", async () => {
    const { client, fetcher } = createMockUserClient();
    fetcher.mockResolvedValueOnce(new Response(null, { status: 503 }));

    render(<AccountPage client={client} />);

    await waitFor(() => {
      expect(screen.getByRole("alert").textContent).toContain("HTTP 503");
    });
  });

  it("propose la création du profil si GET /profile retourne 404", async () => {
    const { client, fetcher } = createMockUserClient();
    fetcher
      .mockResolvedValueOnce(new Response(JSON.stringify([]), { status: 200 }))
      .mockImplementationOnce(async () => {
        throw new ApiError(404);
      });

    render(<AccountPage client={client} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Créer le profil" })).toBeTruthy();
    });
  });
});