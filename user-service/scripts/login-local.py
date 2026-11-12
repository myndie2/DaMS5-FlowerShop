#!/usr/bin/env python3
"""Interactive local Authorization Code + PKCE test; never prints or saves tokens."""
import base64
import hashlib
import json
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
from http.server import BaseHTTPRequestHandler, HTTPServer

ISSUER = "http://localhost:8080/realms/flowershop"
CALLBACK = "http://127.0.0.1:8765/callback"
CLIENT = "flowershop-backoffice"
API = "http://localhost:8081"


def main():
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    state = secrets.token_urlsafe(32)
    result = {}

    class Callback(BaseHTTPRequestHandler):
        def log_message(self, *_args):
            pass  # The callback URL contains a temporary authorization code.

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
            self.wfile.write("Connexion reçue. Retourne dans ton terminal.".encode())

    # Bind before opening the browser so another process cannot take our callback port.
    with HTTPServer(("127.0.0.1", 8765), Callback) as server:
        server.timeout = 1
        url = ISSUER + "/protocol/openid-connect/auth?" + urllib.parse.urlencode({
            "client_id": CLIENT, "redirect_uri": CALLBACK, "response_type": "code",
            "scope": "openid", "state": state,
            "code_challenge": challenge, "code_challenge_method": "S256",
            "prompt": "login",
        })
        print("Ouvre cette adresse dans ton navigateur pour te connecter à Keycloak :")
        print(url)
        webbrowser.open(url)
        deadline = time.monotonic() + 180
        while not result and time.monotonic() < deadline:
            server.handle_request()
    if not result or "error" in result:
        raise SystemExit("Connexion annulée ou délai de 3 minutes dépassé.")

    request = urllib.request.Request(ISSUER + "/protocol/openid-connect/token",
        data=urllib.parse.urlencode({"grant_type": "authorization_code", "client_id": CLIENT,
            "redirect_uri": CALLBACK, "code": result["code"][0], "code_verifier": verifier}).encode())
    with urllib.request.urlopen(request, timeout=15) as response:
        token = json.load(response)["access_token"]
    print("Jeton reçu en mémoire uniquement. Appels directs à UserService :")
    for path in ["/public/info", "/user/profile", "/admin/dashboard"]:
        request = urllib.request.Request(API + path, headers={"Authorization": "Bearer " + token})
        try:
            with urllib.request.urlopen(request, timeout=15) as response:
                status = response.status
        except urllib.error.HTTPError as error:
            status = error.code
        print(f"{path} : HTTP {status}")
    print("USER : 200/200/403 ; ADMIN seul : 200/403/200 ; les deux rôles : 200/200/200.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError):
        raise SystemExit("Échec de connexion : vérifier Keycloak, UserService et les ports 8080/8081/8765.")
