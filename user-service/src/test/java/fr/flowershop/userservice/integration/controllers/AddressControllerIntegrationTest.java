package fr.flowershop.userservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.userservice.controllers.AddressController;
import fr.flowershop.userservice.config.SecurityConfig;
import fr.flowershop.userservice.dto.AddressRequest;
import fr.flowershop.userservice.dto.AddressResponse;
import fr.flowershop.userservice.exceptions.ResourceAccessDeniedException;
import fr.flowershop.userservice.exceptions.ResourceNotFoundException;
import fr.flowershop.userservice.services.AddressService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AddressController.class)
@Import(SecurityConfig.class)
@Tag("integration")
class AddressControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AddressService addressService;

    @Test
    void getAddresses_WithValidJwt_ReturnsOk() throws Exception {
        AddressResponse response = new AddressResponse();
        response.setId(UUID.randomUUID());
        response.setCity("Montpellier");

        when(addressService.getUserAddresses(anyString())).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/users/addresses")
                .with(jwt().jwt(j -> j.subject("test-sub")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andDo(print()) 
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].city").value("Montpellier"));
    }

    @Test
    void addAddress_WithValidJwt_ReturnsCreated() throws Exception {
        AddressResponse response = new AddressResponse();
        response.setCity("Paris");

        when(addressService.createAddress(anyString(), any(AddressRequest.class))).thenReturn(response);

        String requestJson = """
                {
                    "address": "10 Rue de Rivoli",
                    "city": "Paris",
                    "postalCode": "75001",
                    "country": "France"
                }
                """;

        mockMvc.perform(post("/api/v1/users/addresses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestJson)
                .with(csrf())
                .with(jwt().jwt(j -> j.subject("test-sub")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andDo(print()) 
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.city").value("Paris"));
    }

    @Test
    void addAddress_WithInvalidRequest_ReturnsBadRequest() throws Exception {
        // Un JSON volontairement invalide (il manque "address", "country", et le "postalCode" est trop court)
        String invalidRequestJson = """
                {
                    "city": "Montpellier",
                    "postalCode": "34" 
                }
                """;

        mockMvc.perform(post("/api/v1/users/addresses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(invalidRequestJson)
                .with(csrf())
                .with(jwt().jwt(j -> j.subject("test-sub")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isBadRequest())
                // On vérifie que la structure correspond bien à notre ErrorResponse
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists()); 
    }

    @Test
    void updateAddress_WhenAddressNotFound_ReturnsNotFound() throws Exception {
        UUID fakeId = UUID.randomUUID();
        
        // Un DTO valide pour passer la barrière du @Valid
        String validRequestJson = """
                {
                    "address": "10 Rue Inconnue",
                    "city": "Paris",
                    "postalCode": "75001",
                    "country": "France"
                }
                """;

        when(addressService.updateAddress(anyString(), eq(fakeId), any(AddressRequest.class)))
                .thenThrow(new ResourceNotFoundException("Adresse introuvable avec l'ID : " + fakeId));

        mockMvc.perform(put("/api/v1/users/addresses/" + fakeId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validRequestJson)
                .with(csrf())
                .with(jwt().jwt(j -> j.subject("test-sub")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void deleteAddress_WhenAddressBelongsToOtherUser_ReturnsForbidden() throws Exception {
        UUID id = UUID.randomUUID();

        doThrow(new ResourceAccessDeniedException("Accès refusé : Cette adresse ne vous appartient pas"))
                .when(addressService).deleteAddress(anyString(), eq(id));

        mockMvc.perform(delete("/api/v1/users/addresses/" + id)
                .with(csrf())
                .with(jwt().jwt(j -> j.subject("test-sub")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}