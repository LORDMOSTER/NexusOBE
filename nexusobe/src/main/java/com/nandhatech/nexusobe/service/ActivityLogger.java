package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.ActivityEvent;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.ActivityEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

@Service
public class ActivityLogger {

    private static final Logger log = LoggerFactory.getLogger(ActivityLogger.class);
    private static final long BURST_WINDOW_MINUTES = 2L;

    private final ActivityEventRepository activityEventRepository;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private Clock clock = Clock.systemUTC();

    @Autowired
    public ActivityLogger(ActivityEventRepository activityEventRepository,
                          @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.activityEventRepository = activityEventRepository;
        this.transactionManager = transactionManager;
    }

    public ActivityLogger(ActivityEventRepository activityEventRepository, Clock clock) {
        this.activityEventRepository = activityEventRepository;
        this.transactionManager = null;
        if (clock != null) this.clock = clock;
    }

    public void log(Faculty actor,
                    ActivityAction action,
                    String entityType,
                    String entityId,
                    String courseId,
                    String summary,
                    Map<String, Object> detailsMap) {
        String actorId = actor != null && actor.getFacultyId() != null ? actor.getFacultyId() : "SYSTEM";
        String actorName = actor != null && actor.getFullName() != null ? actor.getFullName() : actorId;
        String actorRole = actor != null ? actor.getRole() : "SYSTEM";
        String department = (actor != null && actor.getDepartment() != null)
                ? actor.getDepartment().getDepartmentCode() : null;
        log(actorId, actorName, actorRole, department, action, entityType, entityId, courseId, summary, detailsMap);
    }

    public void log(String actorId,
                    String actorName,
                    String actorRole,
                    String department,
                    ActivityAction action,
                    String entityType,
                    String entityId,
                    String courseId,
                    String summary,
                    Map<String, Object> detailsMap) {
        if (action == null) return;
        String safeActorId = (actorId != null && !actorId.isBlank()) ? actorId.trim() : "SYSTEM";
        String safeActorName = (actorName != null && !actorName.isBlank()) ? actorName.trim() : safeActorId;
        String safeEntityType = (entityType != null && !entityType.isBlank()) ? entityType.trim() : "UNKNOWN";
        String safeEntityId = (entityId != null && !entityId.isBlank()) ? entityId.trim() : "0";
        String safeSummary = (summary != null && !summary.isBlank()) ? summary.trim() : action.name();
        String safeCourseId = (courseId != null && !courseId.isBlank()) ? courseId.trim() : null;
        String safeDept = (department != null && !department.isBlank()) ? department.trim() : null;
        String detailsJson = serializeDetails(detailsMap);

        Runnable writeTask = () -> persistSafely(
                safeActorId, safeActorName, actorRole, safeDept, action,
                safeEntityType, safeEntityId, safeCourseId, safeSummary, detailsJson
        );

        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeTask.run();
                }
            });
        } else {
            writeTask.run();
        }
    }

    private void persistSafely(String actorId,
                               String actorName,
                               String actorRole,
                               String department,
                               ActivityAction action,
                               String entityType,
                               String entityId,
                               String courseId,
                               String summary,
                               String detailsJson) {
        try {
            if (transactionManager != null) {
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                tx.executeWithoutResult(status -> doPersist(
                        actorId, actorName, actorRole, department, action,
                        entityType, entityId, courseId, summary, detailsJson
                ));
            } else {
                doPersist(actorId, actorName, actorRole, department, action,
                        entityType, entityId, courseId, summary, detailsJson);
            }
        } catch (Exception ex) {
            log.warn("Non-fatal error logging activity {}: {}", action, ex.getMessage());
        }
    }

    private void doPersist(String actorId,
                           String actorName,
                           String actorRole,
                           String department,
                           ActivityAction action,
                           String entityType,
                           String entityId,
                           String courseId,
                           String summary,
                           String detailsJson) {
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        OffsetDateTime windowStart = now.minusMinutes(BURST_WINDOW_MINUTES);

        Optional<ActivityEvent> recentOpt = activityEventRepository
                .findTopByActorIdAndEntityTypeAndEntityIdAndActionAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
                        actorId, entityType, entityId, action, windowStart);

        if (recentOpt.isPresent()) {
            ActivityEvent recent = recentOpt.get();
            recent.setCount(recent.getCount() + 1);
            if (summary != null && !summary.isBlank()) {
                recent.setSummary(summary);
            }
            if (detailsJson != null) {
                recent.setDetails(detailsJson);
            }
            activityEventRepository.save(recent);
            return;
        }

        ActivityEvent event = new ActivityEvent();
        event.setOccurredAt(now);
        event.setActorId(actorId);
        event.setActorName(actorName);
        event.setActorRole(actorRole);
        event.setDepartment(department);
        event.setAction(action);
        event.setEntityType(entityType);
        event.setEntityId(entityId);
        event.setCourseId(courseId);
        event.setSummary(summary);
        event.setDetails(detailsJson);
        event.setCount(1);
        activityEventRepository.save(event);
    }

    private String serializeDetails(Map<String, Object> detailsMap) {
        if (detailsMap == null || detailsMap.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(detailsMap);
        } catch (Exception ex) {
            return null;
        }
    }
}
