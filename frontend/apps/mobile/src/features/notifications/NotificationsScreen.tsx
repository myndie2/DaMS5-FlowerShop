import { colors } from "@flowershop/design-tokens";
import { useTranslation } from "@flowershop/i18n";
import { StyleSheet, Text } from "react-native";
import { Page } from "../../components/Page";

export function NotificationsScreen() {
  const { t } = useTranslation();

  return (
    <Page>
      <Text accessibilityRole="header" style={styles.title}>{t("notifications.title")}</Text>
      <Text style={styles.description}>{t("notifications.signInRequired")}</Text>
    </Page>
  );
}

const styles = StyleSheet.create({
  title: { color: colors.text, fontSize: 24, fontWeight: "700" },
  description: { color: colors.text },
});
