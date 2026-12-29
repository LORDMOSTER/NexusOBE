package com.nandhatech.nexusobe.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Response DTO returned by POST /api/historical-exams/upload so partial saves,
 * missing-marks flags, number gaps, and per-question warnings never abort an upload.
 */
public class HistoricalUploadResponse {
    public Long examId;
    public String title;
    public String paperCode;
    public int questionsSaved;
    public int questionsFlagged;
    public List<UploadWarning> warnings = new ArrayList<>();

    public static class UploadWarning {
        public String questionNo;
        public String code;
        public String message;

        public UploadWarning() {}

        public UploadWarning(String questionNo, String code, String message) {
            this.questionNo = questionNo;
            this.code = code;
            this.message = message;
        }
    }
}
