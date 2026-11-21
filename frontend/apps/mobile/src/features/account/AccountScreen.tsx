import { Page } from "../../components/Page";
import { Pressable, StyleSheet, Text } from "react-native";
import { colors, spacing } from "@flowershop/design-tokens";
import { availableLanguages, changeLanguage, useTranslation } from "@flowershop/i18n";

export function AccountScreen() {
  const { t, i18n } = useTranslation();
  return (
    <Page>
      <Text accessibilityRole="header" style={styles.label}>{t("common.language")}</Text>
      {availableLanguages.map(({ code, nativeName }) => {
        const selected = i18n.language === code;
        return (
          <Pressable
            key={code}
            accessibilityRole="radio"
            accessibilityState={{ checked: selected }}
            onPress={() => void changeLanguage(i18n, code)}
            style={[styles.option, selected && styles.selected]}
          >
            <Text accessibilityLanguage={code} style={styles.label}>{nativeName}</Text>
          </Pressable>
        );
      })}
    </Page>
  );
}

const styles = StyleSheet.create({
  label: { color: colors.text },
  option: { padding: spacing.md, borderWidth: 1, borderColor: colors.border },
  selected: { borderColor: colors.primary },
});
