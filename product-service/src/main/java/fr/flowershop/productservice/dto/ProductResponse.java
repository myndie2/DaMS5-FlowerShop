package fr.flowershop.productservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
        UUID productId,
        UUID vatId,
        List<UUID> categoryIds,
        boolean active,
        UUID languageId,
        String name,
        String description,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long version
) {
    public ProductResponse(UUID productId, UUID vatId, List<UUID> categoryIds, boolean active,
                           UUID languageId, String name, String description) {
        this(productId, vatId, categoryIds, active, languageId, name, description, null);
    }
}
