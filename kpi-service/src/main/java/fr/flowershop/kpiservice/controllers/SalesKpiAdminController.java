package fr.flowershop.kpiservice.controllers;

import fr.flowershop.kpiservice.dto.DailySalesRankingResult;
import fr.flowershop.kpiservice.services.DailySalesSnapshotService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/admin/sales")
public class SalesKpiAdminController {

    private final DailySalesSnapshotService snapshotService;

    public SalesKpiAdminController(DailySalesSnapshotService snapshotService) {
        this.snapshotService = snapshotService;
    }

    @GetMapping("/top")
    public ResponseEntity<DailySalesRankingResult> findTop(
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "limit", defaultValue = "10") int limit) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La limite doit être comprise entre 1 et 100.");
        }

        return snapshotService.findTop(date, limit)
                .map(result -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(result))
                .orElseGet(() -> ResponseEntity.notFound()
                        .cacheControl(CacheControl.noStore())
                        .build());
    }
}