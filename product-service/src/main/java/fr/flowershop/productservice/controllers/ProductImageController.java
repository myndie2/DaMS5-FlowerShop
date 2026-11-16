package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.ProductImageOrderRequest;
import fr.flowershop.productservice.dto.ProductImageResponse;
import fr.flowershop.productservice.services.ProductImageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import fr.flowershop.productservice.exceptions.ImageStorageException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class ProductImageController {

    private final ProductImageService imageService;
    private static final Logger LOGGER = LoggerFactory.getLogger(ProductImageController.class);

    public ProductImageController(ProductImageService imageService) {
        this.imageService = imageService;
    }

    // Retourne les images dans leur ordre d'affichage.
    @GetMapping("/variants/{variantId}/images")
    public List<ProductImageResponse> findByVariantId(
            @PathVariable UUID variantId,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return imageService.findByVariantId(variantId, includeInactive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Variant not found"
                ));
    }

    // Remplace l'ordre complet des images de la variante.
    @PutMapping("/variants/{variantId}/images/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reorder(
            @PathVariable UUID variantId,
            @Valid @RequestBody ProductImageOrderRequest request
    ) {
        if (!imageService.reorder(variantId, request.imageIds())) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant not found"
            );
        }
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidRequest(
            IllegalArgumentException exception
    ) {
        return Map.of("error", exception.getMessage());
    }

    // Ajoute une image en fin de liste.
    @PostMapping(
            value = "/variants/{variantId}/images",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @ResponseStatus(HttpStatus.CREATED)
    public ProductImageResponse upload(
            @PathVariable UUID variantId,
            @RequestPart("file") MultipartFile file
    ) {
        return imageService.upload(variantId, file)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Variant not found"
                ));
    }

    // Retire une image de la variante et réorganise les positions.
    @DeleteMapping("/variants/{variantId}/images/{imageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID variantId,
            @PathVariable UUID imageId
    ) {
        if (!imageService.delete(variantId, imageId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant or image not found"
            );
        }
    }

    @ExceptionHandler(ImageStorageException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> handleStorageFailure(
            ImageStorageException exception
    ) {
        LOGGER.warn("Image storage operation failed", exception);
        return Map.of("error", "Image storage is unavailable");
    }
}