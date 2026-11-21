# Internationalisation frontend

`@flowershop/i18n` contient les dictionnaires d’interface pour le français
(`fr`), l’anglais (`en`), l’espagnol (`es`) et l’italien (`it`).
Le français est utilisé par défaut, pour une préférence absente ou non
prise en charge et lorsqu’une clé manque dans la langue sélectionnée.
Ce fallback concerne l’interface. Les traductions métier sont choisies
par les services et leur disponibilité dépend des données.

## Utilisation dans une application

`createI18n(language)` crée une instance indépendante, utile notamment
dans les tests. Pour une préférence persistante, créer une seule
`createLanguageSession({ read, write })` par application et attendre
`session.ready` avant de monter les écrans sous `I18nextProvider`.
Le package réexporte le provider et le hook de `react-i18next`.

```tsx
import { useTranslation } from "@flowershop/i18n";

function DashboardTitle() {
  const { t } = useTranslation();
  return <h1>{t("backoffice.dashboard")}</h1>;
}
```

Le sélecteur utilise `availableLanguages` pour les libellés natifs et
`changeLanguage(i18n, code)` pour valider et appliquer le choix.

## Persistance et HTTP

La clé `flowershop.language` contient un code de langue. Les adaptateurs
sont dans `src/lib/i18n.ts` de chaque application. Le Backoffice utilise
`localStorage` et actualise l’attribut HTML `lang`. Mobile utilise
AsyncStorage et affiche un indicateur de chargement pendant la restauration.
Si le stockage est indisponible, la sélection reste utilisable en mémoire.

`createApiClient({ baseUrl, getLanguage: session.getLanguage })` lit la
préférence à chaque requête. Un en-tête `Accept-Language` fourni explicitement
par l’appelant reste prioritaire, quelle que soit sa casse. Sans fournisseur,
le client n’ajoute pas d’en-tête de langue. Le Storefront peut reprendre cette
intégration ultérieurement.

## Maintenir les traductions

Ajouter chaque nouvelle clé dans la même section des quatre fichiers JSON
de `src/locales`. Le dictionnaire français définit les clés TypeScript.
Les tests vérifient aussi la parité des clés et l’absence de valeurs vides.
Pour ajouter une langue, mettre à jour `SupportedLanguage`, `availableLanguages`,
le dictionnaire et son import dans `src/index.ts`, puis les cas de test.
Vérifier l’alignement avec le référentiel métier avant d’envoyer un nouveau
code au backend.

Depuis `frontend/`, lancer `npm run check` ou cibler les suites avec
`npm test -- packages/i18n apps/backoffice apps/mobile packages/api-client`.
