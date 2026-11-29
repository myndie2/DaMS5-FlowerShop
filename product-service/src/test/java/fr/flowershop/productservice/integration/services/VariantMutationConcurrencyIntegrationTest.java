package fr.flowershop.productservice.integration.services;

import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.dto.ImageStorageResponse;
import fr.flowershop.productservice.dto.VariantAttributeValueRequest;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantCreateRequest;
import fr.flowershop.productservice.dto.VariantRequest;
import fr.flowershop.productservice.dto.VariantUpdateRequest;
import fr.flowershop.productservice.exceptions.VariantConflictException;
import fr.flowershop.productservice.exceptions.VariantUnavailableForReservationException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.models.StockReservationStatus;
import fr.flowershop.productservice.services.AttributeService;
import fr.flowershop.productservice.services.CloudinaryImageStorageService;
import fr.flowershop.productservice.services.ProductImageService;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.services.StockReconciliationCommand;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationService;
import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.services.VariantService;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@Tag("integration")
class VariantMutationConcurrencyIntegrationTest extends PostgresTestSupport {
    @Autowired private VariantService variants;
    @Autowired private ProductService products;
    @Autowired private ProductImageService images;
    @Autowired private VariantPriceService prices;
    @Autowired private VariantStockService stocks;
    @Autowired private StockReservationService reservations;
    @Autowired private AttributeService attributes;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;
    @MockitoBean private CloudinaryImageStorageService storage;

    private final UUID product = UUID.randomUUID();
    private final UUID variant = UUID.randomUUID();
    private final UUID vat = UUID.randomUUID();
    private final UUID originalAttribute = UUID.randomUUID();
    private final UUID newAttribute = UUID.randomUUID();
    private final UUID order = UUID.randomUUID();
    private final String originalSku = variant.toString().toUpperCase(Locale.ROOT);
    private final String newSku = "NEW-" + originalSku;

    @BeforeEach
    void createFixtures() {
        jdbc.update("insert into vats (vat_id, label, country, rate) values (?, 'Variant concurrency', 'FR', 20)", vat);
        jdbc.update("insert into products (product_id, vat_id, active) values (?, ?, true)", product, vat);
        jdbc.update("insert into variants (variant_id, product_id, sku, active) values (?, ?, ?, false)",
                variant, product, originalSku);
        for (UUID attribute : List.of(originalAttribute, newAttribute)) {
            jdbc.update("insert into attributes (attribute_id, code) values (?, ?)",
                    attribute, attribute.toString().replace("-", "_").toUpperCase(Locale.ROOT));
        }
        jdbc.update("insert into variant_attributes (variant_id, attribute_id, value) values (?, ?, 'original')",
                variant, originalAttribute);
    }

