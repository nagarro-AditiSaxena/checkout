package com.example.checkout.checkout;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {

	@Query(value = """
			SELECT *
			FROM outbox_events
			WHERE status = 'PENDING' AND event_type = :eventType
			ORDER BY created_at, event_id
			LIMIT 1
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	Optional<OutboxEventEntity> findNextPendingForUpdate(@Param("eventType") String eventType);
}
