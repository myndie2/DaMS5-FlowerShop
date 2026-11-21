package fr.flowershop.productservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.ImageValidationService;
import fr.flowershop.productservice.dto.ImageFileResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class ImageValidationServiceUnitTest {

    private static final int MAX_SIZE = 32;

    private final ImageValidationService validationService =
            new ImageValidationService(MAX_SIZE);

    @Test
    void recognizesJpegFromItsSignature() {
        byte[] content = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0};

        ImageFileResponse result = validationService.validate(
                file("photo.jpg", "image/jpeg", content)
        );

        assertEquals("image/jpeg", result.contentType());
        assertArrayEquals(content, result.content());
    }

    @Test
    void recognizesPngDespiteMisleadingNameAndDeclaredType() {
        byte[] content = {
                (byte) 0x89, 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A
        };

        ImageFileResponse result = validationService.validate(
                file("document.txt", "text/plain", content)
        );

        assertEquals("image/png", result.contentType());
    }

    @Test
    void recognizesWebpFromItsSignature() {
        byte[] content = {
                0x52, 0x49, 0x46, 0x46,
                0, 0, 0, 0,
                0x57, 0x45, 0x42, 0x50
        };

        ImageFileResponse result = validationService.validate(
                file("photo.webp", "image/webp", content)
        );

        assertEquals("image/webp", result.contentType());
    }

    @Test
    void rejectsMissingOrEmptyFile() {
        assertThrows(IllegalArgumentException.class, () ->
                validationService.validate(null)
        );

        assertThrows(IllegalArgumentException.class, () ->
                validationService.validate(
                        file("empty.jpg", "image/jpeg", new byte[0])
                )
        );
    }

    @Test
    void rejectsNonImageDespiteJpegExtensionAndDeclaredType() {
        assertThrows(IllegalArgumentException.class, () ->
                validationService.validate(file(
                        "photo.jpg",
                        "image/jpeg",
                        "<html>not an image</html>".getBytes(
                                java.nio.charset.StandardCharsets.UTF_8
                        )
                ))
        );
    }

    @Test
    void acceptsFileExactlyAtMaximumSize() {
        byte[] content = new byte[MAX_SIZE];
        content[0] = (byte) 0xFF;
        content[1] = (byte) 0xD8;
        content[2] = (byte) 0xFF;

        ImageFileResponse result = validationService.validate(
                file("photo.jpg", "image/jpeg", content)
        );

        assertEquals(MAX_SIZE, result.content().length);
    }

    @Test
    void rejectsFileExceedingMaximumSize() {
        assertThrows(IllegalArgumentException.class, () ->
                validationService.validate(file(
                        "large.jpg",
                        "image/jpeg",
                        new byte[MAX_SIZE + 1]
                ))
        );
    }

    @Test
    void boundsReadingEvenWhenDeclaredSizeIsIncorrect() throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(1L);
        when(file.getInputStream()).thenReturn(
                new ByteArrayInputStream(new byte[MAX_SIZE + 10])
        );

        assertThrows(IllegalArgumentException.class, () ->
                validationService.validate(file)
        );
    }

    @Test
    void rejectsUnreadableFile() throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(1L);
        when(file.getInputStream()).thenThrow(new IOException("Read failed"));

        assertThrows(IllegalArgumentException.class, () ->
                validationService.validate(file)
        );
    }

    private MockMultipartFile file(
            String filename,
            String contentType,
            byte[] content
    ) {
        return new MockMultipartFile(
                "file", filename, contentType, content
        );
    }
}