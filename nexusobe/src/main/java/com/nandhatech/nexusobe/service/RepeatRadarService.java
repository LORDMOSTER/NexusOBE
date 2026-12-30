package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.ChromaService.ChromaMatch;
import com.nandhatech.nexusobe.service.ChromaService.ScoredQueryResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reference-only Repeat Radar comparing draft slots against ALL ACTIVE course questions
 * (via ChromaDB with calibrated Java cosine fallback), strictly masking hits from
 * papers whose visibleFrom timestamp is still in the future. Never logs question text.
 */
@Service
public class RepeatRadarService {

    private static final Logger logger = LoggerFactory.getLogger(RepeatRadarService.class);
    private static final int MAX_CACHE_ENTRIES = 512;
    private static final int MAX_SCAN_SLOTS = 40;
    private static final double AMBER_MIN = 0.60;
    private static final double RED_MIN = 0.82;

    private static final Pattern TR_PATTERN = Pattern.compile("(?is)<tr\\b([^>]*)>(.*?)</tr>");
    private static final Pattern TD_PATTERN = Pattern.compile("(?is)<t[dh]\\b([^>]*)>(.*?)</t[dh]>");

    public static class RadarHit {
        public double similarity;
        public int similarityPercent;
        public String band; // GREEN | AMBER | RED
        public String paperCode;
        public Integer year;
        public String partAndNo;
        public String visibility; // VISIBLE | MASKED
        public String text;
        public String imageRef;
    }

    public static class SlotRadarResult {
        public String slotId;
        public double maxSimilarity;
        public int maxSimilarityPercent;
        public String band; // GREEN | AMBER | RED
        public boolean approximateOfflineMode;
        public List<RadarHit> hits = new ArrayList<>();
    }

    public static class PaperScanResult {
        public int repeatsCount;
        public int nearRepeatsCount;
        public String summaryText;
        public boolean approximateOfflineMode;
        public int slotsScanned;
        public List<SlotRadarResult> slots = new ArrayList<>();
    }

    public static class SlotInput {
        public String slotId;
        public String text;

        public SlotInput() {}
        public SlotInput(String slotId, String text) {
            this.slotId = slotId;
            this.text = text;
        }
    }

    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final ChromaService chromaService;
    private final ArchiveIngestionService archiveIngestionService;
    private final ExamCodeService examCodeService;

