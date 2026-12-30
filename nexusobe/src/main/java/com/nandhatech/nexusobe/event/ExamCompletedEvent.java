package com.nandhatech.nexusobe.event;

/**
 * Domain event published whenever an exam paper is completed (or its schedule/status changes after completion).
 */
public class ExamCompletedEvent {

    private final Long examId;

    public ExamCompletedEvent(Long examId) {
        this.examId = examId;
    }

    public Long getExamId() {
        return examId;
    }
}
