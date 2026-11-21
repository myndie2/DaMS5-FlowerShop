package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.ProductImageService;
import fr.flowershop.productservice.services.CloudinaryImageStorageService;
import fr.flowershop.productservice.exceptions.ImageStorageException;
import fr.flowershop.productservice.models.ProductImage;
import fr.flowershop.productservice.repositories.ProductImageRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class ProductImageDeletionIntegrationTest extends PostgresTestSupport {

    @Autowired
    private ProductImageService imageService;

    @Autowired
    private ProductImageRepository imageRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private CloudinaryImageStorageService storageService;

    private UUID vatId;
    private UUID productId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        vatId = UUID.randomUUID();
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
                "DELETE-" + variantId.toString().substring(0, 8).toUpperCase()
        );
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update(
                "DELETE FROM product_images WHERE variant_id = ?", variantId
        );
        jdbcTemplate.update(
                "DELETE FROM variants WHERE variant_id = ?", variantId
        );
        jdbcTemplate.update(
                "DELETE FROM products WHERE product_id = ?", productId
        );
        jdbcTemplate.update(
                "DELETE FROM vats WHERE vat_id = ?", vatId
        );
    }

    @Test
    void deletesImageAndCompactsRemainingPositions() {
        ProductImage first = createImage(0);
        ProductImage second = createImage(1);
        ProductImage third = createImage(2);

        assertTrue(imageService.delete(variantId, second.getImageId()));

        assertFalse(imageRepository.existsById(second.getImageId()));
        verify(storageService).delete(second.getStorageKey());

        List<ProductImage> remaining =
                imageRepository.findByVariantIdOrderByPositionAsc(variantId);

        assertEquals(
                List.of(first.getImageId(), third.getImageId()),
                remaining.stream().map(ProductImage::getImageId).toList()
        );
        assertEquals(
                List.of(0, 1),
                remaining.stream().map(ProductImage::getPosition).toList()
        );
    }

    @Test
    void keepsDatabaseDeletionWhenCloudinaryFails() {
        ProductImage image = createImage(0);

        doThrow(new ImageStorageException("Storage unavailable"))
                .when(storageService).delete(image.getStorageKey());

        assertTrue(imageService.delete(variantId, image.getImageId()));

        assertFalse(imageRepository.existsById(image.getImageId()));
        verify(storageService).delete(image.getStorageKey());
    }

    @Test
    void rejectsImageUnderAnotherVariant() {
        ProductImage image = createImage(0);

        assertFalse(imageService.delete(
                UUID.randomUUID(),
                image.getImageId()
        ));

        assertTrue(imageRepository.existsById(image.getImageId()));
        verifyNoInteractions(storageService);
    }

    @Test
    void returnsNotFoundForUnknownImage() {
        assertFalse(imageService.delete(variantId, UUID.randomUUID()));

        verifyNoInteractions(storageService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsDeletionByNonAdmin() {
        ProductImage image = createImage(0);

        assertThrows(AccessDeniedException.class, () ->
                imageService.delete(variantId, image.getImageId())
        );

        assertTrue(imageRepository.existsById(image.getImageId()));
        verifyNoInteractions(storageService);
    }

    private ProductImage createImage(int position) {
        UUID imageId = UUID.randomUUID();

        return imageRepository.saveAndFlush(new ProductImage(
                imageId,
                variantId,
                "flowershop/test/variants/" + variantId + "/" + imageId,
                "https://images.example.test/" + imageId + ".jpg",
                position,
                "image/jpeg",
                1024L,
                Instant.parse("2026-11-15T10:00:00Z")
        ));
    }
}