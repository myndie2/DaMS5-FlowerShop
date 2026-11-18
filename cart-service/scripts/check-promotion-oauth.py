"""Check Cart credentials and Promotion scope before changing deployed applications."""
import base64
import json
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request

ISSUER = "https://dams5-02.students.polytech.lange.xyz/auth/realms/flowershop"
SCOPE = "promotion-service:validate"
NAMESPACE = "polytech-dams5-02"


def validate_claims(claims):
    audience = claims.get("aud", [])
    if isinstance(audience, str):
        audience = [audience]
    subject = claims.get("sub")
    scope = claims.get("scope")
    expires = claims.get("exp")
    realm = claims.get("realm_access") or {}
    if (claims.get("iss") != ISSUER or not isinstance(audience, list)
            or "promotion-service" not in audience
            or not isinstance(scope, str) or SCOPE not in scope.split()
            or not isinstance(subject, str) or not subject.strip()
            or not isinstance(expires, (int, float)) or expires <= time.time()
            or not isinstance(realm, dict)
            or "ADMIN" in (realm.get("roles") or [])):
        raise ValueError("Token technique Promotion non conforme.")


def main():
    kubectl = ["kubectl", "--request-timeout=15s"]
    context = subprocess.run(kubectl + ["config", "current-context"],
                             capture_output=True, text=True)
    if context.returncode or context.stdout.strip() != "dams5-02":
        raise SystemExit("Contexte attendu : dams5-02. Aucun déploiement lancé.")
    result = subprocess.run(kubectl + ["-n", NAMESPACE, "get", "secret",
                            "flowershop-cart-service-oauth", "-o", "json"],
                            capture_output=True, text=True)
    if result.returncode:
        raise SystemExit("Secret OAuth Cart inaccessible. Aucun déploiement lancé.")
    try:
        secret = base64.b64decode(json.loads(result.stdout)["data"]["client-secret"]).decode()
        body = urllib.parse.urlencode({"grant_type": "client_credentials",
                "client_id": "cart-service", "client_secret": secret, "scope": SCOPE}).encode()
        request = urllib.request.Request(ISSUER + "/protocol/openid-connect/token", data=body)
        # HTTPS authenticates Keycloak's response. Actual JWT signature validation
        # remains mandatory in PromotionService.
        with urllib.request.urlopen(request, timeout=3) as response:
            token = json.load(response)["access_token"]
        payload = token.split(".")[1]
        claims = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
        validate_claims(claims)
    except (ValueError, KeyError, IndexError, TypeError, urllib.error.URLError, TimeoutError):
        raise SystemExit("OAuth Promotion non prêt : vérifier scope, audience et client Cart "
                         "dans Keycloak. Aucun token ni secret affiché ; aucun déploiement lancé.")
    print("OAuth Promotion vérifié : scope, audience, issuer, expiration et absence de ADMIN.")


if __name__ == "__main__":
    main()
