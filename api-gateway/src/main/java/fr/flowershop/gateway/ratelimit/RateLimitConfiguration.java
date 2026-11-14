package fr.flowershop.gateway.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.ConfigurationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

@Configuration(proxyBeanMethods = false)
public class RateLimitConfiguration {
    @Bean
    public RedisRateLimiter redisRateLimiter(ReactiveStringRedisTemplate redis,
            @Qualifier(RedisRateLimiter.REDIS_SCRIPT_NAME) RedisScript<List<Long>> script,
            ConfigurationService configuration, @Value("${flowershop.ratelimit.enabled:true}") boolean enabled) {
        return new StrictRedisRateLimiter(redis, script, configuration, enabled);
    }

    @Bean
    public KeyResolver gatewayRateLimitKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .filter(principal -> principal instanceof JwtAuthenticationToken)
                .cast(JwtAuthenticationToken.class)
                .map(auth -> hash("user:" + auth.getToken().getIssuer() + ":" + auth.getToken().getSubject()))
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    // Never trust a user-controlled X-Forwarded-For, query parameter or correlation ID.
                    var remote = exchange.getRequest().getRemoteAddress();
                    String address = remote == null || remote.getAddress() == null
                            ? "unknown" : remote.getAddress().getHostAddress();
                    return hash("anonymous:" + address);
                }));
    }

    private static String hash(String identity) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }
}
