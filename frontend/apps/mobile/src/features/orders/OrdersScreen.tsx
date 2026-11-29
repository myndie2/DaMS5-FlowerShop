import { useCallback, useState } from "react";
import { useFocusEffect } from "expo-router";
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from "react-native";
import { createOrdersClient, type OrderPage } from "@flowershop/api-client";
import { colors, radii, spacing } from "@flowershop/design-tokens";
import { Page } from "../../components/Page";
import { useMobileAuth } from "../auth/MobileAuth";
import { getAuthenticatedApiClient } from "../../lib/api";
const labels: Record<string, string> = { PENDING_STOCK: "Réservation en cours", PENDING_PAYMENT: "En attente de paiement", PAID: "Paiement confirmé", CANCELLED: "Annulée", EXPIRED: "Expirée" };
export function OrdersScreen() {
  const { getAccessToken } = useMobileAuth();
  const [page, setPage] = useState(0); const [result, setResult] = useState<OrderPage>(); const [error, setError] = useState(false); const [loading, setLoading] = useState(true); const [attempt, setAttempt] = useState(0);
  useFocusEffect(useCallback(() => {
    void attempt;
    const controller = new AbortController(); setLoading(true); setError(false);
    void createOrdersClient(getAuthenticatedApiClient(getAccessToken)).list(page, controller.signal).then((value) => { if (!controller.signal.aborted) setResult(value); }).catch(() => { if (!controller.signal.aborted) setError(true); }).finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [getAccessToken, page, attempt]));
  return <Page><Text style={styles.eyebrow}>VOTRE ESPACE EDEN</Text><Text accessibilityRole="header" style={styles.title}>Mes commandes</Text><Text style={styles.muted}>Retrouvez ici vos attentions fleuries.</Text>
    {loading && <ActivityIndicator accessibilityLabel="Chargement des commandes" color={colors.primary} />}
    {error && <><Text accessibilityRole="alert" style={styles.muted}>Impossible de charger vos commandes.</Text><Pressable accessibilityRole="button" onPress={() => setAttempt((n) => n + 1)}><Text style={styles.link}>Réessayer</Text></Pressable></>}
    {!loading && !error && result?.content.length === 0 && <View style={styles.card}><Text style={styles.muted}>Vous n’avez pas encore de commande.</Text></View>}
    {!loading && !error && result?.content.map((order) => <View key={order.id} style={styles.card}><View style={styles.row}><Text style={styles.eyebrow}>COMMANDE</Text><Text style={styles.badge}>{labels[order.status] || "Statut à vérifier"}</Text></View><Text style={styles.heading}>Votre commande EDEN</Text><Text style={styles.muted}>Passée le {new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" }).format(new Date(order.createdAt))}</Text><Text style={styles.reference}>Référence : {order.id}</Text><Text style={styles.amount}>{new Intl.NumberFormat("fr-FR", { style: "currency", currency: order.currency }).format(order.totalCents / 100)}</Text></View>)}
    {!loading && !error && result && result.totalPages > 1 && <View style={styles.row}><Pressable accessibilityRole="button" disabled={page === 0} onPress={() => setPage(page - 1)}><Text style={styles.link}>Précédent</Text></Pressable><Text style={styles.muted}>{page + 1} / {result.totalPages}</Text><Pressable accessibilityRole="button" disabled={page + 1 >= result.totalPages} onPress={() => setPage(page + 1)}><Text style={styles.link}>Suivant</Text></Pressable></View>}
  </Page>;
}
const styles = StyleSheet.create({ eyebrow: { color: colors.muted, fontSize: 11, letterSpacing: 1.5, fontWeight: "700" }, title: { fontSize: 32, fontWeight: "700", color: colors.primary }, muted: { color: colors.muted, lineHeight: 21 }, card: { padding: spacing.md, gap: spacing.sm, borderRadius: radii.md, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border }, row: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", gap: spacing.sm }, badge: { color: colors.primary, backgroundColor: "#e8efdf", paddingHorizontal: 10, paddingVertical: 6, borderRadius: 20, overflow: "hidden", fontSize: 12 }, heading: { color: colors.text, fontSize: 18, fontWeight: "700" }, reference: { color: colors.muted, fontSize: 11 }, amount: { color: colors.primary, fontSize: 20, fontWeight: "700" }, link: { color: colors.primary, fontWeight: "700" } });
