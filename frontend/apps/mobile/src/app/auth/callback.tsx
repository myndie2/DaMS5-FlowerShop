import { useEffect, useState } from "react";
import { router } from "expo-router";
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from "react-native";
import { colors, spacing } from "@flowershop/design-tokens";
import { useMobileAuth } from "../../features/auth/MobileAuth";

/** Écran de retour : aucun code ni jeton n’est affiché. */
export default function AuthCallback() {
  const { authenticated, error } = useMobileAuth();
  const [delayed, setDelayed] = useState(false);
  useEffect(() => {
    if (authenticated) router.replace("/(tabs)/catalogue");
  }, [authenticated]);
  useEffect(() => {
    const timeout = setTimeout(() => setDelayed(true), 15000);
    return () => clearTimeout(timeout);
  }, []);
  return <View style={styles.page}>
    {!error && !delayed ? <><ActivityIndicator color={colors.primary} /><Text style={styles.text}>Connexion en cours…</Text></> : <><Text accessibilityRole="alert" style={styles.text}>{error || "La connexion n’a pas pu être finalisée. Réessayez depuis l’accueil."}</Text><Pressable accessibilityRole="button" onPress={() => router.replace("/(tabs)")}><Text style={styles.link}>Retour à l’accueil</Text></Pressable></>}
  </View>;
}
const styles = StyleSheet.create({ page: { flex: 1, justifyContent: "center", alignItems: "center", gap: spacing.md, padding: spacing.lg, backgroundColor: colors.background }, text: { color: colors.text, textAlign: "center" }, link: { color: colors.primary, textDecorationLine: "underline" } });
