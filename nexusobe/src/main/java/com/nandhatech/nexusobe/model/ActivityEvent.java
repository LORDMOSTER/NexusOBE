package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Append-only audit log of user and workflow activity.
 * Never store question stems or keystrokes in details.
 */
@Entity
@Table(
    name = "activity_events",
    indexes = {
        @Index(name = "idx_activity_occurred_at", columnList = "occurred_at"),
        @Index(name = "idx_activity_actor_occurred", columnList = "actor_id, occurred_at"),
        @Index(name = "idx_activity_course_occurred", columnList = "course_id, occurred_at"),
        @Index(name = "idx_activity_dept_occurred", columnList = "department, occurred_at"),
        @Index(name = "idx_activity_burst", columnList = "actor_id, entity_type, entity_id, action, occurred_at")
    }
)
public class ActivityEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "actor_id", length = 40, nullable = false)
    private String actorId;

    @Column(name = "actor_name", length = 120, nullable = false)
    private String actorName;

    @Column(name = "actor_role", length = 30)
    private String actorRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", length = 50, nullable = false)
    private ActivityAction action;

    @Column(name = "entity_type", length = 40, nullable = false)
    private String entityType;

    @Column(name = "entity_id", length = 60, nullable = false)
    private String entityId;

    @Column(name = "course_id", length = 20)
    private String courseId;

    @Column(name = "department", length = 30)
    private String department;

    @Column(name = "summary", length = 500, nullable = false)
    private String summary;

    @Column(name = "details", columnDefinition = "TEXT")
    private String details;

    @Column(name = "event_count", nullable = false)
    private int count = 1;

    public ActivityEvent() {
        this.occurredAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }

    public String getActorId() { return actorId; }
    public void setActorId(String actorId) { this.actorId = actorId; }

    public String getActorName() { return actorName; }
    public void setActorName(String actorName) { this.actorName = actorName; }

    public String getActorRole() { return actorRole; }
    public void setActorRole(String actorRole) { this.actorRole = actorRole; }

    public ActivityAction getAction() { return action; }
    public void setAction(ActivityAction action) { this.action = action; }

    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }

    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }

    public int getCount() { return count; }
    public void setCount(int count) { this.count = count; }
}
