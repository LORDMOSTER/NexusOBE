package com.nandhatech.nexusobe.service;

import java.util.*;

/**
 * Plain-Java CSV parser for student assessment marks (roll_no + question columns).
 * Handles quoted values, escaped quotes, CRLF/LF, BOM stripping, and row-level validation.
 * Stores only roll numbers — student names are never extracted or retained.
 */
public final class CsvScoreParser {

    private CsvScoreParser() {}

    public static class QuestionColumnMeta {
        public final String header;
        public final String slotId;
        public final String questionNo;
        public final String coCode;
        public final double maxMarks;

        public QuestionColumnMeta(String header, String slotId, String questionNo, String coCode, double maxMarks) {
            this.header = header;
            this.slotId = slotId;
            this.questionNo = questionNo;
            this.coCode = coCode;
            this.maxMarks = maxMarks;
        }
    }

    public static class ParsedScoreRow {
        public final int rowNumber;
        public final String rollNo;
        public final Map<Integer, Double> marksByColIndex = new LinkedHashMap<>();

        public ParsedScoreRow(int rowNumber, String rollNo) {
            this.rowNumber = rowNumber;
            this.rollNo = rollNo;
        }
    }

    public static class ParseResult {
        public List<String> headers = new ArrayList<>();
        public List<ParsedScoreRow> rows = new ArrayList<>();
        public List<String> errors = new ArrayList<>();

        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    public static ParseResult parse(String csvContent, Map<Integer, QuestionColumnMeta> colMetaByIndex) {
        ParseResult res = new ParseResult();
        if (csvContent == null || csvContent.isBlank()) {
            res.errors.add("CSV file is empty.");
            return res;
        }
        String text = csvContent;
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }

        List<List<String>> rawRows = parseRawCsvRows(text);
        List<List<String>> nonBlankRows = new ArrayList<>();
        for (List<String> row : rawRows) {
            boolean allBlank = row.stream().allMatch(c -> c == null || c.trim().isEmpty());
            if (!allBlank) nonBlankRows.add(row);
        }

        if (nonBlankRows.isEmpty()) {
            res.errors.add("CSV has no header row.");
            return res;
        }

        List<String> headerRow = nonBlankRows.get(0);
        if (headerRow.size() < 2) {
            res.errors.add("Header row must contain 'roll_no' followed by at least one question column.");
            return res;
        }

        String firstHdr = cleanCell(headerRow.get(0)).toLowerCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
        if (!"roll_no".equals(firstHdr) && !"rollno".equals(firstHdr) && !"roll_number".equals(firstHdr)) {
            res.errors.add("Row 1, Column 1 must be 'roll_no' (found '" + cleanCell(headerRow.get(0)) + "').");
        }
        for (String h : headerRow) {
            res.headers.add(cleanCell(h));
        }

        if (nonBlankRows.size() == 1) {
            res.errors.add("CSV contains header only and no student score rows.");
            return res;
        }

        Set<String> seenRolls = new HashSet<>();
        for (int rIdx = 1; rIdx < nonBlankRows.size(); rIdx++) {
            int displayRow = rIdx + 1;
            List<String> row = nonBlankRows.get(rIdx);
            String rollNo = cleanCell(row.get(0));
            if (rollNo.isEmpty()) {
                res.errors.add("Row " + displayRow + ": roll_no must not be blank.");
                continue;
            }
            if (!seenRolls.add(rollNo.toUpperCase(Locale.ROOT))) {
                res.errors.add("Row " + displayRow + ": duplicate roll_no '" + rollNo + "'.");
                continue;
            }

            ParsedScoreRow parsedRow = new ParsedScoreRow(displayRow, rollNo);
            for (int cIdx = 1; cIdx < headerRow.size(); cIdx++) {
                String colHeader = res.headers.get(cIdx);
                String rawVal = cIdx < row.size() ? cleanCell(row.get(cIdx)) : "";
                if (rawVal.isEmpty()) {
                    continue; // unanswered optional/choice question skipped cleanly
                }
                double val;
                try {
                    val = Double.parseDouble(rawVal);
                } catch (NumberFormatException ex) {
                    res.errors.add("Row " + displayRow + ", column '" + colHeader + "': non-numeric marks value '" + rawVal + "'.");
                    continue;
                }
                if (Double.isNaN(val) || Double.isInfinite(val) || val < 0.0) {
                    res.errors.add("Row " + displayRow + ", column '" + colHeader + "': marks cannot be negative ('" + rawVal + "').");
                    continue;
                }
                QuestionColumnMeta meta = colMetaByIndex != null ? colMetaByIndex.get(cIdx) : null;
                if (meta != null && meta.maxMarks > 0 && val > meta.maxMarks + 1e-6) {
                    res.errors.add("Row " + displayRow + ", column '" + colHeader + "': marks " + rawVal
                            + " exceed question maximum " + meta.maxMarks + ".");
                    continue;
                }
                parsedRow.marksByColIndex.put(cIdx, val);
            }
            res.rows.add(parsedRow);
        }
        return res;
    }

    static List<List<String>> parseRawCsvRows(String input) {
        List<List<String>> rows = new ArrayList<>();
        List<String> currentRow = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;

        int len = input.length();
        for (int i = 0; i < len; i++) {
            char ch = input.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && input.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    currentRow.add(cell.toString());
                    cell.setLength(0);
                } else if (ch == '\r') {
                    if (i + 1 < len && input.charAt(i + 1) == '\n') {
                        i++;
                    }
                    currentRow.add(cell.toString());
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                    cell.setLength(0);
                } else if (ch == '\n') {
                    currentRow.add(cell.toString());
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                    cell.setLength(0);
                } else {
                    cell.append(ch);
                }
            }
        }
        if (cell.length() > 0 || !currentRow.isEmpty()) {
            currentRow.add(cell.toString());
            rows.add(currentRow);
        }
        return rows;
    }

    private static String cleanCell(String s) {
        return s == null ? "" : s.trim();
    }
}
