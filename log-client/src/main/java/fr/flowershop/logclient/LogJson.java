package fr.flowershop.logclient;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;

import java.time.Instant;

public class LogJson {

    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(
                    Instant.class,
                    (JsonSerializer<Instant>) (instant, type, context) ->
                            new JsonPrimitive(instant.toString())
            )
            .create();

    // Convertit un événement en objet JSON pour Kafka.
    public String toJson(LogEvent log) {
        return gson.toJson(log);
    }
}