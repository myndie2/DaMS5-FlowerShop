package fr.flowershop.logclient;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

public class LogSender {

    private final HttpClient client;
    private final URI batchUrl;
    private final Duration requestTimeout;
    private final LogJson logJson = new LogJson();

    // Configure l'adresse d'envoi et les délais maximaux d'attente.
    public LogSender(URI batchUrl, Duration connectTimeout, Duration requestTimeout) {
        this.batchUrl = batchUrl;
        this.requestTimeout = requestTimeout;
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    }

    // Envoie le lot en JSON et retourne le code de réponse HTTP.
    public int sendBatch(List<LogEvent> logs) throws IOException, InterruptedException {
        // Conversion du lot en JSON
        String json = logJson.toJson(logs);
        // Prépare la requête
        HttpRequest request = HttpRequest.newBuilder(batchUrl)
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        // Envoie la requête et attend une réponse
        HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
        return response.statusCode();
    }
}