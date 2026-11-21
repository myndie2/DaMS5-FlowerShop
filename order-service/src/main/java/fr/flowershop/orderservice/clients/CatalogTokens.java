package fr.flowershop.orderservice.clients;

import fr.flowershop.orderservice.services.CheckoutException;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.oauth2.client.*;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

/** Identité technique propre à OrderService ; aucun emprunt des identifiants de CartService. */
public class CatalogTokens {
    private final String tokenUri;
    private final String clientId;
    private final String clientSecret;
    private final String scope;
    private AuthorizedClientServiceOAuth2AuthorizedClientManager manager;

    public CatalogTokens(String tokenUri, String clientId, String clientSecret) {
        this(tokenUri, clientId, clientSecret, "product-service:read");
    }

    public CatalogTokens(String tokenUri, String clientId, String clientSecret, String scope) {
        this.tokenUri = tokenUri;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.scope = scope;
    }

    public synchronized String get(ClientHttpRequestFactory factory) {
        if (tokenUri.isBlank() || clientId.isBlank() || clientSecret.isBlank()) {
            throw CheckoutException.unavailable();
        }
        try {
            if (manager == null) {
                ClientRegistration registration = ClientRegistration.withRegistrationId("order-catalog")
                        .tokenUri(tokenUri).clientId(clientId).clientSecret(clientSecret)
                        .scope(scope).authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                        .build();
                var registrations = new InMemoryClientRegistrationRepository(registration);
                manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations,
                        new InMemoryOAuth2AuthorizedClientService(registrations));
                RestClient rest = RestClient.builder().requestFactory(factory)
                        .configureMessageConverters(converters -> converters
                                .addCustomConverter(new FormHttpMessageConverter())
                                .addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter()))
                        .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler()).build();
                var tokenClient = new RestClientClientCredentialsTokenResponseClient();
                tokenClient.setRestClient(rest);
                manager.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder()
                        .clientCredentials(config -> config.accessTokenResponseClient(tokenClient)).build());
            }
            OAuth2AuthorizedClient client = manager.authorize(OAuth2AuthorizeRequest
                    .withClientRegistrationId("order-catalog").principal("order-service").build());
            if (client == null || client.getAccessToken() == null) {
                throw CheckoutException.unavailable();
            }
            return client.getAccessToken().getTokenValue();
        } catch (org.springframework.security.oauth2.core.OAuth2AuthorizationException | IllegalArgumentException exception) {
            throw CheckoutException.unavailable();
        }
    }
}
