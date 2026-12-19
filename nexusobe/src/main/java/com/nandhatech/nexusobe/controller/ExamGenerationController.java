package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.ChromaService;
import com.nandhatech.nexusobe.service.ExamTemplateBuilder;
import com.nandhatech.nexusobe.service.NemotronService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/exam")
@CrossOrigin(origins = "*")
public class ExamGenerationController {

    private static final Logger logger = LoggerFactory.getLogger(ExamGenerationController.class);

    @Autowired
    private ExamTemplateBuilder templateBuilder;

    @Autowired
    private NemotronService nemotronService;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private HistoricalQuestionRepository historicalQuestionRepository;

    @Autowired
    private ChromaService chromaService;

    public static class ExamGenerationRequest {
        public String examType;
        public String units;
        public String subject;
        public String courseId;
        public int pattern;
        public String part; // "A", "B", or "C"
    }

    @PostMapping("/generate")
    public ResponseEntity<String> generateExam(@RequestBody ExamGenerationRequest request) {
        String resolvedCourseId = resolveCourseId(request.courseId, request.subject);
        String resolvedUnits = resolveUnits(request.units, resolvedCourseId);
        String historicalContext = buildHistoricalPaperContext(resolvedCourseId, request.subject, resolvedUnits, request.part);

        String htmlTemplate = templateBuilder.buildHtmlTemplate(request.examType, request.pattern, resolvedUnits, request.part);

        StringBuilder promptBuilder = new StringBuilder();
        promptBuilder.append("You are a strict Anna University examiner. ")
                .append("You need to generate a question paper for the subject: ").append(request.subject).append(". ")
                .append("The questions should cover the following units/topics: ").append(resolvedUnits).append(". ")
                .append("You are generating ONLY PART ").append(request.part).append(" of the exam.\n");

        if (!historicalContext.isEmpty()) {
            promptBuilder.append("\nPREVIOUS YEAR QUESTION PAPERS (REFERENCE CONTEXT):\n")
                    .append("Below are real questions from stored previous-year university papers for this course. ")
                    .append("Use them to match the exact Anna University style, technical depth, terminology, and CO/Bloom rigor, ")
                    .append("while crafting fresh, non-duplicate questions across the syllabus.\n")
                    .append(historicalContext).append("\n");
        }

        promptBuilder.append("\nCRITICAL INSTRUCTIONS:\n")
                .append("1. If this is Part A, keep questions very concise, strictly under 10 words.\n")
                .append("2. Do not use <b> or <strong> tags.\n")
                .append("3. Fill in the provided HTML table replacing [QUESTION_X_Y] placeholders with appropriate questions based on the subject and units.\n")
                .append("4. Make sure to fill in the 'K1 - K6' column with appropriate cognitive levels (e.g. K1, K2, K3, K4).\n")
                .append("5. Return ONLY the filled HTML table rows, nothing else.\n\n")
                .append("HTML TEMPLATE:\n")
                .append(htmlTemplate);

        String aiResponse = nemotronService.generateExamContent(promptBuilder.toString());

        String sanitizedHtml = postProcessHtml(aiResponse);

        return ResponseEntity.ok(sanitizedHtml);
    }

    private String resolveCourseId(String explicitCourseId, String subject) {
        if (explicitCourseId != null && !explicitCourseId.trim().isEmpty()) {
            return explicitCourseId.trim();
        }
        if (subject != null && !subject.trim().isEmpty()) {
            String firstToken = subject.trim().split("\\s+")[0];
            if (courseRepository.existsById(firstToken)) {
                return firstToken;
            }
        }
        return null;
    }

    private String resolveUnits(String explicitUnits, String courseId) {
        if (explicitUnits != null && !explicitUnits.trim().isEmpty()) {
            return explicitUnits.trim();
        }
        if (courseId == null) {
            return "All prescribed syllabus units";
        }
        Course course = courseRepository.findById(courseId).orElse(null);
        if (course == null || course.getSyllabusUnits() == null || course.getSyllabusUnits().isEmpty()) {
            return "All prescribed syllabus units";
        }
        List<SyllabusUnit> sorted = new ArrayList<>(course.getSyllabusUnits());
        sorted.sort(Comparator.comparingInt(u -> u.getUnitNumber() != null ? u.getUnitNumber() : 99));
        StringBuilder sb = new StringBuilder();
        for (SyllabusUnit u : sorted) {
            sb.append("Unit ").append(u.getUnitNumber()).append(": ").append(u.getUnitTitle());
            if (u.getContent() != null && !u.getContent().trim().isEmpty()) {
                String snippet = u.getContent().trim().replaceAll("\\s+", " ");
                if (snippet.length() > 160) {
                    snippet = snippet.substring(0, 160) + "...";
                }
                sb.append(" (").append(snippet).append(")");
            }
            sb.append("; ");
        }
        return sb.toString().trim();
    }

    private String buildHistoricalPaperContext(String courseId, String subject, String units, String part) {
        if (courseId == null || courseId.isEmpty()) {
            return "";
        }
        try {
            List<HistoricalQuestion> stored = historicalQuestionRepository.findByHistoricalExam_Course_CourseId(courseId);
            if (stored == null || stored.isEmpty()) {
                return "";
            }

            String targetPart = part != null ? part.trim().toUpperCase() : "";
            List<HistoricalQuestion> partMatched = new ArrayList<>();
            List<HistoricalQuestion> others = new ArrayList<>();

            for (HistoricalQuestion q : stored) {
                if (q.getText() == null || q.getText().trim().isEmpty()) continue;
                String qPart = q.getPart() != null ? q.getPart().trim().toUpperCase() : "";
                if (!targetPart.isEmpty() && qPart.equals(targetPart)) {
                    partMatched.add(q);
                } else {
                    others.add(q);
                }
            }

            List<HistoricalQuestion> pool = !partMatched.isEmpty() ? partMatched : others;
            Set<String> lines = new LinkedHashSet<>();

            for (HistoricalQuestion q : pool) {
                if (lines.size() >= 10) break;
                String clean = q.getText().replaceAll("\\s+", " ").trim();
                if (clean.length() > 220) {
                    clean = clean.substring(0, 220) + "...";
                }
                String meta = String.format("[%s | %s | %s]",
                        q.getPart() != null ? "Part " + q.getPart() : "Q",
                        q.getCo() != null && !q.getCo().isBlank() ? q.getCo() : "CO?",
                        q.getBloomLevel() != null && !q.getBloomLevel().isBlank() ? q.getBloomLevel() : "K?");
                lines.add("- " + meta + " " + clean);
            }

            // Supplement with semantic matches from ChromaDB if available
            if (lines.size() < 12) {
                String query = (subject != null ? subject : courseId) + " " + (units != null ? units : "");
                List<String> semantic = chromaService.querySimilarHistoricalQuestions(courseId, query, 5);
                for (String s : semantic) {
                    if (lines.size() >= 12) break;
                    if (s == null || s.isBlank()) continue;
                    String clean = s.replaceAll("\\s+", " ").trim();
                    if (clean.length() > 220) {
                        clean = clean.substring(0, 220) + "...";
                    }
                    lines.add("- [Archive] " + clean);
                }
            }

            logger.info("Injecting {} historical question references for course {} (Part {})", lines.size(), courseId, part);
            return String.join("\n", lines);
        } catch (Exception e) {
            logger.warn("Could not load historical questions for course {}: {}", courseId, e.getMessage());
            return "";
        }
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
