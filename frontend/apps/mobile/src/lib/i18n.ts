import AsyncStorage from "@react-native-async-storage/async-storage";
import { createLanguageSession, LANGUAGE_STORAGE_KEY } from "@flowershop/i18n";

export function createMobileLanguageSession() {
  return createLanguageSession({
    read: () => AsyncStorage.getItem(LANGUAGE_STORAGE_KEY),
    write: (language) => AsyncStorage.setItem(LANGUAGE_STORAGE_KEY, language),
  });
}

export const mobileLanguage = createMobileLanguageSession();
