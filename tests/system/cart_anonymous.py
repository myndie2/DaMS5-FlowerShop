#!/usr/bin/env python3
"""Replay PAN-03 and NET-01 with one local anonymous cart session."""

import argparse
from decimal import Decimal, InvalidOperation
from http.cookiejar import CookieJar
import json
import sys
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPCookieProcessor, HTTPRedirectHandler, ProxyHandler, Request, build_opener
from uuid import UUID


class RejectRedirects(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def local_origin(value):
    try:
        url = urlsplit(value)
        if (
            url.scheme in ("http", "https")
            and url.hostname in ("127.0.0.1", "::1")
            and url.port
            and url.path in ("", "/")
            and url.netloc == (f"[::1]:{url.port}" if url.hostname == "::1" else f"127.0.0.1:{url.port}")
            and value.rstrip("/") == f"{url.scheme}://{url.netloc}"
        ):
            return value.rstrip("/")
    except ValueError:
        pass
    raise argparse.ArgumentTypeError("indiquer une origine HTTP(S) sur 127.0.0.1 ou [::1] avec port explicite")


def positive_price(value):
    try:
        amount = Decimal(value)
        if amount.is_finite() and amount > 0 and amount == amount.quantize(Decimal("0.01")):
            return amount
    except InvalidOperation:
        pass
    raise argparse.ArgumentTypeError("indiquer un prix TTC positif à deux décimales au plus")


def require(condition, message):
    if not condition:
        raise ValueError(message)


class CartSession:
    def __init__(self, url):
        self.url = url
        self.cookies = CookieJar()
        self.opener = build_opener(ProxyHandler({}), RejectRedirects(), HTTPCookieProcessor(self.cookies))

    def call(self, method, suffix="", payload=None, expected=200):
        headers = {"Accept": "application/json"}
        if method != "GET":
            headers["X-Requested-With"] = "flowershop-cart"
        data = None
        if payload is not None:
            headers["Content-Type"] = "application/json"
            data = json.dumps(payload).encode()
        request = Request(self.url + suffix, data=data, headers=headers, method=method)
        try:
            response = self.opener.open(request, timeout=8)
        except HTTPError as error:
            response = error
        with response:
            print(f"{method} {suffix or '/'} → HTTP {response.code}", flush=True)
            require(response.code == expected, f"HTTP {expected} attendu, reçu {response.code}")
            if expected == 200:
                return json.load(response, parse_float=Decimal)
        return None


def check_empty(cart, cart_id=None):
    require(bool(cart["cartId"]), "identifiant panier absent")
    if cart_id is not None:
        require(cart["cartId"] == cart_id, "identifiant du panier modifié")
    require(cart["items"] == [], "articles présents dans le panier")
    require(cart["subtotal"] == cart["discount"] == cart["total"] == 0, "montants non nuls")
    require(cart["currency"] == "EUR" and cart["promotionCode"] is None, "devise ou promotion inattendue")


def replay(session, variant, unit_price):
    initial = session.call("GET")
    check_empty(initial)
    require(any(session.cookies), "cookie de session absent après création")
    cart_id = initial["cartId"]
    print(f"Panier de recette {cart_id}", flush=True)
    failed = False
    try:
        try:
            added = session.call("POST", "/items", {"variantId": variant, "quantity": 2})
            before = session.call("GET")
            # L’ORM peut incrémenter la version au commit, après création du DTO.
            require({key: value for key, value in before.items() if key != "version"}
                    == {key: value for key, value in added.items() if key != "version"},
                    "la relecture diverge de l’ajout")
            require(before["cartId"] == cart_id and len(before["items"]) == 1, "panier ou nombre de lignes inattendu")
            item = before["items"][0]
            require(item["variantId"] == variant and item["quantity"] == 2, "variante ou quantité incorrecte")
            require(item["currency"] == before["currency"] == "EUR", "devise incorrecte")
            require(item["unitPrice"] == unit_price and item["subtotal"] == 2 * unit_price, "prix ou sous-total de ligne incorrect")
            require(before["subtotal"] == before["total"] == 2 * unit_price, "total du panier incorrect")
            require(before["discount"] == 0 and before["promotionCode"] is None, "promotion inattendue")
        except (OSError, ValueError, KeyError, TypeError) as error:
            print(f"SYS-05 / PAN-03 · bloqué pendant la préparation · {error}", file=sys.stderr, flush=True)
            print("SYS-06 / NET-01 · bloqué · panier rempli non vérifié", file=sys.stderr, flush=True)
            failed = True
        else:
            print(f"PAN-02 · 2 × {unit_price} EUR = {2 * unit_price} EUR", flush=True)
            try:
                session.call("POST", "/items", {"variantId": variant, "quantity": 0}, expected=400)
                require(session.call("GET") == before, "le panier a changé après le rejet")
                print("SYS-05 / PAN-03 + PAN-04 · réussi · panier inchangé", flush=True)
            except (OSError, ValueError, KeyError, TypeError) as error:
                print(f"SYS-05 / PAN-03 · échoué · {error}", file=sys.stderr, flush=True)
                failed = True
            try:
                # Vérifie que le vidage porte toujours sur la session et sur un panier rempli.
                current = session.call("GET")
                require(current["cartId"] == cart_id and bool(current["items"]), "panier initial rempli introuvable")
                check_empty(session.call("DELETE"), cart_id)
                check_empty(session.call("GET"), cart_id)
                print("SYS-06 / NET-01 · réussi · même panier vide, total 0 EUR", flush=True)
            except (OSError, ValueError, KeyError, TypeError) as error:
                print(f"SYS-06 / NET-01 · échoué · {error}", file=sys.stderr, flush=True)
                failed = True
    finally:
        if failed:
            try:
                current = session.call("GET")
                require(current["cartId"] == cart_id, "session initiale perdue")
                if current["items"] or current["promotionCode"] is not None:
                    check_empty(session.call("DELETE"), cart_id)
                check_empty(session.call("GET"), cart_id)
            except (OSError, ValueError, KeyError, TypeError) as error:
                print(f"Nettoyage à confirmer pour {cart_id} · {error}", file=sys.stderr, flush=True)
    return int(failed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--origin", required=True, type=local_origin)
    parser.add_argument("--via", required=True, choices=("cart-service", "gateway"))
    parser.add_argument("--variant", required=True, type=UUID)
    parser.add_argument("--unit-price", required=True, type=positive_price)
    args = parser.parse_args()
    prefix = "/api/v1/cart" if args.via == "gateway" else ""
    try:
        return replay(CartSession(args.origin + prefix + "/carts/anonymous"), str(args.variant), args.unit_price)
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f"SYS-05 et SYS-06 · bloqués à l'initialisation · {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
