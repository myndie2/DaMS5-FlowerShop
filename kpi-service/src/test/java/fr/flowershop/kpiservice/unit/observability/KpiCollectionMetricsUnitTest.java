package fr.flowershop.kpiservice.unit.observability;

import fr.flowershop.kpiservice.observability.KpiCollectionMetrics;
import fr.flowershop.kpiservice.observability.KpiCollectionMetrics.Family;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KpiCollectionMetricsUnitTest {

    @Test
    void recordsFailuresAndKeepsTheLastSuccessfulCollectionTime() {
        var clock = new MockClock();

        var registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
        try {
            var metrics = new KpiCollectionMetrics(registry);
            var duration = registry.get("kpi.collection.duration").tag("family", "stocks").timer();
            var failures = registry.get("kpi.collection.failures").tag("family", "stocks").counter();
            var lastSuccess = registry.get("kpi.collection.last.success.timestamp")
                    .tag("family", "stocks").gauge();

            assertEquals(0.0, lastSuccess.value());

            metrics.record(Family.STOCKS, () -> clock.add(Duration.ofSeconds(2)));
            double successfulTimestamp = clock.wallTime() / 1000.0;
            assertEquals(successfulTimestamp, lastSuccess.value());

            assertThrows(IllegalStateException.class, () -> metrics.record(Family.STOCKS, () -> {
                clock.add(Duration.ofSeconds(3));
                throw new IllegalStateException("ProductService indisponible");
            }));

            assertEquals(2L, duration.count());
            assertEquals(5.0, duration.totalTime(TimeUnit.SECONDS));
            assertEquals(1.0, failures.count());
            assertEquals(successfulTimestamp, lastSuccess.value());
        } finally {
            registry.close();
        }
    }
}