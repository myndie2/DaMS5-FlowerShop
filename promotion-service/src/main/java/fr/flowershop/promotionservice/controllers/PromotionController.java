package fr.flowershop.promotionservice.controllers;

import fr.flowershop.promotionservice.dto.DiscountRequest;
import fr.flowershop.promotionservice.dto.DiscountResponse;
import fr.flowershop.promotionservice.dto.PromotionRequest;
import fr.flowershop.promotionservice.dto.PromotionResponse;
import fr.flowershop.promotionservice.services.PromotionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/promotions")
public class PromotionController {

    private final PromotionService promotionService;

    public PromotionController(PromotionService promotionService) {
        this.promotionService = promotionService;
    }

    @GetMapping
    public List<PromotionResponse> findAll() {
        return promotionService.findAll();
    }

    @GetMapping("/{promotionId}")
    public PromotionResponse findById(@PathVariable UUID promotionId) {
        return promotionService.findById(promotionId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PromotionResponse create(@Valid @RequestBody PromotionRequest request) {
        return promotionService.create(request);
    }

    @PutMapping("/{promotionId}")
    public PromotionResponse update(@PathVariable UUID promotionId,
                                    @Valid @RequestBody PromotionRequest request) {
        return promotionService.update(promotionId, request);
    }

    @DeleteMapping("/{promotionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID promotionId) {
        promotionService.delete(promotionId);
    }

    @PostMapping("/validate")
    public DiscountResponse calculateDiscount(@RequestParam String code,
                                              @Valid @RequestBody DiscountRequest request) {
        return promotionService.calculateDiscount(code, request);
    }
}
