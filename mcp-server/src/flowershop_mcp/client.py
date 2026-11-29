from __future__ import annotations

import uuid
from typing import Any

import httpx

from flowershop_mcp.config import Settings


class FlowerShopApiError(Exception):
    """Erreur métier ou HTTP retournée par l'API FlowerShop."""

    def __init__(self, status_code: int, message: str) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.message = message


def validate_uuid(value: str, field_name: str) -> str:
    try:
        parsed = uuid.UUID(value.strip())
    except ValueError as exc:
        raise FlowerShopApiError(400, f"Identifiant invalide pour '{field_name}' (UUID attendu).") from exc
    return str(parsed)


class FlowerShopClient:
    """Client HTTP asynchrone vers l'API Gateway (ou les services en fallback dev)."""

    def __init__(self, settings: Settings, http_client: httpx.AsyncClient | None = None) -> None:
        self.settings = settings
        self._external_client = http_client

    def _build_url(self, domain: str, gateway_path: str, direct_path: str) -> str:
        direct_base = {
            "catalog": self.settings.product_service_url.strip().rstrip("/"),
            "order": self.settings.order_service_url.strip().rstrip("/"),
            "user": self.settings.user_service_url.strip().rstrip("/"),
        }.get(domain, "")
        if direct_base:
            return f"{direct_base}{direct_path}"
        return f"{self.settings.gateway_url.strip().rstrip('/')}{gateway_path}"

    def _resolve_token(self, bearer_token: str | None) -> str:
        token = (bearer_token or self.settings.user_bearer_token or "").strip()
        if token.lower().startswith("bearer "):
            token = token[7:].strip()
        if not token:
            raise FlowerShopApiError(
                401,
                "Authentification requise : aucun jeton Bearer utilisateur n'est fourni pour cette opération.",
            )
        return token

    async def _request(
        self,
        method: str,
        url: str,
        *,
        params: dict[str, Any] | None = None,
        json_body: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
    ) -> Any:
        cleaned_params = {k: v for k, v in (params or {}).items() if v is not None}
        try:
            if self._external_client is not None:
                response = await self._external_client.request(
                    method, url, params=cleaned_params, json=json_body, headers=headers
                )
            else:
                async with httpx.AsyncClient(timeout=self.settings.http_timeout_seconds) as client:
                    response = await client.request(
                        method, url, params=cleaned_params, json=json_body, headers=headers
                    )
        except httpx.TimeoutException as exc:
            raise FlowerShopApiError(504, "Délai d'attente dépassé lors de l'appel aux services FlowerShop.") from exc
        except httpx.HTTPError as exc:
            raise FlowerShopApiError(502, "Service FlowerShop temporairement inaccessible.") from exc

        if response.status_code == 204:
            return {"status": "ok"}

        if response.is_error:
            detail = self._extract_error_message(response)
            raise FlowerShopApiError(response.status_code, detail)

        if not response.content:
            return {}
        return response.json()

    @staticmethod
    def _extract_error_message(response: httpx.Response) -> str:
        status = response.status_code
        if status == 401:
            return "Jeton d'authentification invalide ou expiré (401)."
        if status == 403:
            return "Accès refusé : privilèges insuffisants pour cette ressource (403)."
        if status == 404:
            return "Ressource introuvable (404)."
        if status == 429:
            return "Trop de requêtes envoyées à la Gateway, réessayez dans un instant (429)."
        try:
            payload = response.json()
            if isinstance(payload, dict):
                for key in ("detail", "message", "error"):
                    if isinstance(payload.get(key), str) and payload[key].strip():
                        return f"{payload[key].strip()} ({status})"
        except ValueError:
            pass
        return f"Erreur HTTP {status} retournée par FlowerShop."

    # --- Catalogue (public) ---

    async def list_languages(self) -> list[dict[str, Any]]:
        url = self._build_url("catalog", "/api/v1/catalog/languages", "/languages")
        return await self._request("GET", url)

    async def list_categories(self, language: str | None = None) -> list[dict[str, Any]]:
        lang = (language or self.settings.default_language).strip() or "fr"
        url = self._build_url("catalog", "/api/v1/catalog/categories", "/categories")
        return await self._request("GET", url, headers={"Accept-Language": lang})

    async def search_products(
        self,
        *,
        query: str | None = None,
        category_id: str | None = None,
        min_price: float | None = None,
        max_price: float | None = None,
        in_stock: bool = False,
        sort: str = "NAME_ASC",
        page: int = 0,
        size: int = 10,
        language: str | None = None,
    ) -> dict[str, Any]:
        lang = (language or self.settings.default_language).strip() or "fr"
        validated_cat = validate_uuid(category_id, "category_id") if category_id else None
        bounded_size = max(1, min(size, 50))
        bounded_page = max(0, page)
        url = self._build_url("catalog", "/api/v1/catalog/products", "/products")
        return await self._request(
            "GET",
            url,
            params={
                "search": query.strip() if query else None,
                "categoryId": validated_cat,
                "minPrice": min_price,
                "maxPrice": max_price,
                "inStock": str(in_stock).lower(),
                "sort": sort,
                "page": bounded_page,
                "size": bounded_size,
            },
            headers={"Accept-Language": lang},
        )

    async def get_product(self, product_id: str, language: str | None = None) -> dict[str, Any]:
        pid = validate_uuid(product_id, "product_id")
        lang = (language or self.settings.default_language).strip() or "fr"
        url = self._build_url("catalog", f"/api/v1/catalog/products/{pid}", f"/products/{pid}")
        return await self._request("GET", url, headers={"Accept-Language": lang})

    async def get_product_offers(self, product_id: str) -> list[dict[str, Any]]:
        pid = validate_uuid(product_id, "product_id")
        url = self._build_url(
            "catalog",
            f"/api/v1/catalog/products/{pid}/variants/offers",
            f"/products/{pid}/variants/offers",
        )
        return await self._request("GET", url)

    # --- Commandes (authentifiées) ---

    async def list_orders(
        self,
        *,
        bearer_token: str | None = None,
        page: int = 0,
        size: int = 10,
        status: str | None = None,
    ) -> dict[str, Any]:
        token = self._resolve_token(bearer_token)
        url = self._build_url("order", "/api/v1/order/orders", "/orders")
        return await self._request(
            "GET",
            url,
            params={
                "page": max(0, page),
                "size": max(1, min(size, 50)),
                "status": status.strip().upper() if status else None,
            },
            headers={"Authorization": f"Bearer {token}"},
        )

    async def get_order(self, order_id: str, *, bearer_token: str | None = None) -> dict[str, Any]:
        oid = validate_uuid(order_id, "order_id")
        token = self._resolve_token(bearer_token)
        url = self._build_url("order", f"/api/v1/order/orders/{oid}", f"/orders/{oid}")
        return await self._request("GET", url, headers={"Authorization": f"Bearer {token}"})

    async def get_order_delivery(self, order_id: str, *, bearer_token: str | None = None) -> dict[str, Any]:
        oid = validate_uuid(order_id, "order_id")
        token = self._resolve_token(bearer_token)
        url = self._build_url("order", f"/api/v1/order/orders/{oid}/delivery", f"/orders/{oid}/delivery")
        return await self._request("GET", url, headers={"Authorization": f"Bearer {token}"})

    async def get_order_delivery_history(self, order_id: str, *, bearer_token: str | None = None) -> list[dict[str, Any]]:
        oid = validate_uuid(order_id, "order_id")
        token = self._resolve_token(bearer_token)
        url = self._build_url(
            "order",
            f"/api/v1/order/orders/{oid}/delivery/history",
            f"/orders/{oid}/delivery/history",
        )
        return await self._request("GET", url, headers={"Authorization": f"Bearer {token}"})

    async def cancel_order(self, order_id: str, *, bearer_token: str | None = None) -> dict[str, Any]:
        oid = validate_uuid(order_id, "order_id")
        token = self._resolve_token(bearer_token)
        current = await self.get_order(oid, bearer_token=token)
        version = current.get("version")
        if version is None:
            raise FlowerShopApiError(502, "Impossible de déterminer la version courante de la commande pour l'annulation.")
        url = self._build_url("order", f"/api/v1/order/orders/{oid}/cancel", f"/orders/{oid}/cancel")
        return await self._request(
            "POST",
            url,
            json_body={"expectedVersion": version},
            headers={"Authorization": f"Bearer {token}"},
        )

    # --- Profil & adresses (authentifiés) ---

    async def get_profile(self, *, bearer_token: str | None = None) -> dict[str, Any]:
        token = self._resolve_token(bearer_token)
        url = self._build_url("user", "/api/v1/users/profile", "/api/v1/users/profile")
        return await self._request("GET", url, headers={"Authorization": f"Bearer {token}"})

    async def get_addresses(self, *, bearer_token: str | None = None) -> list[dict[str, Any]]:
        token = self._resolve_token(bearer_token)
        url = self._build_url("user", "/api/v1/users/addresses", "/api/v1/users/addresses")
        return await self._request("GET", url, headers={"Authorization": f"Bearer {token}"})
