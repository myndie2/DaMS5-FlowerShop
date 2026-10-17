package fr.flowershop.logservice.repositories;


import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.models.LogLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.UUID;

public interface LogRepository extends JpaRepository<LogEntity, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO logs (id, timestamp, service, level, message, environment, trace_id)
            VALUES (:id, :timestamp, :service, :level, :message, :environment, :traceId)
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("timestamp") Instant timestamp,
            @Param("service") String service,
            @Param("level") String level,
            @Param("message") String message,
            @Param("environment") String environment,
            @Param("traceId") String traceId
    );

    @Query(value = """
        SELECT log FROM LogEntity log
        WHERE (:service IS NULL OR log.service = :service)
          AND (:level IS NULL OR log.level = :level)
          AND (:traceId IS NULL OR log.traceId = :traceId)
          AND log.timestamp >= COALESCE(:startDate, log.timestamp)
          AND log.timestamp <= COALESCE(:endDate, log.timestamp)
        """)
    Page<LogEntity> search(
            @Param("service") String service,
            @Param("level") LogLevel level,
            @Param("traceId") String traceId,
            @Param("startDate") Instant startDate,
            @Param("endDate") Instant endDate,
            Pageable pagination
    );
}