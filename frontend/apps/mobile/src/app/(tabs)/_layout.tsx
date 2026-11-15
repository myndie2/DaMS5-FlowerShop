import { Tabs } from "expo-router";
import { colors } from "@flowershop/design-tokens";
export default function TabsLayout() {
  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: colors.primary,
        headerTintColor: colors.primary,
      }}
    >
      <Tabs.Screen
        name="index"
        options={{ title: "Accueil", tabBarIcon: () => null }}
      />
      <Tabs.Screen
        name="account"
        options={{ title: "Mon compte", tabBarIcon: () => null }}
      />
    </Tabs>
  );
}
