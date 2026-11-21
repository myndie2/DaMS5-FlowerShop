package fr.flowershop.productservice.unit.dto;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.dto.AttributeRequest;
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

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
class AttributeRequestValidationUnitTest {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");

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
    void acceptsValidAttributeRequest() {
        AttributeRequest request = new AttributeRequest(
                "COLOR",
                List.of(
                        new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                        new AttributeTranslationRequest(ENGLISH_ID, "Color")
                )
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertTrue(violations.isEmpty());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void rejectsNullOrBlankCode(String code) {
        AttributeRequest request = new AttributeRequest(
                code,
                List.of(new AttributeTranslationRequest(FRENCH_ID, "Couleur"))
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("code")));
    }

    @Test
    void rejectsTooShortCode() {
        AttributeRequest request = new AttributeRequest(
                "A",
                List.of(new AttributeTranslationRequest(FRENCH_ID, "Couleur"))
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("code")));
    }

    @Test
    void rejectsTooLongCode() {
        AttributeRequest request = new AttributeRequest(
                "A".repeat(51),
                List.of(new AttributeTranslationRequest(FRENCH_ID, "Couleur"))
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("code")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"color", "Color", "cOLOR"})
    void rejectsLowercaseCode(String code) {
        AttributeRequest request = new AttributeRequest(
                code,
                List.of(new AttributeTranslationRequest(FRENCH_ID, "Couleur"))
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("code")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COLOR-RED", "COLOR RED", "COLOR@1", "COLOR.DEF", "COLOR/1"})
    void rejectsForbiddenCharactersInCode(String code) {
        AttributeRequest request = new AttributeRequest(
                code,
                List.of(new AttributeTranslationRequest(FRENCH_ID, "Couleur"))
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("code")));
    }

    @Test
    void rejectsEmptyTranslationsList() {
        AttributeRequest request = new AttributeRequest("COLOR", List.of());

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("translations")));
    }

    @Test
    void rejectsNullTranslationsList() {
        AttributeRequest request = new AttributeRequest("COLOR", null);

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("translations")));
    }

    @Test
    void rejectsNullElementInTranslationsList() {
        AttributeRequest request = new AttributeRequest(
                "COLOR",
                Arrays.asList(new AttributeTranslationRequest(FRENCH_ID, "Couleur"), null)
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().startsWith("translations[1]")));
    }

    @Test
    void rejectsNullLanguageIdInTranslation() {
        AttributeTranslationRequest translation = new AttributeTranslationRequest(null, "Couleur");

        Set<ConstraintViolation<AttributeTranslationRequest>> violations = validator.validate(translation);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("languageId")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void rejectsNullOrBlankNameInTranslation(String name) {
        AttributeTranslationRequest translation = new AttributeTranslationRequest(FRENCH_ID, name);

        Set<ConstraintViolation<AttributeTranslationRequest>> violations = validator.validate(translation);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("name")));
    }

    @Test
    void rejectsTooLongNameInTranslation() {
        AttributeTranslationRequest translation = new AttributeTranslationRequest(FRENCH_ID, "A".repeat(101));

        Set<ConstraintViolation<AttributeTranslationRequest>> violations = validator.validate(translation);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("name")));
    }

    @Test
    void rejectsInvalidTranslationInCascade() {
        AttributeRequest request = new AttributeRequest(
                "COLOR",
                List.of(
                        new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                        new AttributeTranslationRequest(ENGLISH_ID, "")
                )
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().startsWith("translations[1].name")));
    }

    @Test
    void rejectsDuplicateLanguageIdInTranslations() {
        AttributeRequest request = new AttributeRequest(
                "COLOR",
                List.of(
                        new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                        new AttributeTranslationRequest(FRENCH_ID, "Autre nom")
                )
        );

        Set<ConstraintViolation<AttributeRequest>> violations = validator.validate(request);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getMessage().contains("A language cannot appear more than once")));
    }
}
