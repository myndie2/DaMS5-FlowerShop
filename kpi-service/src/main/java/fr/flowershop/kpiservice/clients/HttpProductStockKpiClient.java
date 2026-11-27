package fr.flowershop.kpiservice.clients;

import fr.flowershop.kpiservice.dto.ProductVariantStock;
import fr.flowershop.kpiservice.dto.PublicCatalogPage;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HttpProductStockKpiClient implements ProductStockKpiClient {

    private final RestClient restClient;
    private final OAuth2AuthorizedClientManager clientManager;

    public HttpProductStockKpiClient(
            RestClient.Builder restClientBuilder,
            OAuth2AuthorizedClientManager clientManager,
            @Value("${kpi.product-service.base-url}") String baseUrl) {
        this.restClient = restClientBuilder.clone().baseUrl(baseUrl).build();
        this.clientManager = clientManager;
    }

    @Override
    public List<ProductVariantStock> findVariantStocks(UUID productId) {
        OAuth2AuthorizedClient client = clientManager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("product-kpi")
                        .principal("kpi-service")
                        .build());

        if (client == null) {
            throw new IllegalStateException("Impossible d'obtenir un jeton pour ProductService.");
        }

        ProductVariantStock[] stocks = restClient.get()
                .uri("/products/{productId}/variants/stocks", productId)
                .headers(headers -> headers.setBearerAuth(client.getAccessToken().getTokenValue()))
                .retrieve()
                .body(ProductVariantStock[].class);

        if (stocks == null) {
            throw new IllegalStateException("La réponse de stock est absente pour " + productId);
        }

        return List.of(stocks);
    }

    @Override
    public PublicCatalogPage findPublicProducts(int page) {
        PublicCatalogPage response = restClient.get()
                .uri(builder -> builder.path("/products")
                        .queryParam("page", page)
                        .queryParam("size", 20)
                        .queryParam("inStock", false)
                        .build())
                .retrieve()
                .body(PublicCatalogPage.class);

        if (response == null || response.products() == null) {
            throw new IllegalStateException("La page du catalogue est absente : " + page);
        }

        return response;
    }
}