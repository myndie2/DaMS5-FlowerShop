import type { LanguageOption } from "./types";

export const DEFAULT_LANGUAGE = "fr";

export const availableLanguages: LanguageOption[] = [
  { code: "fr", label: "French", nativeName: "Français" },
  { code: "en", label: "English", nativeName: "English" },
  { code: "es", label: "Spanish", nativeName: "Español" },
  { code: "it", label: "Italian", nativeName: "Italiano" },
];
