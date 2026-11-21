package fr.flowershop.productservice.services;

import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Component
public class StockReservationFingerprintCalculator {

    private static final String HASH_ALGORITHM = "SHA-256";

    private final StockReservationCommandNormalizer commandNormalizer;

    public StockReservationFingerprintCalculator(
            StockReservationCommandNormalizer commandNormalizer
    ) {
        this.commandNormalizer = commandNormalizer;
    }

    public String calculate(StockReservationCommand command) {
        StockReservationCommand normalizedCommand = commandNormalizer.normalize(command);

        MessageDigest digest = newDigest();
        updateUuid(digest, normalizedCommand.orderId());

        for (StockReservationLine line : normalizedCommand.lines()) {
            updateUuid(digest, line.variantId());
            digest.update(ByteBuffer.allocate(Integer.BYTES)
                    .putInt(line.quantity())
                    .array());
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance(HASH_ALGORITHM);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(HASH_ALGORITHM + " is not available", exception);
        }
    }

    private void updateUuid(MessageDigest digest, UUID value) {
        digest.update(ByteBuffer.allocate(Long.BYTES * 2)
                .putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits())
                .array());
    }
}
