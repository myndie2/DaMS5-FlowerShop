package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.repositories.ProductImageRepository;
import fr.flowershop.productservice.models.ProductImage;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@Tag("integration")
class ProductImageRepositoryIntegrationTest extends PostgresTestSupport {

    private static final Instant CREATED_AT =
            Instant.parse("2026-11-15T10:00:00Z");

    @Autowired
    private ProductImageRepository imageRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private UUID variantId;

    @BeforeEach
    void setUp() {
        UUID vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );

        UUID productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)",
                productId,
                vatId
        );

        variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variantId,
                productId,
                "IMAGE-" + variantId.toString().substring(0, 8).toUpperCase()
        );
    }

    @Test
    void persistsMetadataAndReturnsImagesInPositionOrder() {
        ProductImage second = image(variantId, 1);
        ProductImage first = image(variantId, 0);

        imageRepository.saveAllAndFlush(List.of(second, first));
        entityManager.clear();

        List<ProductImage> images =
                imageRepository.findByVariantIdOrderByPositionAsc(variantId);

        assertEquals(
                List.of(first.getImageId(), second.getImageId()),
                images.stream().map(ProductImage::getImageId).toList()
        );

        ProductImage stored = images.getFirst();
        assertEquals(variantId, stored.getVariantId());
        assertEquals(first.getStorageKey(), stored.getStorageKey());
        assertEquals(first.getUrl(), stored.getUrl());
        assertEquals("image/jpeg", stored.getContentType());
        assertEquals(1024L, stored.getSizeBytes());
        assertEquals(CREATED_AT, stored.getCreatedAt());
    }

    @Test
    void doesNotFindImageUnderAnotherVariant() {
        ProductImage image = image(variantId, 0);
        imageRepository.saveAndFlush(image);

        assertTrue(imageRepository.findByImageIdAndVariantId(
                image.getImageId(), variantId
        ).isPresent());

        assertTrue(imageRepository.findByImageIdAndVariantId(
                image.getImageId(), UUID.randomUUID()
        ).isEmpty());
    }

    @Test
    void rejectsUnknownVariant() {
        assertThrows(DataIntegrityViolationException.class, () ->
                imageRepository.saveAndFlush(image(UUID.randomUUID(), 0))
        );
    }

    @Test
    void rejectsNegativePosition() {
        assertThrows(DataIntegrityViolationException.class, () ->
                imageRepository.saveAndFlush(image(variantId, -1))
        );
    }

    @Test
    void rejectsDuplicatePositionWhenDeferredConstraintIsChecked() {
        imageRepository.saveAllAndFlush(List.of(
                image(variantId, 0),
                image(variantId, 0)
        ));

        // La contrainte est différée : on force sa vérification dans le test.
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.execute(
                        "SET CONSTRAINTS uk_product_images_variant_position IMMEDIATE"
                )
        );
    }

    @Test
    void swapsPositionsWithinTheSameTransaction() {
        ProductImage first = image(variantId, 0);
        ProductImage second = image(variantId, 1);
        imageRepository.saveAllAndFlush(List.of(first, second));

        ProductImage storedFirst = imageRepository
                .findById(first.getImageId()).orElseThrow();
        ProductImage storedSecond = imageRepository
                .findById(second.getImageId()).orElseThrow();

        // Le doublon temporaire est permis pendant le réordonnancement.
        storedFirst.setPosition(1);
        imageRepository.flush();

        storedSecond.setPosition(0);
        imageRepository.flush();

        jdbcTemplate.execute(
                "SET CONSTRAINTS uk_product_images_variant_position IMMEDIATE"
        );
        entityManager.clear();

        assertEquals(
                List.of(second.getImageId(), first.getImageId()),
                imageRepository.findByVariantIdOrderByPositionAsc(variantId)
                        .stream()
                        .map(ProductImage::getImageId)
                        .toList()
        );
    }

    private ProductImage image(UUID targetVariantId, int position) {
        UUID imageId = UUID.randomUUID();
        String storageKey = "flowershop/variants/" + imageId;

        return new ProductImage(
                imageId,
                targetVariantId,
                storageKey,
                "https://images.example.test/" + imageId + ".jpg",
                position,
                "image/jpeg",
                1024L,
                CREATED_AT
        );
    }
}