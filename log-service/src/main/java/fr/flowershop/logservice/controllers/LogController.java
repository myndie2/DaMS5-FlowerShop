package fr.flowershop.logservice.controllers;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.services.LogService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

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
}
