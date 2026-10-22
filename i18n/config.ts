export const supportedLanguages = ['fr', 'en', 'es', 'it'] as const;

export type SupportedLanguage = typeof supportedLanguages[number];

export const defaultLanguage: SupportedLanguage = 'fr';

export const fallbackLanguage: SupportedLanguage = 'fr';