package fr.flowershop.cartservice.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.ResourceAccessException;
import java.math.RoundingMode;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Component
public class HttpPromotionClient implements PromotionClient {

    private final RestClient restClient;
    private final OAuth2AuthorizedClientManager authorizedClientManager;

    public HttpPromotionClient(
            @Value("${promotion-service.base-url}") String baseUrl,
            OAuth2AuthorizedClientManager authorizedClientManager,
            ClientHttpRequestFactory requestFactory
    ) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    @Override
    public Discount validate(String code, List<DiscountItem> items) {
        try {
            OAuth2AuthorizedClient client = authorize();
            Discount discount = restClient.post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/promotions/validate")
                            .queryParam("code", code)
                            .build())
                    .headers(headers -> headers.setBearerAuth(client.getAccessToken().getTokenValue()))
                    .body(new DiscountRequest(items))
                    .retrieve()
                    .body(Discount.class);
            validateResponse(discount, code, items);
            return discount;
        } catch (OAuth2AuthorizationException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PromotionService authentication failed", exception);
        } catch (RestClientResponseException exception) {
            HttpStatus status = exception.getStatusCode().value() == 404
                    ? HttpStatus.NOT_FOUND
                    : HttpStatus.BAD_GATEWAY;
            throw new ResponseStatusException(
                    status,
                    "PromotionService request failed",
                    exception);
        } catch (ResourceAccessException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "PromotionService is unavailable",
                    exception);
        } catch (RestClientException exception) {
            throw invalidResponse();
        }
    }

    private OAuth2AuthorizedClient authorize() {
        OAuth2AuthorizedClient client = authorizedClientManager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("promotion-service")
                        .principal("cart-service").build());
        if (client == null || client.getAccessToken() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PromotionService token could not be obtained");
        }
        return client;
    }

    private static void validateResponse(Discount discount, String code, List<DiscountItem> items) {
        BigDecimal subtotal = items.stream()
                .map(item -> item.unitPrice().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        if (discount == null || discount.code() == null
                || !discount.code().equalsIgnoreCase(code.trim())
                || discount.subtotal() == null || discount.discountAmount() == null
                || discount.total() == null
                || discount.subtotal().compareTo(subtotal) != 0
                || discount.discountAmount().signum() < 0
                || discount.discountAmount().compareTo(subtotal) > 0
                || discount.total().compareTo(subtotal.subtract(discount.discountAmount())) != 0
                || !discount.eligible() && discount.discountAmount().signum() != 0
                || discount.discountAmount().stripTrailingZeros().scale() > 2
                || discount.total().stripTrailingZeros().scale() > 2) {
            throw invalidResponse();
        }
    }

    private static ResponseStatusException invalidResponse() {
        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY, "PromotionService response is invalid");
    }

    private record DiscountRequest(List<DiscountItem> items) {
    }
}
