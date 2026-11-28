package fr.flowershop.kpiservice.integration.controllers;

import fr.flowershop.kpiservice.controllers.StockKpiAdminController;
import fr.flowershop.kpiservice.dto.StockAvailabilitySummary;
import fr.flowershop.kpiservice.dto.VariantStockHistoryPoint;
import fr.flowershop.kpiservice.models.VariantStockState;
import fr.flowershop.kpiservice.services.StockAvailabilityHistoryService;
import fr.flowershop.kpiservice.services.StockAvailabilitySnapshotService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StockKpiAdminControllerIntegrationTest {

    private static final Instant SLOT = Instant.parse("2026-11-27T10:00:00Z");
    private static final UUID VARIANT_ID = new UUID(0, 11);
    private static final String HISTORY_PATH = "/admin/stocks/variants/{variantId}/history";

    private final StockAvailabilitySnapshotService snapshotService =
            mock(StockAvailabilitySnapshotService.class);
    private final StockAvailabilityHistoryService historyService =
            mock(StockAvailabilityHistoryService.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new StockKpiAdminController(snapshotService, historyService))
            .build();

    @Test
    void returnsTheStockSummary() throws Exception {
        when(snapshotService.findSummary(SLOT)).thenReturn(Optional.of(
                new StockAvailabilitySummary(
                        SLOT, SLOT.plusSeconds(30), 2, 1, 1, 1, new BigDecimal("33.33"))));

        mvc.perform(get("/admin/stocks/summary").param("slot", SLOT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.observedAt").exists())
                .andExpect(jsonPath("$.availableCount").value(2))
                .andExpect(jsonPath("$.lowStockCount").value(1))
                .andExpect(jsonPath("$.unavailableRatePercent").value(33.33));
    }

    @Test
    void returnsNotFoundWhenTheSummaryWasNotCollected() throws Exception {
        when(snapshotService.findSummary(SLOT)).thenReturn(Optional.empty());

        mvc.perform(get("/admin/stocks/summary").param("slot", SLOT.toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void distinguishesAnObservedOutageFromAMissingSnapshot() throws Exception {
        Instant missingSlot = SLOT.plusSeconds(900);
        Instant before = SLOT.plusSeconds(1800);

        when(historyService.findHistory(VARIANT_ID, SLOT, before)).thenReturn(List.of(
                new VariantStockHistoryPoint(
                        SLOT, true, SLOT.plusSeconds(30), VariantStockState.UNAVAILABLE, 0),
                new VariantStockHistoryPoint(missingSlot, false, null, null, null)
        ));

        mvc.perform(get(HISTORY_PATH, VARIANT_ID)
                        .param("from", SLOT.toString())
                        .param("before", before.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].snapshotPresent").value(true))
                .andExpect(jsonPath("$[0].state").value("UNAVAILABLE"))
                .andExpect(jsonPath("$[0].quantity").value(0))
                .andExpect(jsonPath("$[1].snapshotPresent").value(false));
    }

    @Test
    void rejectsHistoryRangesLongerThanSevenDays() throws Exception {
        mvc.perform(get(HISTORY_PATH, VARIANT_ID)
                        .param("from", SLOT.toString())
                        .param("before", SLOT.plusSeconds(8 * 86400L).toString()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(historyService);
    }
}