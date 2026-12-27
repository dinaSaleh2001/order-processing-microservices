package com.dinasaleh.orders.inventory.outbox;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    /** A PostgreSQL advisory lock that is released when the transaction ends. */
    @Query(value = "SELECT pg_try_advisory_xact_lock(:key)", nativeQuery = true)
    boolean tryLock(@Param("key") long key);

    @Query(value = """
            SELECT * FROM outbox_events
            WHERE published_at IS NULL
            ORDER BY id
            LIMIT :batchSize
            """, nativeQuery = true)
    List<OutboxEvent> findNextBatch(@Param("batchSize") int batchSize);
}
