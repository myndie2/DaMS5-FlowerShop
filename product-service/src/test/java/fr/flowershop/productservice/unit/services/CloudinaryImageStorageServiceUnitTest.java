package fr.flowershop.productservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.CloudinaryImageStorageService;
import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import fr.flowershop.productservice.dto.ImageStorageResponse;
import fr.flowershop.productservice.exceptions.ImageStorageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class CloudinaryImageStorageServiceUnitTest {

    private static final String STORAGE_KEY = "flowershop/test/image-1";
    private static final String URL =
            "https://res.cloudinary.com/test/image/upload/image-1.jpg";

    @Mock
    private Cloudinary cloudinary;

    @Mock
    private Uploader uploader;

    private CloudinaryImageStorageService storageService;

    @BeforeEach
    void setUp() {
        when(cloudinary.uploader()).thenReturn(uploader);
        storageService = new CloudinaryImageStorageService(cloudinary);
    }

    @Test
    void uploadsImageWithoutOverwritingExistingFiles() throws IOException {
        byte[] content = {1, 2, 3};
        when(uploader.upload(eq(content), anyMap())).thenReturn(Map.of(
                "public_id", STORAGE_KEY,
                "secure_url", URL
        ));

        ImageStorageResponse response =
                storageService.upload(content, STORAGE_KEY);

        assertEquals(STORAGE_KEY, response.storageKey());
        assertEquals(URL, response.url());

        verify(uploader).upload(eq(content), argThat(options ->
                STORAGE_KEY.equals(options.get("public_id"))
                        && "image".equals(options.get("resource_type"))
                        && Boolean.FALSE.equals(options.get("overwrite"))
                        && List.of("jpg", "jpeg", "png", "webp")
                        .equals(options.get("allowed_formats"))
        ));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://images.example.test/image.jpg",
            "file:///tmp/image.jpg",
            "https:///image.jpg",
            "https://user:password@images.example.test/image.jpg",
            "not a URL"
    })
    void rejectsInvalidReturnedUrl(String url) throws IOException {
        when(uploader.upload(eq(new byte[]{1}), anyMap())).thenReturn(Map.of(
                "public_id", STORAGE_KEY,
                "secure_url", url
        ));

        assertThrows(ImageStorageException.class, () ->
                storageService.upload(new byte[]{1}, STORAGE_KEY)
        );
    }

    @Test
    void rejectsUnexpectedStorageKey() throws IOException {
        when(uploader.upload(eq(new byte[]{1}), anyMap())).thenReturn(Map.of(
                "public_id", "another-image",
                "secure_url", URL
        ));

        assertThrows(ImageStorageException.class, () ->
                storageService.upload(new byte[]{1}, STORAGE_KEY)
        );
    }

    @Test
    void rejectsIncompleteUploadResponse() throws IOException {
        when(uploader.upload(eq(new byte[]{1}), anyMap()))
                .thenReturn(Map.of("public_id", STORAGE_KEY));

        assertThrows(ImageStorageException.class, () ->
                storageService.upload(new byte[]{1}, STORAGE_KEY)
        );
    }

    @Test
    void rejectsNullUploadResponse() throws IOException {
        when(uploader.upload(eq(new byte[]{1}), anyMap())).thenReturn(null);

        assertThrows(ImageStorageException.class, () ->
                storageService.upload(new byte[]{1}, STORAGE_KEY)
        );
    }

    @Test
    void wrapsUploadFailure() throws IOException {
        IOException failure = new IOException("Storage unavailable");
        when(uploader.upload(eq(new byte[]{1}), anyMap()))
                .thenThrow(failure);

        ImageStorageException exception = assertThrows(
                ImageStorageException.class,
                () -> storageService.upload(new byte[]{1}, STORAGE_KEY)
        );

        assertSame(failure, exception.getCause());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ok", "not found"})
    void acceptsDeletionOrAlreadyMissingFile(String result) throws IOException {
        when(uploader.destroy(eq(STORAGE_KEY), anyMap()))
                .thenReturn(Map.of("result", result));

        storageService.delete(STORAGE_KEY);

        verify(uploader).destroy(eq(STORAGE_KEY), argThat(options ->
                "image".equals(options.get("resource_type"))
                        && Boolean.TRUE.equals(options.get("invalidate"))
        ));
    }

    @Test
    void rejectsUnconfirmedDeletion() throws IOException {
        when(uploader.destroy(eq(STORAGE_KEY), anyMap()))
                .thenReturn(Map.of("result", "unexpected"));

        assertThrows(ImageStorageException.class, () ->
                storageService.delete(STORAGE_KEY)
        );
    }

    @Test
    void wrapsDeletionFailure() throws IOException {
        IOException failure = new IOException("Storage unavailable");
        when(uploader.destroy(eq(STORAGE_KEY), anyMap()))
                .thenThrow(failure);

        ImageStorageException exception = assertThrows(
                ImageStorageException.class,
                () -> storageService.delete(STORAGE_KEY)
        );

        assertSame(failure, exception.getCause());
    }
}