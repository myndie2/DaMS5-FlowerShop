package fr.flowershop.userservice.controllers;

import fr.flowershop.userservice.dto.AddressRequest;
import fr.flowershop.userservice.dto.AddressResponse;
import fr.flowershop.userservice.services.AddressService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users/addresses")
@PreAuthorize("hasRole('USER') or hasRole('ADMIN')")
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @PostMapping
    public ResponseEntity<AddressResponse> addAddress(
            JwtAuthenticationToken authentication, 
            @Valid @RequestBody AddressRequest request) {
        String keycloakId = authentication.getName(); // Extrait le 'sub' du JWT
        AddressResponse response = addressService.createAddress(keycloakId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<AddressResponse>> getAddresses(JwtAuthenticationToken authentication) {
        String keycloakId = authentication.getName();
        List<AddressResponse> responses = addressService.getUserAddresses(keycloakId);
        return ResponseEntity.ok(responses);
    }

    @PutMapping("/{id}")
    public ResponseEntity<AddressResponse> updateAddress(
            JwtAuthenticationToken authentication,
            @PathVariable UUID id,
            @Valid @RequestBody AddressRequest request) {
        String keycloakId = authentication.getName();
        AddressResponse response = addressService.updateAddress(keycloakId, id, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteAddress(
            JwtAuthenticationToken authentication,
            @PathVariable UUID id) {
        String keycloakId = authentication.getName();
        addressService.deleteAddress(keycloakId, id);
        return ResponseEntity.noContent().build();
    }
}