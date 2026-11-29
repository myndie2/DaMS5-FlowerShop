package fr.flowershop.productservice.unit.dto;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.VariantRequest;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantAttributeValueRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
class VariantRequestValidationUnitTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    @Test
    void acceptsValidVariantRequest() {
        VariantRequest request = new VariantRequest("TSHIRT-BLK-M");
        Set<ConstraintViolation<VariantRequest>> violations = validator.validate(request);
        assertTrue(violations.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"AA", "A_B", "A-B-C", "ROSE_ROUGE_TIGE_LONGUE", "SKU-12345"})
    void acceptsValidSkuPatterns(String sku) {
        VariantRequest request = new VariantRequest(sku);
        Set<ConstraintViolation<VariantRequest>> violations = validator.validate(request);
        assertTrue(violations.isEmpty());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void rejectsBlankSku(String sku) {
        VariantRequest request = new VariantRequest(sku);
        Set<ConstraintViolation<VariantRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @Test
    void rejectsSkuShorterThanTwoCharacters() {
        VariantRequest request = new VariantRequest("A");
        Set<ConstraintViolation<VariantRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @Test
    void rejectsSkuLongerThanFiftyCharacters() {
        VariantRequest request = new VariantRequest("A".repeat(51));
        Set<ConstraintViolation<VariantRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"tshirt-blk-m", "SKU with spaces", "SKU@SPECIAL", "SKU#123", "SKU.DOT"})
    void rejectsInvalidSkuCharacters(String sku) {
        VariantRequest request = new VariantRequest(sku);
        Set<ConstraintViolation<VariantRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @Test
    void acceptsValidVariantAttributeValueRequest() {
        VariantAttributeValueRequest request =
                new VariantAttributeValueRequest(UUID.randomUUID(), "Rouge");
        Set<ConstraintViolation<VariantAttributeValueRequest>> violations = validator.validate(request);
        assertTrue(violations.isEmpty());
    }

    @Test
    void rejectsNullAttributeIdInVariantAttributeValueRequest() {
        VariantAttributeValueRequest request =
                new VariantAttributeValueRequest(null, "Rouge");
        Set<ConstraintViolation<VariantAttributeValueRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void rejectsBlankValueInVariantAttributeValueRequest(String value) {
        VariantAttributeValueRequest request =
                new VariantAttributeValueRequest(UUID.randomUUID(), value);
        Set<ConstraintViolation<VariantAttributeValueRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @Test
    void acceptsValidVariantAttributesUpdateRequest() {
        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(UUID.randomUUID(), "Rouge"),
                new VariantAttributeValueRequest(UUID.randomUUID(), "M")
        ), 0L);
        Set<ConstraintViolation<VariantAttributesUpdateRequest>> violations = validator.validate(request);
        assertTrue(violations.isEmpty());
    }

    @Test
    void acceptsEmptyAttributesListInUpdateRequest() {
        VariantAttributesUpdateRequest request =
                new VariantAttributesUpdateRequest(Collections.emptyList(), 0L);
        Set<ConstraintViolation<VariantAttributesUpdateRequest>> violations = validator.validate(request);
        assertTrue(violations.isEmpty());
    }

    @Test
    void rejectsNullAttributesListInUpdateRequest() {
        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(null, 0L);
        Set<ConstraintViolation<VariantAttributesUpdateRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @Test
    void rejectsNullElementInAttributesList() {
        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(
                Collections.singletonList(null)
        , 0L);
        Set<ConstraintViolation<VariantAttributesUpdateRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }

    @Test
    void cascadesValidationToInvalidAttributeValueRequest() {
        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(UUID.randomUUID(), "  ")
        ), 0L);
        Set<ConstraintViolation<VariantAttributesUpdateRequest>> violations = validator.validate(request);
        assertFalse(violations.isEmpty());
    }
}
