package fr.flowershop.kpiservice.controllers;

import fr.flowershop.kpiservice.dto.StockAvailabilitySummary;
import fr.flowershop.kpiservice.dto.VariantStockHistoryPoint;
import fr.flowershop.kpiservice.services.StockAvailabilityHistoryService;
import fr.flowershop.kpiservice.services.StockAvailabilitySnapshotService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/admin/stocks")
public class StockKpiAdminController {

    private static final Duration MAX_HISTORY_RANGE = Duration.ofDays(7);

    private final StockAvailabilitySnapshotService snapshotService;
    private final StockAvailabilityHistoryService historyService;

    public StockKpiAdminController(
            StockAvailabilitySnapshotService snapshotService,
            StockAvailabilityHistoryService historyService) {
        this.snapshotService = snapshotService;
        this.historyService = historyService;
    }

    @GetMapping("/summary")
    public ResponseEntity<StockAvailabilitySummary> findSummary(
            @RequestParam("slot") Instant slot) {
        return snapshotService.findSummary(slot)
                .map(summary -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(summary))
                .orElseGet(() -> ResponseEntity.notFound()
                        .cacheControl(CacheControl.noStore())
                        .build());
    }

    @GetMapping("/variants/{variantId}/history")
    public ResponseEntity<List<VariantStockHistoryPoint>> findHistory(
            @PathVariable("variantId") UUID variantId,
            @RequestParam("from") Instant from,
            @RequestParam("before") Instant before) {
        if (!from.isBefore(before)
                || Duration.between(from, before).compareTo(MAX_HISTORY_RANGE) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La plage doit être croissante et couvrir au plus 7 jours.");
        }

        List<VariantStockHistoryPoint> history;
        try {
            history = historyService.findHistory(variantId, from, before);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Les bornes doivent être alignées sur les créneaux de collecte.",
                    exception);
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(history);
    }
}