package fr.flowershop.logclient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;

public class LogQueue {

    private final ArrayBlockingQueue<LogEvent> queue;

    // Crée une file dont la capacité maximale est fixée.
    public LogQueue(int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity);
    }

    // Ajoute un log sans attendre de place ; retourne false si la file est pleine.
    public boolean offer(LogEvent event) {
        return queue.offer(event);
    }

    // Retire et retourne les premiers logs, dans la limite de la taille du lot.
    public List<LogEvent> drainBatch(int maxBatchSize) {
        if (maxBatchSize <= 0) {
            throw new IllegalArgumentException(
                    "Batch size must be positive"
            );
        }
        List<LogEvent> batch = new ArrayList<>();
        queue.drainTo(batch, maxBatchSize);
        return batch;
    }

    // Retourne le nombre de logs actuellement dans la file.
    public int size() {
        return queue.size();
    }
}