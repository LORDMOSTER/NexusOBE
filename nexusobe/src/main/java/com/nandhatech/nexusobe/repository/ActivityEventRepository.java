package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.ActivityEvent;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Append-only repository: exposes save and query operations, zero delete methods.
 */
public interface ActivityEventRepository extends Repository<ActivityEvent, Long>, JpaSpecificationExecutor<ActivityEvent> {

    ActivityEvent save(ActivityEvent event);

    Optional<ActivityEvent> findById(Long id);

    List<ActivityEvent> findAll();

    Optional<ActivityEvent> findTopByActorIdAndEntityTypeAndEntityIdAndActionAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
            String actorId,
            String entityType,
            String entityId,
            ActivityAction action,
            OffsetDateTime since
    );
}
