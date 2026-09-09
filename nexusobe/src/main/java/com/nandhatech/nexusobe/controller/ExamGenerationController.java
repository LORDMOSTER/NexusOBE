package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.ExamTemplateBuilder;
import com.nandhatech.nexusobe.service.NemotronService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/exam")
@CrossOrigin(origins = "*")
public class ExamGenerationController {

    @Autowired
    private ExamTemplateBuilder templateBuilder;

    @Autowired
    private NemotronService nemotronService;

    public static class ExamGenerationRequest {
        public String examType;
        public String units;
        public String subject;
        public int pattern;
        public String part; // "A", "B", or "C"
    }

    @PostMapping("/generate")
    public ResponseEntity<String> generateExam(@RequestBody ExamGenerationRequest request) {
        String htmlTemplate = templateBuilder.buildHtmlTemplate(request.examType, request.pattern, request.units, request.part);

        String systemPrompt = "You are a strict Anna University examiner. " +
                "You need to generate a question paper for the subject: " + request.subject + ". " +
                "The questions should cover the following units/topics: " + request.units + ". " +
                "You are generating ONLY PART " + request.part + " of the exam. " +
                "CRITICAL INSTRUCTIONS: " +
                "1. If this is Part A, keep questions very concise, strictly under 10 words. " +
                "2. Do not use <b> or <strong> tags. " +
                "3. Fill in the provided HTML table replacing [QUESTION_X_Y] placeholders with appropriate questions based on the subject and units. " +
                "4. Make sure to fill in the 'K1 - K6' column with appropriate cognitive levels (e.g. K1, K2, K3, K4). " +
                "5. Return ONLY the filled HTML table rows, nothing else.\n\n" +
                "HTML TEMPLATE:\n" + htmlTemplate;

        String aiResponse = nemotronService.generateExamContent(systemPrompt);

        String sanitizedHtml = postProcessHtml(aiResponse);

        return ResponseEntity.ok(sanitizedHtml);
    }

    private String postProcessHtml(String aiResponse) {
        String processed = aiResponse;

        // Strip markdown blocks if present
        processed = processed.replaceAll("(?s)```html\\s*(.*?)\\s*```", "$1");
        processed = processed.replaceAll("(?s)```\\s*(.*?)\\s*```", "$1");

        // Extract content between <table> and </table>
        Pattern tablePattern = Pattern.compile("(?s)(<table.*?>.*?</table>)");
        Matcher matcher = tablePattern.matcher(processed);
        if (matcher.find()) {
            processed = matcher.group(1);
        }

        // Remove <b> and <strong> tags
        processed = processed.replaceAll("(?i)<b>(.*?)</b>", "$1");
        processed = processed.replaceAll("(?i)<strong>(.*?)</strong>", "$1");

        return processed;
    }
}
