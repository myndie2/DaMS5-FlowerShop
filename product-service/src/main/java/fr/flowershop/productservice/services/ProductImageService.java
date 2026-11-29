package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.ProductImageResponse;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.ProductImage;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.repositories.ProductImageRepository;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import fr.flowershop.productservice.dto.ImageFileResponse;
import fr.flowershop.productservice.dto.ImageStorageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProductImageService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProductImageService.class);

    private final ProductImageRepository imageRepository;
    private final VariantRepository variantRepository;
    private final ProductRepository productRepository;
    private final ImageValidationService validationService;
    private final CloudinaryImageStorageService storageService;
    private final TransactionTemplate transactionTemplate;
    private final VariantMediaCleanup mediaCleanup;
    private final String storagePrefix;

    public ProductImageService(
            ProductImageRepository imageRepository,
            VariantRepository variantRepository,
            ProductRepository productRepository,
            ImageValidationService validationService,
            CloudinaryImageStorageService storageService,
            PlatformTransactionManager transactionManager,
            VariantMediaCleanup mediaCleanup,
            @Value("${flowershop.images.storage-prefix}") String storagePrefix
    ) {
        if (storagePrefix == null || !storagePrefix.matches("[a-zA-Z0-9_-]+(/[a-zA-Z0-9_-]+)*")) {
            throw new IllegalArgumentException("Invalid image storage prefix");
        }

        this.imageRepository = imageRepository;
        this.variantRepository = variantRepository;
        this.productRepository = productRepository;
        this.validationService = validationService;
        this.storageService = storageService;
        this.storagePrefix = storagePrefix;
        this.mediaCleanup = mediaCleanup;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<List<ProductImageResponse>> findByVariantId(
            UUID variantId,
            boolean includeInactive
    ) {
        Optional<Variant> variant =
                variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (variant.isEmpty()) {
            return Optional.empty();
        }

        Optional<Product> product = productRepository
                .findByProductIdAndDeletedAtIsNull(variant.get().getProductId());

        if (product.isEmpty()) {
            return Optional.empty();
        }

        if (!includeInactive
                && (!variant.get().isActive() || !product.get().isActive())) {
            return Optional.empty();
        }

        return Optional.of(
                imageRepository.findByVariantIdOrderByPositionAsc(variantId)
                        .stream()
                        .map(this::toResponse)
                        .toList()
        );
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean reorder(UUID variantId, List<UUID> imageIds) {
        validateImageIds(imageIds);

        Optional<Variant> variant =
                variantRepository.lockNonDeletedVariant(variantId);

        if (variant.isEmpty()
                || productRepository.findByProductIdAndDeletedAtIsNull(
                variant.get().getProductId()
        ).isEmpty()) {
            return false;
        }

        List<ProductImage> images =
                imageRepository.findByVariantIdOrderByPositionAsc(variantId);

        Map<UUID, ProductImage> imagesById = images.stream()
                .collect(Collectors.toMap(
                        ProductImage::getImageId,
                        Function.identity()
                ));

        // La liste doit contenir exactement les images de cette variante.
        if (imageIds.size() != images.size()
                || !imagesById.keySet().equals(new HashSet<>(imageIds))) {
            throw new IllegalArgumentException(
                    "Order must contain every image of this variant exactly once"
            );
        }

        for (int position = 0; position < imageIds.size(); position++) {
            imagesById.get(imageIds.get(position)).setPosition(position);
        }

        imageRepository.flush();
        return true;
    }

    private static void validateImageIds(List<UUID> imageIds) {
        if (imageIds == null
                || imageIds.stream().anyMatch(id -> id == null)
                || new HashSet<>(imageIds).size() != imageIds.size()) {
            throw new IllegalArgumentException(
                    "Image identifiers must be provided without nulls or duplicates"
            );
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Optional<ProductImageResponse> upload(
            UUID variantId,
            MultipartFile file
    ) {
        ImageFileResponse validated = validationService.validate(file);

        if (!variantExistsForImages(variantId)) {
            return Optional.empty();
        }

        UUID imageId = UUID.randomUUID();
        String storageKey = storagePrefix + "/" + variantId + "/" + imageId;

        mediaCleanup.trackUpload(storageKey);
        ImageStorageResponse stored;

        try {
            stored = storageService.upload(validated.content(), storageKey);
        } catch (RuntimeException exception) {
            // Une erreur réseau peut survenir après réception du fichier.
            attemptCleanup(storageKey, true);
            throw exception;
        }

        try {
            Optional<ProductImageResponse> result =
                    transactionTemplate.execute(status -> {
                        Optional<Variant> variant =
                                variantRepository.lockNonDeletedVariant(variantId);

                        // Vérifie de nouveau après l'appel au stockage.
                        if (variant.isEmpty()
                                || productRepository.findByProductIdAndDeletedAtIsNull(
                                variant.get().getProductId()
                        ).isEmpty()) {
                            return Optional.<ProductImageResponse>empty();
                        }

                        List<ProductImage> images = imageRepository
                                .findByVariantIdOrderByPositionAsc(variantId);

                        int position = images.isEmpty()
                                ? 0
                                : Math.addExact(images.getLast().getPosition(), 1);

                        ProductImage image = new ProductImage(
                                imageId,
                                variantId,
                                stored.storageKey(),
                                stored.url(),
                                position,
                                validated.contentType(),
                                validated.content().length,
                                Instant.now()
                        );

                        mediaCleanup.attachUpload(storageKey);
                        imageRepository.saveAndFlush(image);
                        return Optional.of(toResponse(image));
                    });

            if (result == null) {
                throw new IllegalStateException("Image transaction returned no result");
            }

            if (result.isEmpty()) {
                attemptCleanup(storageKey, false);
            }

            return result;
        } catch (RuntimeException exception) {
            attemptCleanup(storageKey, false);
            throw exception;
        }
    }

    private boolean variantExistsForImages(UUID variantId) {
        return variantRepository.findByVariantIdAndDeletedAtIsNull(variantId)
                .filter(variant ->
                        productRepository.findByProductIdAndDeletedAtIsNull(
                                variant.getProductId()
                        ).isPresent()
                )
                .isPresent();
    }

    private void attemptCleanup(String storageKey, boolean verifyAgain) {
        try {
            mediaCleanup.requestRecheck(storageKey);
            mediaCleanup.cleanNow(storageKey, verifyAgain);
        } catch (RuntimeException exception) {
            // Si la base est inaccessible, ne pas risquer de supprimer un fichier dont la référence aurait été enregistrée.
            LOGGER.warn(
                    "Image cleanup requires manual verification: storageKey={}, failureType={}",
                    storageKey,
                    exception.getClass().getSimpleName()
            );
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean delete(UUID variantId, UUID imageId) {
        Optional<String> storageKey = transactionTemplate.execute(status -> {
            Optional<Variant> variant =
                    variantRepository.lockNonDeletedVariant(variantId);

            if (variant.isEmpty()
                    || productRepository.findByProductIdAndDeletedAtIsNull(
                    variant.get().getProductId()
            ).isEmpty()) {
                return Optional.<String>empty();
            }

            Optional<ProductImage> image = imageRepository
                    .findByImageIdAndVariantId(imageId, variantId);

            if (image.isEmpty()) {
                return Optional.<String>empty();
            }

            String key = image.get().getStorageKey();

            imageRepository.delete(image.get());
            imageRepository.flush();

            List<ProductImage> remaining = imageRepository.findByVariantIdOrderByPositionAsc(variantId);

            for (int position = 0; position < remaining.size(); position++) {
                remaining.get(position).setPosition(position);
            }

            imageRepository.flush();
            if (key.endsWith("/" + variantId + "/" + imageId)) {
                mediaCleanup.trackDeletion(key);
            } else {
                LOGGER.warn("Image cleanup requires ownership verification: imageId={}", imageId);
            }
            return Optional.of(key);
        });

        if (storageKey == null) {
            throw new IllegalStateException("Image transaction returned no result");
        }

        if (storageKey.isEmpty()) {
            return false;
        }

        attemptCleanup(storageKey.get(), false);
        return true;
    }

    private ProductImageResponse toResponse(ProductImage image) {
        return new ProductImageResponse(
                image.getImageId(),
                image.getVariantId(),
                image.getUrl(),
                image.getPosition(),
                image.getContentType(),
                image.getSizeBytes(),
                image.getCreatedAt()
        );
    }
}