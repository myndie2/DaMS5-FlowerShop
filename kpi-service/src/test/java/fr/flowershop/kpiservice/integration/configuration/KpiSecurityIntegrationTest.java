package fr.flowershop.kpiservice.integration.configuration;

import fr.flowershop.kpiservice.configuration.KpiSecurityConfiguration;
import fr.flowershop.kpiservice.dto.DailyAverageBasket;
import fr.flowershop.kpiservice.dto.DailyAverageBasketResult;
import fr.flowershop.kpiservice.controllers.OrderKpiAdminController;
import fr.flowershop.kpiservice.services.DailyAverageBasketSnapshotService;
import fr.flowershop.kpiservice.services.DailyOrderKpiService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

@WebMvcTest(OrderKpiAdminController.class)
@Import(KpiSecurityConfiguration.class)
@ActiveProfiles("test")
class KpiSecurityIntegrationTest {

    private static final String PATH = "/admin/orders/daily";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 27);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private DailyOrderKpiService orderService;

    @MockitoBean
    private DailyAverageBasketSnapshotService averageBasketService;

    @Test
    void rejectsARequestWithoutAToken() throws Exception {
        mvc.perform(get(PATH).param("from", DAY.toString()).param("to", DAY.toString()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(orderService);
    }

    @Test
    void rejectsAnAuthenticatedUserWithoutTheAdminRole() throws Exception {
        when(jwtDecoder.decode("user-token")).thenReturn(token("user-token", "USER"));

        mvc.perform(get(PATH)
                        .param("from", DAY.toString())
                        .param("to", DAY.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer user-token"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(orderService);
    }

    @Test
    void allowsAnAdministrator() throws Exception {
        when(jwtDecoder.decode("admin-token")).thenReturn(token("admin-token", "ADMIN"));
        when(orderService.findByDateRange(DAY, DAY)).thenReturn(List.of());

        mvc.perform(get(PATH)
                        .param("from", DAY.toString())
                        .param("to", DAY.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isOk());
    }

    @Test
    void averageBasketRequiresAdminAndReturnsSnapshot() throws Exception {
        String path = "/admin/orders/average-basket";
        mvc.perform(get(path).param("date", DAY.toString())).andExpect(status().isUnauthorized());
        when(jwtDecoder.decode("user-token")).thenReturn(token("user-token", "USER"));
        mvc.perform(get(path).param("date", DAY.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer user-token"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(averageBasketService);
        when(jwtDecoder.decode("admin-token")).thenReturn(token("admin-token", "ADMIN"));
        when(averageBasketService.findByDate(DAY)).thenReturn(new DailyAverageBasketResult(
                DAY, null, List.of(new DailyAverageBasket(DAY, "EUR", 2, 8000, 4000))));
        mvc.perform(get(path).param("date", DAY.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.baskets[0].averageBasketCents").value(4000));
    }

    private static Jwt token(String value, String role) {
        return Jwt.withTokenValue(value)
                .header("alg", "RS256")
                .subject("test-user")
                .claim("realm_access", Map.of("roles", List.of(role)))
                .build();
    }
}