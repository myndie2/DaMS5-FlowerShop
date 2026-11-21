package fr.flowershop.gateway.unit.messaging;

import org.junit.jupiter.api.Tag;
import java.nio.charset.StandardCharsets;

import net.jpountz.lz4.LZ4Factory;
import org.junit.jupiter.api.Test;
import org.xerial.snappy.Snappy;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

@Tag("unit")
class KafkaCodecUnitTest {
    @Test
    void patchedKafkaCodecsPreserveThePayload() throws Exception {
        byte[] payload = "FlowerShop : événement de test, sans donnée personnelle".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(payload, Snappy.uncompress(Snappy.compress(payload)));
        var lz4 = LZ4Factory.fastestInstance();
        assertArrayEquals(payload, lz4.fastDecompressor()
                .decompress(lz4.fastCompressor().compress(payload), payload.length));
    }
}
