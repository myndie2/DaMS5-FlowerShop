package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.controllers.ProductImageController;
import fr.flowershop.productservice.configuration.SecurityConfig;
import fr.flowershop.productservice.dto.ProductImageResponse;
import fr.flowershop.productservice.services.ProductImageService;
import fr.flowershop.productservice.exceptions.ImageStorageException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductImageController.class)
@Import(SecurityConfig.class)
@Tag("integration")
class ProductImageControllerIntegrationTest {

    private static final UUID VARIANT_ID = UUID.randomUUID();
    private static final UUID IMAGE_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductImageService imageService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void allowsAnonymousReading() throws Exception {
        ProductImageResponse image = new ProductImageResponse(
                IMAGE_ID,
                VARIANT_ID,
                "https://images.example.test/photo.jpg",
                0,
                "image/jpeg",
                1024L,
                Instant.parse("2026-11-15T10:00:00Z")
        );

        when(imageService.findByVariantId(VARIANT_ID, false))
                .thenReturn(Optional.of(List.of(image)));

        mockMvc.perform(get("/variants/{variantId}/images", VARIANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageId").value(IMAGE_ID.toString()))
                .andExpect(jsonPath("$[0].position").value(0))
                .andExpect(jsonPath("$[0].storageKey").doesNotExist());
    }

    @Test
    void returnsNotFoundForMissingOrHiddenVariant() throws Exception {
        when(imageService.findByVariantId(VARIANT_ID, false))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/variants/{variantId}/images", VARIANT_ID))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsAnonymousReordering() throws Exception {
        mockMvc.perform(put("/variants/{variantId}/images/order", VARIANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsReorderingByUser() throws Exception {
        mockMvc.perform(put("/variants/{variantId}/images/order", VARIANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void allowsAdminReordering() throws Exception {
        when(imageService.reorder(VARIANT_ID, List.of(IMAGE_ID)))
                .thenReturn(true);

        mockMvc.perform(put("/variants/{variantId}/images/order", VARIANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody()))
                .andExpect(status().isNoContent());

        verify(imageService).reorder(VARIANT_ID, List.of(IMAGE_ID));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsNotFoundWhenReorderingUnknownVariant() throws Exception {
        when(imageService.reorder(VARIANT_ID, List.of(IMAGE_ID)))
                .thenReturn(false);

        mockMvc.perform(put("/variants/{variantId}/images/order", VARIANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody()))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsMissingImageIdentifiers() throws Exception {
        mockMvc.perform(put("/variants/{variantId}/images/order", VARIANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":null}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsBadRequestForInvalidOrder() throws Exception {
        when(imageService.reorder(VARIANT_ID, List.of(IMAGE_ID)))
                .thenThrow(new IllegalArgumentException("Invalid image order"));

        mockMvc.perform(put("/variants/{variantId}/images/order", VARIANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid image order"));
    }

    private String orderBody() {
        return "{\"imageIds\":[\"" + IMAGE_ID + "\"]}";
    }

    @Test
    void rejectsAnonymousUpload() throws Exception {
        mockMvc.perform(multipart(
                        "/variants/{variantId}/images", VARIANT_ID
                ).file(jpeg()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsUploadByUser() throws Exception {
        mockMvc.perform(multipart(
                        "/variants/{variantId}/images", VARIANT_ID
                ).file(jpeg()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void allowsAdminUpload() throws Exception {
        ProductImageResponse response = new ProductImageResponse(
                IMAGE_ID,
                VARIANT_ID,
                "https://images.example.test/photo.jpg",
                0,
                "image/jpeg",
                4L,
                Instant.parse("2026-11-15T10:00:00Z")
        );

        when(imageService.upload(eq(VARIANT_ID), any(MultipartFile.class)))
                .thenReturn(Optional.of(response));

        mockMvc.perform(multipart(
                        "/variants/{variantId}/images", VARIANT_ID
                ).file(jpeg()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageId").value(IMAGE_ID.toString()))
                .andExpect(jsonPath("$.position").value(0))
                .andExpect(jsonPath("$.storageKey").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsNotFoundWhenUploadingToUnknownVariant() throws Exception {
        when(imageService.upload(eq(VARIANT_ID), any(MultipartFile.class)))
                .thenReturn(Optional.empty());

        mockMvc.perform(multipart(
                        "/variants/{variantId}/images", VARIANT_ID
                ).file(jpeg()))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsServiceUnavailableForStorageFailure() throws Exception {
        when(imageService.upload(eq(VARIANT_ID), any(MultipartFile.class)))
                .thenThrow(new ImageStorageException("Internal provider error"));

        mockMvc.perform(multipart(
                        "/variants/{variantId}/images", VARIANT_ID
                ).file(jpeg()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error")
                        .value("Image storage is unavailable"));
    }

    @Test
    void rejectsAnonymousDeletion() throws Exception {
        mockMvc.perform(delete(
                        "/variants/{variantId}/images/{imageId}",
                        VARIANT_ID,
                        IMAGE_ID
                ))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsDeletionByUser() throws Exception {
        mockMvc.perform(delete(
                        "/variants/{variantId}/images/{imageId}",
                        VARIANT_ID,
                        IMAGE_ID
                ))
                .andExpect(status().isForbidden());

        verifyNoInteractions(imageService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void allowsAdminDeletion() throws Exception {
        when(imageService.delete(VARIANT_ID, IMAGE_ID)).thenReturn(true);

        mockMvc.perform(delete(
                        "/variants/{variantId}/images/{imageId}",
                        VARIANT_ID,
                        IMAGE_ID
                ))
                .andExpect(status().isNoContent());

        verify(imageService).delete(VARIANT_ID, IMAGE_ID);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsNotFoundWhenDeletingUnknownImage() throws Exception {
        when(imageService.delete(VARIANT_ID, IMAGE_ID)).thenReturn(false);

        mockMvc.perform(delete(
                        "/variants/{variantId}/images/{imageId}",
                        VARIANT_ID,
                        IMAGE_ID
                ))
                .andExpect(status().isNotFound());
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