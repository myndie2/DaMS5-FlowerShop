package fr.flowershop.productservice.integration.services;

import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.VatService;
import fr.flowershop.productservice.services.VariantService;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.services.AttributeService;
import fr.flowershop.productservice.dto.AttributeCreatedResponse;
import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.dto.ProductCreatedResponse;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.VariantAttributeResponse;
import fr.flowershop.productservice.dto.VariantAttributeValueRequest;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantCreatedResponse;
import fr.flowershop.productservice.dto.VariantDetailResponse;
import fr.flowershop.productservice.dto.VariantRequest;
import fr.flowershop.productservice.dto.VariantUpdateRequest;
import fr.flowershop.productservice.dto.VariantResponse;
import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VariantServiceIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID SPANISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000003");
    private static final UUID ITALIAN_ID = UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private VariantService variantService;

    @Autowired
    private VariantRepository variantRepository;

    @Autowired
    private ProductService productService;

    @Autowired
    private AttributeService attributeService;

    @Autowired
    private VatService vatService;

    @Autowired
    private EntityManager entityManager;

    private UUID productId;
    private UUID colorAttributeId;
    private UUID sizeAttributeId;

    @BeforeEach
    void setUp() {
        Vat vat = vatService.create(new VatRequest("Normal 20%", new BigDecimal("20.00"), "FR"));

        ProductCreatedResponse product = productService.create(new ProductRequest(
                vat.getVatId(),
                List.of(),
                List.of(
                        new ProductTranslationRequest(FRENCH_ID, "Rose", "Rose fraîche"),
                        new ProductTranslationRequest(ENGLISH_ID, "Rose", "Fresh rose"),
                        new ProductTranslationRequest(SPANISH_ID, "Rosa", "Rosa fresca"),
                        new ProductTranslationRequest(ITALIAN_ID, "Rosa", "Rosa fresca")
                )
        ));
        productId = product.productId();
        productService.setActive(productId, true);

        AttributeCreatedResponse colorAttr = attributeService.create(new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(ITALIAN_ID, "Colore")
        )));
        colorAttributeId = colorAttr.attributeId();

        AttributeCreatedResponse sizeAttr = attributeService.create(new AttributeRequest("SIZE", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Taille"),
                new AttributeTranslationRequest(ENGLISH_ID, "Size"),
                new AttributeTranslationRequest(SPANISH_ID, "Talla"),
                new AttributeTranslationRequest(ITALIAN_ID, "Taglia")
        )));
        sizeAttributeId = sizeAttr.attributeId();
    }

    @Test
    void createsInactiveVariantSuccessfully() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-RED-50")).orElseThrow();
        assertNotNull(created.variantId());

        assertTrue(variantService.findById(created.variantId(), false).isEmpty());
        Optional<VariantResponse> found = variantService.findById(created.variantId(), true);
        assertTrue(found.isPresent());
        assertEquals("ROSE-RED-50", found.get().sku());
        assertEquals(productId, found.get().productId());
        assertFalse(found.get().active());
    }

    @Test
    void rejectsCreationWithUnknownProduct() {
        assertTrue(variantService.create(UUID.randomUUID(), new VariantRequest("SKU-UNKNOWN-PROD")).isEmpty());
    }

    @Test
    void rejectsCreationWithDeletedProduct() {
        productService.delete(productId);

        assertTrue(variantService.create(productId, new VariantRequest("SKU-DELETED-PROD")).isEmpty());
    }

    @Test
    void rejectsCreationWithDuplicateSku() {
        variantService.create(productId, new VariantRequest("DUPLICATE-SKU")).orElseThrow();

        assertThrows(IllegalArgumentException.class, () ->
                variantService.create(productId, new VariantRequest("DUPLICATE-SKU"))
        );
    }

    @Test
    void hidesInactiveVariantUnlessIncluded() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-INACTIVE")).orElseThrow();
        setVariantActive(created.variantId(), false);

        assertFalse(variantService.findById(created.variantId(), false).isPresent());
        assertTrue(variantService.findById(created.variantId(), true).isPresent());

        Optional<List<VariantResponse>> listWithoutInactive = variantService.findAllByProductId(productId, false);
        assertTrue(listWithoutInactive.isPresent());
        assertEquals(0, listWithoutInactive.get().size());

        Optional<List<VariantResponse>> listWithInactive = variantService.findAllByProductId(productId, true);
        assertTrue(listWithInactive.isPresent());
        assertEquals(1, listWithInactive.get().size());
    }

    @Test
    void hidesVariantsOfInactiveProductUnlessIncluded() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-PROD-INACTIVE")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));
        productService.setActive(productId, false);

        assertFalse(variantService.findById(created.variantId(), false).isPresent());
        assertTrue(variantService.findById(created.variantId(), true).isPresent());

        assertFalse(variantService.findAllByProductId(productId, false).isPresent());
        assertTrue(variantService.findAllByProductId(productId, true).isPresent());
    }

    @Test
    void updatesSkuSuccessfully() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-OLD")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        assertTrue(variantService.update(created.variantId(), new VariantUpdateRequest("SKU-NEW", null, version(created.variantId()))));

        VariantResponse updated = variantService.findById(created.variantId(), false).orElseThrow();
        assertEquals("SKU-NEW", updated.sku());
    }

    @Test
    void rejectsSkuUpdateToExistingSku() {
        variantService.create(productId, new VariantRequest("SKU-FIRST")).orElseThrow();
        VariantCreatedResponse second = variantService.create(productId, new VariantRequest("SKU-SECOND")).orElseThrow();

        assertThrows(IllegalArgumentException.class, () ->
                variantService.update(second.variantId(), new VariantUpdateRequest("SKU-FIRST", null, version(second.variantId())))
        );
    }

    @Test
    void deletesVariantLogically() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-TO-DELETE")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        assertTrue(deleteStoredVariant(created.variantId()));
        assertFalse(variantService.findById(created.variantId(), true).isPresent());

        Variant stored = variantRepository.findById(created.variantId()).orElseThrow();
        assertFalse(stored.isActive());
        assertNotNull(stored.getDeletedAt());
    }

    @Test
    void deletesAllNonDeletedVariantsWhenProductIsDeleted() {
        VariantCreatedResponse v1 = variantService.create(productId, new VariantRequest("V-ACTIVE-1")).orElseThrow();
        assertTrue(setVariantActive(v1.variantId(), true));
        VariantCreatedResponse v2 = variantService.create(productId, new VariantRequest("V-INACTIVE")).orElseThrow();
        VariantCreatedResponse v3 = variantService.create(productId, new VariantRequest("V-ALREADY-DELETED")).orElseThrow();

        setVariantActive(v2.variantId(), false);

        // v3 est déjà supprimée
        Instant oldDeletedAt = Instant.now().minusSeconds(3600);
        Variant v3Entity = variantRepository.findById(v3.variantId()).orElseThrow();
        v3Entity.setActive(false);
        v3Entity.setDeletedAt(oldDeletedAt);
        variantRepository.save(v3Entity);

        productService.delete(productId);

        Variant v1Stored = variantRepository.findById(v1.variantId()).orElseThrow();
        assertFalse(v1Stored.isActive());
        assertNotNull(v1Stored.getDeletedAt());

        Variant v2Stored = variantRepository.findById(v2.variantId()).orElseThrow();
        assertFalse(v2Stored.isActive());
        assertNotNull(v2Stored.getDeletedAt());

        Variant v3Stored = variantRepository.findById(v3.variantId()).orElseThrow();
        assertFalse(v3Stored.isActive());
        assertEquals(oldDeletedAt, v3Stored.getDeletedAt());
    }

    @Test
    void rejectsReactivatingVariantAfterProductDeletion() {
        VariantCreatedResponse created = variantService.create(
                productId,
                new VariantRequest("V-PARENT-DELETED")
        ).orElseThrow();

        productService.delete(productId);

        assertFalse(setVariantActive(created.variantId(), true));

        Variant stored = variantRepository.findById(created.variantId()).orElseThrow();
        assertFalse(stored.isActive());
        assertNotNull(stored.getDeletedAt());
    }

    @Test
    void rejectsUpdatingVariantAfterProductDeletion() {
        VariantCreatedResponse created = variantService.create(
                productId,
                new VariantRequest("V-BEFORE-DELETE")
        ).orElseThrow();

        productService.delete(productId);

        assertFalse(variantService.update(created.variantId(), new VariantUpdateRequest("V-AFTER-DELETE", null, version(created.variantId()))));

        Variant stored = variantRepository.findById(created.variantId()).orElseThrow();
        assertEquals("V-BEFORE-DELETE", stored.getSku());
        assertNotNull(stored.getDeletedAt());
    }

    @Test
    void managesVariantAttributesSuccessfully() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-ATTR")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(sizeAttributeId, "50 cm")
        ));

        assertTrue(variantService.updateAttributes(created.variantId(), request));

        List<VariantAttributeResponse> frAttrs =
                variantService.findAttributesByVariantId(created.variantId(), "fr", false).orElseThrow();
        assertEquals(2, frAttrs.size());
        assertEquals("Couleur", frAttrs.get(0).name());
        assertEquals("Rouge", frAttrs.get(0).value());
        assertEquals("Taille", frAttrs.get(1).name());
        assertEquals("50 cm", frAttrs.get(1).value());

        List<VariantAttributeResponse> enAttrs =
                variantService.findAttributesByVariantId(created.variantId(), "en", false).orElseThrow();
        assertEquals("Color", enAttrs.get(0).name());
        assertEquals("Size", enAttrs.get(1).name());
    }

    @Test
    void updatesAttributesDifferentially() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("DIFF-TEST")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        // Initial : COLOR="Rouge", SIZE="50 cm"
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(sizeAttributeId, "50 cm")
        )));

        // Différentiel : COLOR="Rouge" (inchangé), SIZE="60 cm" (valeur modifiée)
        assertTrue(variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(sizeAttributeId, "60 cm")
        ))));

        List<VariantAttributeResponse> attrs =
                variantService.findAttributesByVariantId(created.variantId(), "fr", false).orElseThrow();
        assertEquals(2, attrs.size());
        assertEquals("Rouge", attrs.get(0).value());
        assertEquals("60 cm", attrs.get(1).value());

        // Suppression d'un attribut par omission dans la requête
        assertTrue(variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        ))));

        List<VariantAttributeResponse> afterRemoval =
                variantService.findAttributesByVariantId(created.variantId(), "fr", false).orElseThrow();
        assertEquals(1, afterRemoval.size());
        assertEquals("COLOR", afterRemoval.get(0).code());
    }

    @Test
    void hidesAttributesOfInactiveVariantUnlessIncluded() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("INACT-ATTR-VIS")).orElseThrow();
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));

        setVariantActive(created.variantId(), false);

        assertFalse(variantService.findAttributesByVariantId(created.variantId(), "fr", false).isPresent());
        assertTrue(variantService.findAttributesByVariantId(created.variantId(), "fr", true).isPresent());
    }

    @Test
    void hidesAttributesOfInactiveProductUnlessIncluded() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("PROD-INACT-ATTR")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));

        productService.setActive(productId, false);

        assertFalse(variantService.findAttributesByVariantId(created.variantId(), "fr", false).isPresent());
        assertTrue(variantService.findAttributesByVariantId(created.variantId(), "fr", true).isPresent());
    }

    @Test
    void rejectsDuplicateAttributeInUpdateRequest() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-DUP-ATTR")).orElseThrow();

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(colorAttributeId, "Bleu")
        ));

        assertThrows(IllegalArgumentException.class, () ->
                variantService.updateAttributes(created.variantId(), request)
        );
    }

    @Test
    void rejectsAssigningInactiveAttribute() {
        attributeService.setActive(colorAttributeId, false);
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-INACT-ATTR")).orElseThrow();

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        ));

        assertThrows(IllegalArgumentException.class, () ->
                variantService.updateAttributes(created.variantId(), request)
        );
    }

    @Test
    void rejectsDeactivatingAttributeUsedByActiveVariants() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-USE-ATTR")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));

        assertThrows(IllegalArgumentException.class, () ->
                attributeService.setActive(colorAttributeId, false)
        );

        assertThrows(IllegalArgumentException.class, () ->
                attributeService.delete(colorAttributeId)
        );
    }

    @Test
    void reactivatesVariantWithActiveAttributes() {
        VariantCreatedResponse created = variantService.create(
                productId,
                new VariantRequest("REACT-VALID")
        ).orElseThrow();
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));
        setVariantActive(created.variantId(), false);

        assertTrue(setVariantActive(created.variantId(), true));
        assertTrue(variantRepository.findById(created.variantId()).orElseThrow().isActive());
    }

    @Test
    void rejectsReactivationWithInactiveAttribute() {
        VariantCreatedResponse created = variantService.create(
                productId,
                new VariantRequest("REACT-INACTIVE")
        ).orElseThrow();
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));
        setVariantActive(created.variantId(), false);
        attributeService.setActive(colorAttributeId, false);

        assertThrows(IllegalArgumentException.class, () ->
                setVariantActive(created.variantId(), true)
        );
        assertFalse(variantRepository.findById(created.variantId()).orElseThrow().isActive());
    }

    @Test
    void rejectsReactivationWithDeletedAttribute() {
        VariantCreatedResponse created = variantService.create(
                productId,
                new VariantRequest("REACT-DELETED")
        ).orElseThrow();
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));
        setVariantActive(created.variantId(), false);
        attributeService.delete(colorAttributeId);

        assertThrows(IllegalArgumentException.class, () ->
                setVariantActive(created.variantId(), true)
        );
        assertFalse(variantRepository.findById(created.variantId()).orElseThrow().isActive());
    }

    @Test
    void removesSpecificAttributeFromVariant() {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-REMOVE-ATTR")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));
        variantService.updateAttributes(created.variantId(), attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(sizeAttributeId, "50 cm")
        )));

        assertTrue(variantService.removeAttribute(created.variantId(), colorAttributeId));

        List<VariantAttributeResponse> attrs =
                variantService.findAttributesByVariantId(created.variantId(), "fr", false).orElseThrow();
        assertEquals(1, attrs.size());
        assertEquals("SIZE", attrs.get(0).code());
    }

    @Test
    void findsAllVariantsWithAttributesWithoutNPlusOne() {
        VariantCreatedResponse v1 = variantService.create(productId, new VariantRequest("ROSE-RED-50")).orElseThrow();
        assertTrue(setVariantActive(v1.variantId(), true));
        variantService.updateAttributes(v1.variantId(), attributes(v1.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(sizeAttributeId, "50 cm")
        )));

        VariantCreatedResponse v2 = variantService.create(productId, new VariantRequest("ROSE-WHITE-40")).orElseThrow();
        assertTrue(setVariantActive(v2.variantId(), true));
        variantService.updateAttributes(v2.variantId(), attributes(v2.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Blanc")
        )));

        entityManager.flush();
        entityManager.clear();
        var statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean previous = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        long before = statistics.getPrepareStatementCount();
        List<VariantDetailResponse> matrix;
        try {
            matrix = variantService.findAllWithAttributesByProductId(productId, "fr", false).orElseThrow();
            assertEquals(6, statistics.getPrepareStatementCount() - before);
        } finally {
            statistics.setStatisticsEnabled(previous);
        }

        assertEquals(2, matrix.size());
        assertEquals("ROSE-RED-50", matrix.get(0).sku());
        assertEquals(2, matrix.get(0).attributes().size());
        assertEquals("ROSE-WHITE-40", matrix.get(1).sku());
        assertEquals(1, matrix.get(1).attributes().size());
    }

    private long version(UUID variantId) {
        return variantService.findById(variantId, true).map(value -> value.version()).orElse(0L);
    }

    private VariantAttributesUpdateRequest attributes(UUID variantId, List<VariantAttributeValueRequest> values) {
        return new VariantAttributesUpdateRequest(values, version(variantId));
    }
    private boolean deleteStoredVariant(UUID variantId) {
        return variantService.delete(variantId, version(variantId));
    }

    private boolean setVariantActive(UUID variantId, boolean active) {
        return variantService.setActive(variantId, active, version(variantId));
    }
}
