package fr.flowershop.kpiservice.clients;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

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
        OAuth2AuthorizedClient client = clientManager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("order-kpi")
                        .principal("kpi-service")
                        .build());

        if (client == null) {
            throw new IllegalStateException("Impossible d'obtenir un jeton pour OrderService.");
        }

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
                .headers(headers -> headers.setBearerAuth(client.getAccessToken().getTokenValue()))
                .retrieve()
                .body(OrderCountResponse.class);

        if (response == null || response.totalElements() == null) {
            throw new IllegalStateException("La réponse d'OrderService ne contient pas totalElements.");
        }
        return response.totalElements();
    }

    private record OrderCountResponse(Long totalElements) {
    }
}