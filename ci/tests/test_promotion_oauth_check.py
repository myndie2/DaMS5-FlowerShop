import importlib.util
from pathlib import Path
import time
import unittest

script = Path(__file__).resolve().parents[2] / "cart-service/scripts/check-promotion-oauth.py"
spec = importlib.util.spec_from_file_location("promotion_oauth_check", script)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


class PromotionOAuthCheckTest(unittest.TestCase):
    def claims(self):
        return {"iss": check.ISSUER, "aud": ["promotion-service"],
                "scope": check.SCOPE, "sub": "technical-cart",
                "exp": time.time() + 300, "realm_access": {"roles": []}}

    def test_accepts_expected_technical_claims(self):
        check.validate_claims(self.claims())

    def test_rejects_missing_scope_audience_bad_issuer_or_privileged_role(self):
        for field, value in [("scope", "product-service:read"), ("aud", ["product-service"]),
                             ("iss", "https://other.example"), ("exp", 0), ("exp", "invalid"), ("sub", ""), ("sub", " "),
                             ("realm_access", {"roles": ["ADMIN"]})]:
            with self.subTest(field=field):
                claims = self.claims()
                claims[field] = value
                with self.assertRaises(ValueError):
                    check.validate_claims(claims)

    def test_accepts_string_audience(self):
        claims = self.claims()
        claims["aud"] = "promotion-service"
        check.validate_claims(claims)


if __name__ == "__main__":
    unittest.main()
