package fr.flowershop.productservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationFingerprintCalculator;
import fr.flowershop.productservice.services.StockReservationCommandNormalizer;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
class StockReservationFingerprintCalculatorUnitTest {

    private static final UUID ORDER_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID FIRST_VARIANT_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID SECOND_VARIANT_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000003");

    private final StockReservationFingerprintCalculator calculator =
            new StockReservationFingerprintCalculator(
                    new StockReservationCommandNormalizer()
            );

    @Test
    void producesLowercaseSha256Fingerprint() {
        String fingerprint = calculator.calculate(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 2)
        )));

        assertEquals(64, fingerprint.length());
        assertEquals(
                "9236174969e3e7605fc287c76d39d0af647b74c40d3d489d2496a32dfedfa37b",
                fingerprint
        );
        assertTrue(fingerprint.matches("[0-9a-f]{64}"));
    }

    @Test
    void ignoresInputLineOrder() {
        StockReservationLine first = new StockReservationLine(FIRST_VARIANT_ID, 2);
        StockReservationLine second = new StockReservationLine(SECOND_VARIANT_ID, 3);

        String firstFingerprint = calculator.calculate(command(List.of(first, second)));
        String secondFingerprint = calculator.calculate(command(List.of(second, first)));

        assertEquals(firstFingerprint, secondFingerprint);
    }

    @Test
    void changesWhenSemanticRequestDataChanges() {
        String initial = calculator.calculate(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 2)
        )));
        String changedQuantity = calculator.calculate(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 3)
        )));
        String changedOrder = calculator.calculate(new StockReservationCommand(
                UUID.fromString("00000000-0000-4000-8000-000000000004"),
                List.of(new StockReservationLine(FIRST_VARIANT_ID, 2))
        ));

        assertNotEquals(initial, changedQuantity);
        assertNotEquals(initial, changedOrder);
    }

    @Test
    void producesSameFingerprintForSplitAndAggregatedLines() {
        String splitLines = calculator.calculate(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 1),
                new StockReservationLine(FIRST_VARIANT_ID, 2)
        )));
        String aggregatedLine = calculator.calculate(command(List.of(
                new StockReservationLine(FIRST_VARIANT_ID, 3)
        )));

        assertEquals(splitLines, aggregatedLine);
    }

    @Test
    void rejectsNullCommand() {
        assertThrows(InvalidStockReservationRequestException.class, () ->
                calculator.calculate(null)
        );
    }

    private StockReservationCommand command(List<StockReservationLine> lines) {
        return new StockReservationCommand(ORDER_ID, lines);
    }
}
