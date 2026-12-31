package com.nandhatech.nexusobe.dto.exam;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class ExamSessionDtos {

    public static class AutosaveRequest {
        @NotNull(message = "Exam version is required for optimistic locking.")
        public Long version;

        public String htmlContent;
        public String title;
        public String stage;
        public String planJson;
        public String generationReportJson;
        public Boolean needsReview;
        public String layoutDensity;
        public Long userId;
    }

    public static class LockRequest {
        @NotNull(message = "userId is required to acquire or renew an edit lock.")
        public Long userId;

        public String userName;
        public String clientSessionId;
        public Boolean forceTakeover;
    }

    public static class ChatPostRequest {
        @NotBlank(message = "role is required (USER or ASSISTANT).")
        public String role;

        @NotBlank(message = "content is required.")
        public String content;

        public String slotLabel;
        public String proposalJson;
        public Long userId;
    }

    public static class ChatProposalUpdateRequest {
        @NotBlank(message = "proposalJson is required.")
        public String proposalJson;

        public Long userId;
    }
}
