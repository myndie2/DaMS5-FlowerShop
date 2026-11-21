package fr.flowershop.productservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.StockReservationResult;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;
import fr.flowershop.productservice.models.StockReservationStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
class StockReservationCommandAndResultUnitTest {

    private static final UUID ORDER_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID VARIANT_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Test
    void createsStructurallyValidCommand() {
        StockReservationLine line = new StockReservationLine(VARIANT_ID, 2);

        StockReservationCommand command = new StockReservationCommand(
                ORDER_ID,
                List.of(line)
        );

        assertEquals(ORDER_ID, command.orderId());
        assertEquals(List.of(line), command.lines());
    }

    @Test
    void rejectsMissingOrderId() {
        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationCommand(
                        null,
                        List.of(new StockReservationLine(VARIANT_ID, 1))
                )
        );
    }

    @Test
    void rejectsMissingOrEmptyLines() {
        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationCommand(ORDER_ID, null)
        );
        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationCommand(ORDER_ID, List.of())
        );
    }

    @Test
    void rejectsNullLine() {
        List<StockReservationLine> lines = Arrays.asList(
                new StockReservationLine(VARIANT_ID, 1),
                null
        );

        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationCommand(ORDER_ID, lines)
        );
    }

    @Test
    void rejectsInvalidReservationLine() {
        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationLine(null, 1)
        );
        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationLine(VARIANT_ID, 0)
        );
        assertThrows(InvalidStockReservationRequestException.class, () ->
                new StockReservationLine(VARIANT_ID, -1)
        );
    }

    @Test
    void keepsDuplicateVariantLinesWithoutAggregatingThem() {
        StockReservationCommand command = new StockReservationCommand(
                ORDER_ID,
                List.of(
                        new StockReservationLine(VARIANT_ID, 1),
                        new StockReservationLine(VARIANT_ID, 2)
                )
        );

        assertEquals(2, command.lines().size());
    }

    @Test
    void protectsCommandLinesFromMutation() {
        List<StockReservationLine> mutableLines = new ArrayList<>();
        mutableLines.add(new StockReservationLine(VARIANT_ID, 1));

        StockReservationCommand command = new StockReservationCommand(
                ORDER_ID,
                mutableLines
        );
        mutableLines.clear();

        assertEquals(1, command.lines().size());
        assertThrows(UnsupportedOperationException.class, () ->
                command.lines().add(new StockReservationLine(UUID.randomUUID(), 1))
        );
    }

    @Test
    void representsNewAndIdempotentResults() {
        Instant createdAt = Instant.parse("2026-11-18T10:00:00Z");
        Instant expiresAt = createdAt.plusSeconds(900);
        StockReservationLine line = new StockReservationLine(VARIANT_ID, 2);

        StockReservationResult created = new StockReservationResult(
                ORDER_ID,
                StockReservationStatus.RESERVED,
                createdAt,
                expiresAt,
                List.of(line),
                true
        );
        StockReservationResult replayed = new StockReservationResult(
                ORDER_ID,
                StockReservationStatus.RESERVED,
                createdAt,
                expiresAt,
                List.of(line),
                false
        );

        assertEquals(List.of(line), created.lines());
        assertEquals(StockReservationStatus.RESERVED, created.status());
        assertFalse(replayed.newlyCreated());
    }

    @Test
    void rejectsInconsistentResultTimestamps() {
        Instant createdAt = Instant.parse("2026-11-18T10:00:00Z");

        assertThrows(IllegalArgumentException.class, () ->
                new StockReservationResult(
                        ORDER_ID,
                        StockReservationStatus.RESERVED,
                        createdAt,
                        createdAt,
                        List.of(new StockReservationLine(VARIANT_ID, 1)),
                        true
                )
        );
    }
}
