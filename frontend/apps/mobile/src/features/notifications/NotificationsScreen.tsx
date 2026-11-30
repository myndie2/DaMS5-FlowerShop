import { ApiError, createOrdersClient, type OrderDeliveryTransition, type OrderPage } from "@flowershop/api-client";
import { colors, radii, spacing } from "@flowershop/design-tokens";
import { useTranslation } from "@flowershop/i18n";
import { useFocusEffect } from "expo-router";
import { useCallback, useState } from "react";
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from "react-native";
import { Page } from "../../components/Page";
import { getAuthenticatedApiClient } from "../../lib/api";
import { useMobileAuth } from "../auth/MobileAuth";

type AccessToken = ReturnType<typeof useMobileAuth>["getAccessToken"];
type LoadResult<T> = { status: "loading" | "error" } | { status: "ready"; value: T };

export function NotificationsScreen() {
  const { t } = useTranslation();
  const { authenticated, ready, login, error, getAccessToken } = useMobileAuth();

  return (
    <Page>
      <Text accessibilityRole="header" style={styles.title}>{t("notifications.title")}</Text>
      {authenticated ? <OrderUpdates getAccessToken={getAccessToken} /> : (
        <>
          <Text style={styles.text}>{t("notifications.signInRequired")}</Text>
          {error ? <Text accessibilityRole="alert" style={styles.text}>{error}</Text> : null}
          <UpdateButton label={t("notifications.login")} disabled={!ready} onPress={() => void login()} />
        </>
      )}
    </Page>
  );
}

function OrderUpdates({ getAccessToken }: { getAccessToken: AccessToken }) {
  const { t, i18n } = useTranslation();
  const [page, setPage] = useState(0);
  const [attempt, setAttempt] = useState(0);
  const [selectedOrder, setSelectedOrder] = useState<string>();
  const [result, setResult] = useState<LoadResult<OrderPage>>({ status: "loading" });
  const locale = i18n.resolvedLanguage ?? i18n.language;

  useFocusEffect(useCallback(() => {
    void attempt;
    const controller = new AbortController();
    setResult({ status: "loading" });
    setSelectedOrder(undefined);
    const load = async () => createOrdersClient(getAuthenticatedApiClient(getAccessToken))
      .list(page, controller.signal);

    void load().then((value) => {
      if (!controller.signal.aborted) {
        setResult(value ? { status: "ready", value } : { status: "error" });
      }
    }).catch(() => {
      if (!controller.signal.aborted) setResult({ status: "error" });
    });

    return () => controller.abort();
  }, [attempt, getAccessToken, page]));

  if (result.status === "loading") return <Loading />;
  if (result.status !== "ready") {
    return (
      <>
        <Text accessibilityRole="alert" style={styles.text}>{t("notifications.error")}</Text>
        <UpdateButton label={t("notifications.retry")} onPress={() => setAttempt((n) => n + 1)} />
      </>
    );
  }

  const { content, totalPages } = result.value;
  return (
    <>
      {content.length === 0 && <Text style={styles.text}>{t("notifications.empty")}</Text>}
      {content.map((order) => (
        <View key={order.id} style={styles.card}>
          <Text style={styles.text}>{t("notifications.orderReference", { id: order.id })}</Text>
          <Text style={styles.heading}>{t(`notifications.${order.status}`, { defaultValue: t("notifications.unknown") })}</Text>
          <Text style={styles.text}>{formatDate(order.createdAt, locale)}</Text>
          {order.status === "PAID" && (selectedOrder === order.id ? (
            <DeliveryUpdates orderId={order.id} getAccessToken={getAccessToken} />
          ) : (
            <UpdateButton label={t("notifications.showDelivery")} onPress={() => setSelectedOrder(order.id)} />
          ))}
        </View>
      ))}
      {totalPages > 1 && (
        <View style={styles.row}>
          <UpdateButton label={t("notifications.previous")} disabled={page === 0} onPress={() => setPage(page - 1)} />
          <Text style={styles.text}>{t("notifications.page", { current: page + 1, total: totalPages })}</Text>
          <UpdateButton label={t("notifications.next")} disabled={page + 1 >= totalPages} onPress={() => setPage(page + 1)} />
        </View>
      )}
    </>
  );
}

function DeliveryUpdates({ orderId, getAccessToken }: { orderId: string; getAccessToken: AccessToken }) {
  const { t, i18n } = useTranslation();
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<LoadResult<OrderDeliveryTransition[]>>({ status: "loading" });
  const locale = i18n.resolvedLanguage ?? i18n.language;

  useFocusEffect(useCallback(() => {
    void attempt;
    const controller = new AbortController();
    setResult({ status: "loading" });
    const load = async () => createOrdersClient(getAuthenticatedApiClient(getAccessToken))
      .deliveryHistory(orderId, controller.signal);

    void load().then((history) => {
      if (!controller.signal.aborted) {
        setResult(history ? { status: "ready", value: history } : { status: "error" });
      }
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return;
      setResult(error instanceof ApiError && error.status === 404
        ? { status: "ready", value: [] }
        : { status: "error" });
    });

    return () => controller.abort();
  }, [attempt, getAccessToken, orderId]));

  if (result.status === "loading") return <Loading />;
  if (result.status !== "ready") {
    return (
      <>
        <Text accessibilityRole="alert" style={styles.text}>{t("notifications.deliveryError")}</Text>
        <UpdateButton label={t("notifications.retry")} onPress={() => setAttempt((n) => n + 1)} />
      </>
    );
  }
  if (result.value.length === 0) return <Text style={styles.text}>{t("notifications.noDelivery")}</Text>;
  return (
    <>
      <Text accessibilityRole="header" style={styles.heading}>{t("notifications.delivery")}</Text>
      {result.value.map((transition, index) => (
        <View key={`${transition.occurredAt}:${transition.to}:${index}`}>
          <Text style={styles.text}>{t(`notifications.${transition.to}`, { defaultValue: t("notifications.unknown") })}</Text>
          <Text style={styles.text}>{formatDate(transition.occurredAt, locale)}</Text>
        </View>
      ))}
    </>
  );
}

function formatDate(value: string, locale: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "" : new Intl.DateTimeFormat(locale, { dateStyle: "medium" }).format(date);
}

function Loading() {
  const { t } = useTranslation();
  return <ActivityIndicator accessible accessibilityLabel={t("notifications.loading")} color={colors.primary} />;
}

function UpdateButton({ label, disabled = false, onPress }: { label: string; disabled?: boolean; onPress: () => void }) {
  return (
    <Pressable accessibilityRole="button" disabled={disabled} onPress={onPress} style={styles.button}>
      <Text style={[styles.link, disabled && styles.disabled]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  title: { color: colors.text, fontSize: 24, fontWeight: "700" },
  heading: { color: colors.text, fontWeight: "700" },
  text: { color: colors.text },
  card: { gap: spacing.sm, padding: spacing.md, backgroundColor: colors.surface, borderRadius: radii.md, borderColor: colors.border, borderWidth: 1 },
  row: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", gap: spacing.sm },
  button: { minHeight: 44, justifyContent: "center", alignSelf: "flex-start" },
  link: { color: colors.primary, fontWeight: "700" },
  disabled: { color: colors.muted },
});
