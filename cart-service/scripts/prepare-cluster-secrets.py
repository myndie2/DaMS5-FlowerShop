"""Prepare missing Cart deployment credentials without rotating existing secrets."""
import argparse
import getpass
import json
import secrets
import subprocess
import warnings

NAMESPACE = "polytech-dams5-02"
DB_SECRET = "flowershop-cart-db"
OAUTH_SECRET = "flowershop-cart-service-oauth"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kubeconfig", required=True)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--check", action="store_true", help="Read-only prerequisite check")
    mode.add_argument("--create", action="store_true", help="Create missing credentials")
    args = parser.parse_args()
    kubectl = ["kubectl", "--kubeconfig", args.kubeconfig, "--request-timeout=30s"]

    def read(arguments):
        result = subprocess.run(kubectl + arguments, capture_output=True, text=True)
        if result.returncode:
            raise SystemExit("Lecture Kubernetes impossible ; aucune valeur de secret affichée.")
        return result.stdout.strip()

    if read(["config", "current-context"]) != "dams5-02":
        raise SystemExit("Contexte attendu : dams5-02. Aucune modification.")
    kubectl.extend(["-n", NAMESPACE])

    def exists(kind, name):
        return bool(read(["get", kind, name, "--ignore-not-found", "-o", "name"]))

    missing = []
    for name in [DB_SECRET, OAUTH_SECRET]:
        if exists("secret", name):
            print(name + " : conservé")
        else:
            missing.append(name)
            print(name + " : absent")
    if args.check:
        return 1 if missing else 0

    if DB_SECRET in missing and (
            exists("statefulset", "flowershop-cart-db")
            or exists("persistentvolumeclaim", "data-flowershop-cart-db-0")):
        raise SystemExit("Base ou volume déjà présent sans Secret : restaurer le mot de passe "
                         "initial, ne pas en générer un nouveau.")

    credentials = {}
    if OAUTH_SECRET in missing:
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            try:
                value = getpass.getpass("Secret du client Keycloak cart-service (saisie masquée) : ")
            except getpass.GetPassWarning:
                raise SystemExit("Terminal sans saisie masquée : exécuter depuis un terminal interactif.")
        if not value.strip():
            raise SystemExit("Secret OAuth vide : aucune modification.")
        credentials[OAUTH_SECRET] = {"client-secret": value}
    if DB_SECRET in missing:
        credentials[DB_SECRET] = {"password": secrets.token_urlsafe(36)}

    for name in missing:
        obj = {"apiVersion": "v1", "kind": "Secret", "type": "Opaque",
               "metadata": {"name": name, "namespace": NAMESPACE},
               "stringData": credentials[name]}
        # create prevents overwriting a credential created concurrently.
        result = subprocess.run(kubectl + ["create", "-f", "-"],
                                input=json.dumps(obj), capture_output=True, text=True)
        if result.returncode:
            raise SystemExit("Création impossible pour " + name
                             + " ; vérifier son état avant de relancer. Aucun Secret existant remplacé.")
        print(name + " : créé sans afficher sa valeur")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
