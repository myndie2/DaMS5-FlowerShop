#!/usr/bin/env python3
"""Generate auditable PostgreSQL commands for the explicitly loaded DEMO87 dataset.

This program never connects to a database. Pipe preview SQL to psql first.
"""
import argparse
import json
from pathlib import Path
from decimal import Decimal
import sys
import uuid

NAMESPACE = uuid.UUID('c84ad89f-44df-47bc-a37d-bd9addcc0087')
LANGUAGES = dict(zip(('fr', 'en', 'es', 'it'),
                     ('00000000-0000-4000-8000-000000000001',
                      '00000000-0000-4000-8000-000000000002',
                      '00000000-0000-4000-8000-000000000003',
                      '00000000-0000-4000-8000-000000000004')))
CATEGORIES = [
    ('Bouquets', 'Bouquets', 'Ramos', 'Bouquet'),
    ('Plantes', 'Plants', 'Plantas', 'Piante'),
    ('Deuil', 'Sympathy flowers', 'Flores de condolencias', 'Fiori di cordoglio'),
]
CAT_INDEX = {'bouquets': 0, 'plantes': 1, 'deuil': 2}
MANIFEST = Path(__file__).resolve().parents[1] / 'demo/catalogue-demo.json'


def catalogue():
    data = json.loads(MANIFEST.read_text())
    if data.get('dataset') != 'DEMO87' or data.get('revision') != 2:
        raise ValueError('Manifest DEMO87 revision 2 required')
    products = data['products']
    if len(products) != 20 or len({p['number'] for p in products}) != 20:
        raise ValueError('Expected twenty distinct photographed products')
    return products


COLUMNS = {
    'vats': ('vat_id', 'label', 'rate', 'country'),
    'categories': ('category_id', 'active', 'deleted_at'),
    'category_translations': ('category_id', 'language_id', 'name'),
    'attributes': ('attribute_id', 'code', 'active', 'deleted_at'),
    'attribute_translations': ('attribute_id', 'language_id', 'name'),
    'products': ('product_id', 'vat_id', 'active', 'deleted_at'),
    'product_translations': ('product_id', 'language_id', 'name', 'description'),
    'product_categories': ('product_id', 'category_id'),
    'variants': ('variant_id', 'product_id', 'sku', 'active', 'deleted_at'),
    'variant_attributes': ('variant_id', 'attribute_id', 'value'),
    'variant_stocks': ('variant_id', 'quantity'),
    'variant_prices': ('variant_id', 'amount_ht', 'updated_at'),
}
KEYS = {
    'vats': ('vat_id',), 'categories': ('category_id',),
    'category_translations': ('category_id', 'language_id'),
    'attributes': ('attribute_id',),
    'attribute_translations': ('attribute_id', 'language_id'),
    'products': ('product_id',),
    'product_translations': ('product_id', 'language_id'),
    'product_categories': ('product_id', 'category_id'), 'variants': ('variant_id',),
    'variant_attributes': ('variant_id', 'attribute_id'),
    'variant_stocks': ('variant_id',), 'variant_prices': ('variant_id',),
}


def identifier(name):
    return str(uuid.uuid5(NAMESPACE, name))


def literal(value):
    if value is None:
        return 'NULL'
    if isinstance(value, bool):
        return 'TRUE' if value else 'FALSE'
    if isinstance(value, (int, Decimal)):
        return str(value)
    return "'" + str(value).replace("'", "''") + "'"


def dataset():
    rows = {table: [] for table in COLUMNS}
    vat = identifier('vat-fr-20')
    rows['vats'].append((vat, '[DEMO87] TVA démonstration 20 %', Decimal('20.00'), 'FR'))
    for index, names in enumerate(CATEGORIES):
        category = identifier(f'category-{index}')
        rows['categories'].append((category, True, None))
        for language, name in zip(LANGUAGES, names):
            rows['category_translations'].append((category, LANGUAGES[language], '[DEMO87] ' + name))
    for code, names in [
        ('COULEUR', ('Couleur', 'Colour', 'Color', 'Colore')),
        ('TAILLE', ('Taille', 'Size', 'Tamaño', 'Dimensione')),
    ]:
        attribute = identifier('attribute-' + code)
        rows['attributes'].append((attribute, 'DEMO87_' + code, True, None))
        for language, name in zip(LANGUAGES, names):
            rows['attribute_translations'].append((attribute, LANGUAGES[language], '[DEMO87] ' + name))
    for item in catalogue():
        number = item['number']
        product = identifier(f'product-{number:03}')
        rows['products'].append((product, vat, item['active'], None))
        for language in LANGUAGES:
            rows['product_translations'].append((product, LANGUAGES[language],
                '[DEMO87] ' + item['names'][language], item['descriptions'][language]))
        rows['product_categories'].append((product, identifier(f"category-{CAT_INDEX[item['category']]}")))
        for size_index, size in enumerate(item['formats']):
            variant = identifier(f'variant-{number:03}-{size}')
            rows['variants'].append((variant, product, f'DEMO87-{number:03}-{size}',
                                     not (number == 8 and size_index == 2), None))
            rows['variant_attributes'].extend([
                (variant, identifier('attribute-COULEUR'), item['colour']),
                (variant, identifier('attribute-TAILLE'), size),
            ])
            quantity = 0 if number in (7, 14) or (number == 4 and size_index == 2) else 9 + ((number - 1 + size_index) % 22)
            price = Decimal(item['amount_ht']) + Decimal(size_index) * Decimal('7.50')
            rows['variant_stocks'].append((variant, quantity))
            rows['variant_prices'].append((variant, price, '2026-11-22T00:00:00Z'))
    return rows


