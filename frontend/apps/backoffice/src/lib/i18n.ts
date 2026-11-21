import { createLanguageSession, LANGUAGE_STORAGE_KEY } from "@flowershop/i18n";

export function createBackofficeLanguageSession() {
  return createLanguageSession({
    read: () => localStorage.getItem(LANGUAGE_STORAGE_KEY),
    write: (language) => localStorage.setItem(LANGUAGE_STORAGE_KEY, language),
  });
}

export const backofficeLanguage = createBackofficeLanguageSession();
