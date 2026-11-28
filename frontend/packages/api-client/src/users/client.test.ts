import { describe, expect, it, vi } from "vitest";
import { ApiError, createApiClient, createUserClient } from "../index";

function setupClient() {
  const fetcher = vi.fn<typeof fetch>();
  const getAccessToken = vi.fn().mockResolvedValue("jwt-token");
  const api = createApiClient({
    baseUrl: "https://gateway.test/api/v1",
    fetcher,
    getAccessToken,
    getLanguage: () => "fr",
  });
  return { client: createUserClient(api), fetcher, getAccessToken };
}

describe("client user-service", () => {
  it("récupère et met à jour le profil avec jeton Bearer", async () => {
    const { client, fetcher } = setupClient();
    const profile = {
      id: "11111111-1111-1111-1111-111111111111",
      firstName: "Yassine",
      lastName: "Daanoun",
      email: "yassine@example.test",
      phone: "+33600000000",
    };
    fetcher
      .mockResolvedValueOnce(new Response(JSON.stringify(profile), { status: 200 }))
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ ...profile, phone: "+33611111111" }), { status: 200 }),
      );

    await expect(client.getProfile()).resolves.toEqual(profile);
    expect(String(fetcher.mock.calls[0]?.[0])).toBe("https://gateway.test/api/v1/users/profile");
    expect(new Headers(fetcher.mock.calls[0]?.[1]?.headers).get("Authorization")).toBe(
      "Bearer jwt-token",
    );

    const updated = await client.updateProfile({
      firstName: "Yassine",
      lastName: "Daanoun",
      email: "yassine@example.test",
      phone: "+33611111111",
    });
    expect(updated.phone).toBe("+33611111111");
    expect(fetcher.mock.calls[1]?.[1]?.method).toBe("PUT");
  });

  it("gère le CRUD complet des adresses et propage ApiError", async () => {
    const { client, fetcher } = setupClient();
    const created = {
      id: "22222222-2222-2222-2222-222222222222",
      address: "570 Route de Ganges",
      addressLine2: null,
      postalCode: "34090",
      city: "Montpellier",
      country: "France",
    };
    fetcher
      .mockResolvedValueOnce(new Response(JSON.stringify([created]), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(created), { status: 201 }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }));

    await expect(client.listAddresses()).resolves.toEqual([created]);
    await expect(
      client.addAddress({
        address: "570 Route de Ganges",
        postalCode: "34090",
        city: "Montpellier",
        country: "France",
      }),
    ).resolves.toEqual(created);
    await expect(client.deleteAddress(created.id)).resolves.toBeUndefined();
    await expect(client.listAddresses()).rejects.toBeInstanceOf(ApiError);
  });
});