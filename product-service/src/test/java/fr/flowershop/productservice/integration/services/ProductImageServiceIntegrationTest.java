package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.ProductImageService;
import fr.flowershop.productservice.dto.ProductImageResponse;
import fr.flowershop.productservice.models.ProductImage;
import fr.flowershop.productservice.repositories.ProductImageRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class ProductImageServiceIntegrationTest extends PostgresTestSupport {

    @Autowired
    private ProductImageService imageService;

    @Autowired
    private ProductImageRepository imageRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID productId;
    private UUID variantId;
    private UUID firstImageId;
    private UUID secondImageId;

    @BeforeEach
    void setUp() {
        UUID vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );

        productId = UUID.randomUUID();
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

        firstImageId = UUID.randomUUID();
        secondImageId = UUID.randomUUID();

        imageRepository.saveAllAndFlush(List.of(
                image(secondImageId, 1),
                image(firstImageId, 0)
        ));
    }

    @Test
    @WithMockUser(roles = "USER")
    void returnsImagesInPositionOrder() {
        List<ProductImageResponse> images =
                imageService.findByVariantId(variantId, false).orElseThrow();

        assertEquals(
                List.of(firstImageId, secondImageId),
                images.stream().map(ProductImageResponse::imageId).toList()
        );
        assertEquals(List.of(0, 1),
                images.stream().map(ProductImageResponse::position).toList());
    }

    @Test
    void reordersAllImages() {
        assertTrue(imageService.reorder(
                variantId,
                List.of(secondImageId, firstImageId)
        ));

        List<ProductImageResponse> images =
                imageService.findByVariantId(variantId, false).orElseThrow();

        assertEquals(
                List.of(secondImageId, firstImageId),
                images.stream().map(ProductImageResponse::imageId).toList()
        );
        assertEquals(List.of(0, 1),
                images.stream().map(ProductImageResponse::position).toList());
    }

    @Test
    void rejectsIncompleteOrder() {
        assertThrows(IllegalArgumentException.class, () ->
                imageService.reorder(variantId, List.of(firstImageId))
        );
    }

    @Test
    void rejectsDuplicateIdentifiers() {
        assertThrows(IllegalArgumentException.class, () ->
                imageService.reorder(
                        variantId,
                        List.of(firstImageId, firstImageId)
                )
        );
    }

    @Test
    void rejectsImageNotBelongingToVariant() {
        assertThrows(IllegalArgumentException.class, () ->
                imageService.reorder(
                        variantId,
                        List.of(firstImageId, UUID.randomUUID())
                )
        );
    }

    @Test
    void returnsNotFoundForUnknownVariant() {
        UUID unknownId = UUID.randomUUID();

        assertTrue(imageService.findByVariantId(unknownId, false).isEmpty());
        assertFalse(imageService.reorder(unknownId, List.of()));
    }

    @Test
    void hidesInactiveVariantUnlessAdminIncludesIt() {
        jdbcTemplate.update(
                "UPDATE variants SET active = false WHERE variant_id = ?",
                variantId
        );

        assertTrue(imageService.findByVariantId(variantId, false).isEmpty());
        assertEquals(2,
                imageService.findByVariantId(variantId, true)
                        .orElseThrow().size());
    }

    @Test
    void hidesImagesOfInactiveProduct() {
        jdbcTemplate.update(
                "UPDATE products SET active = false WHERE product_id = ?",
                productId
        );

        assertTrue(imageService.findByVariantId(variantId, false).isEmpty());
        assertEquals(2,
                imageService.findByVariantId(variantId, true)
                        .orElseThrow().size());
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsReorderingByNonAdmin() {
        assertThrows(AccessDeniedException.class, () ->
                imageService.reorder(
                        variantId,
                        List.of(secondImageId, firstImageId)
                )
        );
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsIncludeInactiveByNonAdmin() {
        assertThrows(AccessDeniedException.class, () ->
                imageService.findByVariantId(variantId, true)
        );
    }

    private ProductImage image(UUID imageId, int position) {
        return new ProductImage(
                imageId,
                variantId,
                "flowershop/test/" + imageId,
                "https://images.example.test/" + imageId + ".jpg",
                position,
                "image/jpeg",
                1024L,
                Instant.parse("2026-11-15T10:00:00Z")
        );
    }
}