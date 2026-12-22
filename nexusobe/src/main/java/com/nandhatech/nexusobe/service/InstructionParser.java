package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.ParsedInstruction;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic keyword & regex instruction parser for /api/exam/slot/edit.
 * Converts natural language chat edits into structured directives without an extra AI call.
 */
@Service
public class InstructionParser {

    private static final Pattern SINGLE_SHAPE_PATTERN = Pattern.compile(
            "\\b(single(?:\\s+(?:long\\s+)?question|\\s+stem)?|one\\s+(?:long\\s+)?question|no\\s+sub[-\\s]*parts?|without\\s+(?:sub[-\\s]*parts?|parts)|unsplit|combine(?:\\s+into\\s+one)?|merge(?:\\s+into\\s+one)?|whole\\s+question|1\\s+part)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern EXPLICIT_SPLIT_PATTERN = Pattern.compile(
            "(?<![\\d.])(\\d{1,2})\\s*\\+\\s*(\\d{1,2})(?:\\s*\\+\\s*(\\d{1,2}))?(?![\\d.])"
    );

    private static final Pattern SPLIT_SHAPE_PATTERN = Pattern.compile(
            "\\b(split(?:\\s+(?:into|to))?|two\\s+parts?|2\\s+parts?|three\\s+parts?|3\\s+parts?|sub[-\\s]*parts?|two[-\\s]*part|three[-\\s]*part|\\(i\\)\\s*(?:and|&)\\s*\\(ii\\))\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern MARKS_PATTERN = Pattern.compile(
            "\\b(\\d{1,2})\\s*[-\\s]*marks?\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern KLEVEL_PATTERN = Pattern.compile(
            "\\b(K[1-6])\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern THREE_PARTS_PATTERN = Pattern.compile(
            "\\b(three|3)\\s*(?:sub[-\\s]*)?parts?\\b",
            Pattern.CASE_INSENSITIVE
    );

