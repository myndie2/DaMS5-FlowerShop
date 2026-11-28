import type { createApiClient } from "../index";
import type {
  AddressRequest,
  AddressResponse,
  UserProfileRequest,
  UserProfileResponse,
} from "./types";

export function createUserClient(api: ReturnType<typeof createApiClient>) {
  const profilePath = "users/profile";
  const addressesPath = "users/addresses";

  async function sendJson<T>(
    path: string,
    method: "GET" | "POST" | "PUT" | "DELETE",
    signal?: AbortSignal,
    body?: object,
  ): Promise<T | undefined> {
    signal?.throwIfAborted();
    const headers = body ? { "Content-Type": "application/json" } : undefined;
    return api.request<T>(path, {
      method,
      signal,
      headers,
      body: body ? JSON.stringify(body) : undefined,
    });
  }

  return {
    async getProfile(signal?: AbortSignal): Promise<UserProfileResponse> {
      const profile = await sendJson<UserProfileResponse>(profilePath, "GET", signal);
      if (!profile) throw new Error("Profil utilisateur absent de la réponse.");
      return profile;
    },

    async createProfile(
      input: UserProfileRequest,
      signal?: AbortSignal,
    ): Promise<UserProfileResponse> {
      const profile = await sendJson<UserProfileResponse>(profilePath, "POST", signal, input);
      if (!profile) throw new Error("Profil utilisateur absent de la réponse.");
      return profile;
    },

    async updateProfile(
      input: UserProfileRequest,
      signal?: AbortSignal,
    ): Promise<UserProfileResponse> {
      const profile = await sendJson<UserProfileResponse>(profilePath, "PUT", signal, input);
      if (!profile) throw new Error("Profil utilisateur absent de la réponse.");
      return profile;
    },

    async listAddresses(signal?: AbortSignal): Promise<AddressResponse[]> {
      const addresses = await sendJson<AddressResponse[]>(addressesPath, "GET", signal);
      if (!addresses) throw new Error("Liste d'adresses absente de la réponse.");
      return addresses;
    },

    async addAddress(
      input: AddressRequest,
      signal?: AbortSignal,
    ): Promise<AddressResponse> {
      const address = await sendJson<AddressResponse>(addressesPath, "POST", signal, input);
      if (!address) throw new Error("Adresse absente de la réponse.");
      return address;
    },

    async updateAddress(
      id: string,
      input: AddressRequest,
      signal?: AbortSignal,
    ): Promise<AddressResponse> {
      const address = await sendJson<AddressResponse>(
        `${addressesPath}/${encodeURIComponent(id)}`,
        "PUT",
        signal,
        input,
      );
      if (!address) throw new Error("Adresse absente de la réponse.");
      return address;
    },

    async deleteAddress(id: string, signal?: AbortSignal): Promise<void> {
      await sendJson<void>(`${addressesPath}/${encodeURIComponent(id)}`, "DELETE", signal);
    },
  };
}