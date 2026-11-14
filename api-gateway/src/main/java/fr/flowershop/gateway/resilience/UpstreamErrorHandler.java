package fr.flowershop.gateway.resilience;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

import io.netty.channel.ConnectTimeoutException;
import io.netty.handler.timeout.ReadTimeoutException;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.PrematureCloseException;

/** Traduit uniquement les erreurs de transport d'une route selectionnee. */
@Component
@Order(-2)
public class UpstreamErrorHandler implements WebExceptionHandler {

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        if (exchange.getResponse().isCommitted()
                || exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR) == null) {
            return Mono.error(error);
        }
        HttpStatus status = classify(error);
        if (status == null) {
            return Mono.error(error);
        }
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        // Aucun message d'exception, URL interne ou parametre client dans la reponse.
        String body = "{\"status\":" + status.value() + ",\"code\":\"" + status.name() + "\"}";
        return response.writeWith(Mono.just(response.bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8))));
    }

    private HttpStatus classify(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof TimeoutException || cause instanceof ConnectTimeoutException
                    || cause instanceof ReadTimeoutException
                    || cause instanceof ResponseStatusException response
                    && response.getStatusCode().value() == 504) {
                return HttpStatus.GATEWAY_TIMEOUT;
            }
            if (cause instanceof ResponseStatusException response && response.getStatusCode().value() == 503) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
            if (cause instanceof ConnectException || cause instanceof UnknownHostException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
            if (cause instanceof PrematureCloseException) {
                return HttpStatus.BAD_GATEWAY;
            }
        }
        return null;
    }
}
