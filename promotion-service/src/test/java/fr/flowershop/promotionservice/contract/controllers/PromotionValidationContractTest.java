package fr.flowershop.promotionservice.contract.controllers;

import fr.flowershop.promotionservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Tag("contract")
class PromotionValidationContractTest extends PostgresTestSupport {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Test
    void providesTheValidationResponsesUsedByCartService() throws Exception {
        var contract = mapper.readTree(Path.of("../tests/contracts/promotion-validation.json").toFile());
        var authority = new SimpleGrantedAuthority(contract.required("authority").asString());
        var request = contract.required("request").toString();
        var success = contract.required("success");
        var unknown = contract.required("unknownCode");

        mvc.perform(post("/promotions")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"SPRING","discountType":"PERCENTAGE","value":20,
                                 "startDate":"2000-01-01T00:00:00Z","endDate":"2099-01-01T00:00:00Z",
                                 "active":true,"productIds":[]}
                                """))
                .andExpect(status().isCreated());

        mvc.perform(post(contract.required("path").asString()).param("code", success.required("code").asString())
                        .with(jwt().authorities(authority))
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().is(success.required("status").asInt()))
                .andExpect(content().json(success.required("body").toString()));

        mvc.perform(post(contract.required("path").asString()).param("code", unknown.required("code").asString())
                        .with(jwt().authorities(authority))
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().is(unknown.required("status").asInt()));

        mvc.perform(post(contract.required("path").asString()).param("code", success.required("code").asString())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isForbidden());
    }
}
