package fr.flowershop.cartservice.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class HttpProductCatalogClient implements ProductCatalogClient {

    private final RestClient restClient;
    private final OAuth2AuthorizedClientManager authorizedClientManager;

    public HttpProductCatalogClient(
            @Value("${product-service.base-url}") String baseUrl,
            OAuth2AuthorizedClientManager authorizedClientManager,
            ClientHttpRequestFactory requestFactory
    ) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.authorizedClientManager = authorizedClientManager;
    }

    @Override
    public ProductVariant getVariant(UUID variantId) {
        OAuth2AuthorizedClient client = authorize();
        VariantResponse variant = get(
                "/variants/{variantId}",
                VariantResponse.class,
                client,
                variantId);
        PriceResponse price = get(
                "/variants/{variantId}/price",
                PriceResponse.class,
                client,
                variantId);
        StockResponse stock = get(
                "/variants/{variantId}/stock",
                StockResponse.class,
                client,
                variantId);

        if (!variantId.equals(variant.variantId()) || variant.productId() == null
                || variant.active() == null || !variantId.equals(price.variantId())
                || price.amountTtc() == null || price.amountTtc().signum() < 0
                || price.currency() == null || price.currency().isBlank()
                || !variantId.equals(stock.variantId()) || stock.available() == null
                || stock.quantity() == null || stock.quantity() < 0
                || stock.available() && stock.quantity() == 0) {
            throw invalidResponse();
        }
        return new ProductVariant(
                variant.variantId(),
                variant.productId(),
                price.amountTtc(),
                price.currency(),
                variant.active() && stock.available());
    }

    private OAuth2AuthorizedClient authorize() {
        OAuth2AuthorizeRequest request = OAuth2AuthorizeRequest
                .withClientRegistrationId("product-service")
                .principal("cart-service")
                .build();
        try {
            OAuth2AuthorizedClient client = authorizedClientManager.authorize(request);
            if (client == null || client.getAccessToken() == null) {
                throw unavailable("ProductService token could not be obtained", null);
            }
            return client;
        } catch (org.springframework.security.oauth2.core.OAuth2AuthorizationException exception) {
            throw unavailable("ProductService authentication failed", exception);
        }
    }

    private <T> T get(
            String path,
            Class<T> responseType,
            OAuth2AuthorizedClient client,
            UUID variantId
    ) {
        try {
            T body = restClient.get()
                    .uri(path, variantId)
                    .headers(headers -> headers.setBearerAuth(
                            client.getAccessToken().getTokenValue()))
                    .retrieve()
                    .body(responseType);
            if (body == null) {
                throw invalidResponse();
            }
            return body;
        } catch (RestClientResponseException exception) {
            HttpStatus status = exception.getStatusCode().value() == 404
                    ? HttpStatus.NOT_FOUND
                    : HttpStatus.BAD_GATEWAY;
            throw new ResponseStatusException(
                    status,
                    "ProductService request failed",
                    exception);
        } catch (ResourceAccessException exception) {
            throw unavailable("ProductService is unavailable", exception);
        } catch (RestClientException exception) {
            throw invalidResponse();
        }
    }

    private static ResponseStatusException invalidResponse() {
        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY, "ProductService response is invalid");
    }

    private ResponseStatusException unavailable(String message, Exception cause) {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                message,
                cause);
    }

    private record VariantResponse(
            UUID variantId,
            UUID productId,
            String sku,
            Boolean active
    ) {
    }

    private record PriceResponse(
            UUID variantId,
            BigDecimal amountHt,
            UUID vatId,
            BigDecimal vatRate,
            BigDecimal amountTtc,
            String currency
    ) {
    }

    private record StockResponse(
            UUID variantId,
            Integer quantity,
            String updatedAt,
            Long version,
            Boolean available
    ) {
    }
}
