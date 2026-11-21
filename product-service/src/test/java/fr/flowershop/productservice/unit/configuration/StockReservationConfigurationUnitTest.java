package fr.flowershop.productservice.unit.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.configuration.StockReservationConfiguration;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("unit")
class StockReservationConfigurationUnitTest {

    @Test
    void providesUtcClockForFutureReservationService() {
        Clock clock = new StockReservationConfiguration().stockReservationClock();

        assertEquals(ZoneOffset.UTC, clock.getZone());
    }
}
