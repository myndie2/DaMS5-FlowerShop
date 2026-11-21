import { Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { colors } from "@flowershop/design-tokens";
import { I18nextProvider } from "@flowershop/i18n";
import { useEffect, useState } from "react";
import { ActivityIndicator, StyleSheet, View } from "react-native";
import { mobileLanguage } from "../lib/i18n";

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
      <StatusBar style="dark" />
      <Stack screenOptions={{ headerTintColor: colors.primary }}>
        <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
      </Stack>
    </I18nextProvider>
  );
}

const styles = StyleSheet.create({
  loading: { flex: 1, justifyContent: "center", backgroundColor: colors.background },
});
