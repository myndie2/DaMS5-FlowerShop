package fr.flowershop.kpiservice.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

@Component
public class KpiCollectionMetrics {

    public enum Family {
        ORDERS("orders"),
        AVERAGE_BASKET("average_basket"),
        SALES("sales"),
        STOCKS("stocks");

        private final String tag;

        Family(String tag) {
            this.tag = tag;
        }
    }

    private final MeterRegistry registry;
    private final Map<Family, CollectionMeters> meters = new EnumMap<>(Family.class);

    public KpiCollectionMetrics(MeterRegistry registry) {
        this.registry = registry;

        for (Family family : Family.values()) {
            var lastSuccessMillis = new AtomicLong();

            Gauge.builder("kpi.collection.last.success.timestamp", lastSuccessMillis,
                            value -> value.get() / 1000.0)
                    .baseUnit("seconds")
                    .tag("family", family.tag)
                    .register(registry);

            meters.put(family, new CollectionMeters(
                    registry.timer("kpi.collection.duration", "family", family.tag),
                    registry.counter("kpi.collection.failures", "family", family.tag),
                    lastSuccessMillis));
        }
    }

    public void record(Family family, Runnable collection) {
        CollectionMeters collectionMeters = meters.get(family);
        Timer.Sample sample = Timer.start(registry);

        try {
            collection.run();
            collectionMeters.lastSuccessMillis().accumulateAndGet(
                    registry.config().clock().wallTime(), Math::max);
        } catch (RuntimeException exception) {
            collectionMeters.failures().increment();
            throw exception;
        } finally {
            sample.stop(collectionMeters.duration());
        }
    }

    private record CollectionMeters(
            Timer duration, Counter failures, AtomicLong lastSuccessMillis) {
    }
}