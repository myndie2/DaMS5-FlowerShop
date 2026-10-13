package fr.flowershop.logclient;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;

import java.time.Instant;
import java.util.List;

public class LogJson {

    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(
                    Instant.class,
                    (JsonSerializer<Instant>) (instant, type, context) ->
                            new JsonPrimitive(instant.toString())
            )
            .create();

    // Convertit un lot de logs en tableau JSON pour le LogService.
    public String toJson(List<LogEvent> logs) {
        return gson.toJson(logs);
    }
}