    @AfterEach
    void removeFixtures() {
        jdbc.update("delete from stock_reservation_items where order_id = ?", order);
        jdbc.update("delete from stock_reservations where order_id = ?", order);
        jdbc.update("delete from stock_reconciliation_commands where order_id = ?", order);
        jdbc.update("delete from variant_prices where variant_id = ?", variant);
        jdbc.update("delete from variant_stocks where variant_id = ?", variant);
        jdbc.update("delete from product_images where variant_id = ?", variant);
        jdbc.update("delete from variant_attributes where variant_id = ?", variant);
        jdbc.update("delete from variants where product_id = ?", product);
        jdbc.update("delete from products where product_id = ?", product);
        jdbc.update("delete from attribute_translations where attribute_id in (?, ?)", originalAttribute, newAttribute);
        jdbc.update("delete from attributes where attribute_id in (?, ?)", originalAttribute, newAttribute);
        jdbc.update("delete from vats where vat_id = ?", vat);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void serializesCreationAndProductDeletion(boolean deletionFirst) throws Exception {
        BooleanSupplier create = () -> variants.create(product, new VariantRequest(newSku)).isPresent();
        BooleanSupplier delete = () -> products.delete(product);
        assertEquals(!deletionFirst, race(deletionFirst ? delete : create, deletionFirst ? create : delete, true));
        Map<String, Object> parent = jdbc.queryForMap("select active, deleted_at from products where product_id = ?", product);
        assertNotNull(parent.get("deleted_at"));
        assertEquals(false, parent.get("active"));
        var created = jdbc.queryForList("select product_id, active, deleted_at from variants where sku = ?", newSku);
        assertEquals(deletionFirst ? 0 : 1, created.size());
        if (!deletionFirst) {
            assertEquals(product, created.getFirst().get("product_id"));
            assertEquals(parent.get("deleted_at"), created.getFirst().get("deleted_at"));
            assertEquals(false, created.getFirst().get("active"));
        }
        assertDeleted(originalSku);
        assertEquals(parent.get("deleted_at"), variantRow().get("deleted_at"));
        assertAttributes(originalAttribute, "original");
    }

    @Test
    void serializesConcurrentCreationWithTheSameSku() {
        BooleanSupplier create = () -> variants.create(product, new VariantRequest(newSku)).isPresent();
        var failure = assertThrows(ExecutionException.class, () -> race(create, create, true));
        assertEquals("Variant SKU already exists",
                assertInstanceOf(IllegalArgumentException.class, failure.getCause()).getMessage());
        assertEquals(List.of(false), jdbc.queryForList("select active from variants where sku = ?", Boolean.class, newSku));
    }

    @Test
    void obtainsTheProductLockBeforeWaitingOnAttributesDuringCreation() {
        var input = new VariantCreateRequest(newSku, List.of(new VariantAttributeValueRequest(newAttribute, "Value")));
        var failure = assertThrows(ExecutionException.class, () -> race(
                () -> variants.update(variant, new VariantUpdateRequest(originalSku, null, 0L)),
                () -> variants.create(product, input).isPresent(),
                true,
                // This would deadlock if the waiting creation locked the attribute before the product.
                () -> assertTrue(attributes.setActive(newAttribute, false))));
        assertEquals("Attribute is inactive",
                assertInstanceOf(IllegalArgumentException.class, failure.getCause()).getMessage());
        assertAttributeState(newAttribute, false, false);
        assertCreationRolledBack();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "deleted", "inactive", "duplicate"})
    void invalidAttributeRollsBackTheInsertedVariant(String state) {
        UUID target = state.equals("unknown") ? UUID.randomUUID() : newAttribute;
        if (state.equals("deleted")) {
            assertTrue(asAdmin(() -> attributes.delete(target)));
        } else if (state.equals("inactive")) {
            assertTrue(asAdmin(() -> attributes.setActive(target, false)));
        }
        var input = new VariantCreateRequest(newSku, List.of(new VariantAttributeValueRequest(originalAttribute, "Valid"),
                new VariantAttributeValueRequest(state.equals("duplicate") ? originalAttribute : target, "Other")));
        var failure = assertThrows(IllegalArgumentException.class, () -> asAdmin(() -> variants.create(product, input)));
        assertEquals(switch (state) {
            case "inactive" -> "Attribute is inactive";
            case "duplicate" -> "An attribute cannot appear more than once";
            default -> "Unknown or deleted attribute";
        }, failure.getMessage());
        assertCreationRolledBack();
    }

    @Test
    void databaseRejectionOfAssociationRollsBackTheWholeCreation() {
        var input = new VariantCreateRequest(newSku, List.of(
                new VariantAttributeValueRequest(originalAttribute, "Valid"),
                new VariantAttributeValueRequest(newAttribute, " ")));
        assertThrows(DataIntegrityViolationException.class, () -> asAdmin(() -> variants.create(product, input)));
        assertCreationRolledBack();
    }

    private void assertCreationRolledBack() {
        assertEquals(List.of(variant), jdbc.queryForList(
                "select variant_id from variants where product_id = ?", UUID.class, product));
        assertAttributes(originalAttribute, "original");
    }

