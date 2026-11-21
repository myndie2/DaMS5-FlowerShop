package fr.flowershop.productservice.repositories;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Repository
public class StockReconciliationRepository {
    private final JdbcTemplate jdbc;

    public StockReconciliationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Insert and lock also serializes commands received before any physical reservation.
    public State lock(UUID orderId, boolean reconciled, Instant now) {
        jdbc.update("""
                INSERT INTO stock_reconciliation_commands (order_id, reconciled, updated_at)
                VALUES (?, ?, ?) ON CONFLICT (order_id) DO NOTHING
                """, orderId, reconciled, Timestamp.from(now));
        return jdbc.queryForObject("""
                SELECT * FROM stock_reconciliation_commands WHERE order_id = ? FOR UPDATE
                """, (row, index) -> new State(row.getBoolean("reconciled"),
                        row.getObject("generation", Long.class), row.getString("target"),
                        row.getString("fingerprint"), row.getString("reservation_fingerprint"),
                        row.getTimestamp("expires_at") == null ? null : row.getTimestamp("expires_at").toInstant()),
                orderId);
    }

    public void accept(UUID orderId, long generation, String target, String fingerprint,
            String reservationFingerprint, Instant expiresAt, Instant now) {
        jdbc.update("""
                UPDATE stock_reconciliation_commands
                SET generation = ?, target = ?, fingerprint = ?, reservation_fingerprint = ?,
                    expires_at = ?, updated_at = ? WHERE order_id = ?
                """, generation, target, fingerprint, reservationFingerprint,
                Timestamp.from(expiresAt), Timestamp.from(now), orderId);
    }

    public record State(boolean reconciled, Long generation, String target, String fingerprint,
            String reservationFingerprint, Instant expiresAt) { }
}
