package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Component
public class StockReservationCommandNormalizer {

    private static final Comparator<UUID> UUID_ORDER =
            Comparator.comparing(UUID::toString);

    public StockReservationCommand normalize(StockReservationCommand command) {
        if (command == null) {
            throw new InvalidStockReservationRequestException("command is required");
        }

        Map<UUID, Integer> quantitiesByVariant = new TreeMap<>(UUID_ORDER);

        for (StockReservationLine line : command.lines()) {
            UUID variantId = line.variantId();
            int currentQuantity = quantitiesByVariant.getOrDefault(variantId, 0);

            try {
                quantitiesByVariant.put(
                        variantId,
                        Math.addExact(currentQuantity, line.quantity())
                );
            } catch (ArithmeticException exception) {
                throw new InvalidStockReservationRequestException(
                        "total quantity exceeds Integer.MAX_VALUE for variant " + variantId
                );
            }
        }

        List<StockReservationLine> normalizedLines = quantitiesByVariant.entrySet()
                .stream()
                .map(entry -> new StockReservationLine(entry.getKey(), entry.getValue()))
                .toList();

        return new StockReservationCommand(command.orderId(), normalizedLines);
    }
}
