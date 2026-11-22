#!/usr/bin/env python3
"""Validate DEMO87 against real migrations in a disposable PostgreSQL container."""
import importlib.util
import json
from pathlib import Path
import subprocess
import uuid

MODULE = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('catalogue_demo', MODULE / 'scripts/catalogue-demo.py')
demo = importlib.util.module_from_spec(spec)
spec.loader.exec_module(demo)


def main():
    container = subprocess.check_output([
        'docker', 'run', '--rm', '-d', '--pull=never',
        '--label', 'flowershop.test=demo87',
        '-e', 'POSTGRES_DB=demo87_test', '-e', 'POSTGRES_USER=demo87_test',
        '-e', 'POSTGRES_PASSWORD=disposable-test-only', 'postgres:17.6',
    ], text=True, timeout=40).strip()
    def psql(sql, check=True):
        return subprocess.run(['docker', 'exec', '-i', container, 'psql', '-X', '-qAt',
                               '-v', 'ON_ERROR_STOP=1', '-U', 'demo87_test', '-d', 'demo87_test'],
                              input=sql, text=True, capture_output=True, timeout=90, check=check)
    def digest():
        queries = [f"SELECT row_to_json(a)::text AS snapshot_value FROM public.{table} a" for table in demo.COLUMNS]
        return psql("SELECT md5(string_agg(snapshot_value, '|' ORDER BY snapshot_value)) FROM (" + ' UNION ALL '.join(queries) + ') all_rows;').stdout.strip()
    try:
        import time
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            ready = subprocess.run(['docker', 'exec', container, 'pg_isready', '-h', '127.0.0.1',
                                    '-U', 'demo87_test', '-d', 'demo87_test'],
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
            if ready.returncode == 0:
                break
            time.sleep(0.5)
        else:
            raise RuntimeError('Temporary PostgreSQL did not become ready')
        migrations = sorted((MODULE / 'src/main/resources/db/migration').glob('V*__*.sql'),
                            key=lambda p: int(p.name.split('__')[0][1:]))
        psql('\n\n'.join(p.read_text() for p in migrations))
        # Existing, non-demo catalogue rows must survive every action.
        vat, product, variant = (str(uuid.uuid4()) for _ in range(3))
        psql(f"""INSERT INTO vats VALUES ('{vat}', 'Sentinel TVA', 20, 'FR');
INSERT INTO products(product_id,vat_id,active) VALUES ('{product}','{vat}',TRUE);
INSERT INTO variants(variant_id,product_id,sku) VALUES ('{variant}','{product}','SENTINEL-KEEP');
INSERT INTO variant_stocks(variant_id,quantity) VALUES ('{variant}',42);
INSERT INTO variant_prices(variant_id,amount_ht,updated_at) VALUES ('{variant}',99,CURRENT_TIMESTAMP);""")
        def sentinel():
            return psql(f"""SELECT row_to_json(x) FROM (
SELECT p.active AS product_active,v.active AS variant_active,v.sku,s.quantity,pr.amount_ht,pr.updated_at
FROM products p JOIN variants v ON v.product_id=p.product_id
JOIN variant_stocks s ON s.variant_id=v.variant_id JOIN variant_prices pr ON pr.variant_id=v.variant_id
WHERE p.product_id='{product}') x;""").stdout.strip()
        initial_sentinel = sentinel()
        before = digest()
        psql(demo.sql('preview'))
        assert digest() == before, 'Preview modified persistent tables'
        psql(demo.sql('load'))
        for table, rows in demo.dataset().items():
            expected = len(rows)
            # Whole table count includes the sentinel where applicable.
            extra = 1 if table in {'vats','products','variants','variant_stocks','variant_prices'} else 0
            actual = int(psql(f'SELECT count(*) FROM public.{table};').stdout.strip())
            assert actual == expected + extra, (table, actual, expected + extra)
        first = digest()
        psql(demo.sql('load'))
        assert digest() == first, 'A repeated load changed existing rows'
        changed_variant = demo.identifier('variant-001-S')
        psql(f"UPDATE variant_stocks SET quantity=3,version=version+1 WHERE variant_id='{changed_variant}';\n"
             f"UPDATE variant_prices SET amount_ht=77,version=version+1 WHERE variant_id='{changed_variant}';")
        changed = digest()
        psql(demo.sql('load'))
        assert digest() == changed, 'Reload reset a changed demo price or stock'
        # An identity collision must fail atomically.
        changed_product = demo.identifier('product-001')
        psql(f"UPDATE product_translations SET name='Modified by user' WHERE product_id='{changed_product}' AND language_id='{demo.LANGUAGES['fr']}';")
        collision_before = digest()
        rejected = psql(demo.sql('load'), check=False)
        assert rejected.returncode != 0 and 'collision' in rejected.stderr, 'Collision was not rejected'
        assert digest() == collision_before, 'Failed load was not atomic'
        original_name = demo.dataset()['product_translations'][0][2]
        psql(f"UPDATE product_translations SET name={demo.literal(original_name)} WHERE product_id='{changed_product}' AND language_id='{demo.LANGUAGES['fr']}';")
        count_before = int(psql('SELECT count(*) FROM variants;').stdout.strip())
        psql(demo.sql('disable'))
        psql(demo.sql('disable'))
        assert int(psql("SELECT count(*) FROM variants WHERE sku LIKE 'DEMO87-%' AND active;").stdout.strip()) == 0
        assert int(psql('SELECT count(*) FROM variants;').stdout.strip()) == count_before
        assert sentinel() == initial_sentinel, 'An unrelated catalogue row was modified'
        print('PASS: preview, 20 products/46 variants, idempotence, changed stock/price preservation, collision rollback and targeted deactivation.')
    except subprocess.CalledProcessError as error:
        print(error.stderr or str(error))
        raise
    finally:
        subprocess.run(['docker', 'stop', '-t', '5', container], check=True,
                       stdout=subprocess.DEVNULL, timeout=20)


if __name__ == '__main__':
    main()
