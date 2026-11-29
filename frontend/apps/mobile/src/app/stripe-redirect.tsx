import { router } from "expo-router";
import { Pressable, StyleSheet, Text, View } from "react-native";
import { colors, spacing } from "@flowershop/design-tokens";
export default function StripeRedirect() {
  return <View style={styles.page}><Text style={styles.text}>Retour du paiement. Vérifiez votre commande dans le panier.</Text><Pressable accessibilityRole="button" onPress={() => router.replace("/(tabs)/cart")}><Text style={styles.link}>Revenir au panier</Text></Pressable></View>;
}
const styles = StyleSheet.create({ page: { flex: 1, alignItems: "center", justifyContent: "center", gap: spacing.md, backgroundColor: colors.background, padding: spacing.lg }, text: { color: colors.text, textAlign: "center" }, link: { color: colors.primary, textDecorationLine: "underline" } });
