package fr.flowershop.productservice.configuration;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StockReservationConfigurationTest {

    @Test
    void providesUtcClockForFutureReservationService() {
        Clock clock = new StockReservationConfiguration().stockReservationClock();

        assertEquals(ZoneOffset.UTC, clock.getZone());
    }
}
