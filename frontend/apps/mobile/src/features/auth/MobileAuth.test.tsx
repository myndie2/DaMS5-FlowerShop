import { act, renderHook, waitFor } from "@testing-library/react";
import type { PropsWithChildren } from "react";
import { expect, it, vi } from "vitest";
import { MobileAuthProvider, useMobileAuth } from "./MobileAuth";

const mock = vi.hoisted(() => ({
  request: { codeVerifier: "test-verifier" },
  response: { type: "success", params: { code: "test-code" } },
  discovery: { tokenEndpoint: "https://example.test/token" },
  exchange: vi.fn(),
  refresh: vi.fn(),
}));
vi.mock("react-native", () => ({ Platform: { OS: "android" } }));
vi.mock("expo-web-browser", () => ({ maybeCompleteAuthSession: vi.fn(), openBrowserAsync: vi.fn() }));
vi.mock("expo-auth-session", () => ({
  useAutoDiscovery: () => mock.discovery,
  useAuthRequest: () => [mock.request, mock.response, vi.fn()],
  exchangeCodeAsync: mock.exchange,
  refreshAsync: mock.refresh,
}));

it("mutualise le renouvellement et ignore son résultat après déconnexion", async () => {
  mock.exchange.mockResolvedValue({ accessToken: "test-old", refreshToken: "test-refresh", shouldRefresh: () => true });
  let complete!: (value: { accessToken: string; shouldRefresh: () => boolean }) => void;
  mock.refresh.mockReturnValue(new Promise((resolve) => { complete = resolve; }));
  const { result } = renderHook(useMobileAuth, {
    wrapper: ({ children }: PropsWithChildren) => <MobileAuthProvider>{children}</MobileAuthProvider>,
  });
  await waitFor(() => expect(result.current.authenticated).toBe(true));

  const reads = [result.current.getAccessToken(), result.current.getAccessToken()];
  const settled = Promise.allSettled(reads);
  expect(mock.refresh).toHaveBeenCalledOnce();
  await act(async () => result.current.logout());
  await act(async () => {
    complete({ accessToken: "test-late", shouldRefresh: () => false });
    expect((await settled).map(({ status }) => status)).toEqual(["rejected", "rejected"]);
  });
  expect(result.current.authenticated).toBe(false);
  await expect(result.current.getAccessToken()).rejects.toThrow("Connexion requise");
});
