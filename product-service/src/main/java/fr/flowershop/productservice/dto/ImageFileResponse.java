package fr.flowershop.productservice.dto;

public record ImageFileResponse(
        byte[] content,
        String contentType
) {
}