package fr.flowershop.logservice.controllers;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.services.LogService;
import fr.flowershop.logservice.models.LogLevel;
import fr.flowershop.logservice.dto.LogResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Map;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/logs")
public class LogController {

    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    @GetMapping
    public Map<String, Object> search(
            @RequestParam(required = false) String service,
            @RequestParam(required = false) LogLevel level,
            @RequestParam(name = "trace_id", required = false) String traceId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid pagination parameters");
        }

        if (service != null && (service.isBlank() || service.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid service name");
        }

        if (traceId != null && (traceId.isBlank() || traceId.length() > 32)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid trace identifier");
        }

        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Start date must not be after end date");
        }

        try {
            Page<LogEntity> result = logService.search(service, level, traceId, startDate, endDate, page, size);

            List<LogResponse> responses = new ArrayList<>();

            for (LogEntity log : result.getContent()) {
                responses.add(toResponse(log));
            }

            return Map.of(
                    "logs", responses,
                    "page", result.getNumber(),
                    "size", result.getSize(),
                    "totalElements", result.getTotalElements(),
                    "totalPages", result.getTotalPages()
            );
        } catch (DataAccessException | TransactionException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Log storage is unavailable");
        }
    }

    // Convertit l'entité stockée en réponse destinée au client.
    private LogResponse toResponse(LogEntity log) {
        return new LogResponse(
                log.getId(),
                log.getTimestamp(),
                log.getService(),
                log.getLevel(),
                log.getMessage(),
                log.getEnvironment(),
                log.getTraceId()
        );
    }
}
