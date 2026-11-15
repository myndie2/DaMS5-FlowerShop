import { Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { colors } from "@flowershop/design-tokens";
export default function RootLayout() {
  return (
    <>
      <StatusBar style="dark" />
      <Stack screenOptions={{ headerTintColor: colors.primary }}>
        <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
      </Stack>
    </>
  );
}