    public ParsedInstruction parse(String rawInstruction, Integer slotDefaultMarks, List<Integer> currentSubMarks) {
        ParsedInstruction dir = new ParsedInstruction();
        dir.rawInstruction = rawInstruction == null ? "" : rawInstruction.trim();
        String text = dir.rawInstruction;
        String lower = text.toLowerCase(Locale.ROOT);

        // 1. Parse marks override if requested (e.g. "16 mark", "13 marks")
        Matcher marksMatcher = MARKS_PATTERN.matcher(text);
        while (marksMatcher.find()) {
            try {
                int m = Integer.parseInt(marksMatcher.group(1));
                if (m >= 2 && m <= 30) {
                    dir.marks = m;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        // 2. Parse shape directive: explicit N+M(+P) -> SPLIT; explicit SINGLE -> SINGLE; split keywords -> SPLIT
        Matcher splitNums = EXPLICIT_SPLIT_PATTERN.matcher(text);
        if (splitNums.find()) {
            dir.shape = "SPLIT";
            List<Integer> parts = new ArrayList<>();
            parts.add(Integer.parseInt(splitNums.group(1)));
            parts.add(Integer.parseInt(splitNums.group(2)));
            if (splitNums.group(3) != null) {
                parts.add(Integer.parseInt(splitNums.group(3)));
            }
            dir.subMarks = parts;
            dir.subpartCount = parts.size();
            int sum = parts.stream().mapToInt(Integer::intValue).sum();
            if (dir.marks == null) {
                dir.marks = sum;
            }
        } else if (SINGLE_SHAPE_PATTERN.matcher(text).find()) {
            dir.shape = "SINGLE";
            dir.subpartCount = 0;
            int effectiveMarks = dir.marks != null ? dir.marks : (slotDefaultMarks != null ? slotDefaultMarks : 16);
            dir.subMarks = List.of(effectiveMarks);
        } else if (SPLIT_SHAPE_PATTERN.matcher(text).find()) {
            dir.shape = "SPLIT";
            int count = THREE_PARTS_PATTERN.matcher(text).find() ? 3 : 2;
            dir.subpartCount = count;
            int effectiveMarks = dir.marks != null ? dir.marks : (slotDefaultMarks != null ? slotDefaultMarks : 16);
            dir.subMarks = defaultSplitForMarks(effectiveMarks, count, currentSubMarks);
        } else {
            dir.shape = "KEEP";
            if (currentSubMarks != null && !currentSubMarks.isEmpty()) {
                dir.subpartCount = currentSubMarks.size() > 1 ? currentSubMarks.size() : 0;
                dir.subMarks = new ArrayList<>(currentSubMarks);
            }
        }

        // 3. Parse K level
        Matcher km = KLEVEL_PATTERN.matcher(text);
        if (km.find()) {
            dir.kLevel = km.group(1).toUpperCase(Locale.ROOT);
        }

        // 4. Parse behavioral flags
        dir.harder = containsAny(lower, "harder", "more difficult", "challenging", "higher bloom", "increase bloom", "deeper", "analytical");
        dir.easier = containsAny(lower, "easier", "simpler", "simplify", "lower bloom", "decrease bloom", "basic");
        dir.addTable = containsAny(lower, "add table", "add a table", "with table", "with a table", "include table", "include a table", "data table", "tabular", "numerical table");
        dir.addEquation = containsAny(lower, "add equation", "add an equation", "with equation", "mathematical expression", "formula", "equation");
        dir.newTopic = containsAny(lower, "new topic", "different topic", "another topic", "change topic", "switch topic");
        dir.rephrase = containsAny(lower, "rephrase", "reword", "rewrite", "paraphrase", "concise");

        dir.summary = buildHumanSummary(dir);
        return dir;
    }

    public List<Integer> defaultSplitForMarks(int totalMarks, int subpartCount, List<Integer> currentSubMarks) {
        if (currentSubMarks != null && currentSubMarks.size() == subpartCount) {
            int curSum = currentSubMarks.stream().mapToInt(Integer::intValue).sum();
            if (curSum == totalMarks) {
                return new ArrayList<>(currentSubMarks);
            }
        }
        if (subpartCount == 3) {
            if (totalMarks == 15) return List.of(5, 5, 5);
            int base = totalMarks / 3;
            int rem = totalMarks - base * 2;
            return List.of(base, base, rem);
        }
        return switch (totalMarks) {
            case 16 -> List.of(8, 8);
            case 15 -> List.of(8, 7);
            case 13 -> List.of(7, 6);
            default -> {
                int first = (totalMarks + 1) / 2;
                int second = totalMarks - first;
                yield second > 0 ? List.of(first, second) : List.of(totalMarks);
            }
        };
    }

    private boolean containsAny(String lower, String... phrases) {
        for (String p : phrases) {
            if (lower.contains(p)) return true;
        }
        return false;
    }

    private String buildHumanSummary(ParsedInstruction d) {
        List<String> parts = new ArrayList<>();
        if ("SINGLE".equals(d.shape)) {
            parts.add(d.marks != null ? "Single question (" + d.marks + " marks)" : "Single question");
        } else if ("SPLIT".equals(d.shape)) {
            String splitStr = d.subMarks != null && d.subMarks.size() > 1
                    ? String.join("+", d.subMarks.stream().map(String::valueOf).toList())
                    : (d.subpartCount + " parts");
            parts.add("Split (" + splitStr + ")");
        } else if (d.marks != null) {
            parts.add(d.marks + " marks");
        }
        if (d.kLevel != null) parts.add(d.kLevel);
        else if (d.harder) parts.add("Harder");
        else if (d.easier) parts.add("Easier");
        if (d.addTable) parts.add("+ Table");
        if (d.addEquation) parts.add("+ Equation");
        if (d.newTopic) parts.add("New topic");
        if (d.rephrase && parts.isEmpty()) parts.add("Rephrase");
        return parts.isEmpty() ? "Custom edit" : String.join(" · ", parts);
    }
}
