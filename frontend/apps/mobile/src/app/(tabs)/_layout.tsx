import { Tabs } from "expo-router";
import { Text } from "react-native";
import { useMobileAuth } from "../../features/auth/MobileAuth";
import { colors } from "@flowershop/design-tokens";
import { useTranslation } from "@flowershop/i18n";
export default function TabsLayout() {
  const { t } = useTranslation();
  const { authenticated } = useMobileAuth();
  return (
    <Tabs
      screenOptions={{
        tabBarStyle: authenticated ? undefined : { display: "none" },
        tabBarActiveTintColor: colors.primary,
        tabBarInactiveTintColor: colors.muted,
        tabBarLabelStyle: { fontSize: 11, fontWeight: "600" },
        headerTintColor: colors.primary,
      }}
    >
      <Tabs.Screen
        name="index"
        options={{ title: t("mobile.home"), tabBarIcon: () => null, href: authenticated ? null : undefined }}
      />
      <Tabs.Screen name="catalogue" options={{ title: "Catalogue", tabBarIcon: () => <Text style={{ fontSize: 21 }}>🌸</Text>, href: authenticated ? undefined : null }} />
      <Tabs.Screen
        name="cart"
        options={{ title: t("cart.tab"), tabBarIcon: () => <Text style={{ fontSize: 21 }}>🛒</Text>, href: authenticated ? undefined : null }}
      />
      <Tabs.Screen name="orders" options={{ title: "Commandes", tabBarIcon: () => <Text style={{ fontSize: 21 }}>📦</Text>, href: authenticated ? undefined : null }} />
      <Tabs.Screen
        name="notifications"
        options={{ title: t("notifications.title"), tabBarIcon: () => null }}
      />
      <Tabs.Screen
        name="account"
        options={{ title: t("mobile.account"), tabBarIcon: () => <Text style={{ fontSize: 21 }}>👤</Text>, href: authenticated ? undefined : null }}
      />
    </Tabs>
  );
}
