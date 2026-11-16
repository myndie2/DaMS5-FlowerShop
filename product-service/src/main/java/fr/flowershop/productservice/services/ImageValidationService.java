package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.ImageFileResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

@Service
public class ImageValidationService {

    private final int maxFileSize;

    public ImageValidationService(
            @Value("${flowershop.images.max-file-size}") int maxFileSize
    ) {
        if (maxFileSize <= 0 || maxFileSize == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid maximum image size");
        }

        this.maxFileSize = maxFileSize;
    }

    public ImageFileResponse validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Image file is required");
        }

        if (file.getSize() > maxFileSize) {
            throw new IllegalArgumentException("Image exceeds maximum file size");
        }

        byte[] content;

        // Lecture bornée, même si la taille déclarée est incorrecte.
        try (InputStream input = file.getInputStream()) {
            content = input.readNBytes(maxFileSize + 1);
        } catch (IOException exception) {
            throw new IllegalArgumentException(
                    "Image file could not be read",
                    exception
            );
        }

        if (content.length == 0) {
            throw new IllegalArgumentException("Image file is required");
        }

        if (content.length > maxFileSize) {
            throw new IllegalArgumentException("Image exceeds maximum file size");
        }

        String contentType = detectContentType(content);

        if (contentType == null) {
            throw new IllegalArgumentException(
                    "Only JPEG, PNG and WebP images are allowed"
            );
        }

        return new ImageFileResponse(content, contentType);
    }

    private static String detectContentType(byte[] content) {
        if (startsWith(content, 0, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }

        if (startsWith(content, 0,
                0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }

        if (content.length >= 12
                && startsWith(content, 0, 0x52, 0x49, 0x46, 0x46)
                && startsWith(content, 8, 0x57, 0x45, 0x42, 0x50)) {
            return "image/webp";
        }

        return null;
    }

    private static boolean startsWith(
            byte[] content,
            int offset,
            int... signature
    ) {
        if (content.length < offset + signature.length) {
            return false;
        }

        for (int index = 0; index < signature.length; index++) {
            if ((content[offset + index] & 0xFF) != signature[index]) {
                return false;
            }
        }

        return true;
    }
}