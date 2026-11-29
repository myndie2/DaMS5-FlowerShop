package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.ProductImageService;
import fr.flowershop.productservice.services.CloudinaryImageStorageService;
import fr.flowershop.productservice.dto.ImageStorageResponse;
import fr.flowershop.productservice.dto.ProductImageResponse;
import fr.flowershop.productservice.exceptions.ImageStorageException;
import fr.flowershop.productservice.models.ProductImage;
import fr.flowershop.productservice.repositories.ProductImageRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;

@SpringBootTest
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class ProductImageUploadIntegrationTest extends PostgresTestSupport {

    @Autowired
    private ProductImageService imageService;

    @MockitoSpyBean
    private ProductImageRepository imageRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private CloudinaryImageStorageService storageService;

    @Autowired
    private fr.flowershop.productservice.services.VariantMediaCleanup cleanup;

    @Test
    void lateUploadOutlivingCleanupGetsRechecked() throws Exception {
        var uploadStarted = new java.util.concurrent.CompletableFuture<String>();
        var notFoundObserved = new java.util.concurrent.CountDownLatch(1);
        var acknowledgeDelete = new java.util.concurrent.CountDownLatch(1);
        var cloudPresent = new java.util.concurrent.atomic.AtomicBoolean(false);
        when(storageService.upload(any(byte[].class), anyString())).thenAnswer(call -> {
            String key = call.getArgument(1);
            uploadStarted.complete(key);
            assertTrue(notFoundObserved.await(10, java.util.concurrent.TimeUnit.SECONDS));
            cloudPresent.set(true);
            return new ImageStorageResponse(key, "https://test.invalid/image.jpg");
        });
        var deletions = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(call -> {
            if (deletions.incrementAndGet() > 1) {
                cloudPresent.set(false);
                return null;
            }
            assertTrue(!cloudPresent.get());
            notFoundObserved.countDown();
            assertTrue(acknowledgeDelete.await(10, java.util.concurrent.TimeUnit.SECONDS));
            return null;
        }).when(storageService).delete(anyString());
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var upload = pool.submit(new org.springframework.security.concurrent.DelegatingSecurityContextCallable<>(
                    () -> imageService.upload(variantId, jpeg())));
            String key = uploadStarted.get(10, java.util.concurrent.TimeUnit.SECONDS);
            jdbcTemplate.update("UPDATE variant_media_cleanup SET next_attempt_at = CURRENT_TIMESTAMP "
                    + "WHERE storage_key = ?", key);
            var worker = pool.submit(cleanup::retryDue);
            try {
                var failure = assertThrows(java.util.concurrent.ExecutionException.class,
                        () -> upload.get(10, java.util.concurrent.TimeUnit.SECONDS));
                assertTrue(failure.getCause() instanceof IllegalStateException);
            } finally {
                acknowledgeDelete.countDown();
            }
            worker.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("PENDING", jdbcTemplate.queryForObject("SELECT state FROM variant_media_cleanup "
                    + "WHERE storage_key = ?", String.class, key));
            assertTrue(cloudPresent.get());
            assertTrue(!imageRepository.existsByStorageKey(key));
            cleanup.retryDue();
            assertEquals("DONE", jdbcTemplate.queryForObject("SELECT state FROM variant_media_cleanup "
                    + "WHERE storage_key = ?", String.class, key));
            assertTrue(!cloudPresent.get());
            assertEquals(2, deletions.get());
        }
    }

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
                "UPLOAD-" + variantId.toString().substring(0, 8).toUpperCase()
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
    void uploadsImageAndPersistsItsReference() {
        successfulUpload();

        ProductImageResponse response = imageService
                .upload(variantId, jpeg())
                .orElseThrow();

        ProductImage stored = imageRepository
                .findById(response.imageId()).orElseThrow();

        assertEquals(variantId, response.variantId());
        assertEquals(0, response.position());
        assertEquals("image/jpeg", response.contentType());
        assertEquals(4L, response.sizeBytes());
        assertEquals(response.url(), stored.getUrl());

        assertEquals(
                "flowershop/test/variants/" + variantId + "/" + response.imageId(),
                stored.getStorageKey()
        );
    }

    @Test
    void doesNotUploadForUnknownVariant() {
        assertTrue(imageService.upload(UUID.randomUUID(), jpeg()).isEmpty());

        verifyNoInteractions(storageService);
    }

    @Test
    void doesNotUploadInvalidFile() {
        MockMultipartFile invalid = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", new byte[]{1, 2, 3}
        );

        assertThrows(IllegalArgumentException.class, () ->
                imageService.upload(variantId, invalid)
        );

        verifyNoInteractions(storageService);
    }

    @Test
    void attemptsCleanupWhenUploadFails() {
        when(storageService.upload(any(byte[].class), anyString()))
                .thenThrow(new ImageStorageException("Storage unavailable"));

        assertThrows(ImageStorageException.class, () ->
                imageService.upload(variantId, jpeg())
        );

        var key = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storageService).upload(any(byte[].class), key.capture());
        verify(storageService).delete(key.getValue());

        assertTrue(
                imageRepository.findByVariantIdOrderByPositionAsc(variantId)
                        .isEmpty()
        );
    }

    @Test
    void cleansUploadedFileWhenDatabaseCommitFails() {
        successfulUpload();

        doAnswer(invocation -> {
            ProductImage image = invocation.getArgument(0);

            // Persistance réelle dans la transaction ouverte par le service.
            entityManager.persist(image);
            entityManager.flush();

            // Introduit un doublon de position, accepté temporairement
            // car la contrainte est différée jusqu'au commit.
            jdbcTemplate.update("""
                    INSERT INTO product_images (
                        image_id, variant_id, storage_key, url, position,
                        content_type, size_bytes, created_at
                    )
                    SELECT ?, variant_id, ?, url, position,
                           content_type, size_bytes, created_at
                    FROM product_images
                    WHERE image_id = ?
                    """,
                    UUID.randomUUID(),
                    "test/duplicate/" + UUID.randomUUID(),
                    image.getImageId()
            );

            return image;
        }).when(imageRepository).saveAndFlush(any(ProductImage.class));

        assertThrows(DataIntegrityViolationException.class, () ->
                imageService.upload(variantId, jpeg())
        );

        var key = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storageService).upload(any(byte[].class), key.capture());
        verify(storageService).delete(key.getValue());

        assertTrue(
                imageRepository.findByVariantIdOrderByPositionAsc(variantId)
                        .isEmpty()
        );
    }

    private void successfulUpload() {
        when(storageService.upload(any(byte[].class), anyString()))
                .thenAnswer(invocation -> new ImageStorageResponse(
                        invocation.getArgument(1, String.class),
                        "https://images.example.test/uploaded.jpg"
                ));
    }

    private MockMultipartFile jpeg() {
        return new MockMultipartFile(
                "file",
                "photo.jpg",
                "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}
        );
    }
}