    enum Mutation {
        SKU, ATTRIBUTES, ACTIVATE, DEACTIVATE, REMOVE_ATTRIBUTE
    }

    @ParameterizedTest
    @EnumSource(Mutation.class)
    void deletionFirstRejectsTheWaitingMutation(Mutation mutation) throws Exception {
        if (mutation == Mutation.DEACTIVATE) {
            assertTrue(asAdmin(() -> setVariantActive(true)));
        }
        assertFalse(race(this::deleteVariant, mutation(mutation), true));
        assertDeleted(originalSku);
        assertAttributes(originalAttribute, "original");
    }

    @ParameterizedTest
    @EnumSource(Mutation.class)
    void mutationFirstPreservesTheCommittedChangeOnTheDeletedVariant(Mutation mutation) throws Exception {
        if (mutation == Mutation.DEACTIVATE) {
            assertTrue(asAdmin(() -> setVariantActive(true)));
        }
        long initialVersion = version(variant);
        var staleDeletion = assertThrows(ExecutionException.class, () -> race(
                mutation(mutation), () -> variants.delete(variant, initialVersion), true));
        assertInstanceOf(VariantConflictException.class, staleDeletion.getCause());
        assertNull(variantRow().get("deleted_at"));
        assertEquals(initialVersion + 1, version(variant));
        assertTrue(asAdmin(this::deleteVariant));
        assertEquals(initialVersion + 2, version(variant));
        assertDeleted(mutation == Mutation.SKU ? newSku : originalSku);
        if (mutation == Mutation.ATTRIBUTES) {
            assertAttributes(newAttribute, "replacement");
        } else if (mutation == Mutation.REMOVE_ATTRIBUTE) {
            assertTrue(attributeRows().isEmpty());
        } else {
            assertAttributes(originalAttribute, "original");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void oppositeStatusChangesFromTheSameRevisionCannotBothSucceed(boolean activateFirst) {
        if (!activateFirst) {
            assertTrue(asAdmin(() -> setVariantActive(true)));
        }
        long initialVersion = version(variant);
        var failure = assertThrows(ExecutionException.class, () -> race(
                () -> variants.setActive(variant, activateFirst, initialVersion),
                () -> variants.setActive(variant, !activateFirst, initialVersion), true));
        assertInstanceOf(VariantConflictException.class, failure.getCause());
        assertEquals(activateFirst, variantRow().get("active"));
        assertEquals(initialVersion + 1, version(variant));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void serializesActivationWithParentDeletion(boolean parentFirst) throws Exception {
        BooleanSupplier activate = () -> variants.setActive(variant, true, 0L);
        BooleanSupplier parentDelete = () -> products.delete(product);
        assertEquals(!parentFirst, race(parentFirst ? parentDelete : activate, parentFirst ? activate : parentDelete, true));
        assertDeleted(originalSku);
        assertAttributes(originalAttribute, "original");
    }

    @Test
    void concurrentEditsWithTheSameVersionAcceptOnlyTheFirst() {
        var winner = new VariantUpdateRequest(newSku, List.of(new VariantAttributeValueRequest(newAttribute, "first")), 0L);
        var loser = new VariantUpdateRequest(originalSku,
                List.of(new VariantAttributeValueRequest(originalAttribute, "last")), 0L);
        var failure = assertThrows(ExecutionException.class, () -> race(
                () -> variants.update(variant, winner), () -> variants.update(variant, loser), true));
        assertInstanceOf(VariantConflictException.class, failure.getCause());
        assertAttributes(newAttribute, "first");
        assertNull(variantRow().get("deleted_at"));
        assertEquals(newSku, variantRow().get("sku"));
        assertEquals(1L, version(variant));
    }

    @Test
    void attributeOnlyChangesAdvanceVersionEvenWhenContentReturnsToItsOriginalState() {
        assertTrue(asAdmin(() -> replace(originalAttribute, "changed")));
        assertEquals(1L, version(variant));
        assertTrue(asAdmin(() -> replace(originalAttribute, "original")));
        var stale = new VariantUpdateRequest(newSku, List.of(), 0L);
        assertThrows(VariantConflictException.class, () -> asAdmin(() -> variants.update(variant, stale)));
        assertEquals(2L, version(variant));
        assertEquals(originalSku, variantRow().get("sku"));
        assertAttributes(originalAttribute, "original");
    }

    @Test
    void removingOneAttributeInvalidatesAnOpenForm() {
        var beforeRemoval = new VariantUpdateRequest(newSku,
                List.of(new VariantAttributeValueRequest(originalAttribute, "original")), 0L);
        assertTrue(asAdmin(() -> variants.removeAttribute(variant, originalAttribute)));
        assertThrows(VariantConflictException.class, () -> asAdmin(() -> variants.update(variant, beforeRemoval)));
        assertTrue(attributeRows().isEmpty());
        assertEquals(1L, version(variant));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void updatesSkuAndAssociationsWithoutChangingActivity(boolean active) {
        if (active) {
            assertTrue(asAdmin(() -> setVariantActive(true)));
        }
        var request = new VariantUpdateRequest(newSku,
                List.of(new VariantAttributeValueRequest(originalAttribute, "changed"),
                        new VariantAttributeValueRequest(newAttribute, "added")), version(variant));
        assertTrue(asAdmin(() -> variants.update(variant, request)));
        assertEquals(newSku, variantRow().get("sku"));
        assertEquals(active, variantRow().get("active"));
        assertTrue(attributeRows().contains(Map.of("attribute_id", originalAttribute, "value", "changed")));
        assertTrue(attributeRows().contains(Map.of("attribute_id", newAttribute, "value", "added")));
        assertTrue(asAdmin(() -> variants.update(variant, new VariantUpdateRequest(newSku, List.of(), version(variant)))));
        assertTrue(attributeRows().isEmpty());
        assertEquals(active, variantRow().get("active"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "inactive", "deleted", "constraint"})
    void invalidAssociationRollsBackSkuAttributesAndVersion(String state) {
        UUID target = state.equals("unknown") ? UUID.randomUUID() : newAttribute;
        if (state.equals("deleted")) {
            assertTrue(asAdmin(() -> attributes.delete(target)));
        } else if (state.equals("inactive")) {
            assertTrue(asAdmin(() -> attributes.setActive(target, false)));
        }
        var request = new VariantUpdateRequest(newSku, List.of(
                new VariantAttributeValueRequest(originalAttribute, "changed"),
                new VariantAttributeValueRequest(target, state.equals("constraint") ? " " : "added")), 0L);
        if (state.equals("constraint")) {
            assertThrows(DataIntegrityViolationException.class, () -> asAdmin(() -> variants.update(variant, request)));
        } else {
            assertThrows(IllegalArgumentException.class, () -> asAdmin(() -> variants.update(variant, request)));
        }
        assertEquals(originalSku, variantRow().get("sku"));
        assertEquals(0L, version(variant));
        assertAttributes(originalAttribute, "original");
    }

    @Test
    void imageReorderAndVariantDeletionSerializeOnTheSameVariant() throws Exception {
        UUID first = insertImage(0);
        UUID second = insertImage(1);
        assertTrue(race(() -> images.reorder(variant, List.of(second, first)), () -> deleteVariant(), true));
        assertDeleted(originalSku);
        assertEquals(List.of(second, first), jdbc.queryForList(
                "select image_id from product_images where variant_id = ? order by position", UUID.class, variant));
        assertEquals(List.of(0, 1), jdbc.queryForList(
                "select position from product_images where variant_id = ? order by position", Integer.class, variant));
        assertAttributes(originalAttribute, "original");
    }

    @Test
    void uploadCompensatesWhenVariantIsDeletedBeforeTheImageTransaction() throws Exception {
        var uploading = new CompletableFuture<String>();
        var deletionCommitted = new CompletableFuture<Void>();
        when(storage.upload(any(byte[].class), anyString())).thenAnswer(invocation -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            String key = invocation.getArgument(1);
            uploading.complete(key);
            deletionCommitted.get(10, TimeUnit.SECONDS);
            return new ImageStorageResponse(key, "https://images.example.test/uploaded.jpg");
        });

        try (var executor = Executors.newSingleThreadExecutor()) {
            var upload = executor.submit(() -> asAdmin(() -> images.upload(variant, new MockMultipartFile(
                    "file", "photo.jpg", "image/jpeg", new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0}
            ))));
            String key = uploading.get(10, TimeUnit.SECONDS);
            try {
                assertTrue(asAdmin(() -> deleteVariant()));
            } finally {
                deletionCommitted.complete(null);
            }
            assertTrue(upload.get(10, TimeUnit.SECONDS).isEmpty());
            verify(storage).delete(key);
        }
        assertDeleted(originalSku);
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from product_images where variant_id = ?", Integer.class, variant));
    }

    @Test
    void retirementCoexistsWithInFlightPriceStockAndReservationWrites() throws Exception {
        assertTrue(asAdmin(() -> setVariantActive(true)));
        asAdmin(() -> prices.initialize(variant, new BigDecimal("12.00")));
        asAdmin(() -> stocks.initialize(variant, 5));
        var command = new StockReservationCommand(order, List.of(new StockReservationLine(variant, 2)));
        assertTrue(race(() -> {
            prices.update(variant, new BigDecimal("15.00"), 0);
            stocks.update(variant, 8, 0);
            return reservations.create(command).status() == StockReservationStatus.RESERVED;
        }, () -> deleteVariant(), false));

        assertDeleted(originalSku);
        assertAttributes(originalAttribute, "original");
        assertEquals(new BigDecimal("15.00"), jdbc.queryForObject(
                "select amount_ht from variant_prices where variant_id = ?", BigDecimal.class, variant));
        assertEquals(1L, jdbc.queryForObject(
                "select version from variant_prices where variant_id = ?", Long.class, variant));
        assertEquals(6, stockQuantity());
        assertEquals(2, jdbc.queryForObject(
                "select quantity from stock_reservation_items where order_id = ? and variant_id = ?", Integer.class, order, variant));
        assertThrows(VariantNotFoundException.class, () -> reservations.create(new StockReservationCommand(
                UUID.randomUUID(), List.of(new StockReservationLine(variant, 1)))));
        assertEquals(StockReservationStatus.RELEASED, reservations.release(order).status());
        assertEquals(8, stockQuantity());
        assertDeleted(originalSku);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lifecycleRetainsHistoricalDataAndLetsExistingReservationsComplete(boolean delete) {
        assertTrue(asAdmin(() -> setVariantActive(true)));
        UUID image = insertImage(0);
        asAdmin(() -> prices.initialize(variant, new BigDecimal("12.00")));
        asAdmin(() -> stocks.initialize(variant, 5));
        var lines = List.of(new StockReservationLine(variant, 2));
        var expiresAt = Instant.now().plusSeconds(300).truncatedTo(ChronoUnit.MICROS);
        var command = new StockReconciliationCommand(order, 0, StockReconciliationCommand.Target.RESERVED,
                expiresAt, lines);
        assertEquals(StockReservationStatus.RESERVED, reservations.reconcile(command).status());
        assertEquals(1, prices.findPublicOffersByProductId(product).size());
        long initialVersion = version(variant);

        assertTrue(asAdmin(() -> delete ? deleteVariant() : setVariantActive(false)));

        var row = variantRow();
        assertEquals(originalSku, row.get("sku"));
        assertEquals(false, row.get("active"));
        assertEquals(delete, row.get("deleted_at") != null);
        assertEquals(initialVersion + 1, version(variant));
        assertAttributes(originalAttribute, "original");
        assertTrue(prices.findPublicOffersByProductId(product).isEmpty());
        assertEquals(!delete, asAdmin(() -> variants.findById(variant, true).isPresent()));
        assertEquals(List.of(image), jdbc.queryForList(
                "select image_id from product_images where variant_id = ?", UUID.class, variant));
        assertEquals(new BigDecimal("12.00"), jdbc.queryForObject(
                "select amount_ht from variant_prices where variant_id = ?", BigDecimal.class, variant));
        assertEquals(3, stockQuantity());
        assertEquals(List.of(2), jdbc.queryForList(
                "select quantity from stock_reservation_items where order_id = ? and variant_id = ?",
                Integer.class, order, variant));
        var newOrder = new StockReservationCommand(UUID.randomUUID(), List.of(new StockReservationLine(variant, 1)));
        if (delete) {
            assertThrows(VariantNotFoundException.class, () -> reservations.create(newOrder));
        } else {
            assertThrows(VariantUnavailableForReservationException.class, () -> reservations.create(newOrder));
        }
        var target = delete ? StockReconciliationCommand.Target.RELEASED : StockReconciliationCommand.Target.CONFIRMED;
        var terminal = new StockReconciliationCommand(order, 1, target, expiresAt, lines);
        assertEquals(delete ? StockReservationStatus.RELEASED : StockReservationStatus.CONFIRMED,
                reservations.reconcile(terminal).status());
        assertEquals(delete ? 5 : 3, stockQuantity());
    }

    enum AttributeRace {
        ASSIGN_THEN_DEACTIVATE(false, false, false),
        DEACTIVATE_THEN_ASSIGN(false, false, true),
        ACTIVATE_THEN_DEACTIVATE(true, false, false),
        DEACTIVATE_THEN_ACTIVATE(true, false, true),
        ASSIGN_THEN_DELETE(false, true, false),
        DELETE_THEN_ASSIGN(false, true, true),
        ACTIVATE_THEN_DELETE(true, true, false),
        DELETE_THEN_ACTIVATE(true, true, true);

        final boolean activate;
        final boolean delete;
        final boolean retireFirst;

        AttributeRace(boolean activate, boolean delete, boolean retireFirst) {
            this.activate = activate;
            this.delete = delete;
            this.retireFirst = retireFirst;
        }

        String rejectionMessage() {
            if (!retireFirst) {
                return delete
                        ? "Cannot delete attribute used by active variants"
                        : "Cannot deactivate attribute used by active variants";
            }
            if (activate) {
                return delete
                        ? "Cannot activate variant with unknown or deleted attributes"
                        : "Cannot activate variant with inactive attributes";
            }
            return delete ? "Unknown or deleted attribute" : "Attribute is inactive";
        }
    }

    @ParameterizedTest
    @EnumSource(AttributeRace.class)
    void serializesAttributeRetirementWithAssignmentAndActivation(AttributeRace scenario) {
        UUID target = scenario.activate ? originalAttribute : newAttribute;
        if (!scenario.activate) {
            assertTrue(asAdmin(() -> setVariantActive(true)));
        }
        BooleanSupplier edit = scenario.activate ? () -> setVariantActive(true)
                : () -> replace(target, "assigned");
        BooleanSupplier retire = scenario.delete ? () -> attributes.delete(target)
                : () -> attributes.setActive(target, false);

        var failure = assertThrows(ExecutionException.class, () -> race(
                scenario.retireFirst ? retire : edit, scenario.retireFirst ? edit : retire, true));
        var rejected = assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertEquals(scenario.rejectionMessage(), rejected.getMessage());

        assertAttributeState(target, !scenario.retireFirst, scenario.retireFirst && scenario.delete);
        var saved = variantRow();
        assertEquals(!scenario.activate || !scenario.retireFirst, saved.get("active"));
        assertNull(saved.get("deleted_at"));
        if (scenario.activate || scenario.retireFirst) {
            assertAttributes(originalAttribute, "original");
        } else {
            assertAttributes(target, "assigned");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void attributeMetadataUpdateCannotUndoLogicalDeletion(boolean deletionFirst) throws Exception {
        String updatedCode = "NEW_" + newAttribute.toString().replace("-", "_").toUpperCase(Locale.ROOT);
        var translations = jdbc.queryForList("select language_id from languages", UUID.class).stream()
                .map(languageId -> new AttributeTranslationRequest(languageId, "Updated"))
                .toList();
        var request = new AttributeRequest(updatedCode, translations);
        BooleanSupplier edit = () -> attributes.update(newAttribute, request);
        BooleanSupplier delete = () -> attributes.delete(newAttribute);

        assertEquals(!deletionFirst, race(deletionFirst ? delete : edit, deletionFirst ? edit : delete, true));
        assertAttributeState(newAttribute, false, true);
        assertEquals(!deletionFirst, updatedCode.equals(jdbc.queryForObject(
                "select code from attributes where attribute_id = ?", String.class, newAttribute)));
        assertEquals(deletionFirst ? List.of() : translations.stream().map(AttributeTranslationRequest::name).toList(),
                jdbc.queryForList("select name from attribute_translations where attribute_id = ?", String.class,
                        newAttribute));
    }

    @Test
    void locksMultipleAttributesInUuidOrderForOppositeRequestOrders() throws Exception {
        UUID otherProduct = UUID.randomUUID();
        UUID otherVariant = UUID.randomUUID();
        jdbc.update("insert into products (product_id, vat_id, active) values (?, ?, true)", otherProduct, vat);
        try {
            jdbc.update("insert into variants (variant_id, product_id, sku) values (?, ?, ?)", otherVariant,
                    otherProduct, otherVariant.toString().toUpperCase(Locale.ROOT));
            List<UUID> sorted = jdbc.queryForList("""
                    select attribute_id from attributes where attribute_id in (?, ?) order by attribute_id
                    """, UUID.class, originalAttribute, newAttribute);
            UUID lower = sorted.getFirst();
            UUID higher = sorted.getLast();
            var lowValue = new VariantAttributeValueRequest(lower, "low");
            var highValue = new VariantAttributeValueRequest(higher, "high");

            assertTrue(race(() -> replace(lower, "low"),
                    () -> variants.updateAttributes(otherVariant,
                            new VariantAttributesUpdateRequest(List.of(highValue, lowValue), 0L)),
                    true,
                    // While the other transaction is blocked on lower, higher must still be available.
                    () -> assertTrue(variants.updateAttributes(variant,
                            new VariantAttributesUpdateRequest(List.of(lowValue, highValue), version(variant))))));

            List<Map<String, Object>> expected = List.of(
                    Map.of("attribute_id", lower, "value", "low"), Map.of("attribute_id", higher, "value", "high"));
            for (UUID id : List.of(variant, otherVariant)) {
                assertEquals(expected, jdbc.queryForList("""
                        select attribute_id, value from variant_attributes where variant_id = ? order by attribute_id
                        """, id));
                assertNull(jdbc.queryForMap("select deleted_at from variants where variant_id = ?", id).get("deleted_at"));
            }
            assertEquals(false, variantRow().get("active"));
            assertEquals(true, jdbc.queryForObject("select active from variants where variant_id = ?",
                    Boolean.class, otherVariant));
            assertAttributeState(lower, true, false);
            assertAttributeState(higher, true, false);
        } finally {
            jdbc.update("delete from variant_attributes where variant_id = ?", otherVariant);
            jdbc.update("delete from variants where variant_id = ?", otherVariant);
            jdbc.update("delete from products where product_id = ?", otherProduct);
        }
    }

    private void assertAttributeState(UUID attribute, boolean active, boolean deleted) {
        var saved = jdbc.queryForMap("select active, deleted_at from attributes where attribute_id = ?", attribute);
        assertEquals(active, saved.get("active"));
        assertEquals(deleted, saved.get("deleted_at") != null);
    }

    private boolean race(BooleanSupplier first, BooleanSupplier second, boolean mustBlock) throws Exception {
        return race(first, second, mustBlock, () -> { });
    }

    private boolean race(BooleanSupplier first, BooleanSupplier second, boolean mustBlock, Runnable beforeCommit)
            throws Exception {
        var waiterPid = new CompletableFuture<Integer>();
        var tx = new TransactionTemplate(transactions);
        tx.setTimeout(20);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var waiter = asAdmin(() -> tx.execute(status -> {
                assertTrue(first.getAsBoolean());
                Integer holder = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var task = executor.submit(() -> asAdmin(() -> tx.execute(waitingStatus -> {
                    waiterPid.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return second.getAsBoolean();
                })));
                if (mustBlock) {
                    assertWaiting(holder, waiterPid.orTimeout(5, TimeUnit.SECONDS).join());
                } else {
                    // Await completion before releasing the first transaction to prove no shared lock.
                    try {
                        assertTrue(task.get(5, TimeUnit.SECONDS));
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(exception);
                    } catch (ExecutionException | java.util.concurrent.TimeoutException exception) {
                        throw new AssertionError(exception);
                    }
                }
                beforeCommit.run();
                return task;
            }));
            return Boolean.TRUE.equals(waiter.get(10, TimeUnit.SECONDS));
        }
    }

    private void assertWaiting(int holder, int waiter) {
        Instant deadline = Instant.now().plusSeconds(5);
        do {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "select ? = any(pg_blocking_pids(?))", Boolean.class, holder, waiter))) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        } while (Instant.now().isBefore(deadline));
        fail("PostgreSQL did not report the second transaction waiting for the first");
    }

    private BooleanSupplier mutation(Mutation mutation) {
        return switch (mutation) {
            case SKU -> () -> variants.update(variant, new VariantUpdateRequest(newSku, null, version(variant)));
            case ATTRIBUTES -> () -> replace(newAttribute, "replacement");
            case ACTIVATE -> () -> setVariantActive(true);
            case DEACTIVATE -> () -> setVariantActive(false);
            case REMOVE_ATTRIBUTE -> () -> variants.removeAttribute(variant, originalAttribute);
        };
    }

    private boolean replace(UUID attribute, String value) {
        return variants.updateAttributes(variant,
                new VariantAttributesUpdateRequest(List.of(new VariantAttributeValueRequest(attribute, value)),
                        version(variant)));
    }

    private long version(UUID variantId) {
        return jdbc.queryForObject("select version from variants where variant_id = ?", Long.class, variantId);
    }

    private Map<String, Object> variantRow() {
        return jdbc.queryForMap("select product_id, sku, active, deleted_at from variants where variant_id = ?", variant);
    }

    private void assertDeleted(String expectedSku) {
        var saved = variantRow();
        assertEquals(product, saved.get("product_id"));
        assertEquals(expectedSku, saved.get("sku"));
        assertEquals(false, saved.get("active"));
        assertNotNull(saved.get("deleted_at"));
    }

    private List<Map<String, Object>> attributeRows() {
        return jdbc.queryForList("select attribute_id, value from variant_attributes where variant_id = ?", variant);
    }

    private void assertAttributes(UUID attribute, String value) {
        assertEquals(List.of(Map.of("attribute_id", attribute, "value", value)), attributeRows());
    }

    private UUID insertImage(int position) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into product_images (image_id, variant_id, storage_key, url, position, content_type, size_bytes, created_at)
                values (?, ?, ?, 'https://images.example.test/one.jpg', ?, 'image/jpeg', 1, now())
                """, id, variant, id.toString(), position);
        return id;
    }

    private int stockQuantity() {
        return jdbc.queryForObject("select quantity from variant_stocks where variant_id = ?", Integer.class, variant);
    }

    private static <T> T asAdmin(Supplier<T> body) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken("admin", null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        SecurityContextHolder.setContext(context);
        try {
            return body.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private boolean setVariantActive(boolean active) {
        return variants.setActive(variant, active, version(variant));
    }

    private boolean deleteVariant() {
        return variants.delete(variant, version(variant));
    }
}
