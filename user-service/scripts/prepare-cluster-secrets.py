"""Provision missing credentials; never rotate an existing database password."""
import argparse
import json
import secrets
import subprocess

p = argparse.ArgumentParser()
p.add_argument('--kubeconfig', required=True)
a = p.parse_args()
k = ['kubectl', '--kubeconfig', a.kubeconfig, '--request-timeout=30s']
context = subprocess.check_output(k + ['config', 'current-context'], text=True).strip()
if context != 'dams5-02':
    raise SystemExit('Contexte attendu : dams5-02. Aucune modification.')
k += ['-n', 'polytech-dams5-02']
for name in ['flowershop-keycloak-db', 'flowershop-user-db', 'flowershop-keycloak-admin']:
    existing = subprocess.check_output(k + ['get', 'secret', name, '--ignore-not-found', '-o', 'name'], text=True).strip()
    if existing:
        print(name + ' : conservé')
        continue
    obj = {'apiVersion': 'v1', 'kind': 'Secret',
           'metadata': {'name': name, 'namespace': 'polytech-dams5-02'},
           'type': 'Opaque', 'stringData': {'password': secrets.token_urlsafe(36)}}
    subprocess.run(k + ['create', '-f', '-'], input=json.dumps(obj), text=True, check=True, stdout=subprocess.DEVNULL)
    print(name + ' : créé sans afficher sa valeur')