    // Size-bounded in-memory LRU cache keyed by (courseId | selfExamId | archiveRevision | sha256(slotText))
    private final Map<String, SlotRadarResult> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, SlotRadarResult> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            }
    );

    @Autowired
    public RepeatRadarService(HistoricalQuestionRepository historicalQuestionRepository,
                              ChromaService chromaService,
                              ArchiveIngestionService archiveIngestionService,
                              ExamCodeService examCodeService) {
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.chromaService = chromaService;
        this.archiveIngestionService = archiveIngestionService;
        this.examCodeService = examCodeService;
    }

    public SlotRadarResult checkSingleSlot(Exam exam, String slotId, String suppliedSlotText) {
        String courseId = resolveCourseId(exam);
        String text = suppliedSlotText;
        if (text == null || text.isBlank()) {
            text = extractSlotTextFromHtml(exam != null ? exam.getHtmlContent() : null, slotId);
        }
        List<HistoricalQuestion> engineArchive = loadEngineArchiveForCourse(courseId, exam != null ? exam.getId() : null);
        return checkSlotWithArchive(exam, courseId, slotId, text, engineArchive);
    }

    public PaperScanResult scanExam(Exam exam, List<SlotInput> suppliedSlots) {
        String courseId = resolveCourseId(exam);
        List<SlotInput> inputs = new ArrayList<>();
        if (suppliedSlots != null && !suppliedSlots.isEmpty()) {
            for (SlotInput si : suppliedSlots) {
                if (inputs.size() >= MAX_SCAN_SLOTS) break;
                if (si != null && si.slotId != null && !si.slotId.isBlank() && si.text != null && !si.text.isBlank()) {
                    inputs.add(si);
                }
            }
        } else if (exam != null && exam.getHtmlContent() != null) {
            inputs.addAll(extractAllSlotsFromHtml(exam.getHtmlContent(), MAX_SCAN_SLOTS));
        }

        List<HistoricalQuestion> engineArchive = loadEngineArchiveForCourse(courseId, exam != null ? exam.getId() : null);

        PaperScanResult scan = new PaperScanResult();
        for (SlotInput si : inputs) {
            SlotRadarResult sr = checkSlotWithArchive(exam, courseId, si.slotId, si.text, engineArchive);
            scan.slots.add(sr);
            scan.slotsScanned++;
            if (sr.approximateOfflineMode) {
                scan.approximateOfflineMode = true;
            }
            if ("RED".equals(sr.band)) {
                scan.repeatsCount++;
            } else if ("AMBER".equals(sr.band)) {
                scan.nearRepeatsCount++;
            }
        }
        scan.summaryText = scan.repeatsCount + (scan.repeatsCount == 1 ? " repeat" : " repeats")
                + " - " + scan.nearRepeatsCount + (scan.nearRepeatsCount == 1 ? " near repeat" : " near repeats");
        logger.debug("Repeat scan completed for exam {}: {}", exam != null ? exam.getId() : null, scan.summaryText);
        return scan;
    }

    private SlotRadarResult checkSlotWithArchive(Exam exam,
                                                 String courseId,
                                                 String slotId,
                                                 String text,
                                                 List<HistoricalQuestion> engineArchive) {
        SlotRadarResult empty = new SlotRadarResult();
        empty.slotId = slotId;
        empty.band = "GREEN";
        if (text == null || text.isBlank() || courseId == null || courseId.isBlank()) {
            return empty;
        }

        long rev = archiveIngestionService != null ? archiveIngestionService.getArchiveRevision() : 1L;
        Long selfExamId = exam != null ? exam.getId() : null;
        String cacheKey = courseId + "|" + (selfExamId != null ? selfExamId : "new") + "|" + rev + "|" + sha256Hex(normalizeText(text));
        SlotRadarResult cached = cache.get(cacheKey);
        if (cached != null) {
            return cloneWithSlotId(cached, slotId);
        }

        // Index active archive questions by "hq_<id>" so we can inspect visibility & imageRef safely
        Map<String, HistoricalQuestion> byDocId = new HashMap<>();
        for (HistoricalQuestion q : engineArchive) {
            if (q.getId() != null) {
                byDocId.put("hq_" + q.getId(), q);
            }
        }

        ChromaService.ScoredQueryResult scored = chromaService.querySimilarScored(
                courseId, text, null, 8, engineArchive, false, 0L);

        OffsetDateTime now = archiveIngestionService != null
                ? archiveIngestionService.nowInAppZone()
                : OffsetDateTime.now();

        List<RadarHit> topHits = new ArrayList<>();
        for (ChromaMatch m : scored.matches) {
            if (m == null) continue;
            HistoricalQuestion q = m.docId != null ? byDocId.get(m.docId) : null;
            HistoricalExam histExam = q != null ? q.getHistoricalExam() : null;

            // Skip withdrawn records and self-matches
            if (q != null && q.getArchiveStatus() == ArchiveStatus.WITHDRAWN) continue;
            if (histExam != null && histExam.getArchiveStatus() == ArchiveStatus.WITHDRAWN) continue;
            Object srcIdMeta = m.metadata != null ? m.metadata.get("sourceExamId") : null;
            if (selfExamId != null && histExam != null && Objects.equals(selfExamId, histExam.getSourceExamId())) {
                continue;
            }
            if (selfExamId != null && srcIdMeta instanceof Number n && n.longValue() == selfExamId) {
                continue;
            }

            double sim = Math.max(0.0, Math.min(1.0, m.similarity));
            int pct = (int) Math.round(sim * 100.0);
            String band = toBand(sim);

            boolean isVisible = resolveVisibility(histExam, m.metadata, now);

            RadarHit hit = new RadarHit();
            hit.similarity = Math.round(sim * 1000.0) / 1000.0;
            hit.similarityPercent = pct;
            hit.band = band;

            if (isVisible) {
                hit.visibility = "VISIBLE";
                hit.paperCode = histExam != null ? histExam.getPaperCode()
                        : (m.metadata != null && m.metadata.get("paperCode") != null ? String.valueOf(m.metadata.get("paperCode")) : null);
                hit.year = histExam != null ? histExam.getExamYear()
                        : (m.metadata != null && m.metadata.get("examYear") instanceof Number yr ? yr.intValue() : null);

                String part = q != null ? q.getPart() : (m.metadata != null && m.metadata.get("part") != null ? String.valueOf(m.metadata.get("part")) : "");
                String qNo = q != null ? q.getQuestionNumber() : (m.metadata != null && m.metadata.get("questionNumber") != null ? String.valueOf(m.metadata.get("questionNumber")) : "");
                hit.partAndNo = buildPartAndNo(part, qNo);
                hit.text = q != null && q.getText() != null ? q.getText() : m.text;
                if (q != null && hasCropImages(q)) {
                    hit.imageRef = "/api/historical-exams/questions/" + q.getId() + "/images/0";
                }
            } else {
                // Locked upcoming paper: return strictly MASKED hit with NO paper code, year, text, or imageRef
                hit.visibility = "MASKED";
                hit.paperCode = null;
                hit.year = null;
                hit.partAndNo = null;
                hit.text = "Similar to an upcoming paper";
                hit.imageRef = null;
            }

            topHits.add(hit);
            if (topHits.size() >= 3) break;
        }

        SlotRadarResult res = new SlotRadarResult();
        res.slotId = slotId;
        res.approximateOfflineMode = scored.usedFallback;
        res.hits = topHits;
        if (!topHits.isEmpty()) {
            res.maxSimilarity = topHits.get(0).similarity;
            res.maxSimilarityPercent = topHits.get(0).similarityPercent;
            res.band = topHits.get(0).band;
        } else {
            res.maxSimilarity = 0.0;
            res.maxSimilarityPercent = 0;
            res.band = "GREEN";
        }

        cache.put(cacheKey, cloneWithSlotId(res, slotId));
        return res;
    }

    private boolean resolveVisibility(HistoricalExam histExam, Map<String, Object> meta, OffsetDateTime now) {
        if (histExam != null && archiveIngestionService != null) {
            return archiveIngestionService.isVisibleToHuman(histExam, now);
        }
        if (histExam != null) {
            return histExam.getVisibleFrom() == null || !histExam.getVisibleFrom().isAfter(now);
        }
        if (meta != null && meta.get("visible_from_epoch") instanceof Number n) {
            return n.longValue() <= now.toEpochSecond();
        }
        return true;
    }

    private List<HistoricalQuestion> loadEngineArchiveForCourse(String courseId, Long selfExamId) {
        if (courseId == null || courseId.isBlank() || historicalQuestionRepository == null) {
            return Collections.emptyList();
        }
        List<HistoricalQuestion> all = historicalQuestionRepository.findForEngine(courseId);
        if (all == null || all.isEmpty()) return Collections.emptyList();
        List<HistoricalQuestion> filtered = new ArrayList<>(all.size());
        for (HistoricalQuestion q : all) {
            if (q == null) continue;
            if (selfExamId != null && Objects.equals(selfExamId, q.getSourceExamId())) continue;
            if (selfExamId != null && q.getHistoricalExam() != null && Objects.equals(selfExamId, q.getHistoricalExam().getSourceExamId())) continue;
            filtered.add(q);
        }
        return filtered;
    }

    private String resolveCourseId(Exam exam) {
        if (exam == null) return null;
        if (exam.getCourseId() != null && !exam.getCourseId().isBlank()) return exam.getCourseId().trim();
        return examCodeService != null ? examCodeService.inferCourseCode(exam) : null;
    }

    public static String toBand(double sim) {
        if (sim > RED_MIN) return "RED";
        if (sim >= AMBER_MIN) return "AMBER";
        return "GREEN";
    }

    private String buildPartAndNo(String part, String qNo) {
        String p = part != null && !part.isBlank() ? ("Part " + part.trim().toUpperCase(Locale.ROOT)) : "";
        String q = qNo != null && !qNo.isBlank() ? ("Q" + qNo.trim().replaceFirst("^[Qq]", "")) : "";
        if (!p.isEmpty() && !q.isEmpty()) return p + " · " + q;
        return !q.isEmpty() ? q : p;
    }

    private boolean hasCropImages(HistoricalQuestion q) {
        String cj = q.getCropsJson();
        return cj != null && cj.contains("\"file\"");
    }

    private SlotRadarResult cloneWithSlotId(SlotRadarResult src, String slotId) {
        SlotRadarResult copy = new SlotRadarResult();
        copy.slotId = slotId;
        copy.maxSimilarity = src.maxSimilarity;
        copy.maxSimilarityPercent = src.maxSimilarityPercent;
        copy.band = src.band;
        copy.approximateOfflineMode = src.approximateOfflineMode;
        copy.hits = src.hits != null ? new ArrayList<>(src.hits) : new ArrayList<>();
        return copy;
    }

    private String extractSlotTextFromHtml(String html, String targetSlotId) {
        if (html == null || targetSlotId == null) return "";
        for (SlotInput si : extractAllSlotsFromHtml(html, 100)) {
            if (targetSlotId.equalsIgnoreCase(si.slotId)) {
                return si.text;
            }
        }
        return "";
    }

    private List<SlotInput> extractAllSlotsFromHtml(String html, int limit) {
        List<SlotInput> list = new ArrayList<>();
        if (html == null || html.isBlank()) return list;
        Matcher trM = TR_PATTERN.matcher(html);
        while (trM.find() && list.size() < limit) {
            String attrs = trM.group(1) != null ? trM.group(1) : "";
            String body = trM.group(2) != null ? trM.group(2) : "";
            Matcher slotM = Pattern.compile("data-slot=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE).matcher(attrs);
            if (!slotM.find()) continue;
            String slotId = slotM.group(1);
            if (slotId.endsWith("-or")) continue;

            List<String> cells = new ArrayList<>();
            Matcher tdM = TD_PATTERN.matcher(body);
            while (tdM.find()) {
                cells.add(tdM.group(2) != null ? tdM.group(2) : "");
            }
            if (cells.size() >= 2) {
                String txt = cells.get(1)
                        .replaceAll("(?is)<[^>]+>", " ")
                        .replace("&nbsp;", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
                if (!txt.isBlank()) {
                    list.add(new SlotInput(slotId, txt));
                }
            }
        }
        return list;
    }

    private String normalizeText(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf(input.hashCode());
        }
    }
}
