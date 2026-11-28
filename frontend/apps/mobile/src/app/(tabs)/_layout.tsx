import { Tabs } from "expo-router";
import { colors } from "@flowershop/design-tokens";
import { useTranslation } from "@flowershop/i18n";
export default function TabsLayout() {
  const { t } = useTranslation();
  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: colors.primary,
        headerTintColor: colors.primary,
      }}
    >
      <Tabs.Screen
        name="index"
        options={{ title: t("mobile.home"), tabBarIcon: () => null }}
      />
      <Tabs.Screen
        name="cart"
        options={{ title: t("cart.tab"), tabBarIcon: () => null }}
      />
      <Tabs.Screen
        name="notifications"
        options={{ title: t("notifications.title"), tabBarIcon: () => null }}
      />
      <Tabs.Screen
        name="account"
        options={{ title: t("mobile.account"), tabBarIcon: () => null }}
      />
    </Tabs>
  );
}
