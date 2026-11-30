from __future__ import annotations

import httpx
import pytest
import respx

from flowershop_mcp.client import FlowerShopApiError, FlowerShopClient, validate_uuid
from flowershop_mcp.config import Settings
from flowershop_mcp.server import create_mcp_server

BASE_URL = "http://gateway.test:8080"


@pytest.fixture
def settings() -> Settings:
    return Settings(
        FLOWERSHOP_GATEWAY_URL=BASE_URL,
        FLOWERSHOP_USER_BEARER_TOKEN="test-jwt-token",
    )


def test_validate_uuid_rejects_path_traversal() -> None:
    with pytest.raises(FlowerShopApiError) as exc:
        validate_uuid("../admin/orders", "order_id")
    assert exc.value.status_code == 400


@respx.mock
async def test_search_products_calls_gateway_catalog(settings: Settings) -> None:
    route = respx.get(f"{BASE_URL}/api/v1/catalog/products").mock(
        return_value=httpx.Response(
            200,
            json={"content": [{"productId": "11111111-1111-1111-1111-111111111111", "name": "Bouquet Rose"}]},
        )
    )
    client = FlowerShopClient(settings)
    result = await client.search_products(query="rose", max_price=45.0, in_stock=True)

    assert route.called
    assert result["content"][0]["name"] == "Bouquet Rose"
    assert route.calls.last.request.headers["Accept-Language"] == "fr"


@respx.mock
async def test_get_product_details_aggregates_product_and_offers(settings: Settings) -> None:
    pid = "11111111-1111-1111-1111-111111111111"
    respx.get(f"{BASE_URL}/api/v1/catalog/products/{pid}").mock(
        return_value=httpx.Response(200, json={"productId": pid, "name": "Roses Rouges"})
    )
    respx.get(f"{BASE_URL}/api/v1/catalog/products/{pid}/variants/offers").mock(
        return_value=httpx.Response(200, json=[{"variantId": "22222222-2222-2222-2222-222222222222", "priceCents": 3990}])
    )

    mcp = create_mcp_server(settings)
    result = await mcp.call_tool("get_product_details", {"product_id": pid})
    text = result.content[0].text
    assert "Roses Rouges" in text
    assert "3990" in text
    assert "CONTENU NON FIABLE" in text


@respx.mock
async def test_list_orders_propagates_bearer_token(settings: Settings) -> None:
    route = respx.get(f"{BASE_URL}/api/v1/order/orders").mock(
        return_value=httpx.Response(200, json={"content": [{"id": "33333333-3333-3333-3333-333333333333", "status": "PAID"}]})
    )
    client = FlowerShopClient(settings)
    orders = await client.list_orders()

    assert route.called
    assert route.calls.last.request.headers["Authorization"] == "Bearer test-jwt-token"
    assert orders["content"][0]["status"] == "PAID"


@respx.mock
async def test_cancel_order_fetches_version_and_posts_cancel(settings: Settings) -> None:
    oid = "33333333-3333-3333-3333-333333333333"
    respx.get(f"{BASE_URL}/api/v1/order/orders/{oid}").mock(
        return_value=httpx.Response(200, json={"id": oid, "version": 4, "status": "PENDING_PAYMENT"})
    )
    cancel_route = respx.post(f"{BASE_URL}/api/v1/order/orders/{oid}/cancel").mock(
        return_value=httpx.Response(200, json={"id": oid, "version": 5, "status": "CANCELLED"})
    )

    client = FlowerShopClient(settings)
    cancelled = await client.cancel_order(oid)

    assert cancel_route.called
    assert cancel_route.calls.last.request.content == b'{"expectedVersion":4}'
    assert cancelled["status"] == "CANCELLED"


async def test_authenticated_call_without_token_returns_401() -> None:
    no_token_settings = Settings(FLOWERSHOP_GATEWAY_URL=BASE_URL, FLOWERSHOP_USER_BEARER_TOKEN="")
    client = FlowerShopClient(no_token_settings)
    with pytest.raises(FlowerShopApiError) as exc:
        await client.get_profile()
    assert exc.value.status_code == 401
