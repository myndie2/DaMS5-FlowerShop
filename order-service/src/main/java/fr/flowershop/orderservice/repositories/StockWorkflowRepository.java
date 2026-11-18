package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.StockWorkflow;
import fr.flowershop.orderservice.models.StockWorkflow.Phase;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StockWorkflowRepository extends JpaRepository<StockWorkflow, UUID> {
    @Query("select w.orderId from StockWorkflow w where (w.phase = :pending and w.nextAttemptAt <= :now) "
            + "or (w.phase = :running and w.leaseUntil <= :now) order by w.nextAttemptAt, w.orderId")
    List<UUID> findDue(@Param("now") Instant now, @Param("pending") Phase pending,
                        @Param("running") Phase running, Pageable pageable);
}
