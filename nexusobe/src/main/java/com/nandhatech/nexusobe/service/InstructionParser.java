package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic keyword & regex instruction parser for /api/exam/slot/edit.
 * Produces both EditIntent {targetSlots[], action, constraints} and backward-compatible ParsedInstruction.
 * Never silently falls back to KEEP on ambiguous/change requests.
 */
@Service
public class InstructionParser {

    public static final int MAX_SLOTS_PER_MESSAGE = 6;

    private static final Pattern SINGLE_SHAPE_PATTERN = Pattern.compile(
            "\\b(single(?:\\s+(?:long\\s+)?question|\\s+stem)?|one\\s+(?:long\\s+)?question|no\\s+sub[-\\s]*parts?|without\\s+(?:sub[-\\s]*parts?|parts)|unsplit|combine(?:\\s+into\\s+one)?|merge(?:\\s+into\\s+(?:one|a\\s+single))?|whole\\s+question|1\\s+part)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern EXPLICIT_SPLIT_PATTERN = Pattern.compile(
            "(?<![\\d.])(\\d{1,2})\\s*\\+\\s*(\\d{1,2})(?:\\s*\\+\\s*(\\d{1,2}))?(?![\\d.])"
    );

    private static final Pattern SPLIT_SHAPE_PATTERN = Pattern.compile(
            "\\b(split(?:\\s+(?:into|to))?|two\\s+parts?|2\\s+parts?|three\\s+parts?|3\\s+parts?|sub[-\\s]*parts?|two[-\\s]*part|three[-\\s]*part|\\(i\\)\\s*(?:and|&)\\s*\\(ii\\))\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern MARKS_PATTERN = Pattern.compile("\\b(\\d{1,2})\\s*[-\\s]*marks?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern KLEVEL_PATTERN = Pattern.compile("\\b(K[1-6])\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern THREE_PARTS_PATTERN = Pattern.compile("\\b(three|3)\\s*(?:sub[-\\s]*)?parts?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIT_OVERRIDE_PATTERN = Pattern.compile("\\b(?:from|in|to|switch\\s+to|change\\s+to)?\\s*unit\\s*[-:]?\\s*([1-5])\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MAX_WORDS_PATTERN = Pattern.compile("\\b(?:under|below|max(?:imum)?|at\\s+most|within|less\\s+than)\\s+(\\d{1,3})\\s*words?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VERB_SWAP_PATTERN = Pattern.compile("\\buse\\s+([a-z]{3,20})\\s+instead\\s+of\\s+([a-z]{3,20})\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VERB_DIRECT_PATTERN = Pattern.compile("\\b(?:change\\s+(?:the\\s+)?verb\\s+(?:to|with)|start\\s+(?:with|using)\\s+(?:verb\\s+)?|use\\s+(?:the\\s+)?verb)\\s+[\"']?([a-z]{3,20})[\"']?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOPIC_PHRASE_PATTERN = Pattern.compile("\\b(?:make\\s+(?:it|this)\\s+about|change\\s+(?:the\\s+)?topic\\s+(?:to|about)|switch\\s+(?:the\\s+)?topic\\s+to|focus\\s+on|about|regarding)\\s+([^.,;!?\\n]{2,80})", Pattern.CASE_INSENSITIVE);
    private static final Pattern INCLUDE_PHRASE_PATTERN = Pattern.compile("\\b(?:must\\s+include|should\\s+include|include|mention(?:ing)?)\\s+([^.,;!?\\n]{2,60})", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXCLUDE_PHRASE_PATTERN = Pattern.compile("\\b(?:must\\s+exclude|exclude|avoid|without|do\\s+not\\s+(?:use|include|ask\\s+about)|not\\s+about)\\s+([^.,;!?\\n]{2,60})", Pattern.CASE_INSENSITIVE);

    private static final Pattern ALL_PART_PATTERN = Pattern.compile("\\b(?:all|every|regenerate\\s+all|change\\s+all)(?:\\s+questions?)?(?:\\s+(?:in|of|from))?\\s+part\\s*([ABCQ])\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SLOT_ID_EXPLICIT = Pattern.compile("\\b([ABCM])\\s*(\\d{1,2})\\s*([ab])?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern Q_NUM_REF = Pattern.compile("\\bQ\\.?\\s*(\\d{1,2})\\s*(?:\\(\\s*([ab])\\s*\\)|([ab]))?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORDINAL_SLOT_REF = Pattern.compile("\\b(\\d{1,2})\\s*(?:st|nd|rd|th)(?:\\s*(?:question|slot|one))?(?:\\s*(?:\\(\\s*([ab])\\s*\\)|([ab])\\b))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAREN_CHOICE_REF = Pattern.compile("\\b(\\d{1,2})\\s*\\(\\s*([ab])\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PREPOSED_SLOT_REF = Pattern.compile("\\b(?:for|in|on|question|slot)\\s+(?:no\\.?\\s*)?(\\d{1,2})(?:st|nd|rd|th)?(?:\\s*(?:\\(\\s*([ab])\\s*\\)|([ab])\\b))?(?!\\s*(?:marks?|words?|parts?|units?|\\+|%|mm|cm|km|hz|khz|mhz|ms|sec))", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAIR_REF = Pattern.compile("\\b(?:both|pair)\\s*(?:of\\s*)?(?:Q\\.?\\s*)?(\\d{1,2})\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern FIGURE_GENERATE_PATTERN = Pattern.compile(
            "\\b(?:generate|create|draw|make|build|construct)\\s+(?:a\\s+|an\\s+|new\\s+)?(?:circuit|flowchart|flow\\s*chart|binary\\s+search\\s+tree|binary\\s+tree|bst|tree|diagram|figure)|" +
            "(?:circuit|flowchart|flow\\s*chart|bst|binary\\s+tree|tree)\\s+diagram|" +
            "diagram\\s+and\\s+question\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern FIGURE_WORD_PATTERN = Pattern.compile(
            "\\b(circuit\\s+diagrams?|diagrams?|figures?|figs?|images?|imgs?|pics?|pictures?|graphs?|flowcharts?|flow\\s+charts?|sketches?|illustrations?)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern FIGURE_QUESTION_PATTERN = Pattern.compile(
            "\\b(?:(?:diagram|figure|fig|image|img|pic|picture|flowchart|graph|circuit|sketch|illustration)\\s*[- ]?based(?:\\s+question)?|" +
            "(?:diagram|figure|image|picture)\\s+questions?|" +
            "questions?\\s+(?:from|for|using|with|based\\s+on)\\s+(?:a\\s+|the\\s+)?(?:diagram|figure|fig|image|img|pic|picture|flowchart|graph|circuit|sketch|illustration)|" +
            "replace\\s+(?:it|this|question)?\\s*(?:with|by)\\s+(?:a\\s+)?(?:diagram|figure|fig|image|img|pic|picture|flowchart|graph|circuit|sketch|illustration)(?:\\s+based)?(?:\\s+question)?)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PAPER_WIDE_FIGURE_PATTERN = Pattern.compile(
            "\\b(for\\s+any\\s+possible\\s+questions?|any\\s+possible\\s+questions?|wherever\\s+possible|add\\s+figures?\\s+to\\s+(?:the\\s+)?paper|add\\s+diagrams?\\s+to\\s+(?:the\\s+)?paper|possible\\s+questions?|any\\s+suitable\\s+questions?)\\b",
            Pattern.CASE_INSENSITIVE
    );

    public EditIntent parseIntent(String rawInstruction, String selectedSlotId, ExamPlan plan) {
        EditIntent intent = new EditIntent();
        String text = rawInstruction == null ? "" : rawInstruction.trim();
        String lower = text.toLowerCase(Locale.ROOT);

        // 1. Resolve targetSlots[]
        LinkedHashSet<String> targets = extractTargetSlots(text, selectedSlotId, plan);
        if (targets.size() > MAX_SLOTS_PER_MESSAGE) {
            intent.requestedMoreThanCap = true;
            int count = 0;
            for (String s : targets) {
                if (count++ >= MAX_SLOTS_PER_MESSAGE) break;
                intent.targetSlots.add(s);
            }
        } else {
            intent.targetSlots.addAll(targets);
        }

        if (text.isBlank()) {
            intent.action = EditAction.UNKNOWN;
            intent.clarifyingQuestion = "Tell me how you would like to change this question (for example: \"replace with a new question\", \"make it shorter\", or \"add a data table\").";
            return intent;
        }

        // 2. Constraints extraction
        EditConstraints c = intent.constraints;

        Matcher unitM = UNIT_OVERRIDE_PATTERN.matcher(text);
        if (unitM.find()) {
            c.unitOverride = Integer.parseInt(unitM.group(1));
        }

        Matcher mwM = MAX_WORDS_PATTERN.matcher(text);
        if (mwM.find()) {
            try {
                c.maxWords = Integer.parseInt(mwM.group(1));
            } catch (NumberFormatException ignored) {}
        }

        Matcher vsM = VERB_SWAP_PATTERN.matcher(text);
        if (vsM.find()) {
            c.verb = vsM.group(1).trim().toLowerCase(Locale.ROOT);
            c.mustExclude.add(vsM.group(2).trim().toLowerCase(Locale.ROOT));
        } else {
            Matcher vdM = VERB_DIRECT_PATTERN.matcher(text);
            if (vdM.find()) {
                c.verb = vdM.group(1).trim().toLowerCase(Locale.ROOT);
            }
        }

        Matcher tpM = TOPIC_PHRASE_PATTERN.matcher(text);
        if (tpM.find()) {
            String rawTopic = cleanConstraintPhrase(tpM.group(1));
            if (!rawTopic.isEmpty() && !rawTopic.matches("^(?:a\\s+new|another|different)\\b.*")) {
                addSplitKeywords(c.topicKeywords, rawTopic);
            }
        }

        Matcher exM = EXCLUDE_PHRASE_PATTERN.matcher(text);
        while (exM.find()) {
            String phrase = cleanConstraintPhrase(exM.group(1));
            if (!phrase.isEmpty() && !phrase.equalsIgnoreCase("subparts") && !phrase.equalsIgnoreCase("sub-parts")
                    && !phrase.equalsIgnoreCase("parts") && !phrase.equalsIgnoreCase("table")) {
                addSplitKeywords(c.mustExclude, phrase);
            }
        }

        Matcher inM = INCLUDE_PHRASE_PATTERN.matcher(text);
        while (inM.find()) {
            String phrase = cleanConstraintPhrase(inM.group(1));
            if (!phrase.isEmpty() && !phrase.contains("table") && !phrase.contains("equation") && !phrase.contains("figure")) {
                addSplitKeywords(c.mustInclude, phrase);
            }
        }

        c.numerical = containsAny(lower, "numerical", "calculation", "calculate with numbers", "with values", "with units", "quantitative", "numeric");

        boolean asksAddTable = containsAny(lower, "add table", "add a table", "with table", "with a table", "include table", "include a table", "data table", "tabular");
        boolean asksRemoveTable = containsAny(lower, "remove table", "remove the table", "without table", "without a table", "no table", "drop table");
        if (asksAddTable) c.tableRequired = Boolean.TRUE;
        else if (asksRemoveTable) c.tableRequired = Boolean.FALSE;

        boolean asksGenerateDiagram = FIGURE_GENERATE_PATTERN.matcher(text).find();
        boolean asksFigureQuestion = FIGURE_QUESTION_PATTERN.matcher(text).find();
        boolean mentionsFigure = FIGURE_WORD_PATTERN.matcher(text).find();
        boolean isPaperWideFigure = !asksGenerateDiagram && (asksFigureQuestion || mentionsFigure) && PAPER_WIDE_FIGURE_PATTERN.matcher(text).find();
        intent.paperWideFigure = isPaperWideFigure;
        if (asksGenerateDiagram || asksFigureQuestion || mentionsFigure) {
            c.figureRequired = Boolean.TRUE;
        }

        boolean explicitKeep = containsAny(lower, "keep it", "keep this", "leave it", "leave this", "do not change", "don't change", "unchanged", "as it is");
        boolean hasHarder = containsAny(lower, "harder", "more difficult", "challenging", "higher bloom", "increase bloom", "deeper", "more analytical");
        boolean hasEasier = containsAny(lower, "easier", "simpler", "simplify", "lower bloom", "decrease bloom", "more basic");
        boolean hasShorten = containsAny(lower, "shorter", "shorten", "make it brief", "trim down", "cut length") || c.maxWords != null;
        boolean hasSplit = EXPLICIT_SPLIT_PATTERN.matcher(text).find() || SPLIT_SHAPE_PATTERN.matcher(text).find();
        boolean hasMerge = SINGLE_SHAPE_PATTERN.matcher(text).find();
        boolean hasRewrite = containsAny(lower, "rephrase", "reword", "rewrite", "paraphrase", "better wording", "clearer wording");
        boolean hasReplaceTopic = !c.topicKeywords.isEmpty() || c.unitOverride != null
                || containsAny(lower, "new topic", "different topic", "another topic", "change topic", "switch topic", "other topic");
        boolean hasNewQuestion = containsAny(lower, "another question", "different question", "new one", "new question",
                "not this", "regenerate", "replace this", "replace it", "replace question", "change question", "change this", "change it", "give another", "try another", "swap");

        if (hasHarder) c.kLevelDelta = 1;
        else if (hasEasier) c.kLevelDelta = -1;
        else {
            Matcher km = KLEVEL_PATTERN.matcher(text);
            if (km.find()) {
                c.kLevelDelta = 0; // explicit K level override flagged via ParsedInstruction.kLevel
            }
        }

        // 3. Action resolution (no silent fallback to KEEP; figure intents always checked before generic rewrite/new!)
        if (isPaperWideFigure && intent.targetSlots.isEmpty()) {
            intent.action = asksFigureQuestion ? EditAction.FIGURE_QUESTION : EditAction.ADD_FIGURE;
            return intent;
        }
        if (intent.targetSlots.isEmpty()) {
            if (asksGenerateDiagram) {
                intent.action = EditAction.GENERATE_DIAGRAM;
                intent.clarifyingQuestion = "Which question?";
                return intent;
            }
            if (asksFigureQuestion) {
                intent.action = EditAction.FIGURE_QUESTION;
                intent.clarifyingQuestion = "Which question?";
                return intent;
            }
            if (mentionsFigure) {
                intent.action = EditAction.ADD_FIGURE;
                intent.clarifyingQuestion = "Which question?";
                return intent;
            }
            intent.action = EditAction.UNKNOWN;
            intent.clarifyingQuestion = "Which question should I edit (click a row on the left or name a slot like Q11a)?";
            return intent;
        }

        if (explicitKeep && !hasNewQuestion && !hasReplaceTopic && !hasRewrite && !asksAddTable && !asksRemoveTable && !mentionsFigure && !asksGenerateDiagram) {
            intent.action = EditAction.KEEP;
        } else if (asksGenerateDiagram) {
            intent.action = EditAction.GENERATE_DIAGRAM;
        } else if (asksFigureQuestion) {
            intent.action = EditAction.FIGURE_QUESTION;
        } else if (mentionsFigure) {
            intent.action = EditAction.ADD_FIGURE;
        } else if (c.verb != null) {
            intent.action = EditAction.CHANGE_VERB;
        } else if (asksRemoveTable) {
            intent.action = EditAction.REMOVE_TABLE;
        } else if (asksAddTable) {
            intent.action = EditAction.ADD_TABLE;
        } else if (Boolean.TRUE.equals(c.figureRequired)) {
            intent.action = EditAction.ADD_FIGURE;
        } else if (hasSplit && !lower.contains("merge")) {
            intent.action = EditAction.SPLIT;
        } else if (hasMerge && lower.contains("merge")) {
            intent.action = EditAction.MERGE;
        } else if (hasMerge) {
            intent.action = EditAction.MERGE;
        } else if (hasReplaceTopic) {
            intent.action = EditAction.REPLACE_TOPIC;
        } else if (hasNewQuestion) {
            intent.action = EditAction.NEW_QUESTION;
        } else if (hasShorten) {
            intent.action = EditAction.SHORTEN;
        } else if (hasEasier) {
            intent.action = EditAction.EASIER;
        } else if (hasHarder) {
            intent.action = EditAction.HARDER;
        } else if (hasRewrite) {
            intent.action = EditAction.REWRITE;
        } else if (c.numerical || !c.mustInclude.isEmpty() || !c.mustExclude.isEmpty() || containsAny(lower, "equation", "formula", "mark", "k1", "k2", "k3", "k4", "k5", "k6")) {
            intent.action = EditAction.REWRITE;
        } else {
            intent.action = EditAction.UNKNOWN;
            intent.clarifyingQuestion = "I want to make the right change — should I replace it with a different question, make it easier/harder, shorten it, or focus on a specific topic?";
        }

        return intent;
    }

    public ParsedInstruction parse(String rawInstruction, Integer slotDefaultMarks, List<Integer> currentSubMarks) {
        return parse(rawInstruction, slotDefaultMarks, currentSubMarks, null, null);
    }

    public ParsedInstruction parse(String rawInstruction,
                                   Integer slotDefaultMarks,
                                   List<Integer> currentSubMarks,
                                   String selectedSlotId,
                                   ExamPlan plan) {
        ParsedInstruction dir = new ParsedInstruction();
        dir.rawInstruction = rawInstruction == null ? "" : rawInstruction.trim();
        String text = dir.rawInstruction;
        String lower = text.toLowerCase(Locale.ROOT);

        dir.intent = parseIntent(text, selectedSlotId, plan);

        // 1. Parse marks override if requested (e.g. "16 mark", "13 marks")
        Matcher marksMatcher = MARKS_PATTERN.matcher(text);
        while (marksMatcher.find()) {
            try {
                int m = Integer.parseInt(marksMatcher.group(1));
                if (m >= 2 && m <= 30) {
                    dir.marks = m;
                }
            } catch (NumberFormatException ignored) {}
        }

        // 2. Parse shape directive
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
            if (dir.marks == null) dir.marks = sum;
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

        // 4. Parse behavioral flags synchronized with EditIntent
        EditAction act = dir.intent != null ? dir.intent.action : EditAction.UNKNOWN;
        EditConstraints c = dir.intent != null ? dir.intent.constraints : new EditConstraints();

        dir.harder = act == EditAction.HARDER || (c.kLevelDelta != null && c.kLevelDelta > 0);
        dir.easier = act == EditAction.EASIER || (c.kLevelDelta != null && c.kLevelDelta < 0);
        dir.addTable = Boolean.TRUE.equals(c.tableRequired);
        dir.removeTable = Boolean.FALSE.equals(c.tableRequired);
        dir.addEquation = containsAny(lower, "add equation", "add an equation", "with equation", "mathematical expression", "formula", "equation");
        dir.newTopic = (act == EditAction.REPLACE_TOPIC || act == EditAction.NEW_QUESTION)
                && act != EditAction.ADD_FIGURE && act != EditAction.FIGURE_QUESTION;
        dir.rephrase = act == EditAction.REWRITE || act == EditAction.SHORTEN;

        dir.summary = buildHumanSummary(dir);
        return dir;
    }

    private LinkedHashSet<String> extractTargetSlots(String text, String selectedSlotId, ExamPlan plan) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (plan != null && plan.slots != null && !plan.slots.isEmpty()) {
            // 1. "all of Part A / B / C"
            Matcher partM = ALL_PART_PATTERN.matcher(text);
            while (partM.find()) {
                String p = partM.group(1).toUpperCase(Locale.ROOT);
                for (PlannedSlot ps : plan.slots) {
                    if (ps != null && p.equalsIgnoreCase(ps.part)) {
                        out.add(ps.id);
                    }
                }
            }
            // 2. "both/pair of 11" or "Q11 pair"
            Matcher pairM = PAIR_REF.matcher(text);
            while (pairM.find()) {
                String num = pairM.group(1);
                for (PlannedSlot ps : plan.slots) {
                    if (ps != null && ps.id != null && ps.id.matches("^[BCM]" + num + "[ab]$")) {
                        out.add(ps.id);
                    }
                }
            }
            // 3. Explicit IDs like "B11a", "A3", "C16b", "M2a"
            Matcher idM = SLOT_ID_EXPLICIT.matcher(text);
            while (idM.find()) {
                String cand = idM.group(1).toUpperCase(Locale.ROOT) + idM.group(2)
                        + (idM.group(3) != null ? idM.group(3).toLowerCase(Locale.ROOT) : "");
                for (PlannedSlot ps : plan.slots) {
                    if (ps != null && cand.equalsIgnoreCase(ps.id)) {
                        out.add(ps.id);
                    }
                }
            }
            // 4. Q-number references like "Q11a", "Q12(b)", "Q3"
            addNumericSlotMatches(Q_NUM_REF, text, plan, out);
            // 5. Ordinals like "for 14th", "14th question", "11th(a)"
            addNumericSlotMatches(ORDINAL_SLOT_REF, text, plan, out);
            // 6. Bare number+choice like "11(a)", "13(b)"
            addNumericSlotMatches(PAREN_CHOICE_REF, text, plan, out);
            // 7. Preposed slot references like "for 14", "question 14", "for 11 a"
            if (out.isEmpty()) {
                addNumericSlotMatches(PREPOSED_SLOT_REF, text, plan, out);
            }
        }
        if (out.isEmpty() && selectedSlotId != null && !selectedSlotId.isBlank()) {
            out.add(selectedSlotId.trim());
        }
        return out;
    }

    private void addNumericSlotMatches(Pattern pattern, String text, ExamPlan plan, LinkedHashSet<String> out) {
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            String num = m.group(1);
            String ch = null;
            if (m.groupCount() >= 2) {
                ch = m.group(2) != null ? m.group(2) : (m.groupCount() >= 3 ? m.group(3) : null);
            }
            if (ch != null) {
                String lowerCh = ch.toLowerCase(Locale.ROOT);
                for (PlannedSlot ps : plan.slots) {
                    if (ps != null && ps.id != null && ps.id.matches("^[ABCQM]" + num + lowerCh + "$")) {
                        out.add(ps.id);
                    }
                }
            } else {
                for (PlannedSlot ps : plan.slots) {
                    if (ps != null && ps.id != null && (ps.id.matches("^[AQ]" + num + "$") || ps.id.matches("^[BCM]" + num + "a$"))) {
                        out.add(ps.id);
                    }
                }
            }
        }
    }

    private String cleanConstraintPhrase(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("\\s+(?:instead\\s+of|and\\s+keep|while\\s+keeping|for\\s+unit).*$", "")
                .replaceAll("[\"']", "")
                .trim();
    }

    private void addSplitKeywords(List<String> target, String phrase) {
        if (phrase == null || phrase.isBlank()) return;
        String clean = phrase.trim();
        if (!target.contains(clean)) {
            target.add(clean);
        }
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
        if (d.intent != null && d.intent.action != null && d.intent.action != EditAction.UNKNOWN) {
            parts.add(d.intent.action.name().replace('_', ' '));
        }
        if (d.intent != null && Boolean.TRUE.equals(d.intent.constraints.figureRequired)) {
            parts.add("figureRequired=true");
        }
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
        if (d.removeTable) parts.add("- Table");
        if (d.addEquation) parts.add("+ Equation");
        if (d.intent != null && d.intent.constraints.verb != null) parts.add("Verb: " + d.intent.constraints.verb);
        if (d.intent != null && !d.intent.constraints.topicKeywords.isEmpty()) {
            parts.add("Topic: " + String.join(", ", d.intent.constraints.topicKeywords));
        }
        String constraintsStr = parts.isEmpty() ? "Custom edit" : String.join(" · ", parts);
        if (d.rawInstruction != null && !d.rawInstruction.isBlank()) {
            return d.rawInstruction + " [" + constraintsStr + "]";
        }
        return constraintsStr;
    }
}
