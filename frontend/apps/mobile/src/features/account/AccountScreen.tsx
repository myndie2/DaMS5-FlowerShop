import { useMobileAuth } from "../auth/MobileAuth";
import { Page } from "../../components/Page";
import { Pressable, StyleSheet, Text, View } from "react-native";
import { colors, radii, spacing } from "@flowershop/design-tokens";
import { availableLanguages, changeLanguage, useTranslation } from "@flowershop/i18n";

export function AccountScreen() {
  const { t, i18n } = useTranslation();
  const session = useMobileAuth();
  return <Page>
    <Text style={styles.eyebrow}>VOTRE ESPACE EDEN</Text>
    <Text accessibilityRole="header" style={styles.title}>Mon compte</Text>
    <View style={styles.profile}><View style={styles.avatar}><Text style={styles.avatarIcon}>🌼</Text></View><View style={styles.profileText}><Text style={styles.heading}>Bienvenue chez EDEN</Text><Text style={styles.muted}>{session.authenticated ? "Vous êtes connecté(e)" : "Connectez-vous à votre espace"}</Text></View></View>
    <View style={styles.section}><View style={styles.sectionHeader}><Text style={styles.sectionIcon}>🌍</Text><View><Text accessibilityRole="header" style={styles.heading}>{t("common.language")}</Text><Text style={styles.muted}>Choisissez votre langue préférée</Text></View></View>
      {availableLanguages.map(({ code, nativeName }) => {
        const selected = i18n.language === code;
        return <Pressable key={code} accessibilityRole="radio" accessibilityState={{ checked: selected }} onPress={() => void changeLanguage(i18n, code)} style={[styles.option, selected && styles.selected]}><Text accessibilityLanguage={code} style={[styles.label, selected && styles.selectedText]}>{nativeName}</Text><Text style={styles.check}>{selected ? "✓" : ""}</Text></Pressable>;
      })}
    </View>
    {session.authenticated && <Pressable accessibilityRole="button" onPress={() => void session.logout()} style={styles.logout}><Text style={styles.logoutText}>Se déconnecter</Text></Pressable>}
    <Text style={styles.footer}>EDEN · Un peu de nature, beaucoup de douceur ✿</Text>
  </Page>;
}
const styles = StyleSheet.create({
  eyebrow: { color: colors.muted, fontSize: 11, letterSpacing: 2, fontWeight: "700" }, title: { color: colors.primary, fontSize: 32, fontWeight: "700" },
  profile: { flexDirection: "row", alignItems: "center", gap: spacing.md, padding: spacing.md, borderRadius: radii.md, backgroundColor: "#eaf0e4" }, avatar: { width: 56, height: 56, borderRadius: 28, alignItems: "center", justifyContent: "center", backgroundColor: colors.surface }, avatarIcon: { fontSize: 26 }, profileText: { flex: 1, gap: 4 },
  heading: { color: colors.primary, fontWeight: "700", fontSize: 17 }, muted: { color: colors.muted, fontSize: 13, lineHeight: 19 }, section: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radii.md, padding: spacing.md, gap: spacing.sm }, sectionHeader: { flexDirection: "row", alignItems: "center", gap: spacing.sm, marginBottom: spacing.sm }, sectionIcon: { fontSize: 23 },
  option: { minHeight: 48, paddingHorizontal: spacing.md, borderWidth: 1, borderColor: colors.border, borderRadius: radii.sm, flexDirection: "row", justifyContent: "space-between", alignItems: "center" }, selected: { backgroundColor: "#f0f5ed", borderColor: "#8ba78a" }, label: { color: colors.text }, selectedText: { color: colors.primary, fontWeight: "700" }, check: { color: colors.primary, fontWeight: "700" },
  logout: { minHeight: 48, alignItems: "center", justifyContent: "center", borderWidth: 1, borderColor: colors.primary, borderRadius: radii.sm }, logoutText: { color: colors.primary, fontWeight: "700" }, footer: { textAlign: "center", color: colors.muted, fontSize: 12, marginTop: spacing.sm },
});
