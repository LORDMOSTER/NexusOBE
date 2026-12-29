package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.StructureProposal;
import com.nandhatech.nexusobe.dto.StructureProposal.SectionProposal;
import com.nandhatech.nexusobe.model.HistoricalQuestion.MarksSource;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-Java parser that reads sections, expected question counts, per-question marks,
 * and global "N x M = T" lines directly from OCR text without hardcoded assumptions.
 */
@Service
public class PaperStructureParser {

    // PART A / B / C heading with optional "(N x M = T marks)" (tolerating x, X, *, multiplication sign, OCR noise)
    private static final Pattern PART_HEADING_PATTERN = Pattern.compile(
            "\\bPART\\s*[-:]?\\s*([ABC])\\b(?:[^\\n]{0,60}?([(\\[]?\\s*\\d{1,2}\\s*[xX\u00D7*]\\s*\\d{1,3}\\s*=\\s*\\d{1,3}\\s*(?:marks?)?[)\\]]?))?",
            Pattern.CASE_INSENSITIVE
    );

    // Tolerant multiplication equation: N x M = T (x, X, *, unicode ×, spaces, optional brackets, optional 'marks')
    private static final Pattern EQUATION_PATTERN = Pattern.compile(
            "(?:[(\\[]|\\b)(\\d{1,2})\\s*[xX\u00D7*]\\s*(\\d{1,3})\\s*=\\s*(\\d{1,3})(?:\\s*marks?)?(?:[)\\]]|\\b)",
            Pattern.CASE_INSENSITIVE
    );

