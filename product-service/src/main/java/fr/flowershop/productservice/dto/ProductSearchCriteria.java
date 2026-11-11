package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

// Regroupe les critères utilisés par le service et le repository de recherche.
public record ProductSearchCriteria(
        @Size(max = 100) String search,

        UUID categoryId,

        @Pattern(regexp = "[A-Za-z0-9_-]{2,50}") String sku,

        @NotNull
        @Size(max = 10)
        List<@NotNull @Valid ProductAttributeFilter> attributes,

        @NotNull ProductSort sort,

        @Min(0) int page,

        @Min(1) @Max(100) int size,

        @DecimalMin("0.00")
        @Digits(integer = 12, fraction = 2)
        BigDecimal minPrice,

        @DecimalMin("0.00")
        @Digits(integer = 12, fraction = 2)
        BigDecimal maxPrice,

        boolean inStock
) {

        @AssertTrue(message = "Minimum price must not exceed maximum price")
        public boolean isPriceRangeValid() {
                return minPrice == null || maxPrice == null || minPrice.compareTo(maxPrice) <= 0;
        }
}