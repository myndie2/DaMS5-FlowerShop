package fr.flowershop.gateway.unit.resilience;

import org.junit.jupiter.api.Tag;
import fr.flowershop.gateway.resilience.UpstreamErrorHandler;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

import io.netty.channel.ConnectTimeoutException;
import io.netty.handler.timeout.ReadTimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

@Tag("unit")
class UpstreamErrorHandlerUnitTest {

    private final UpstreamErrorHandler handler = new UpstreamErrorHandler();

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new ConnectTimeoutException("internal-address"), 504),
                Arguments.of(new TimeoutException("secret"), 504),
                Arguments.of(ReadTimeoutException.INSTANCE, 504),
                Arguments.of(new ConnectException("internal-address"), 503),
                Arguments.of(new UnknownHostException("private-host"), 503),
                Arguments.of(new IllegalStateException(new ConnectException("private-host")), 503));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void translatesTransportFailuresWithoutLeakingDetails(Throwable error, int status) {
        var exchange = routedExchange();
        handler.handle(exchange, error).block();
        assertThat(exchange.getResponse().getStatusCode().value()).isEqualTo(status);
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"status\":" + status).doesNotContain("private", "secret", "internal-address");
    }

    @Test
    void leavesProgrammingErrorsToDefaultHandler() {
        var error = new IllegalStateException("bug");
        assertThat(catchThrowable(() -> handler.handle(routedExchange(), error).block())).isSameAs(error);
    }

    @Test
    void doesNotHandleErrorsOutsideRoutes() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/actuator/health"));
        var error = new IllegalStateException(new ConnectException());
        assertThat(catchThrowable(() -> handler.handle(exchange, error).block())).isSameAs(error);
    }

    @Test
    void neverRewritesAnAlreadyCommittedResponse() {
        var exchange = routedExchange();
        exchange.getResponse().setComplete().block();
        var error = new IllegalStateException(new ConnectException());
        assertThat(catchThrowable(() -> handler.handle(exchange, error).block())).isSameAs(error);
    }

    private MockServerWebExchange routedExchange() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/test?token=secret"));
        exchange.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR,
                Route.async().id("test").uri("http://127.0.0.1:1")
                        .predicate(ignored -> true).build());
        return exchange;
    }
}
