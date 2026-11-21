export type SupportedLanguage = "fr" | "en" | "es" | "it";

export interface LanguageOption {
  code: SupportedLanguage;
  label: string;
  nativeName: string;
}
