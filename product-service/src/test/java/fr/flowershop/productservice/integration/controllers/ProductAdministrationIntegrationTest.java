package fr.flowershop.productservice.integration.controllers;

import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.VatRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real committed transactions against the disposable PostgreSQL database, without a test transaction. */
@SpringBootTest
@AutoConfigureMockMvc
@Tag("integration")
class ProductAdministrationIntegrationTest extends PostgresTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private VatRepository vats;
    @Autowired private CategoryRepository categories;

    private final UUID vatId = UUID.randomUUID();
    private final UUID updatedVatId = UUID.randomUUID();
    private final UUID categoryId = UUID.randomUUID();
    private UUID productId;

    @AfterEach
    void removeOnlyTestFixtures() {
        if (productId != null) {
            jdbc.update("DELETE FROM product_categories WHERE product_id = ?", productId);
            jdbc.update("DELETE FROM product_translations WHERE product_id = ?", productId);
            jdbc.update("DELETE FROM products WHERE product_id = ?", productId);
        }
        categories.deleteById(categoryId);
        vats.deleteById(vatId);
        vats.deleteById(updatedVatId);
    }

    @Test
    void persistsCompleteProductAdministrationThroughHttpAndKeepsDeletedHistory() throws Exception {
        vats.saveAndFlush(new Vat(vatId, "Administration test", new BigDecimal("20.00"), "FR"));
        vats.saveAndFlush(new Vat(updatedVatId, "Reduced administration test", new BigDecimal("5.50"), "FR"));
        categories.saveAndFlush(new Category(categoryId));
        List<ProductTranslationRequest> translations = java.util.stream.IntStream.rangeClosed(1, 4)
                .mapToObj(index -> new ProductTranslationRequest(
                        UUID.fromString("00000000-0000-4000-8000-00000000000" + index), "Admin flower " + index, "Description"
                )).toList();
        String body = mvc.perform(post("/products").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new ProductRequest(vatId, List.of(), translations))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        productId = UUID.fromString(mapper.readTree(body).get("productId").asText());
        assertFalse(jdbc.queryForObject("SELECT active FROM products WHERE product_id = ?", Boolean.class, productId));
        mvc.perform(get("/admin/products").with(user("admin").roles("ADMIN"))
                        .param("search", "Admin flower").param("active", "false"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.products[0].productId").value(productId.toString()));
        mvc.perform(put("/products/{id}/translations", productId).with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new ProductTranslationRequest(translations.getFirst().languageId(), "Updated flower", "Updated description"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Updated flower"));
        mvc.perform(put("/products/{id}/categories", productId).with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"categoryIds\":[\"" + categoryId + "\"]}"))
                .andExpect(status().isNoContent());
        mvc.perform(put("/products/{id}/vat", productId).with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"vatId\":\"" + updatedVatId + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/products/{id}", productId).with(user("admin").roles("ADMIN"))
                        .param("includeInactive", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Updated flower"))
                .andExpect(jsonPath("$.vatId").value(updatedVatId.toString()))
                .andExpect(jsonPath("$.categoryIds[0]").value(categoryId.toString()));
        mvc.perform(patch("/products/{id}/active", productId).with(user("admin").roles("ADMIN")).param("active", "true"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/products/{id}", productId)).andExpect(status().isOk());
        mvc.perform(patch("/products/{id}/active", productId).with(user("admin").roles("ADMIN")).param("active", "false"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/products/{id}", productId)).andExpect(status().isNotFound());
        mvc.perform(delete("/products/{id}", productId).with(user("admin").roles("ADMIN")))
                .andExpect(status().isNoContent());
        assertNotNull(jdbc.queryForObject("SELECT deleted_at FROM products WHERE product_id = ?", java.sql.Timestamp.class, productId));
        assertNotNull(jdbc.queryForObject("SELECT name FROM product_translations WHERE product_id = ? AND language_id = ?",
                String.class, productId, translations.getFirst().languageId()));
        mvc.perform(get("/admin/products").with(user("admin").roles("ADMIN")).param("search", "Updated flower"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.products").isEmpty());
    }
    @Test
    void retiredCategoryIsHiddenFromPublicFilterAndStillUsableByAdmin() throws Exception {
        vats.saveAndFlush(new Vat(vatId, "Category filter VAT", new BigDecimal("20.00"), "FR"));
        categories.saveAndFlush(new Category(categoryId));
        List<ProductTranslationRequest> translations = java.util.stream.IntStream.rangeClosed(1, 4)
                .mapToObj(index -> new ProductTranslationRequest(
                        UUID.fromString("00000000-0000-4000-8000-00000000000" + index), "Flower", "Description"
                )).toList();
        String body = mvc.perform(post("/products").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new ProductRequest(vatId, List.of(categoryId), translations))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        productId = UUID.fromString(mapper.readTree(body).get("productId").asText());
        mvc.perform(patch("/products/{id}/active", productId).with(user("admin").roles("ADMIN")).param("active", "true"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/products").param("categoryId", categoryId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.products[0].productId").value(productId.toString()));
        mvc.perform(patch("/categories/{id}/active", categoryId).with(user("admin").roles("ADMIN")).param("active", "false"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/products").param("categoryId", categoryId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.products").isEmpty());
        mvc.perform(get("/admin/products").with(user("admin").roles("ADMIN")).param("categoryId", categoryId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.products[0].productId").value(productId.toString()));
    }

    @Test
    void rejectsUnauthorizedAndNonAdminAccessToAdminReadAndProductCreation() throws Exception {
        mvc.perform(get("/admin/products").param("page", "0").param("size", "20").param("sort", "NAME_ASC"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/products").with(user("customer").roles("USER"))
                        .param("page", "0").param("size", "20").param("sort", "NAME_ASC"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/products").with(user("customer").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

}
