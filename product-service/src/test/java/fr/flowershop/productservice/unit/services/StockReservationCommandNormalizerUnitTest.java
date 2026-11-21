package fr.flowershop.productservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationCommandNormalizer;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
class StockReservationCommandNormalizerUnitTest {

    private static final UUID ORDER_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID FIRST_VARIANT_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID SECOND_VARIANT_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000003");

    private final StockReservationCommandNormalizer normalizer =
            new StockReservationCommandNormalizer();

    @Test
    void preservesSimpleLine() {
        StockReservationCommand normalized = normalizer.normalize(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 2)
        )));

        assertEquals(
                List.of(new StockReservationLine(FIRST_VARIANT_ID, 2)),
                normalized.lines()
        );
    }

    @Test
    void aggregatesDuplicateVariantLines() {
        StockReservationCommand normalized = normalizer.normalize(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 1),
                new StockReservationLine(FIRST_VARIANT_ID, 2)
        )));

        assertEquals(
                List.of(new StockReservationLine(FIRST_VARIANT_ID, 3)),
                normalized.lines()
        );
    }

    @Test
    void rejectsAggregatedQuantityAboveIntegerLimit() {
        StockReservationCommand command = command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, Integer.MAX_VALUE),
                new StockReservationLine(FIRST_VARIANT_ID, 1)
        ));

        assertThrows(InvalidStockReservationRequestException.class, () ->
                normalizer.normalize(command)
        );
    }

    @Test
    void returnsSameCanonicalOrderForDifferentInputOrders() {
        StockReservationLine first = new StockReservationLine(FIRST_VARIANT_ID, 2);
        StockReservationLine second = new StockReservationLine(SECOND_VARIANT_ID, 3);

        StockReservationCommand firstNormalized = normalizer.normalize(
                command(List.of(second, first))
        );
        StockReservationCommand secondNormalized = normalizer.normalize(
                command(List.of(first, second))
        );

        assertEquals(firstNormalized, secondNormalized);
        assertEquals(List.of(first, second), firstNormalized.lines());
    }

    @Test
    void rejectsNullCommand() {
        assertThrows(InvalidStockReservationRequestException.class, () ->
                normalizer.normalize(null)
        );
    }

    private StockReservationCommand command(List<StockReservationLine> lines) {
        return new StockReservationCommand(ORDER_ID, lines);
    }
}
