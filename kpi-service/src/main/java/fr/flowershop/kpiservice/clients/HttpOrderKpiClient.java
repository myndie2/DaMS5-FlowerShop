package fr.flowershop.kpiservice.clients;

import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import fr.flowershop.kpiservice.dto.PaidOrderPage;
import fr.flowershop.kpiservice.dto.OrderSalesDetail;

@Component
public class HttpOrderKpiClient implements OrderKpiClient {

    private final RestClient restClient;
    private final OAuth2AuthorizedClientManager clientManager;

    public HttpOrderKpiClient(
            RestClient.Builder restClientBuilder,
            OAuth2AuthorizedClientManager clientManager,
            @Value("${kpi.order-service.base-url}") String baseUrl) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.clientManager = clientManager;
    }

    @Override
    public long countOrders(Instant createdFrom, Instant createdBefore, String status) {

        OrderCountResponse response = restClient.get()
                .uri(builder -> {
                    builder.path("/admin/orders")
                            .queryParam("createdFrom", createdFrom)
                            .queryParam("createdBefore", createdBefore)
                            .queryParam("size", 1);

                    if (status != null) {
                        builder.queryParam("status", status);
                    }
                    return builder.build();
                })
                .headers(headers -> headers.setBearerAuth(accessToken()))
                .retrieve()
                .body(OrderCountResponse.class);

        if (response == null || response.totalElements() == null) {
            throw new IllegalStateException("La réponse d'OrderService ne contient pas totalElements.");
        }
        return response.totalElements();
    }

    @Override
    public PaidOrderPage findPaidOrders(Instant createdFrom, Instant createdBefore, int page) {
        PaidOrderPage response = restClient.get()
                .uri(builder -> builder.path("/admin/orders")
                        .queryParam("createdFrom", createdFrom)
                        .queryParam("createdBefore", createdBefore)
                        .queryParam("status", "PAID")
                        .queryParam("sort", "createdAt,asc")
                        .queryParam("page", page)
                        .queryParam("size", 100)
                        .build())
                .headers(headers -> headers.setBearerAuth(accessToken()))
                .retrieve()
                .body(PaidOrderPage.class);

        if (response == null || response.content() == null) {
            throw new IllegalStateException("La page de commandes payées est absente.");
        }

        return response;
    }

    @Override
    public OrderSalesDetail findOrderSalesDetail(UUID orderId) {
        OrderSalesDetail detail = restClient.get()
                .uri("/admin/orders/{id}", orderId)
                .headers(headers -> headers.setBearerAuth(accessToken()))
                .retrieve()
                .body(OrderSalesDetail.class);

        if (detail == null || detail.status() == null || detail.items() == null) {
            throw new IllegalStateException("Le détail de la commande " + orderId + " est incomplet.");
        }

        return detail;
    }

    private String accessToken() {
        OAuth2AuthorizedClient client = clientManager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("order-kpi")
                        .principal("kpi-service")
                        .build());

        if (client == null) {
            throw new IllegalStateException("Impossible d'obtenir un jeton pour OrderService.");
        }

        return client.getAccessToken().getTokenValue();
    }

    private record OrderCountResponse(Long totalElements) {
    }
}