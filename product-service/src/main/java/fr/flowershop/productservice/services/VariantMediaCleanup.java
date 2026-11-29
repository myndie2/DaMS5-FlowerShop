package fr.flowershop.productservice.services;

import fr.flowershop.productservice.repositories.ProductImageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Service
public class VariantMediaCleanup {
    private static final Logger LOGGER = LoggerFactory.getLogger(VariantMediaCleanup.class);
    private static final int MAX_ATTEMPTS = 8;

    private final JdbcTemplate jdbc;
    private final ProductImageRepository images;
    private final CloudinaryImageStorageService storage;
    private final TransactionTemplate transaction;

    public VariantMediaCleanup(JdbcTemplate jdbc, ProductImageRepository images,
            CloudinaryImageStorageService storage, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.images = images;
        this.storage = storage;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    void trackUpload(String key) {
        transaction.executeWithoutResult(status -> jdbc.update("""
                INSERT INTO variant_media_cleanup (storage_key, next_attempt_at)
                VALUES (?, CURRENT_TIMESTAMP + INTERVAL '5 minutes')
                """, key));
    }

    void attachUpload(String key) {
        int removed = jdbc.update("""
                DELETE FROM variant_media_cleanup
                WHERE storage_key = ? AND state = 'PENDING' AND attempts = 0
                """, key);
        if (removed != 1) {
            throw new IllegalStateException("Image cleanup already started");
        }
    }

    void trackDeletion(String key) {
        jdbc.update("""
                INSERT INTO variant_media_cleanup (storage_key, next_attempt_at)
                VALUES (?, CURRENT_TIMESTAMP)
                ON CONFLICT (storage_key) DO UPDATE SET state = 'PENDING', attempts = 0,
                    next_attempt_at = CURRENT_TIMESTAMP, lease_token = NULL
                """, key);
    }

    void requestRecheck(String key) {
        // Keep an active lease intact. Its holder must observe the request when completing.
        transaction.executeWithoutResult(status -> jdbc.update("""
                UPDATE variant_media_cleanup
                SET state = 'PENDING', recheck_requested = TRUE,
                    attempts = CASE WHEN state IN ('DONE', 'BLOCKED') THEN 0 ELSE attempts END,
                    next_attempt_at = CASE WHEN lease_token IS NULL THEN CURRENT_TIMESTAMP ELSE next_attempt_at END
                WHERE storage_key = ? AND state IN ('PENDING', 'DONE', 'BLOCKED')
                """, key));
    }

    void cleanNow(String key, boolean verifyAgain) {
        UUID lease = UUID.randomUUID();
        Integer attempt = transaction.execute(status -> jdbc.query("""
                UPDATE variant_media_cleanup
                SET lease_token = ?, recheck_requested = FALSE, attempts = LEAST(attempts + 1, ?),
                    next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '5 minutes'
                WHERE storage_key = ? AND state = 'PENDING'
                    AND (lease_token IS NULL OR next_attempt_at <= CURRENT_TIMESTAMP)
                RETURNING attempts
                """, rs -> rs.next() ? rs.getInt(1) : null, lease, MAX_ATTEMPTS, key));
        if (attempt == null) {
            return;
        }
        try {
            if (Boolean.TRUE.equals(transaction.execute(status -> images.existsByStorageKey(key)))) {
                complete(key, lease, "RETAINED");
            } else {
                storage.delete(key);
                // An upload whose HTTP response was lost may still be completing remotely.
                complete(key, lease, verifyAgain ? "PENDING" : "DONE");
            }
        } catch (RuntimeException failure) {
            String state = attempt >= MAX_ATTEMPTS ? "BLOCKED" : "PENDING";
            complete(key, lease, state);
            LOGGER.warn("Variant media cleanup: key={}, attempt={}, state={}, failure={}",
                    key, attempt, state, failure.getClass().getSimpleName());
        }
    }

    private void complete(String key, UUID lease, String state) {
        transaction.executeWithoutResult(status -> jdbc.update("""
                UPDATE variant_media_cleanup
                SET state = CASE WHEN recheck_requested AND ? <> 'RETAINED' THEN 'PENDING' ELSE ? END,
                    next_attempt_at = CASE WHEN recheck_requested THEN CURRENT_TIMESTAMP ELSE next_attempt_at END,
                    attempts = CASE WHEN recheck_requested AND ? = 'BLOCKED' THEN 0 ELSE attempts END,
                    lease_token = NULL
                WHERE storage_key = ? AND lease_token = ?
                """, state, state, state, key, lease));
    }

    public void retryDue() {
        for (String key : jdbc.queryForList("""
                SELECT storage_key FROM variant_media_cleanup
                WHERE state = 'PENDING' AND next_attempt_at <= CURRENT_TIMESTAMP
                ORDER BY next_attempt_at, storage_key LIMIT 50
                """, String.class)) {
            cleanNow(key, false);
        }
    }
}
