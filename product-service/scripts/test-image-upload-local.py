#!/usr/bin/env python3
"""Test local des images : authentification PKCE, upload et suppression."""

import argparse
import base64
import hashlib
import json
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import webbrowser
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

ISSUER = "http://localhost:8080/realms/flowershop"
CALLBACK = "http://127.0.0.1:8765/callback"
CLIENT = "flowershop-backoffice"
API = "http://localhost:8082"
MAX_SIZE = 5 * 1024 * 1024


def authenticate():
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(
        hashlib.sha256(verifier.encode()).digest()
    ).rstrip(b"=").decode()
    state = secrets.token_urlsafe(32)
    result = {}

    class Callback(BaseHTTPRequestHandler):
        def log_message(self, *_args):
            pass

        def do_GET(self):
            parsed = urllib.parse.urlsplit(self.path)
            params = urllib.parse.parse_qs(parsed.query)

            if parsed.path != "/callback" or params.get("state") != [state]:
                self.send_error(400, "Invalid callback")
                return

            if "code" not in params and "error" not in params:
                self.send_error(400, "Missing authorization result")
                return

            result.update(params)
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(
                "Connexion reçue. Retourne dans ton terminal.".encode()
            )

    with HTTPServer(("127.0.0.1", 8765), Callback) as server:
        server.timeout = 1
        parameters = {
            "client_id": CLIENT,
            "redirect_uri": CALLBACK,
            "response_type": "code",
            "scope": "openid",
            "state": state,
            "code_challenge": challenge,
            "code_challenge_method": "S256",
            "prompt": "login",
        }
        url = (
                ISSUER
                + "/protocol/openid-connect/auth?"
                + urllib.parse.urlencode(parameters)
        )

        print("Connecte-toi avec test-admin dans Keycloak local :")
        print(url)
        webbrowser.open(url)

        deadline = time.monotonic() + 180
        while not result and time.monotonic() < deadline:
            server.handle_request()

    if not result or "error" in result:
        raise SystemExit("Connexion annulée ou délai dépassé.")

    request = urllib.request.Request(
        ISSUER + "/protocol/openid-connect/token",
        data=urllib.parse.urlencode({
            "grant_type": "authorization_code",
            "client_id": CLIENT,
            "redirect_uri": CALLBACK,
            "code": result["code"][0],
            "code_verifier": verifier,
        }).encode(),
        )

    with urllib.request.urlopen(request, timeout=15) as response:
        return json.load(response)["access_token"]


def list_images(path, token):
    request = urllib.request.Request(
        API + path,
        headers={"Authorization": "Bearer " + token},
        )
    with urllib.request.urlopen(request, timeout=15) as response:
        return json.load(response)


def check_positions(images):
    positions = [image["position"] for image in images]
    if positions != list(range(len(images))):
        raise SystemExit("ÉCHEC : positions des images incorrectes.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("variant_id", type=uuid.UUID)
    parser.add_argument("image", type=Path, nargs="?")
    parser.add_argument("--delete", type=uuid.UUID, metavar="IMAGE_ID")
    args = parser.parse_args()

    path = f"/variants/{args.variant_id}/images"

    if args.delete is not None:
        if args.image is not None:
            parser.error("Ne fournis pas de fichier avec --delete.")

        token = authenticate()
        request = urllib.request.Request(
            API + path + "/" + str(args.delete),
            headers={"Authorization": "Bearer " + token},
            method="DELETE",
            )

        with urllib.request.urlopen(request, timeout=60) as response:
            if response.status != 204:
                raise SystemExit("ÉCHEC : réponse de suppression inattendue.")
            print("Suppression : HTTP", response.status)

        images = list_images(path, token)
        if any(image["imageId"] == str(args.delete) for image in images):
            raise SystemExit("ÉCHEC : image encore présente dans l’API.")

        check_positions(images)
        print("OK : image absente de l’API et positions restantes correctes.")
        print("Vérifie aussi sa disparition dans la Media Library Cloudinary.")
        print("Le jeton n'a été ni affiché ni enregistré.")
        return

    if args.image is None:
        parser.error("Fournis un fichier image ou utilise --delete.")

    with args.image.open("rb") as file:
        content = file.read(MAX_SIZE + 1)

    if not content or len(content) > MAX_SIZE:
        raise SystemExit("Le fichier doit être non vide et limité à 5 Mio.")

    token = authenticate()
    boundary = "flowershop-" + secrets.token_hex(16)
    body = (
               f"--{boundary}\r\n"
               'Content-Disposition: form-data; name="file"; filename="upload"\r\n'
               "Content-Type: application/octet-stream\r\n\r\n"
           ).encode() + content + f"\r\n--{boundary}--\r\n".encode()

    request = urllib.request.Request(
        API + path,
        data=body,
        headers={
            "Authorization": "Bearer " + token,
            "Content-Type": "multipart/form-data; boundary=" + boundary,
        },
        method="POST",
        )

    with urllib.request.urlopen(request, timeout=60) as response:
        if response.status != 201:
            raise SystemExit("ÉCHEC : réponse d’upload inattendue.")
        image = json.load(response)
        print("Upload : HTTP", response.status)

    print(json.dumps(image, indent=2, ensure_ascii=False))
    images = list_images(path, token)

    if not any(item["imageId"] == image["imageId"] for item in images):
        raise SystemExit("ÉCHEC : image absente de la consultation.")

    check_positions(images)
    print("OK : image présente dans la consultation ordonnée.")
    print("Le jeton n'a été ni affiché ni enregistré.")
    print("L'image est conservée ; utilise --delete pour la supprimer.")


if __name__ == "__main__":
    try:
        main()
    except urllib.error.HTTPError as error:
        path = urllib.parse.urlsplit(error.url).path
        print(f"Échec HTTP {error.code} sur {path}")

        try:
            details = json.loads(error.read())
            for field in ("error", "error_description", "message"):
                if isinstance(details.get(field), str):
                    print(f"{field} : {details[field]}")
        except (ValueError, AttributeError):
            print("Réponse d'erreur sans détail JSON exploitable.")

        raise SystemExit(1)
    except (OSError, ValueError, KeyError):
        raise SystemExit(
            "Échec : vérifier les services locaux, le fichier et les logs ProductService."
        )