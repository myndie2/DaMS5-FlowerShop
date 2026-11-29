import { useEffect } from "react";
import { router } from "expo-router";
import { Pressable, StyleSheet, Text, View } from "react-native";
import { colors, radii, spacing } from "@flowershop/design-tokens";
import { Page } from "../../components/Page";
import { useMobileAuth } from "../auth/MobileAuth";
export function HomeScreen() {
  const session = useMobileAuth();
  useEffect(() => { if (session.authenticated) router.replace("/(tabs)/catalogue"); }, [session.authenticated]);
  return <Page><Text style={styles.brand}>EDEN <Text style={styles.accent}>✳</Text></Text><View style={styles.intro}><Text style={styles.eyebrow}>UNE PLACE POUR LE VIVANT</Text><Text accessibilityRole="header" style={styles.title}>Des fleurs pour chaque moment.</Text><Text style={styles.description}>Découvrez nos bouquets et faites entrer un peu de nature chez vous.</Text><View style={styles.illustration}><Text style={styles.flower}>✿</Text></View><Pressable accessibilityRole="button" disabled={!session.ready} accessibilityState={{ disabled: !session.ready }} onPress={() => void session.login()} style={[styles.button, !session.ready && styles.disabled]}><Text style={styles.buttonText}>Se connecter pour découvrir →</Text></Pressable>{!!session.error && <Text accessibilityRole="alert" style={styles.description}>{session.error}</Text>}</View></Page>;
}
const styles = StyleSheet.create({ brand: { fontSize: 28, fontWeight: "700", letterSpacing: 4, color: colors.primary }, accent: { color: colors.accent }, intro: { gap: spacing.lg, paddingVertical: spacing.lg }, eyebrow: { color: colors.muted, letterSpacing: 2, fontWeight: "700", fontSize: 11 }, title: { color: colors.primary, fontSize: 38, fontWeight: "700", lineHeight: 46 }, description: { color: colors.muted, fontSize: 16, lineHeight: 25 }, illustration: { backgroundColor: "#e9efe4", height: 200, borderRadius: radii.md, justifyContent: "center", alignItems: "center" }, flower: { fontSize: 108, color: "#829d80" }, button: { backgroundColor: colors.primary, padding: spacing.md, borderRadius: radii.sm, alignItems: "center" }, buttonText: { color: colors.surface, fontWeight: "700" }, disabled: { opacity: .5 } });
