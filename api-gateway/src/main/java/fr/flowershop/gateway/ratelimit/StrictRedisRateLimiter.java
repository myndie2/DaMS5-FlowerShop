package fr.flowershop.gateway.ratelimit;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.ConfigurationService;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/** Reuses Spring's atomic Redis token bucket, but rejects its fail-open response. */
public class StrictRedisRateLimiter extends RedisRateLimiter {
    private final boolean enabled;
    public StrictRedisRateLimiter(ReactiveStringRedisTemplate redis, RedisScript<List<Long>> script,
            ConfigurationService configuration, boolean enabled) {
        super(redis, script, configuration);
        this.enabled = enabled;
    }

    @Override
    public Mono<Response> isAllowed(String routeId, String id) {
        if (!enabled) {
            return Mono.just(new Response(true, Map.of()));
        }
        return Mono.defer(() -> super.isAllowed(routeId, id)).timeout(Duration.ofSeconds(1))
                .flatMap(response -> {
                    String remaining = response.getHeaders().get(getRemainingHeader());
                    if (remaining == null || remaining.startsWith("-")) {
                        return Mono.error(unavailable());
                    }
                    var headers = new HashMap<>(response.getHeaders());
                    if (!response.isAllowed()) {
                        long tokens = Long.parseLong(headers.get(getRequestedTokensHeader()));
                        long rate = Long.parseLong(headers.get(getReplenishRateHeader()));
                        long missing = tokens - Long.parseLong(remaining);
                        headers.put("Retry-After", Long.toString(Math.max(1, (missing + rate - 1) / rate)));
                    }
                    return Mono.just(new Response(response.isAllowed(), headers));
                }).onErrorMap(error -> unavailable());
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Rate limiter unavailable");
    }
}
