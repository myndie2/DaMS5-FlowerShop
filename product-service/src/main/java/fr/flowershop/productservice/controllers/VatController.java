package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.VatResponse;
import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.exceptions.VatConflictException;
import fr.flowershop.productservice.services.VatService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;

@RestController
@RequestMapping("/vats")
public class VatController {

    private final VatService vatService;

    public VatController(VatService vatService) {
        this.vatService = vatService;
    }

    @GetMapping
    public List<VatResponse> findAll() {
        List<VatResponse> responses = new ArrayList<>();
        for (Vat vat : vatService.findAll()) {
            responses.add(toResponse(vat));
        }
        return responses;
    }

    @GetMapping("/{vatId}")
    public VatResponse findById(@PathVariable UUID vatId) {
        Vat vat = vatService.findById(vatId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "VAT rate not found"
                ));
        return toResponse(vat);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VatResponse create(@Valid @RequestBody VatRequest request) {
        Vat vat = vatService.create(request);
        return toResponse(vat);
    }

    @PutMapping("/{vatId}")
    public VatResponse update(@PathVariable UUID vatId, @Valid @RequestBody VatRequest request,
            @RequestParam @PositiveOrZero long expectedVersion) {
        Vat vat = vatService.update(vatId, request, expectedVersion)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "VAT rate not found"
                ));
        return toResponse(vat);
    }

    @ExceptionHandler(VatConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> staleVersion(VatConflictException exception) {
        return Map.of("code", "VERSION_CONFLICT", "error", exception.getMessage());
    }

    // Convertit l'entité stockée en réponse destinée au client.
    private VatResponse toResponse(Vat vat) {
        return new VatResponse(
                vat.getVatId(),
                vat.getLabel(),
                vat.getRate(),
                vat.getCountry(),
                vat.getVersion()
        );
    }
}