import { StyleSheet, Text } from "react-native";
import { colors } from "@flowershop/design-tokens";
import { Page } from "../../components/Page";

export function HomeScreen() {
  return (
    <Page>
      <Text accessibilityRole="header" style={styles.brand}>EDEN</Text>
    </Page>
  );
}

const styles = StyleSheet.create({
  brand: {
    fontSize: 28,
    fontWeight: "700",
    letterSpacing: 3,
    color: colors.primary,
  },
});
