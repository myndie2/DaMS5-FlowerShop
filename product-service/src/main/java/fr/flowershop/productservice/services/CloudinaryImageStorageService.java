package fr.flowershop.productservice.services;

import com.cloudinary.Cloudinary;
import fr.flowershop.productservice.dto.ImageStorageResponse;
import fr.flowershop.productservice.exceptions.ImageStorageException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;

@Component
public class CloudinaryImageStorageService {

    private final Cloudinary cloudinary;

    public CloudinaryImageStorageService(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    public ImageStorageResponse upload(byte[] content, String storageKey) {
        Map<?, ?> response;

        try {
            response = cloudinary.uploader().upload(content, Map.of(
                    "public_id", storageKey,
                    "resource_type", "image",
                    "overwrite", false,
                    "allowed_formats", List.of("jpg", "jpeg", "png", "webp")
            ));
        } catch (IOException | RuntimeException exception) {
            throw new ImageStorageException(
                    "Image upload failed",
                    exception
            );
        }

        if (response == null
                || !storageKey.equals(response.get("public_id"))
                || !(response.get("secure_url") instanceof String url)
                || !isHttpsUrl(url)) {
            throw new ImageStorageException(
                    "Image storage returned an invalid upload response"
            );
        }

        return new ImageStorageResponse(storageKey, url);
    }

    public void delete(String storageKey) {
        Map<?, ?> response;

        try {
            response = cloudinary.uploader().destroy(storageKey, Map.of(
                    "resource_type", "image",
                    "invalidate", true
            ));
        } catch (IOException | RuntimeException exception) {
            throw new ImageStorageException(
                    "Image deletion failed",
                    exception
            );
        }

        Object result = response == null ? null : response.get("result");

        // Une suppression rejouée accepte un fichier déjà absent.
        if (!"ok".equals(result) && !"not found".equals(result)) {
            throw new ImageStorageException(
                    "Image storage did not confirm deletion"
            );
        }
    }

    private static boolean isHttpsUrl(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && uri.getUserInfo() == null;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}