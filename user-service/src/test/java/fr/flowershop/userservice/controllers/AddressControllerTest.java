package fr.flowershop.userservice.controllers;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.flowershop.userservice.config.SecurityConfig;
import fr.flowershop.userservice.dto.AddressRequest;
import fr.flowershop.userservice.dto.AddressResponse;
import fr.flowershop.userservice.services.AddressService;

@WebMvcTest(AddressController.class)
@Import(SecurityConfig.class)
class AddressControllerTest {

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
}