package fr.flowershop.kpiservice.integration.controllers;

import fr.flowershop.kpiservice.controllers.OrderKpiAdminController;
import fr.flowershop.kpiservice.services.DailyOrderKpiService;
import fr.flowershop.kpiservice.services.DailyAverageBasketSnapshotService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderKpiAdminControllerIntegrationTest {

    private final DailyOrderKpiService service = mock(DailyOrderKpiService.class);
    private final DailyAverageBasketSnapshotService averageBasketService = mock(DailyAverageBasketSnapshotService.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new OrderKpiAdminController(service, averageBasketService))
            .build();

    @Test
    void readsDailyOrderKpisForAnInclusiveRange() throws Exception {
        LocalDate from = LocalDate.of(2026, 11, 24);
        LocalDate to = LocalDate.of(2026, 11, 27);
        when(service.findByDateRange(from, to)).thenReturn(List.of());

        mvc.perform(get("/admin/orders/daily")
                        .param("from", "2026-11-24")
                        .param("to", "2026-11-27"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("[]"));

        org.mockito.Mockito.verify(service).findByDateRange(from, to);
    }

    @Test
    void rejectsInvertedAndOversizedRanges() throws Exception {
        mvc.perform(get("/admin/orders/daily")
                        .param("from", "2026-11-27")
                        .param("to", "2026-11-24"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/admin/orders/daily")
                        .param("from", "2026-01-01")
                        .param("to", "2026-04-01"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}