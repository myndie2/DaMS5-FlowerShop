package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.ProductPageResponse;
import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.dto.ProductSort;
import fr.flowershop.productservice.services.LanguageService;
import fr.flowershop.productservice.services.ProductService;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
public class AdminProductController {
    private final ProductService productService;
    private final LanguageService languageService;

    public AdminProductController(ProductService productService, LanguageService languageService) {
        this.productService = productService;
        this.languageService = languageService;
    }

    @GetMapping("/admin/products")
    @PreAuthorize("hasRole('ADMIN')")
    public ProductPageResponse search(
            @RequestHeader(name = "Accept-Language", defaultValue = "fr") String acceptLanguage,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String sku,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "NAME_ASC") ProductSort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        String language = Locale.lookupTag(Locale.LanguageRange.parse(acceptLanguage),
                languageService.findAll().stream().map(value -> value.getCode()).toList());
        if (language == null) {
            throw new IllegalArgumentException("Unsupported language");
        }
        return productService.searchAdministrative(language, new ProductSearchCriteria(
                search, categoryId, sku, List.of(), sort, page, size, null, null, false
        ), active);
    }

    @ExceptionHandler({IllegalArgumentException.class, ConstraintViolationException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidSearch(RuntimeException exception) {
        return Map.of("error", "Invalid administrative search criteria");
    }
}