def join_keys(table, left='a', right='e'):
    return ' AND '.join(f'{left}.{key} = {right}.{key}' for key in KEYS[table])


def guards(mode):
    statements = []
    for table, columns in COLUMNS.items():
        mutable = {'quantity', 'amount_ht', 'updated_at'}
        if mode == 'disable' and table in ('products', 'variants'):
            mutable |= {'active', 'deleted_at'}
        compare = [column for column in columns if column not in KEYS[table] and column not in mutable]
        if not compare:
            continue
        left = ', '.join('a.' + col for col in compare)
        right = ', '.join('e.' + col for col in compare)
        statements.append(f"""IF EXISTS (SELECT 1 FROM public.{table} a
JOIN pg_temp.demo87_{table} e ON {join_keys(table)}
WHERE ROW({left}) IS DISTINCT FROM ROW({right})) THEN
  RAISE EXCEPTION 'DEMO87: collision ou données modifiées dans {table}; transaction annulée';
END IF;""")
    # Also detect unique codes/SKUs owned by different identifiers before any write.
    for table, code, pk in [('variants', 'sku', 'variant_id'), ('attributes', 'code', 'attribute_id')]:
        statements.append(f"""IF EXISTS (SELECT 1 FROM public.{table} a
JOIN pg_temp.demo87_{table} e ON a.{code} = e.{code}
WHERE a.{pk} <> e.{pk}) THEN
  RAISE EXCEPTION 'DEMO87: code ou SKU déjà utilisé dans {table}; transaction annulée';
END IF;""")
    return '\n'.join(statements)


def sql(mode):
    rows = dataset()
    lines = [r'\set ON_ERROR_STOP on', '-- DEMO87 : generated SQL; review before execution.',
             'BEGIN;', "SET LOCAL lock_timeout = '5s';", "SET LOCAL statement_timeout = '30s';",
             'SET LOCAL search_path = public, pg_temp;']
    if mode != 'preview':
        lines += ['SELECT pg_advisory_xact_lock(870087);',
                  'LOCK TABLE ' + ', '.join('public.' + table for table in COLUMNS) + ' IN SHARE ROW EXCLUSIVE MODE;']
    for table, columns in COLUMNS.items():
        cols = ', '.join(columns)
        lines.append(f'CREATE TEMP TABLE demo87_{table} ON COMMIT DROP AS SELECT {cols} FROM public.{table} WITH NO DATA;')
        lines.append(f'INSERT INTO pg_temp.demo87_{table} ({cols}) VALUES\n' +
                     ',\n'.join('(' + ', '.join(map(literal, row)) + ')' for row in rows[table]) + ';')
    checks = []
    for code, language_id in LANGUAGES.items():
        checks.append(f"IF NOT EXISTS (SELECT 1 FROM public.languages WHERE language_id = '{language_id}' AND code = '{code}') THEN RAISE EXCEPTION 'DEMO87: langue {code} absente ou identifiant inattendu'; END IF;")
    lines.append('DO $demo87$ BEGIN\n' + '\n'.join(checks) + '\n' + guards(mode) + '\nEND; $demo87$;')
    for table in COLUMNS:
        lines.append(f"SELECT '{table}' AS table_name, COUNT(*) AS planned, COUNT(a.{KEYS[table][0]}) AS already_present, COUNT(*) - COUNT(a.{KEYS[table][0]}) AS missing FROM pg_temp.demo87_{table} e LEFT JOIN public.{table} a ON {join_keys(table)};")
    if mode == 'load':
        for table, columns in COLUMNS.items():
            cols = ', '.join(columns)
            keys = ', '.join(KEYS[table])
            lines.append(f'INSERT INTO public.{table} ({cols}) SELECT {cols} FROM pg_temp.demo87_{table} WHERE TRUE ON CONFLICT ({keys}) DO NOTHING;')
        lines.append("SELECT 'DEMO87 chargé : aucune ligne existante mise à jour' AS result;")
    elif mode == 'disable':
        lines += [
            'UPDATE public.variants a SET active = FALSE FROM pg_temp.demo87_variants e WHERE a.variant_id = e.variant_id AND a.active;',
            'UPDATE public.products a SET active = FALSE FROM pg_temp.demo87_products e WHERE a.product_id = e.product_id AND a.active;',
            "SELECT 'DEMO87 désactivé : historique, prix et stocks conservés' AS result;",
        ]
    lines.append('ROLLBACK;' if mode == 'preview' else 'COMMIT;')
    return '\n'.join(lines) + '\n'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=('preview', 'load', 'disable'))
    args = parser.parse_args()
    sys.stdout.write(sql(args.mode))


if __name__ == '__main__':
    main()