    // Inline question marks at end of stem/line e.g. "(8)" or "(8 marks)" or "[13 marks]"
    private static final Pattern INLINE_MARKS_PATTERN = Pattern.compile(
            "(?:\\(\\s*(\\d{1,2})\\s*(?:marks?)?\\s*\\)|\\[\\s*(\\d{1,2})\\s*(?:marks?)?\\s*\\])\\s*$",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern ANSWER_ALL_ALT_PATTERN = Pattern.compile(
            "(?:answer\\s+all\\s+questions|\\(a\\)\\s*or\\s*\\(b\\)|either\\s+or)",
            Pattern.CASE_INSENSITIVE
    );

    public static class EquationMatch {
        public int count;
        public int marksEach;
        public int totalMarks;

        public EquationMatch(int count, int marksEach, int totalMarks) {
            this.count = count;
            this.marksEach = marksEach;
            this.totalMarks = totalMarks;
        }
    }

    public static class SectionSpec {
        public String name;             // "A", "B", "C", or "MAIN"
        public Integer expectedCount;   // N (questions expected in this section)
        public Integer marksEach;       // M
        public Integer totalMarks;      // T
        public MarksSource marksSource; // HEADING | TOTAL_LINE | MISSING
        public boolean hasAlternatives; // true when section uses (a)/(b) or Part B/C alternatives

        public SectionSpec() {}

        public SectionSpec(String name, Integer expectedCount, Integer marksEach, Integer totalMarks,
                           MarksSource marksSource, boolean hasAlternatives) {
            this.name = name;
            this.expectedCount = expectedCount;
            this.marksEach = marksEach;
            this.totalMarks = totalMarks;
            this.marksSource = marksSource;
            this.hasAlternatives = hasAlternatives;
        }
    }

    public static class PaperStructure {
        public List<SectionSpec> sections = new ArrayList<>();
        public EquationMatch globalTotalLine; // e.g., "5 x 20 = 100" when no PART headings exist

        public SectionSpec findSection(String name) {
            if (name == null) return null;
            for (SectionSpec s : sections) {
                if (name.equalsIgnoreCase(s.name)) {
                    return s;
                }
            }
            return null;
        }
    }

    /**
     * Parses page-by-page OCR lines (Page 1 first, then subsequent pages for PART headings).
     */
    public PaperStructure parse(List<List<String>> pagesLines) {
        PaperStructure structure = new PaperStructure();
        if (pagesLines == null || pagesLines.isEmpty()) {
            return structure;
        }

        Map<String, SectionSpec> partMap = new LinkedHashMap<>();
        EquationMatch page1GlobalEq = null;
        boolean mentionsAlternatives = false;

        for (int p = 0; p < pagesLines.size(); p++) {
            List<String> lines = pagesLines.get(p);
            if (lines == null) continue;

            for (String rawLine : lines) {
                if (rawLine == null || rawLine.isBlank()) continue;
                String line = rawLine.trim();

                if (ANSWER_ALL_ALT_PATTERN.matcher(line).find()) {
                    mentionsAlternatives = true;
                }

                // 1. Check explicit PART heading on any page
                Matcher pm = PART_HEADING_PATTERN.matcher(line);
                if (pm.find()) {
                    String partName = pm.group(1).toUpperCase(Locale.ROOT);
                    EquationMatch eq = parseEquation(line);
                    SectionSpec existing = partMap.get(partName);
                    boolean defaultAlt = !"A".equals(partName);
                    if (existing == null) {
                        SectionSpec spec = new SectionSpec(
                                partName,
                                eq != null ? eq.count : null,
                                eq != null ? eq.marksEach : null,
                                eq != null ? eq.totalMarks : null,
                                (eq != null) ? MarksSource.HEADING : MarksSource.MISSING,
                                defaultAlt
                        );
                        partMap.put(partName, spec);
                    } else if (existing.marksEach == null && eq != null) {
                        existing.expectedCount = eq.count;
                        existing.marksEach = eq.marksEach;
                        existing.totalMarks = eq.totalMarks;
                        existing.marksSource = MarksSource.HEADING;
                    }
                    continue;
                }

                // 2. Scan page 1 (or any line before/outside PART headings) for global "N x M = T" lines
                if (p == 0 || partMap.isEmpty()) {
                    EquationMatch eq = parseEquation(line);
                    if (eq != null) {
                        if (page1GlobalEq == null || eq.totalMarks > page1GlobalEq.totalMarks) {
                            page1GlobalEq = eq;
                        }
                    }
                }
            }
        }

        structure.globalTotalLine = page1GlobalEq;

        if (!partMap.isEmpty()) {
            // If a PART section heading omitted its own marks, leave null here (resolved later via TOTAL_LINE/INLINE)
            structure.sections.addAll(partMap.values());
        } else {
            // No PART headings found (e.g. GE3251 Engineering Graphics): single implicit MAIN section
            SectionSpec main = new SectionSpec(
                    "MAIN",
                    page1GlobalEq != null ? page1GlobalEq.count : null,
                    page1GlobalEq != null ? page1GlobalEq.marksEach : null,
                    page1GlobalEq != null ? page1GlobalEq.totalMarks : null,
                    page1GlobalEq != null ? MarksSource.TOTAL_LINE : MarksSource.MISSING,
                    mentionsAlternatives
            );
            structure.sections.add(main);
        }

        return structure;
    }

    /**
     * Convenience overload accepting plain full OCR text split by lines.
     */
    public PaperStructure parse(String fullOcrText) {
        if (fullOcrText == null || fullOcrText.isBlank()) {
            return new PaperStructure();
        }
        String[] lines = fullOcrText.split("\\r?\\n");
        return parse(List.of(Arrays.asList(lines)));
    }

    /**
     * Parses a multiplication equation like "5 x 20 = 100", "5 * 20 = 100", "(5 x 13 = 65 marks)",
     * or "11 x 2 = 22", accepting exact matches or a single-digit OCR slip when two numbers agree.
     */
    public EquationMatch parseEquation(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher m = EQUATION_PATTERN.matcher(text);
        while (m.find()) {
            try {
                int n = Integer.parseInt(m.group(1));
                int mk = Integer.parseInt(m.group(2));
                int t = Integer.parseInt(m.group(3));
                EquationMatch match = reconcileEquation(n, mk, t);
                if (match != null) {
                    return match;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    /**
     * Extracts inline marks from a question stem/OCR line e.g. "(8)" or "(8 marks)" or "[13]".
     */
    public Integer extractInlineMarks(String questionText) {
        if (questionText == null || questionText.isBlank()) return null;
        String[] lines = questionText.trim().split("\\r?\\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            Matcher m = INLINE_MARKS_PATTERN.matcher(line);
            if (m.find()) {
                String val = m.group(1) != null ? m.group(1) : m.group(2);
                try {
                    int parsed = Integer.parseInt(val);
                    if (parsed >= 1 && parsed <= 100) {
                        return parsed;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    /**
     * Accepts N * M = T directly, or tolerates a single-digit OCR slip by trusting
     * any two of {N, M, T} that divide cleanly and differ from the third by 1 digit.
     */
    public EquationMatch reconcileEquation(int n, int m, int t) {
        if (n <= 0 || m <= 0 || t <= 0) return null;
        if (n > 40 || m > 100) return null;

        if (n * m == t) {
            return new EquationMatch(n, m, t);
        }

        // Two of {N, M, T} agree via exact integer factorization within a 1-digit OCR slip on the third
        if (t % n == 0) {
            int derivedM = t / n;
            if (derivedM >= 1 && derivedM <= 100 && isSingleDigitSlip(m, derivedM)) {
                return new EquationMatch(n, derivedM, t);
            }
        }
        if (t % m == 0) {
            int derivedN = t / m;
            if (derivedN >= 1 && derivedN <= 40 && isSingleDigitSlip(n, derivedN)) {
                return new EquationMatch(derivedN, m, t);
            }
        }
        int derivedT = n * m;
        if (derivedT <= 200 && isSingleDigitSlip(t, derivedT)) {
            return new EquationMatch(n, m, derivedT);
        }

        return null;
    }

    private boolean isSingleDigitSlip(int a, int b) {
        String sa = String.valueOf(a);
        String sb = String.valueOf(b);
        if (sa.length() != sb.length()) {
            return false;
        }
        int diffs = 0;
        for (int i = 0; i < sa.length(); i++) {
            if (sa.charAt(i) != sb.charAt(i)) diffs++;
        }
        return diffs == 1;
    }

    private static final Pattern COURSE_CODE_PATTERN = Pattern.compile("\\b([A-Z]{2,4}\\d{4})\\b");

    /**
     * Builds a user-facing StructureProposal DTO during fast Phase 1 low-DPI analysis.
     */
    public StructureProposal buildProposal(List<List<String>> pagesLines, String fallbackCourseCode) {
        PaperStructure parsed = parse(pagesLines);
        StructureProposal proposal = new StructureProposal();

        StringBuilder p1Text = new StringBuilder();
        if (pagesLines != null && !pagesLines.isEmpty() && pagesLines.get(0) != null) {
            for (String l : pagesLines.get(0)) {
                p1Text.append(l).append('\n');
            }
        }
        String page1 = p1Text.toString();

        Matcher cm = COURSE_CODE_PATTERN.matcher(page1.toUpperCase(Locale.ROOT));
        proposal.courseCodeGuess = cm.find() ? cm.group(1) : fallbackCourseCode;

        String upper = page1.toUpperCase(Locale.ROOT);
        if (upper.contains("CAT-1") || upper.contains("CAT 1") || upper.contains("INTERNAL ASSESSMENT - I") || upper.contains("CIA - I")) {
            proposal.examTypeGuess = "CAT-1";
        } else if (upper.contains("CAT-2") || upper.contains("CAT 2") || upper.contains("INTERNAL ASSESSMENT - II") || upper.contains("CIA - II")) {
            proposal.examTypeGuess = "CAT-2";
        } else {
            proposal.examTypeGuess = "END_SEM";
        }

        for (SectionSpec sec : parsed.sections) {
            Integer tot = sec.totalMarks;
            if (tot == null && sec.expectedCount != null && sec.marksEach != null) {
                tot = sec.expectedCount * sec.marksEach;
            }
            proposal.sections.add(new SectionProposal(
                    sec.name,
                    sec.expectedCount,
                    sec.marksEach,
                    tot,
                    sec.hasAlternatives
            ));
        }

        if (!proposal.sections.isEmpty()) {
            SectionProposal first = proposal.sections.get(0);
            String secLabel = "MAIN".equalsIgnoreCase(first.name) ? "this paper" : ("Part " + first.name);
            if (first.expectedCount != null && first.marksEach != null) {
                proposal.summaryHeadline = "I found " + first.expectedCount + " questions in " + secLabel
                        + " (" + first.marksEach + " marks each). Is that right?";
            } else if (first.expectedCount != null) {
                proposal.summaryHeadline = "I found " + first.expectedCount + " questions in " + secLabel + ". Is that right?";
            } else {
                proposal.summaryHeadline = "Could not auto-detect question counts clearly. Confirm or adjust the sections below.";
            }
        } else {
            proposal.summaryHeadline = "No sections detected automatically. Add or confirm the paper sections below.";
        }
        return proposal;
    }

    /**
     * Converts an edited/confirmed StructureProposal into an authoritative PaperStructure for cropping.
     */
    public PaperStructure toPaperStructure(StructureProposal proposal) {
        PaperStructure ps = new PaperStructure();
        if (proposal == null || proposal.sections == null) return ps;
        for (SectionProposal sp : proposal.sections) {
            if (sp == null || sp.name == null || sp.name.isBlank()) continue;
            String cleanName = sp.name.trim().toUpperCase(Locale.ROOT);
            Integer count = (sp.expectedCount != null && sp.expectedCount > 0) ? sp.expectedCount : null;
            Integer marks = (sp.marksEach != null && sp.marksEach > 0) ? sp.marksEach : null;
            Integer total = (count != null && marks != null) ? count * marks : sp.totalMarks;
            MarksSource src = marks != null
                    ? ("MAIN".equals(cleanName) ? MarksSource.TOTAL_LINE : MarksSource.HEADING)
                    : MarksSource.MISSING;
            ps.sections.add(new SectionSpec(cleanName, count, marks, total, src, sp.hasAlternatives));
        }
        return ps;
    }
}
