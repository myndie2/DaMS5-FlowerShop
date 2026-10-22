import { createInstance } from 'i18next';
import type { InitOptions } from 'i18next';

import { defaultLanguage, fallbackLanguage, supportedLanguages } from './config';

import fr from './locales/fr/common.json';
import en from './locales/en/common.json';
import es from './locales/es/common.json';
import it from './locales/it/common.json';

// Configuration partagée par le mobile et le back-office.
export const i18nOptions = {
    lng: defaultLanguage,
    fallbackLng: fallbackLanguage,
    supportedLngs: [...supportedLanguages],
    ns: ['common'],
    defaultNS: 'common',
    resources: {
        fr: { common: fr },
        en: { common: en },
        es: { common: es },
        it: { common: it }
    }
} satisfies InitOptions;

// Crée une instance indépendante, notamment pour les tests.
export async function createI18n() {
    const instance = createInstance();

    await instance.init(i18nOptions);

    return instance;
}