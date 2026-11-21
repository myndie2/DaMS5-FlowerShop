package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.AttributeService;
import fr.flowershop.productservice.dto.AttributeCreatedResponse;
import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeResponse;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.models.Attribute;
import fr.flowershop.productservice.models.AttributeTranslation;
import fr.flowershop.productservice.models.AttributeTranslationId;
import fr.flowershop.productservice.repositories.AttributeRepository;
import fr.flowershop.productservice.repositories.AttributeTranslationRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class AttributeServiceIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID SPANISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000003");
    private static final UUID ITALIAN_ID = UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private AttributeService attributeService;

    @Autowired
    private AttributeRepository attributeRepository;

    @Autowired
    private AttributeTranslationRepository translationRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void createsActiveAttributeWithAllTranslations() {
        AttributeCreatedResponse response = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        entityManager.flush();
        entityManager.clear();

        Attribute attribute = attributeRepository.findById(
                response.attributeId()
        ).orElseThrow();

        assertTrue(attribute.isActive());
        assertEquals("COLOR", attribute.getCode());

        assertEquals(4, translationRepository.findAllByIdAttributeId(response.attributeId()).size());

        assertTranslation(response.attributeId(), FRENCH_ID, "Couleur");
        assertTranslation(response.attributeId(), ENGLISH_ID, "Color");
        assertTranslation(response.attributeId(), SPANISH_ID, "Color");
        assertTranslation(response.attributeId(), ITALIAN_ID, "Colore");
    }

    @Test
    void rejectsDuplicateCodeOnCreation() {
        attributeService.create(new AttributeRequest("COLOR", validTranslations()));

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.create(new AttributeRequest("COLOR", validTranslations()))
        );
    }

    @Test
    void rejectsDuplicateCodeEvenIfPreviousAttributeIsLogicallyDeleted() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        attributeService.delete(created.attributeId());

        entityManager.flush();
        entityManager.clear();

        // Le code reste réservé même après suppression logique.
        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.create(new AttributeRequest("COLOR", validTranslations()))
        );
    }

    @Test
    void rejectsMissingTranslationOnCreation() {
        AttributeRequest request = new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color")
        ));

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.create(request)
        );
    }

    @Test
    void rejectsDuplicateLanguageOnCreation() {
        AttributeRequest request = new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(FRENCH_ID, "Autre nom")
        ));

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.create(request)
        );
    }

    @Test
    void rejectsUnknownLanguageOnCreation() {
        AttributeRequest request = new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(UUID.randomUUID(), "Colore")
        ));

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.create(request)
        );
    }

    @Test
    void returnsAttributeInRequestedLanguage() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        AttributeResponse response = attributeService.findById(
                created.attributeId(), "it", false
        ).orElseThrow();

        assertEquals(created.attributeId(), response.attributeId());
        assertEquals("COLOR", response.code());
        assertTrue(response.active());
        assertEquals(ITALIAN_ID, response.languageId());
        assertEquals("Colore", response.name());
    }

    @Test
    void returnsEmptyForUnknownAttribute() {
        assertTrue(attributeService.findById(
                UUID.randomUUID(), "fr", false
        ).isEmpty());
    }

    @Test
    void rejectsUnsupportedLanguageWhenRetrieving() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.findById(
                        created.attributeId(), "zz", false
                )
        );
    }

    @Test
    void hidesInactiveAttributeUnlessExplicitlyIncluded() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        Attribute attribute = attributeRepository.findById(
                created.attributeId()
        ).orElseThrow();

        attribute.setActive(false);

        entityManager.flush();
        entityManager.clear();

        assertTrue(attributeService.findById(
                created.attributeId(), "fr", false
        ).isEmpty());

        AttributeResponse response = attributeService.findById(
                created.attributeId(), "fr", true
        ).orElseThrow();

        assertFalse(response.active());
        assertEquals("Couleur", response.name());
    }

    @Test
    void listsAttributesInRequestedLanguage() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        List<AttributeResponse> responses = attributeService.findAll("es", false);

        assertEquals(1, responses.size());

        AttributeResponse response = responses.get(0);

        assertEquals(created.attributeId(), response.attributeId());
        assertEquals("COLOR", response.code());
        assertTrue(response.active());
        assertEquals(SPANISH_ID, response.languageId());
        assertEquals("Color", response.name());
    }

    @Test
    void listsInactiveAttributesOnlyWhenRequested() {
        AttributeCreatedResponse active = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        AttributeCreatedResponse inactive = attributeService.create(
                new AttributeRequest("SIZE", validTranslations())
        );

        Attribute attribute = attributeRepository.findById(
                inactive.attributeId()
        ).orElseThrow();

        attribute.setActive(false);

        entityManager.flush();
        entityManager.clear();

        List<AttributeResponse> storefront = attributeService.findAll("fr", false);

        assertEquals(1, storefront.size());
        assertEquals(active.attributeId(), storefront.get(0).attributeId());

        List<AttributeResponse> management = attributeService.findAll("fr", true);

        assertEquals(2, management.size());

        AttributeResponse inactiveResponse = findResponse(
                management, inactive.attributeId()
        );

        assertFalse(inactiveResponse.active());
        assertEquals("Couleur", inactiveResponse.name());
    }

    @Test
    void rejectsUnsupportedLanguageWhenListingAttributes() {
        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.findAll("zz", false)
        );
    }

    @Test
    void rejectsMissingTranslationWhenListingAttributes() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        translationRepository.deleteById(new AttributeTranslationId(
                created.attributeId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalStateException.class,
                () -> attributeService.findAll("it", false)
        );
    }

    @Test
    void updatesOneTranslationWithoutChangingOtherLanguages() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        AttributeResponse response = attributeService.updateTranslation(
                created.attributeId(),
                new AttributeTranslationRequest(ITALIAN_ID, "Tonalità")
        ).orElseThrow();

        entityManager.flush();
        entityManager.clear();

        assertEquals(created.attributeId(), response.attributeId());
        assertEquals(ITALIAN_ID, response.languageId());
        assertEquals("Tonalità", response.name());

        assertTranslation(created.attributeId(), FRENCH_ID, "Couleur");
        assertTranslation(created.attributeId(), ENGLISH_ID, "Color");
        assertTranslation(created.attributeId(), SPANISH_ID, "Color");
        assertTranslation(created.attributeId(), ITALIAN_ID, "Tonalità");

        assertEquals(4, translationRepository.findAllByIdAttributeId(created.attributeId()).size());
    }

    @Test
    void updatesFullAttribute() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        List<AttributeTranslationRequest> updatedTranslations = List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Teinte"),
                new AttributeTranslationRequest(ENGLISH_ID, "Hue"),
                new AttributeTranslationRequest(SPANISH_ID, "Tono"),
                new AttributeTranslationRequest(ITALIAN_ID, "Tonalità")
        );

        boolean updated = attributeService.update(
                created.attributeId(),
                new AttributeRequest("HUE", updatedTranslations)
        );

        entityManager.flush();
        entityManager.clear();

        assertTrue(updated);

        Attribute stored = attributeRepository.findById(created.attributeId()).orElseThrow();
        assertEquals("HUE", stored.getCode());

        assertTranslation(created.attributeId(), FRENCH_ID, "Teinte");
        assertTranslation(created.attributeId(), ENGLISH_ID, "Hue");
        assertEquals(4, translationRepository.findAllByIdAttributeId(created.attributeId()).size());
    }

    @Test
    void rejectsDuplicateCodeWhenUpdatingFullAttribute() {
        attributeService.create(new AttributeRequest("COLOR", validTranslations()));
        AttributeCreatedResponse second = attributeService.create(
                new AttributeRequest("SIZE", validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.update(
                        second.attributeId(),
                        new AttributeRequest("COLOR", validTranslations())
                )
        );
    }

    @Test
    void returnsEmptyWhenUpdatingUnknownAttribute() {
        assertTrue(attributeService.updateTranslation(
                UUID.randomUUID(),
                new AttributeTranslationRequest(ITALIAN_ID, "Colore")
        ).isEmpty());
    }

    @Test
    void rejectsUnknownLanguageWhenUpdatingTranslation() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> attributeService.updateTranslation(
                        created.attributeId(),
                        new AttributeTranslationRequest(UUID.randomUUID(), "Name")
                )
        );
    }

    @Test
    void rejectsUpdateWhenRequiredTranslationIsMissing() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        translationRepository.deleteById(new AttributeTranslationId(
                created.attributeId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalStateException.class,
                () -> attributeService.updateTranslation(
                        created.attributeId(),
                        new AttributeTranslationRequest(ITALIAN_ID, "Colore")
                )
        );
    }

    @Test
    void deactivatesAttributeWithoutDeletingTranslations() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        boolean updated = attributeService.setActive(
                created.attributeId(), false
        );

        entityManager.flush();
        entityManager.clear();

        Attribute stored = attributeRepository.findById(
                created.attributeId()
        ).orElseThrow();

        assertTrue(updated);
        assertFalse(stored.isActive());

        assertTranslation(created.attributeId(), FRENCH_ID, "Couleur");
        assertTranslation(created.attributeId(), ENGLISH_ID, "Color");
        assertTranslation(created.attributeId(), SPANISH_ID, "Color");
        assertTranslation(created.attributeId(), ITALIAN_ID, "Colore");

        assertTrue(attributeService.findById(created.attributeId(), "fr", false).isEmpty());
        assertTrue(attributeService.findById(created.attributeId(), "fr", true).isPresent());
    }

    @Test
    void reactivatesAttribute() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        attributeService.setActive(created.attributeId(), false);

        entityManager.flush();
        entityManager.clear();

        boolean updated = attributeService.setActive(
                created.attributeId(), true
        );

        entityManager.flush();
        entityManager.clear();

        Attribute stored = attributeRepository.findById(
                created.attributeId()
        ).orElseThrow();

        assertTrue(updated);
        assertTrue(stored.isActive());

        assertTrue(attributeService.findById(
                created.attributeId(), "fr", false
        ).isPresent());
    }

    @Test
    void returnsFalseWhenChangingStateOfUnknownAttribute() {
        assertFalse(attributeService.setActive(UUID.randomUUID(), false));
    }

    @Test
    void logicallyDeletesAttributeAndPreservesItsTranslations() {
        AttributeCreatedResponse toDelete = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        AttributeCreatedResponse toKeep = attributeService.create(
                new AttributeRequest("SIZE", validTranslations())
        );

        entityManager.flush();
        entityManager.clear();

        boolean deleted = attributeService.delete(toDelete.attributeId());

        entityManager.flush();
        entityManager.clear();

        assertTrue(deleted);

        Attribute stored = attributeRepository.findById(toDelete.attributeId()).orElseThrow();

        assertFalse(stored.isActive());
        assertNotNull(stored.getDeletedAt());

        assertTranslation(toDelete.attributeId(), FRENCH_ID, "Couleur");
        assertTranslation(toDelete.attributeId(), ENGLISH_ID, "Color");
        assertTranslation(toDelete.attributeId(), SPANISH_ID, "Color");
        assertTranslation(toDelete.attributeId(), ITALIAN_ID, "Colore");

        assertTrue(attributeService.findById(toDelete.attributeId(), "fr", false).isEmpty());
        assertTrue(attributeService.findById(toDelete.attributeId(), "fr", true).isEmpty());

        List<AttributeResponse> storefront = attributeService.findAll("fr", false);
        List<AttributeResponse> management = attributeService.findAll("fr", true);

        assertEquals(1, storefront.size());
        assertEquals(toKeep.attributeId(), storefront.get(0).attributeId());

        assertEquals(1, management.size());
        assertEquals(toKeep.attributeId(), management.get(0).attributeId());

        Attribute kept = attributeRepository.findById(
                toKeep.attributeId()
        ).orElseThrow();

        assertTrue(kept.isActive());
        assertNull(kept.getDeletedAt());
    }

    @Test
    void refusesChangesToDeletedAttribute() {
        AttributeCreatedResponse created = attributeService.create(
                new AttributeRequest("COLOR", validTranslations())
        );

        attributeService.delete(created.attributeId());

        entityManager.flush();
        entityManager.clear();

        assertFalse(attributeService.setActive(created.attributeId(), true));

        assertTrue(attributeService.updateTranslation(
                created.attributeId(),
                new AttributeTranslationRequest(FRENCH_ID, "Nouveau nom")
        ).isEmpty());

        assertFalse(attributeService.update(
                created.attributeId(),
                new AttributeRequest("NEW_COLOR", validTranslations())
        ));

        assertFalse(attributeService.delete(created.attributeId()));
    }

    @Test
    void returnsFalseWhenDeletingUnknownAttribute() {
        assertFalse(attributeService.delete(UUID.randomUUID()));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollsBackCreationWhenTranslationPersistenceFails() {
        // Le code et les langues sont valides : Attribute est sauvegardé en premier.
        // La quatrième traduction dépasse la limite SQL de 100 caractères (VARCHAR(100)),
        // ce qui déclenche une erreur de persistance PostgreSQL et annule la transaction.
        AttributeRequest request = new AttributeRequest(
                "MATERIAL",
                List.of(
                        new AttributeTranslationRequest(FRENCH_ID, "Matériau"),
                        new AttributeTranslationRequest(ENGLISH_ID, "Material"),
                        new AttributeTranslationRequest(SPANISH_ID, "Material"),
                        new AttributeTranslationRequest(ITALIAN_ID, "A".repeat(101))
                )
        );

        try {
            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> attributeService.create(request)
            );

            // Vérifie depuis cette transaction indépendante que l'attribut n'a pas été persisté.
            assertFalse(attributeRepository.existsByCode("MATERIAL"));

            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM attributes WHERE code = ?",
                    Integer.class,
                    "MATERIAL"
            );
            assertEquals(0, count);
        } finally {
            // Nettoyage défensif au cas où le rollback aurait échoué.
            jdbcTemplate.update("DELETE FROM attributes WHERE code = 'MATERIAL'");
        }
    }

    private List<AttributeTranslationRequest> validTranslations() {
        return List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(ITALIAN_ID, "Colore")
        );
    }

    private void assertTranslation(
            UUID attributeId,
            UUID languageId,
            String expectedName
    ) {
        AttributeTranslation translation = translationRepository.findById(
                new AttributeTranslationId(attributeId, languageId)
        ).orElseThrow();

        assertEquals(expectedName, translation.getName());
    }

    private AttributeResponse findResponse(
            List<AttributeResponse> responses,
            UUID attributeId
    ) {
        for (AttributeResponse response : responses) {
            if (response.attributeId().equals(attributeId)) {
                return response;
            }
        }

        throw new AssertionError("Missing attribute " + attributeId);
    }
}
