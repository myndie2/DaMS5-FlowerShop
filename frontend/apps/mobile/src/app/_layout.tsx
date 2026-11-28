import { StripeProvider, useStripe } from "@stripe/stripe-react-native";
import * as Linking from "expo-linking";
import { Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { colors } from "@flowershop/design-tokens";
import { I18nextProvider } from "@flowershop/i18n";
import { useEffect, useState } from "react";
import { ActivityIndicator, StyleSheet, View } from "react-native";
import { MobileAuthProvider } from "../features/auth/MobileAuth";
import { mobileLanguage } from "../lib/i18n";

function StripeReturnHandler() {
  const { handleURLCallback } = useStripe();
  useEffect(() => {
    const handle = (url: string | null) => { if (url?.startsWith("flowershop://stripe-redirect")) void handleURLCallback(url); };
    void Linking.getInitialURL().then(handle);
    const subscription = Linking.addEventListener("url", ({ url }) => handle(url));
    return () => subscription.remove();
  }, [handleURLCallback]);
  return null;
}
export default function RootLayout() {
  const [i18n, setI18n] = useState<Awaited<typeof mobileLanguage.ready>>();

  useEffect(() => {
    let active = true;
    void mobileLanguage.ready.then((instance) => {
      if (active) setI18n(instance);
    });
    return () => { active = false; };
  }, []);

  if (!i18n) {
    return (
      <View style={styles.loading} accessibilityState={{ busy: true }}>
        <ActivityIndicator color={colors.primary} />
      </View>
    );
  }

  return (
    <I18nextProvider i18n={i18n}>
      <StripeProvider publishableKey={process.env.EXPO_PUBLIC_STRIPE_PUBLISHABLE_KEY || ""} urlScheme="flowershop">
      <StripeReturnHandler />
      <MobileAuthProvider>
      <StatusBar style="dark" />
      <Stack screenOptions={{ headerTintColor: colors.primary }}>
        <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
        <Stack.Screen name="auth/callback" options={{ headerShown: false }} />
        <Stack.Screen name="stripe-redirect" options={{ headerShown: false }} />
      </Stack>
      </MobileAuthProvider>
      </StripeProvider>
    </I18nextProvider>
  );
}

const styles = StyleSheet.create({
  loading: { flex: 1, justifyContent: "center", backgroundColor: colors.background },
});
