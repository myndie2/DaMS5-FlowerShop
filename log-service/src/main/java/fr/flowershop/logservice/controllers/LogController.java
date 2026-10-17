package fr.flowershop.logservice.controllers;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.services.LogService;
import fr.flowershop.logservice.models.LogLevel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.List;
import java.util.Map;
import java.time.Instant;

@RestController
@RequestMapping("/logs")
public class LogController {

    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LogEntity create(@Valid @RequestBody LogEntity log) {
        try {
            return logService.save(log);
        } catch (DataAccessException | TransactionException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Log storage is unavailable"
            );
        }
    }

    @PostMapping("/batch")
    public Map<String, Integer> createBatch(@RequestBody @NotEmpty @Size(max = 100) List<@NotNull @Valid LogEntity> logs) {
        try {
            return logService.saveBatch(logs);
        } catch (DataAccessException | TransactionException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Log storage is unavailable"
            );
        }
    }

    @GetMapping
    public Map<String, Object> search(@RequestParam(required=false) String service, @RequestParam(required = false) LogLevel level, @RequestParam(name = "trace_id", required = false) String traceId,  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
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
            return Map.of(
                    "logs", result.getContent(),
                    "page", result.getNumber(),
                    "size", result.getSize(),
                    "totalElements", result.getTotalElements(),
                    "totalPages", result.getTotalPages()
            );
        } catch (DataAccessException | TransactionException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Log storage is unavailable");
        }
    }
}
