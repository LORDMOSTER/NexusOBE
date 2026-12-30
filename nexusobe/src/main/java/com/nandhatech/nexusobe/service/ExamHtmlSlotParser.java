package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.Exam;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses rendered exam HTML tables and planJson into structured slot records and computes
 * deterministic SHA-256 text hashes and canonical content hashes without new dependencies.
 */
public final class ExamHtmlSlotParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern TR_PATTERN = Pattern.compile("(?is)<tr\\b([^>]*)>(.*?)</tr>");
    private static final Pattern TD_PATTERN = Pattern.compile("(?is)<td\\b([^>]*)>(.*?)</td>");
    private static final Pattern DATA_SLOT_ATTR = Pattern.compile("(?is)data-slot\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern SUBPART_DIV_PATTERN = Pattern.compile(
            "(?is)<div\\b[^>]*data-subpart\\s*=\\s*[\"']true[\"'][^>]*data-marks\\s*=\\s*[\"'](\\d+)[\"'][^>]*>(.*?)</div>");
    private static final Pattern SUBPART_TEXT_SPAN = Pattern.compile(
            "(?is)<span\\b[^>]*data-subpart-text[^>]*>(.*?)</span>");
    private static final Pattern P_PATTERN = Pattern.compile("(?is)<p\\b[^>]*>(.*?)</p>");
    private static final Pattern DATA_TABLE_JSON = Pattern.compile("(?is)data-table-json\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern INLINE_MATH = Pattern.compile(
            "(?is)<span\\b[^>]*data-type\\s*=\\s*[\"']inline-math[\"'][^>]*data-latex\\s*=\\s*[\"']([^\"']*)[\"'][^>]*>.*?</span>");
    private static final Pattern INLINE_SUBPART_TEXT = Pattern.compile(
            "^\\s*(?:\\([ivx]+\\)|\\([a-z0-9]+\\))\\s+(.+?)\\s*\\((\\d+)\\)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MCQ_BLOCK_PATTERN = Pattern.compile("(?is)data-type\\s*=\\s*[\"']mcq-block[\"']");
    private static final Pattern DATA_STEM_ATTR = Pattern.compile("(?is)data-stem\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern DATA_CORRECT_LABEL_ATTR = Pattern.compile("(?is)data-correct-label\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern DATA_EXPLANATION_ATTR = Pattern.compile("(?is)data-explanation\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern DATA_OPTIONS_JSON_ATTR = Pattern.compile("(?is)data-options-json\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern MCQ_STEM_DIV = Pattern.compile("(?is)<div\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-mcq-stem[^\"']*[\"'][^>]*>(.*?)</div>");
    private static final Pattern MCQ_OPT_DIV = Pattern.compile("(?is)<div\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-mcq-option[^\"']*[\"'][^>]*data-label\\s*=\\s*[\"']([A-D])[\"'][^>]*>(.*?)</div>");

    private ExamHtmlSlotParser() {}

    public static class SubpartEntry {
        public String text;
        public int marks;

        public SubpartEntry() {}

        public SubpartEntry(String text, int marks) {
            this.text = text;
            this.marks = marks;
        }
    }

    public static class ParsedExamSlot {
        public String slotId;
        public String part;
        public Integer unit;
        public String co;
        public String bloom;
        public int marks;
        public List<Integer> subMarks = new ArrayList<>();
        public String stem = "";
        public List<SubpartEntry> subparts = new ArrayList<>();
        public String tableJson;
        public String plainText = "";
        public String correctLabel = "";
        public String explanation = "";
        public List<Map<String, String>> options = new ArrayList<>();
    }

    public static List<ParsedExamSlot> parseExamSlots(Exam exam) {
        if (exam == null) return Collections.emptyList();
        Map<String, ParsedExamSlot> planDefaults = parsePlanMap(exam.getPlanJson());
        String html = exam.getHtmlContent() != null ? exam.getHtmlContent() : "";

        Map<String, ParsedExamSlot> bySlot = new LinkedHashMap<>();
        String sharedCo = "";
        String sharedBloom = "";
        int sharedMarks = 0;

        Matcher trMatcher = TR_PATTERN.matcher(html);
        while (trMatcher.find()) {
            String trAttrs = trMatcher.group(1);
            String trBody = trMatcher.group(2);
            Matcher slotAttr = DATA_SLOT_ATTR.matcher(trAttrs);
            String rawSlot = slotAttr.find() ? slotAttr.group(1).trim() : null;

            List<String> cells = new ArrayList<>();
            Matcher tdMatcher = TD_PATTERN.matcher(trBody);
            while (tdMatcher.find()) {
                cells.add(tdMatcher.group(2));
            }
            if (cells.isEmpty()) continue;

            if (rawSlot == null && cells.size() >= 2) {
                rawSlot = inferSlotIdFromQNo(stripTags(cells.get(0)));
            }
            if (rawSlot == null || rawSlot.isBlank() || rawSlot.toLowerCase(Locale.ROOT).endsWith("-or")) {
                continue;
            }
            if (cells.size() < 2) continue;

            ParsedExamSlot entry = new ParsedExamSlot();
            entry.slotId = rawSlot;
            ParsedExamSlot planInfo = planDefaults.get(rawSlot);
            entry.part = planInfo != null && planInfo.part != null ? planInfo.part : rawSlot.substring(0, 1).toUpperCase(Locale.ROOT);
            entry.unit = planInfo != null ? planInfo.unit : null;

            if (cells.size() >= 5) {
                sharedCo = stripTags(cells.get(2)).trim();
                sharedBloom = stripTags(cells.get(3)).trim();
                sharedMarks = parseIntSafe(stripTags(cells.get(4)), planInfo != null ? planInfo.marks : 0);
                entry.co = !sharedCo.isEmpty() ? sharedCo : (planInfo != null ? planInfo.co : "");
                entry.bloom = !sharedBloom.isEmpty() ? sharedBloom : (planInfo != null ? planInfo.bloom : "");
                entry.marks = sharedMarks > 0 ? sharedMarks : (planInfo != null ? planInfo.marks : 0);
            } else {
                entry.co = (planInfo != null && planInfo.co != null && !planInfo.co.isBlank()) ? planInfo.co : sharedCo;
                entry.bloom = (planInfo != null && planInfo.bloom != null && !planInfo.bloom.isBlank()) ? planInfo.bloom : sharedBloom;
                entry.marks = (planInfo != null && planInfo.marks > 0) ? planInfo.marks : sharedMarks;
            }
            if (planInfo != null && planInfo.subMarks != null) {
                entry.subMarks = new ArrayList<>(planInfo.subMarks);
            }

            extractCellQuestion(cells.get(1), entry);
            if ((entry.subMarks == null || entry.subMarks.isEmpty()) && !entry.subparts.isEmpty()) {
                for (SubpartEntry sp : entry.subparts) {
                    entry.subMarks.add(sp.marks);
                }
            }
            bySlot.put(entry.slotId, entry);
        }

        if (bySlot.isEmpty() && !planDefaults.isEmpty()) {
            return new ArrayList<>(planDefaults.values());
        }
        return new ArrayList<>(bySlot.values());
    }

    private static void extractCellQuestion(String qCellHtml, ParsedExamSlot entry) {
        if (qCellHtml == null) return;
        if (MCQ_BLOCK_PATTERN.matcher(qCellHtml).find()) {
            Matcher stemAttr = DATA_STEM_ATTR.matcher(qCellHtml);
            String stem = stemAttr.find() ? cleanWhitespace(unescapeHtml(stemAttr.group(1))) : "";
            if (stem.isEmpty()) {
                Matcher stemDiv = MCQ_STEM_DIV.matcher(qCellHtml);
                if (stemDiv.find()) stem = cleanWhitespace(stripTagsPreserveMath(stemDiv.group(1)));
            }
            Matcher clAttr = DATA_CORRECT_LABEL_ATTR.matcher(qCellHtml);
            if (clAttr.find()) entry.correctLabel = cleanWhitespace(unescapeHtml(clAttr.group(1)));
            Matcher expAttr = DATA_EXPLANATION_ATTR.matcher(qCellHtml);
            if (expAttr.find()) entry.explanation = cleanWhitespace(unescapeHtml(expAttr.group(1)));

            Matcher optsJsonAttr = DATA_OPTIONS_JSON_ATTR.matcher(qCellHtml);
            if (optsJsonAttr.find()) {
                try {
                    List<Map<String, String>> parsedOpts = MAPPER.readValue(
                            unescapeHtml(optsJsonAttr.group(1)),
                            new TypeReference<List<Map<String, String>>>() {});
                    if (parsedOpts != null) entry.options = parsedOpts;
                } catch (Exception ignored) {}
            }
            if (entry.options.isEmpty()) {
                Matcher optDiv = MCQ_OPT_DIV.matcher(qCellHtml);
                while (optDiv.find()) {
                    Map<String, String> opt = new LinkedHashMap<>();
                    opt.put("label", optDiv.group(1).toUpperCase(Locale.ROOT));
                    opt.put("text", cleanWhitespace(stripTagsPreserveMath(optDiv.group(2))));
                    entry.options.add(opt);
                }
            }

            entry.stem = stem;
            StringBuilder plain = new StringBuilder(stem);
            for (Map<String, String> o : entry.options) {
                plain.append(" (").append(o.getOrDefault("label", "")).append(") ")
                        .append(o.getOrDefault("text", ""));
            }
            entry.plainText = cleanWhitespace(plain.toString());
            return;
        }
        Matcher tblMatcher = DATA_TABLE_JSON.matcher(qCellHtml);
        if (tblMatcher.find()) {
            entry.tableJson = unescapeHtml(tblMatcher.group(1));
        }

        List<SubpartEntry> subparts = new ArrayList<>();
        Matcher spDiv = SUBPART_DIV_PATTERN.matcher(qCellHtml);
        while (spDiv.find()) {
            int spMarks = parseIntSafe(spDiv.group(1), 0);
            String body = spDiv.group(2);
            Matcher txtSpan = SUBPART_TEXT_SPAN.matcher(body);
            String spText = txtSpan.find() ? stripTagsPreserveMath(txtSpan.group(1)) : stripTagsPreserveMath(body);
            spText = cleanWhitespace(spText);
            if (!spText.isEmpty() || spMarks > 0) {
                subparts.add(new SubpartEntry(spText, spMarks));
            }
        }

        List<String> stemParts = new ArrayList<>();
        if (subparts.isEmpty()) {
            Matcher pMatcher = P_PATTERN.matcher(qCellHtml);
            while (pMatcher.find()) {
                String line = cleanWhitespace(stripTagsPreserveMath(pMatcher.group(1)));
                if (line.isEmpty()) continue;
                Matcher inlineSp = INLINE_SUBPART_TEXT.matcher(line);
                if (inlineSp.matches()) {
                    subparts.add(new SubpartEntry(inlineSp.group(1).trim(), parseIntSafe(inlineSp.group(2), 0)));
                } else {
                    stemParts.add(line);
                }
            }
            if (stemParts.isEmpty() && subparts.isEmpty()) {
                String fallback = cleanWhitespace(stripTagsPreserveMath(qCellHtml));
                if (!fallback.isEmpty()) stemParts.add(fallback);
            }
        }

        if (!subparts.isEmpty()) {
            entry.subparts = subparts;
            entry.stem = "";
            StringBuilder plain = new StringBuilder();
            for (int i = 0; i < subparts.size(); i++) {
                if (i > 0) plain.append(" ");
                plain.append(subparts.get(i).text);
            }
            entry.plainText = cleanWhitespace(plain.toString());
        } else {
            entry.stem = cleanWhitespace(String.join(" ", stemParts));
            entry.plainText = entry.stem;
        }
    }

    private static Map<String, ParsedExamSlot> parsePlanMap(String planJson) {
        Map<String, ParsedExamSlot> map = new LinkedHashMap<>();
        if (planJson == null || planJson.isBlank()) return map;
        try {
            JsonNode root = MAPPER.readTree(planJson);
            JsonNode slots = root.get("slots");
            if (slots != null && slots.isArray()) {
                for (JsonNode s : slots) {
                    ParsedExamSlot ps = new ParsedExamSlot();
                    ps.slotId = s.path("id").asText("");
                    if (ps.slotId.isBlank()) continue;
                    ps.part = s.path("part").asText(ps.slotId.substring(0, 1).toUpperCase(Locale.ROOT));
                    ps.unit = s.hasNonNull("unit") ? s.get("unit").asInt() : null;
                    ps.co = s.path("co").asText("");
                    ps.bloom = s.path("bloomLevel").asText("");
                    ps.marks = s.path("marks").asInt(0);
                    JsonNode sm = s.get("subMarks");
                    if (sm != null && sm.isArray()) {
                        for (JsonNode n : sm) {
                            ps.subMarks.add(n.asInt());
                        }
                    }
                    map.put(ps.slotId, ps);
                }
            }
        } catch (Exception ignored) {}
        return map;
    }

    public static String normalizeTextForHash(String stem, String subpartsJson) {
        StringBuilder sb = new StringBuilder();
        if (stem != null && !stem.isBlank()) {
            sb.append(stem);
        }
        if (subpartsJson != null && !subpartsJson.isBlank()) {
            try {
                List<Map<String, Object>> parts = MAPPER.readValue(subpartsJson, new TypeReference<List<Map<String, Object>>>() {});
                for (Map<String, Object> p : parts) {
                    Object txt = p.get("text");
                    if (txt != null) {
                        if (sb.length() > 0) sb.append(' ');
                        sb.append(txt);
                    }
                }
            } catch (Exception ex) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(subpartsJson);
            }
        }
        return cleanWhitespace(sb.toString()).toLowerCase(Locale.ROOT);
    }

    public static String computeTextHash(String stem, String subpartsJson) {
        String normalized = normalizeTextForHash(stem, subpartsJson);
        return sha256Hex(normalized);
    }

    public static String serializeSubparts(List<SubpartEntry> subparts) {
        if (subparts == null || subparts.isEmpty()) return null;
        try {
            return MAPPER.writeValueAsString(subparts);
        } catch (Exception ex) {
            return null;
        }
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((input != null ? input : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String inferSlotIdFromQNo(String qNoText) {
        if (qNoText == null) return null;
        String clean = qNoText.trim();
        Matcher mQ = Pattern.compile("^(\\d{1,2})\\.?$").matcher(clean);
        if (mQ.matches()) {
            int n = parseIntSafe(mQ.group(1), 0);
            if (n >= 1 && n <= 20) return (n <= 10 ? "A" : "Q") + n;
        }
        Matcher mBC = Pattern.compile("^(?:(\\d{1,2})\\.?\\s*)?\\(([ab])\\)$", Pattern.CASE_INSENSITIVE).matcher(clean);
        if (mBC.matches() && mBC.group(1) != null) {
            int n = parseIntSafe(mBC.group(1), 0);
            String part = n >= 16 ? "C" : "B";
            return part + n + mBC.group(2).toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static String stripTagsPreserveMath(String raw) {
        if (raw == null) return "";
        String withMath = INLINE_MATH.matcher(raw).replaceAll(m -> {
            String latex = unescapeHtml(m.group(1)).trim();
            return Matcher.quoteReplacement(latex.startsWith("$") ? latex : ("$" + latex + "$"));
        });
        return stripTags(withMath);
    }

    private static String stripTags(String s) {
        if (s == null) return "";
        String noTags = s.replaceAll("(?is)<[^>]+>", " ");
        return unescapeHtml(noTags).replace('\u00A0', ' ');
    }

    private static String unescapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    public static String cleanWhitespace(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    private static int parseIntSafe(String s, int fallback) {
        if (s == null) return fallback;
        Matcher m = Pattern.compile("(\\d+)").matcher(s);
        if (m.find()) {
            try { return Integer.parseInt(m.group(1)); } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }
}
