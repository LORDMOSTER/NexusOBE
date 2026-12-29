package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "exam_chat_message",
    indexes = {
        @Index(name = "idx_exam_chat_exam_created", columnList = "exam_id, created_at")
    }
)
public class ExamChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Exam exam;

    @Column(name = "role", nullable = false, length = 16)
    private String role; // USER | ASSISTANT

    @Column(name = "slot_label", length = 64)
    private String slotLabel;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "proposal_json", columnDefinition = "TEXT")
    private String proposalJson;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public ExamChatMessage() {}

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Exam getExam() { return exam; }
    public void setExam(Exam exam) { this.exam = exam; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getSlotLabel() { return slotLabel; }
    public void setSlotLabel(String slotLabel) { this.slotLabel = slotLabel; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getProposalJson() { return proposalJson; }
    public void setProposalJson(String proposalJson) { this.proposalJson = proposalJson; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
