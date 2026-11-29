import type { PropsWithChildren } from "react";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { I18nextProvider, LANGUAGE_STORAGE_KEY } from "@flowershop/i18n";
import RootLayout from "../app/_layout";
import TabsLayout from "../app/(tabs)/_layout";
import { AccountScreen } from "../features/account/AccountScreen";
import { NotificationsScreen } from "../features/notifications/NotificationsScreen";
import { createMobileLanguageSession } from "./i18n";

const storage = vi.hoisted(() => {
  let resolveStartup!: (value: string) => void;
  const startup = new Promise<string>((resolve) => { resolveStartup = resolve; });
  return {
    read: vi.fn<() => Promise<string | null>>().mockReturnValueOnce(startup),
    write: vi.fn(async () => {}),
    resolveStartup,
  };
});

vi.mock("@react-native-async-storage/async-storage", () => ({
  default: { getItem: storage.read, setItem: storage.write },
}));
vi.mock("../features/auth/MobileAuth", () => ({
  MobileAuthProvider: ({ children }: PropsWithChildren) => <>{children}</>,
  useMobileAuth: () => ({ authenticated: false, logout: vi.fn() }),
}));
vi.mock("@stripe/stripe-react-native", () => ({
  StripeProvider: ({ children }: PropsWithChildren) => <>{children}</>,
  useStripe: () => ({ handleURLCallback: vi.fn() }),
}));
vi.mock("expo-linking", () => ({ getInitialURL: async () => null, addEventListener: () => ({ remove: () => undefined }) }));
vi.mock("expo-status-bar", () => ({ StatusBar: () => null }));
vi.mock("expo-router", () => ({
  Stack: Object.assign(() => <div>Navigation prête</div>, { Screen: () => null }),
  Tabs: Object.assign(({ children }: PropsWithChildren) => <div>{children}</div>, {
    Screen: ({ options }: { options: { title: string } }) => <span>{options.title}</span>,
  }),
}));
vi.mock("react-native", () => ({
  ActivityIndicator: () => <div role="progressbar" />,
  View: ({ children }: PropsWithChildren) => <div>{children}</div>,
  Text: ({ children }: PropsWithChildren) => <span>{children}</span>,
  Pressable: ({ children, onPress }: PropsWithChildren<{ onPress: () => void }>) =>
    <button onClick={onPress}>{children}</button>,
  StyleSheet: { create: (styles: unknown) => styles },
}));
vi.mock("../components/Page", () => ({
  Page: ({ children }: PropsWithChildren) => <div>{children}</div>,
}));

afterEach(cleanup);

it("affiche uniquement le chargement tant que la préférence native est en lecture", async () => {
  render(<RootLayout />);
  expect(screen.getByRole("progressbar")).toBeTruthy();
  expect(screen.queryByText("Navigation prête")).toBeNull();

  storage.resolveStartup("it");
  expect(await screen.findByText("Navigation prête")).toBeTruthy();
  expect(screen.queryByRole("progressbar")).toBeNull();
});

it("restaure la langue et traduit les onglets dès le changement dans Compte", async () => {
  storage.read.mockResolvedValueOnce("es");
  const session = createMobileLanguageSession();
  const i18n = await session.ready;
  expect(storage.read).toHaveBeenCalledWith(LANGUAGE_STORAGE_KEY);
  render(
    <I18nextProvider i18n={i18n}>
      <TabsLayout />
      <AccountScreen />
      <NotificationsScreen />
    </I18nextProvider>,
  );
  expect(screen.getByText("Mi cuenta")).toBeTruthy();
  expect(screen.getAllByText("Notificaciones")).toHaveLength(2);
  expect(screen.getByText("Inicia sesión para ver las notificaciones de tus pedidos, pagos y entregas.")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "English" }));
  expect(await screen.findByText("My account")).toBeTruthy();
  expect(screen.getByText("Home")).toBeTruthy();
  expect(screen.getAllByText("Notifications")).toHaveLength(2);
  expect(screen.getByText("Sign in to see notifications about your orders, payments, and deliveries.")).toBeTruthy();
  expect(session.getLanguage()).toBe("en");
  await waitFor(() => expect(storage.write).toHaveBeenCalledWith(LANGUAGE_STORAGE_KEY, "en"));
});

it.each([null, "de"])("utilise le français si la préférence vaut %s", async (stored) => {
  storage.read.mockResolvedValueOnce(stored);
  expect((await createMobileLanguageSession().ready).language).toBe("fr");
});
