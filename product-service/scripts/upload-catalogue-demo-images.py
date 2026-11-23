#!/usr/bin/env python3
"""Upload DEMO87 photos through ProductService; preview by default, --apply writes."""
import argparse
import base64
import hashlib
import importlib.util
import json
from pathlib import Path
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
from http.server import BaseHTTPRequestHandler, HTTPServer

MODULE = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('demo87', MODULE / 'scripts/catalogue-demo.py')
demo = importlib.util.module_from_spec(spec)
spec.loader.exec_module(demo)


def authenticate(issuer, client):
    callback = 'http://127.0.0.1:8765/callback'
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b'=').decode()
    state = secrets.token_urlsafe(32)
    result = {}
    class Callback(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass
        def do_GET(self):
            parsed = urllib.parse.urlsplit(self.path)
            values = urllib.parse.parse_qs(parsed.query)
            if parsed.path != '/callback' or values.get('state') != [state]:
                self.send_error(400)
                return
            if 'code' not in values and 'error' not in values:
                self.send_error(400)
                return
            result.update(values)
            self.send_response(200)
            self.send_header('Content-Type', 'text/plain; charset=utf-8')
            self.send_header('Cache-Control', 'no-store')
            self.end_headers()
            self.wfile.write('Connexion reçue ; retourner au terminal.'.encode())
    with HTTPServer(('127.0.0.1', 8765), Callback) as server:
        server.timeout = 1
        parameters = dict(client_id=client, redirect_uri=callback, response_type='code', scope='openid',
                          state=state, code_challenge=challenge, code_challenge_method='S256', prompt='login')
        url = issuer + '/protocol/openid-connect/auth?' + urllib.parse.urlencode(parameters)
        print('Connecte-toi avec un compte ADMIN du realm cible. URL de connexion :\n' + url)
        webbrowser.open(url)
        deadline = time.monotonic() + 180
        while not result and time.monotonic() < deadline:
            server.handle_request()
    if not result or 'error' in result:
        raise RuntimeError('Connexion annulée, refusée ou expirée ; aucun upload commencé')
    request = urllib.request.Request(issuer + '/protocol/openid-connect/token', data=urllib.parse.urlencode({
        'grant_type': 'authorization_code', 'client_id': client, 'redirect_uri': callback,
        'code': result['code'][0], 'code_verifier': verifier,
    }).encode())
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.load(response)['access_token']
    except urllib.error.HTTPError as error:
        raise RuntimeError(f'Authentification refusée : HTTP {error.code}') from None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--api', default='http://127.0.0.1:18082')
    parser.add_argument('--issuer', default='https://dams5-02.students.polytech.lange.xyz/auth/realms/flowershop')
    parser.add_argument('--client', default='flowershop-backoffice')
    args = parser.parse_args()
    api = args.api.rstrip('/')
    parsed = urllib.parse.urlsplit(api)
    # Bearer token can only be sent to this explicitly selected local port-forward.
    if parsed.scheme != 'http' or parsed.hostname != '127.0.0.1' or parsed.path or parsed.query or parsed.fragment or parsed.username:
        parser.error('--api must be an HTTP loopback URL without path, credentials or query')
    issuer = args.issuer.rstrip('/')
    parsed_issuer = urllib.parse.urlsplit(issuer)
    if parsed_issuer.scheme != 'https' and not (parsed_issuer.scheme == 'http' and parsed_issuer.hostname in {'127.0.0.1', 'localhost'}):
        parser.error('Issuer must use HTTPS, except for a local realm')
    images = []
    for item in demo.catalogue():
        path = (MODULE / 'demo' / item['image']).resolve()
        if not path.is_relative_to((MODULE / 'demo/images').resolve()):
            raise ValueError('Image outside dataset directory')
        content = path.read_bytes()
        if not 0 < len(content) <= 5 * 1024 * 1024 or content[:4] != b'RIFF' or content[8:12] != b'WEBP':
            raise ValueError(f'Invalid or oversized WebP: {path.name}')
        for size in item['formats']:
            images.append((item, size, path))
    print(f'DEMO87 : {len(demo.catalogue())} produits, {len(images)} images de variantes prévues.')
    if not args.apply:
        for item, size, path in images:
            print(f"DEMO87-{item['number']:03}-{size} <- {path.name} ({item['category']})")
        print('Aperçu uniquement : aucune connexion, aucune écriture. Ajouter --apply après chargement SQL et vérification de la cible.')
        return
    token = authenticate(issuer, args.client)
    def request(path, content=None, content_type=None):
        headers = {'Authorization': 'Bearer ' + token}
        if content_type:
            headers['Content-Type'] = content_type
        req = urllib.request.Request(api + path, headers=headers, data=content)
        try:
            with urllib.request.urlopen(req, timeout=90) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            raise RuntimeError(f'API HTTP {error.code} : arrêt. Vérifier la cible, les rôles et les données. Relance possible sans effacer les images existantes.') from None
    # Check all product/variant associations before the first upload.
    for item in demo.catalogue():
        product_id = demo.identifier(f"product-{item['number']:03}")
        _, variants = request(f'/products/{product_id}/variants?includeInactive=true')
        existing = {v['variantId']: v for v in variants}
        for size in item['formats']:
            variant_id = demo.identifier(f"variant-{item['number']:03}-{size}")
            expected_sku = f"DEMO87-{item['number']:03}-{size}"
            if existing.get(variant_id, {}).get('sku') != expected_sku:
                raise RuntimeError(f'Variante DEMO87 absente ou différente : {expected_sku}; aucun upload commencé')
    added = skipped = 0
    for item, size, path in images:
        variant_id = demo.identifier(f"variant-{item['number']:03}-{size}")
        endpoint = f'/variants/{variant_id}/images'
        _, existing = request(endpoint + '?includeInactive=true')
        sku = f"DEMO87-{item['number']:03}-{size}"
        if existing:
            print(sku + ' : image déjà présente, conservée')
            skipped += 1
            continue
        boundary = 'demo87-' + secrets.token_hex(16)
        body = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{path.name}"\r\n'
                'Content-Type: image/webp\r\n\r\n').encode() + path.read_bytes() + f'\r\n--{boundary}--\r\n'.encode()
        status, image = request(endpoint, body, 'multipart/form-data; boundary=' + boundary)
        if status != 201 or not image.get('imageId') or not image.get('url', '').startswith('https://'):
            raise RuntimeError('Réponse upload inattendue : vérifier cette variante avant relance')
        _, stored = request(endpoint + '?includeInactive=true')
        if not any(v.get('imageId') == image['imageId'] for v in stored):
            raise RuntimeError('Image non retrouvée après upload ; arrêter et vérifier la variante')
        print(sku + ' : upload et présence API vérifiés')
        added += 1
    print(f'Terminé : {added} ajouts, {skipped} variantes conservées. Jeton non affiché et non enregistré.')


if __name__ == '__main__':
    try:
        main()
    except (RuntimeError, urllib.error.URLError) as error:
        raise SystemExit(str(error)) from None
