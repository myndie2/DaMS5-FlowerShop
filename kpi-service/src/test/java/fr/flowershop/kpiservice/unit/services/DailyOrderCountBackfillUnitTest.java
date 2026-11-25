package fr.flowershop.kpiservice.unit.services;

import fr.flowershop.kpiservice.services.DailyOrderCountBackfill;
import fr.flowershop.kpiservice.services.DailyOrderCountCollector;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

class DailyOrderCountBackfillUnitTest {

    @Test
    void collectsEveryDayIncludingBothBounds() {
        var collector = mock(DailyOrderCountCollector.class);
        var backfill = new DailyOrderCountBackfill(
                collector, "2026-11-20", "2026-11-22");

        backfill.run(new DefaultApplicationArguments());

        var calls = inOrder(collector);
        calls.verify(collector).collect(LocalDate.of(2026, 11, 20));
        calls.verify(collector).collect(LocalDate.of(2026, 11, 21));
        calls.verify(collector).collect(LocalDate.of(2026, 11, 22));
        calls.verifyNoMoreInteractions();
    }

    @Test
    void rejectsAnInvertedDateRange() {
        var collector = mock(DailyOrderCountCollector.class);

        assertThrows(IllegalArgumentException.class,
                () -> new DailyOrderCountBackfill(
                        collector, "2026-11-22", "2026-11-20"));
    }
}