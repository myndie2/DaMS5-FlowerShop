package fr.flowershop.productservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.services.AttributeService;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.services.VariantService;
import fr.flowershop.productservice.services.VatService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVariantNotFoundException;
import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.services.VariantStockService;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@Tag("integration")
class ProductMethodSecurityIntegrationTest extends PostgresTestSupport {

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private AttributeService attributeService;

    @Autowired
    private VariantService variantService;

    @Autowired
    private VatService vatService;

    @Autowired
    private VariantPriceService variantPriceService;

    @Autowired
    private VariantStockService variantStockService;

    @Test
    @WithAnonymousUser
    void allowsPublicReadsWithoutInactiveData() {
        UUID unknownId = UUID.randomUUID();

        assertTrue(productService.findById(unknownId, "fr", false).isEmpty());
        assertTrue(categoryService.findById(unknownId, "fr", false).isEmpty());
        assertTrue(attributeService.findById(unknownId, "fr", false).isEmpty());
        assertTrue(variantService.findById(unknownId, false).isEmpty());
    }

    @Test
    @WithMockUser(roles = "USER")
    void refusesInactiveDataToRegularUser() {
        UUID unknownId = UUID.randomUUID();

        assertThrows(AccessDeniedException.class,
                () -> productService.findById(unknownId, "fr", true));

        assertThrows(AccessDeniedException.class,
                () -> categoryService.findById(unknownId, "fr", true));

        assertThrows(AccessDeniedException.class,
                () -> attributeService.findById(unknownId, "fr", true));

        assertThrows(AccessDeniedException.class,
                () -> variantService.findById(unknownId, true));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void allowsAdminReadsIncludingInactiveData() {
        UUID unknownId = UUID.randomUUID();

        // L'appel est autorisé ; l'identifiant inconnu reste absent.
        assertTrue(productService.findById(unknownId, "fr", true).isEmpty());
        assertTrue(categoryService.findById(unknownId, "fr", true).isEmpty());
        assertTrue(attributeService.findById(unknownId, "fr", true).isEmpty());
        assertTrue(variantService.findById(unknownId, true).isEmpty());
    }

    @Test
    void refusesManagementWithoutAuthentication() {
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> vatService.findAll());
    }

    @Test
    @WithMockUser(roles = "USER")
    void refusesManagementToRegularUser() {
        UUID unknownId = UUID.randomUUID();

        assertThrows(AccessDeniedException.class,
                () -> productService.setActive(unknownId, true));

        assertThrows(AccessDeniedException.class,
                () -> categoryService.setActive(unknownId, true));

        assertThrows(AccessDeniedException.class,
                () -> attributeService.setActive(unknownId, true));

        assertThrows(AccessDeniedException.class,
                () -> variantService.setActive(unknownId, true, 0L));

        assertThrows(AccessDeniedException.class,
                () -> vatService.create(validVat()));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void allowsAdminVatCreation() {
        Vat created = vatService.create(validVat());

        assertTrue(vatService.findById(created.getVatId()).isPresent());
        assertEquals(0, new BigDecimal("5.50").compareTo(created.getRate()));
    }

    @Test
    @WithMockUser(authorities = "SCOPE_product-service:read")
    void allowsTechnicalScopeOnPriceAndStockReads() {
        assertPriceAndStockReadsReachBusinessLogic();
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void preservesAdminAccessToPriceAndStockReads() {
        assertPriceAndStockReadsReachBusinessLogic();
    }

    @Test
    @WithMockUser(authorities = "SCOPE_product-service:read")
    void refusesPriceAndStockWritesWithReadScopeOnly() {
        UUID variantId = UUID.randomUUID();
        BigDecimal amount = new BigDecimal("12.50");

        assertThrows(AccessDeniedException.class,
                () -> variantPriceService.initialize(variantId, amount));

        assertThrows(AccessDeniedException.class,
                () -> variantPriceService.update(variantId, amount, 0L));

        assertThrows(AccessDeniedException.class,
                () -> variantStockService.initialize(variantId, 10));

        assertThrows(AccessDeniedException.class,
                () -> variantStockService.update(variantId, 10, 0L));
    }

    @Test
    @WithMockUser(roles = "USER")
    void refusesPriceAndStockReadsWithoutRequiredAuthority() {
        UUID unknownId = UUID.randomUUID();

        assertThrows(AccessDeniedException.class,
                () -> variantPriceService.findResultByVariantId(unknownId));

        assertThrows(AccessDeniedException.class,
                () -> variantPriceService.findAllByProductId(unknownId));

        assertThrows(AccessDeniedException.class,
                () -> variantStockService.findByVariantId(unknownId));

        assertThrows(AccessDeniedException.class,
                () -> variantStockService.findResultByVariantId(unknownId));

        assertThrows(AccessDeniedException.class,
                () -> variantStockService.findAllByProductId(unknownId));
    }

    private void assertPriceAndStockReadsReachBusinessLogic() {
        UUID unknownId = UUID.randomUUID();

        // Un identifiant absent provoque une erreur métier :
        assertThrows(VariantPriceVariantNotFoundException.class,
                () -> variantPriceService.findResultByVariantId(unknownId));

        assertThrows(VariantPriceProductNotFoundException.class,
                () -> variantPriceService.findAllByProductId(unknownId));

        assertThrows(VariantNotFoundException.class,
                () -> variantStockService.findByVariantId(unknownId));

        assertThrows(VariantNotFoundException.class,
                () -> variantStockService.findResultByVariantId(unknownId));

        assertThrows(ProductNotFoundException.class,
                () -> variantStockService.findAllByProductId(unknownId));
    }

    private VatRequest validVat() {
        return new VatRequest(
                "TVA réduite",
                new BigDecimal("5.50"),
                "FR"
        );
    }
}