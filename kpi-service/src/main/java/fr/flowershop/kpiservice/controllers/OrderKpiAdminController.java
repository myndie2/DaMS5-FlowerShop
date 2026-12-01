package fr.flowershop.kpiservice.controllers;

import fr.flowershop.kpiservice.dto.DailyOrderKpi;
import fr.flowershop.kpiservice.services.DailyOrderKpiService;
import fr.flowershop.kpiservice.dto.DailyAverageBasketResult;
import fr.flowershop.kpiservice.services.DailyAverageBasketSnapshotService;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
@RequestMapping("/admin/orders")
public class OrderKpiAdminController {

    private static final int MAX_RANGE_DAYS = 90;

    private final DailyOrderKpiService service;

    private final DailyAverageBasketSnapshotService averageBasketService;

    public OrderKpiAdminController(
            DailyOrderKpiService service,
            DailyAverageBasketSnapshotService averageBasketService) {
        this.service = service;
        this.averageBasketService = averageBasketService;
    }

    @GetMapping("/daily")
    public ResponseEntity<List<DailyOrderKpi>> findDailyOrders(
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > MAX_RANGE_DAYS || LocalDate.MAX.equals(to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La période doit couvrir entre 1 et 90 jours.");
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.findByDateRange(from, to));
    }
    @GetMapping("/average-basket")
    public ResponseEntity<DailyAverageBasketResult> findAverageBasket(
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(averageBasketService.findByDate(date));
    }

}