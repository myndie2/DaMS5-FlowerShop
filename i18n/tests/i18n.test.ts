import assert from 'node:assert/strict';
import test from 'node:test';

import { createI18n } from '../index';

test('uses French by default', async () => {
    const i18n = await createI18n();

    assert.equal(i18n.t('actions.save'), 'Enregistrer');
});

test('allows changing the language', async () => {
    const i18n = await createI18n();

    for (const [language, expected] of [
        ['en', 'Save'],
        ['es', 'Guardar'],
        ['it', 'Salva'],
        ['fr', 'Enregistrer']
    ]) {
        await i18n.changeLanguage(language);

        assert.equal(i18n.t('actions.save'), expected);
    }
});

test('falls back to French when translations are missing', async () => {
    const i18n = await createI18n();

    // Simulate missing English translations without changing the files.
    i18n.removeResourceBundle('en', 'common');
    await i18n.changeLanguage('en');

    assert.equal(i18n.t('actions.save'), 'Enregistrer');
});

test('falls back to French for an unsupported language', async () => {
    const i18n = await createI18n();

    await i18n.changeLanguage('de');

    assert.equal(i18n.t('actions.save'), 'Enregistrer');
});