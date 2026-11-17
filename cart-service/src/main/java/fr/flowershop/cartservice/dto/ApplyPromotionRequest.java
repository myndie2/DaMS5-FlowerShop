package fr.flowershop.cartservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ApplyPromotionRequest(
        @NotBlank
        @Size(max = 50)
        String code
) {
}
