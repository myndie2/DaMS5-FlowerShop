package fr.flowershop.kpiservice.integration.controllers;

import fr.flowershop.kpiservice.controllers.SalesKpiAdminController;
import fr.flowershop.kpiservice.dto.DailySalesRanking;
import fr.flowershop.kpiservice.dto.DailySalesRankingResult;
import fr.flowershop.kpiservice.services.DailySalesSnapshotService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SalesKpiAdminControllerIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 27);

    private final DailySalesSnapshotService service = mock(DailySalesSnapshotService.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new SalesKpiAdminController(service))
            .build();

    @Test
    void returnsAnEmptyRankingWhenTheDayWasCollectedWithoutSales() throws Exception {
        var result = new DailySalesRankingResult(
                Instant.parse("2026-11-27T12:00:00Z"),
                new DailySalesRanking(DAY, List.of(), List.of()));
        when(service.findTop(DAY, 5)).thenReturn(Optional.of(result));

        mvc.perform(get("/admin/sales/top")
                        .param("date", DAY.toString())
                        .param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshedAt").exists())
                .andExpect(jsonPath("$.ranking.businessDate").value(DAY.toString()))
                .andExpect(jsonPath("$.ranking.products").isEmpty())
                .andExpect(jsonPath("$.ranking.variants").isEmpty());
    }

    @Test
    void returnsNotFoundWhenTheDayWasNotCollected() throws Exception {
        when(service.findTop(DAY, 10)).thenReturn(Optional.empty());

        mvc.perform(get("/admin/sales/top").param("date", DAY.toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsALimitAboveTheMaximum() throws Exception {
        mvc.perform(get("/admin/sales/top")
                        .param("date", DAY.toString())
                        .param("limit", "101"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}