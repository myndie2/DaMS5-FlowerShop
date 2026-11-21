package fr.flowershop.promotionservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.promotionservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(authorities = {"ROLE_ADMIN", "SCOPE_promotion-service:validate"})
@Tag("integration")
class PromotionControllerIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void createsAndValidatesPromotion() throws Exception {
        mockMvc.perform(post("/promotions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "SPRING25",
                                  "discountType": "PERCENTAGE",
                                  "value": 25,
                                  "startDate": "2020-01-01T00:00:00Z",
                                  "endDate": "2099-01-01T00:00:00Z",
                                  "active": true,
                                  "productIds": []
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SPRING25"));

        mockMvc.perform(post("/promotions/validate?code=spring25")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "items": [
                                    {
                                      "productId": "00000000-0000-4000-8000-000000000001",
                                      "unitPrice": 80,
                                      "quantity": 1
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.discountAmount").value(20.00))
                .andExpect(jsonPath("$.total").value(60.00));
    }

    @Test
    void rejectsNullCartLineBeforeLookingUpPromotion() throws Exception {
        mockMvc.perform(post("/promotions/validate?code=UNKNOWN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": [null]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidDateRange() throws Exception {
        mockMvc.perform(post("/promotions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "INVALID",
                                  "discountType": "FIXED_AMOUNT",
                                  "value": 10,
                                  "startDate": "2026-01-02T00:00:00Z",
                                  "endDate": "2026-01-01T00:00:00Z",
                                  "active": true
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNullProductId() throws Exception {
        mockMvc.perform(post("/promotions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "NULL_PRODUCT",
                                  "discountType": "FIXED_AMOUNT",
                                  "value": 10,
                                  "startDate": "2026-01-01T00:00:00Z",
                                  "endDate": "2099-01-01T00:00:00Z",
                                  "active": true,
                                  "productIds": [null]
                                }
                                """))
                .andExpect(status().isBadRequest());
    }
}
