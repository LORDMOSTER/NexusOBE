package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Authoritative pure-Java verification of chat edit proposals against EditIntent,
 * prior proposals, paper uniqueness, sub-topic uniqueness, and existing validator rules.
 * AI self-check may warn, but can NEVER overrule a failed Java check.
 */
@Service
public class InstructionSatisfactionChecker {

    private static final Pattern NUMBER_WITH_UNIT_PATTERN = Pattern.compile(
            "\\d+(?:\\.\\d+)?\\s*(?:mm|cm|m|km|deg|degrees|°|%|ms|s|sec|Hz|kHz|MHz|GHz|bytes?|KB|MB|GB|V|A|W|Ω|ohm|kg|g|N|kN|Pa|MPa|GPa|J|K|rpm|students?|nodes?|packets?|items?|samples?|records?|rows?|trials?)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern GENERIC_NUMBER_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)?");

    private final ExamSlotValidatorService validatorService;
    private final BlueprintConfigService blueprintConfigService;

    @Autowired
    public InstructionSatisfactionChecker(ExamSlotValidatorService validatorService,
                                          BlueprintConfigService blueprintConfigService) {
        this.validatorService = validatorService;
        this.blueprintConfigService = blueprintConfigService;
    }

    public CheckReport checkCandidate(EditIntent intent,
                                      ParsedInstruction parsedInstruction,
                                      PlannedSlot lockedSlot,
                                      PlannedSlot workingSlot,
                                      SlotContent currentContent,
                                      SlotContent candidate,
                                      List<HistoricalQuestion> archive,
                                      List<String> otherPaperTexts,
                                      Set<String> usedSubTopicsSamePart,
                                      List<String> unitTopicsList,
                                      List<String> avoidRecentProposals,
                                      double duplicateThreshold) {
        CheckReport report = new CheckReport();
        BlueprintRules rules = blueprintConfigService.getRules();

        if (candidate == null) {
            addCheck(report, "VALIDATOR", "Valid JSON Structure", false, "Empty or invalid question JSON.");
            report.allPassed = false;
            return report;
        }

        SlotContent sanitized = validatorService.sanitizeSlotContent(candidate);
        String beforeFlat = currentContent != null ? validatorService.flattenSlotText(currentContent) : "";
        String afterFlat = validatorService.flattenSlotText(sanitized);
        report.wordCount = countWords(afterFlat);
        report.openingVerb = validatorService.extractLeadingWord(
                sanitized.stem != null && !sanitized.stem.isBlank()
                        ? sanitized.stem
                        : (sanitized.subparts != null && !sanitized.subparts.isEmpty() ? sanitized.subparts.get(0).text : ""));

        EditAction action = intent != null && intent.action != null ? intent.action : EditAction.REWRITE;
        EditConstraints c = intent != null && intent.constraints != null ? intent.constraints : new EditConstraints();

        // 1. CHANGED guarantee + SHORTEN >= 20% + avoid last 5 proposals
        boolean changedOk = true;
        String changedReason = null;
        if (action != EditAction.KEEP && !beforeFlat.isBlank()) {
            String normBefore = normalizeFlat(beforeFlat);
            String normAfter = normalizeFlat(afterFlat);
            if (normBefore.equals(normAfter)) {
                changedOk = false;
                changedReason = "Candidate is identical to the previous question.";
            } else {
                double simToBefore = ChromaService.computeTextSimilarity(beforeFlat, afterFlat);
                double limit = switch (action) {
                    case REPLACE_TOPIC, NEW_QUESTION -> 0.70;
                    case REWRITE, CHANGE_VERB -> 0.80;
                    default -> 0.90;
                };
                if (simToBefore >= limit) {
                    changedOk = false;
                    changedReason = String.format(Locale.ROOT,
                            "Change too small (similarity %.2f >= %.2f for %s).", simToBefore, limit, action.name());
                } else if (action == EditAction.SHORTEN) {
                    int beforeWords = countWords(beforeFlat);
                    int maxAllowedWords = (int) Math.floor(beforeWords * 0.80);
                    if (beforeWords > 4 && report.wordCount > maxAllowedWords) {
                        changedOk = false;
                        changedReason = "Shorten requires at least 20% fewer words (" + report.wordCount + " > " + maxAllowedWords + ").";
                    }
                }
            }
        }
        addCheck(report, "CHANGED", "Changed from previous", changedOk, changedReason);

        // 1b. Avoid reproducing last 5 proposals for this slot
        if (avoidRecentProposals != null && !avoidRecentProposals.isEmpty() && !afterFlat.isBlank()) {
            boolean repeatedPrior = false;
            for (String prevProp : avoidRecentProposals) {
                if (prevProp == null || prevProp.isBlank()) continue;
                if (normalizeFlat(prevProp).equals(normalizeFlat(afterFlat))
                        || ChromaService.computeTextSimilarity(prevProp, afterFlat) >= 0.85) {
                    repeatedPrior = true;
                    break;
                }
            }
            addCheck(report, "AVOID_RECENT_PROPOSAL", "Fresh variation", !repeatedPrior,
                    repeatedPrior ? "Matches a previously suggested or discarded proposal for this slot." : null);
        }

        // 2. TOPIC keywords / mustInclude / mustExclude
        boolean topicOk = true;
        StringBuilder topicErr = new StringBuilder();
        String lowerAfter = afterFlat.toLowerCase(Locale.ROOT);
        for (String kw : c.topicKeywords) {
            if (!matchesKeywordOrUnitSynonym(kw, lowerAfter, unitTopicsList)) {
                topicOk = false;
                appendReason(topicErr, "Missing requested topic keyword '" + kw + "'");
            }
        }
        for (String inc : c.mustInclude) {
            if (!matchesKeywordOrUnitSynonym(inc, lowerAfter, unitTopicsList)) {
                topicOk = false;
                appendReason(topicErr, "Missing required term '" + inc + "'");
            }
        }
        for (String exc : c.mustExclude) {
            if (exc != null && !exc.isBlank() && lowerAfter.contains(exc.toLowerCase(Locale.ROOT))) {
                topicOk = false;
                appendReason(topicErr, "Contains excluded term '" + exc + "'");
            }
        }
        addCheck(report, "TOPIC", "Topic & constraints", topicOk, topicErr.length() > 0 ? topicErr.toString() : null);

        // 3. VERB & K-LEVEL using bloom-verbs.properties
        int origTier = parseTier(detectVerbTierOrSlot(beforeFlat, lockedSlot != null ? lockedSlot.bloomLevel : "K2"));
        int candTier = parseTier(findVerbTier(report.openingVerb));
        boolean verbOk = true;
        String verbReason = null;
        if (c.verb != null && !c.verb.isBlank()) {
            if (!report.openingVerb.equalsIgnoreCase(c.verb.trim())) {
                verbOk = false;
                verbReason = "First verb must be '" + c.verb + "', found '" + report.openingVerb + "'.";
            }
        }
        addCheck(report, "VERB", "Action verb", verbOk, verbReason);

        boolean kOk = true;
        String kReason = null;
        if (action == EditAction.EASIER && c.kLevelDelta != null && c.kLevelDelta < 0) {
            if (origTier > 1 && candTier >= origTier && candTier > 2) {
                kOk = false;
                kReason = "EASIER requires moving down in K-level from K" + origTier + " (got K" + candTier + ").";
            }
        } else if (action == EditAction.HARDER && c.kLevelDelta != null && c.kLevelDelta > 0) {
            if (origTier < 6 && candTier <= origTier && candTier < 3) {
                kOk = false;
                kReason = "HARDER requires moving up in K-level from K" + origTier + " (got K" + candTier + ").";
            }
        } else if (workingSlot != null && workingSlot.bloomLevel != null) {
            List<String> allowedVerbs = validatorService.getPermittedVerbs(workingSlot.bloomLevel);
            if (!allowedVerbs.isEmpty() && !allowedVerbs.contains(report.openingVerb)) {
                kOk = false;
                kReason = "Opening verb '" + report.openingVerb + "' is outside locked " + workingSlot.bloomLevel + " verbs.";
            }
        }
        addCheck(report, "K_LEVEL", "Bloom K-level", kOk, kReason);

        // 4. NUMERICAL
        if (c.numerical) {
            boolean hasUnitNums = NUMBER_WITH_UNIT_PATTERN.matcher(afterFlat).find();
            int numCount = 0;
            Matcher gm = GENERIC_NUMBER_PATTERN.matcher(afterFlat);
            while (gm.find()) numCount++;
            boolean hasTblNums = sanitized.table != null && sanitized.table.rows != null && !sanitized.table.rows.isEmpty();
            boolean numOk = hasUnitNums || (numCount >= 2 && (hasTblNums || action != EditAction.UNKNOWN));
            addCheck(report, "NUMERICAL", "Numerical data & units", numOk,
                    numOk ? null : "Requested numerical problem must include quantitative values with units.");
        }

        // 5. TABLE and FIGURE (chat instruction overrides planner default)
        int tableRows = (sanitized.table != null && sanitized.table.rows != null) ? sanitized.table.rows.size() : 0;
        if (Boolean.TRUE.equals(c.tableRequired)) {
            int minRows = Math.max(2, rules.numericalK3MinTableRows);
            boolean tblOk = tableRows >= minRows;
            addCheck(report, "TABLE", "Table included", tblOk,
                    tblOk ? null : "Table requested: must include at least " + minRows + " rows.");
        } else if (Boolean.FALSE.equals(c.tableRequired)) {
            boolean noTblOk = tableRows == 0;
            addCheck(report, "TABLE", "Table removed", noTblOk,
                    noTblOk ? null : "Table removal requested, but table is still present.");
        }
        if (Boolean.TRUE.equals(c.figureRequired)) {
            boolean hasFig = sanitized.figure != null && sanitized.figure.figureId != null;
            addCheck(report, "FIGURE", "Figure attached", hasFig,
                    hasFig ? null : "A figure/diagram is required for this request — attach or draw a diagram for this slot.");
        }
        if (validatorService.hasNumericDataMissingWarning(sanitized)) {
            report.warningCodes.add("NUMERIC_DATA_MISSING");
            report.warnings.add("Calculation question has fewer than two values with units and no attached figure.");
        }

        // 6. LENGTH
        if (c.maxWords != null) {
            boolean lenOk = report.wordCount <= c.maxWords;
            addCheck(report, "LENGTH", "Max words (" + c.maxWords + ")", lenOk,
                    lenOk ? null : "Word count (" + report.wordCount + ") exceeds maxWords (" + c.maxWords + ").");
        }

        // 7. Existing validator rules + paper-level uniqueness
        boolean allowLonger = parsedInstruction != null && parsedInstruction.rawInstruction != null
                && parsedInstruction.rawInstruction.toLowerCase(Locale.ROOT).matches(".*\\b(longer|expand|more words)\\b.*");
        ValidationResult vr = validatorService.validateSlot(
                workingSlot, sanitized, archive, otherPaperTexts, duplicateThreshold, allowLonger, parsedInstruction);
        report.maxSimilarity = vr.maxSimilarity;
        report.matchedDuplicate = vr.matchedDuplicate;

        List<String> coreViolations = new ArrayList<>();
        for (String v : vr.violations) {
            if (v == null) continue;
            // Filter out old-topic drift violation when faculty explicitly changed unit or topic in chat
            if ((c.unitOverride != null || !c.topicKeywords.isEmpty() || action == EditAction.REPLACE_TOPIC || action == EditAction.NEW_QUESTION)
                    && v.startsWith("Question must explicitly contain topic")) {
                continue;
            }
            // Filter table requirement if faculty explicitly asked REMOVE_TABLE
            if (Boolean.FALSE.equals(c.tableRequired) && v.contains("Numerical K3 question must include a real")) {
                continue;
            }
            // Filter verb check when K-level delta or explicit CHANGE_VERB intentionally overrode verb
            if ((c.kLevelDelta != null && c.kLevelDelta != 0 || c.verb != null) && v.startsWith("First action verb")) {
                continue;
            }
            coreViolations.add(v);
        }
        addCheck(report, "UNIQUENESS", "Paper uniqueness (< " + duplicateThreshold + ")",
                vr.maxSimilarity < duplicateThreshold,
                vr.maxSimilarity >= duplicateThreshold ? ("Similarity " + vr.maxSimilarity + " >= " + duplicateThreshold) : null);

        // Sub-topic assignment & same-part collision check
        String assignedSubTopic = assignSubTopic(afterFlat, unitTopicsList);
        report.matchedSubTopic = assignedSubTopic;
        if (assignedSubTopic != null && usedSubTopicsSamePart != null && unitTopicsList != null && unitTopicsList.size() > 1) {
            boolean subTopicCollision = usedSubTopicsSamePart.contains(assignedSubTopic.toLowerCase(Locale.ROOT));
            if (subTopicCollision && action != EditAction.REWRITE && action != EditAction.SHORTEN
                    && action != EditAction.EASIER && action != EditAction.HARDER && action != EditAction.ADD_TABLE) {
                addCheck(report, "SUBTOPIC", "Unique sub-topic in Part " + (workingSlot != null ? workingSlot.part : ""),
                        false, "Sub-topic '" + assignedSubTopic + "' is already used by another slot in this part.");
            } else {
                addCheck(report, "SUBTOPIC", "Unique sub-topic", true, null);
            }
        }

        if (!coreViolations.isEmpty()) {
            addCheck(report, "VALIDATOR", "OBE & quality rules", false, String.join("; ", coreViolations));
        } else {
            addCheck(report, "VALIDATOR", "OBE & quality rules", true, null);
        }

        report.allPassed = report.failedCodes.isEmpty();
        return report;
    }

    public String assignSubTopic(String text, List<String> unitTopics) {
        if (text == null || text.isBlank() || unitTopics == null || unitTopics.isEmpty()) return null;
        String best = null;
        double bestScore = -1.0;
        for (String topic : unitTopics) {
            if (topic == null || topic.isBlank()) continue;
            double sim = ChromaService.computeTextSimilarity(text, topic);
            if (sim > bestScore) {
                bestScore = sim;
                best = topic.trim();
            }
        }
        return bestScore >= 0.08 ? best : unitTopics.get(0);
    }

    public List<String> computeChangedChips(PlannedSlot beforeSlot,
                                            SlotContent before,
                                            PlannedSlot afterSlot,
                                            SlotContent after,
                                            String beforeSubTopic,
                                            String afterSubTopic) {
        List<String> chips = new ArrayList<>();
        String bText = before != null ? validatorService.flattenSlotText(before) : "";
        String aText = after != null ? validatorService.flattenSlotText(after) : "";
        String bVerb = validatorService.extractLeadingWord(bText);
        String aVerb = validatorService.extractLeadingWord(aText);
        if (!bVerb.isEmpty() && !aVerb.isEmpty() && !bVerb.equalsIgnoreCase(aVerb)) {
            chips.add("Verb: " + cap(bVerb) + " \u2192 " + cap(aVerb));
        }
        if (beforeSubTopic != null && afterSubTopic != null && !beforeSubTopic.equalsIgnoreCase(afterSubTopic)) {
            chips.add("Topic: " + compact(beforeSubTopic, 22) + " \u2192 " + compact(afterSubTopic, 22));
        }
        int bw = countWords(bText);
        int aw = countWords(aText);
        if (bw != aw) {
            chips.add("Words: " + bw + " \u2192 " + aw);
        }
        if (beforeSlot != null && afterSlot != null && !Objects.equals(beforeSlot.bloomLevel, afterSlot.bloomLevel)) {
            chips.add("K: " + beforeSlot.bloomLevel + " \u2192 " + afterSlot.bloomLevel);
        }
        int bt = (before != null && before.table != null && before.table.rows != null) ? before.table.rows.size() : 0;
        int at = (after != null && after.table != null && after.table.rows != null) ? after.table.rows.size() : 0;
        if (bt == 0 && at > 0) chips.add("+ Data table (" + at + " rows)");
        else if (bt > 0 && at == 0) chips.add("- Table removed");
        return chips;
    }

    private void addCheck(CheckReport r, String code, String label, boolean passed, String reason) {
        r.checks.add(new CheckResult(code, label, passed, reason));
        if (!passed) {
            if (!r.failedCodes.contains(code)) r.failedCodes.add(code);
            if (reason != null && !reason.isBlank()) r.failureReasons.add(reason);
        }
    }

    private boolean matchesKeywordOrUnitSynonym(String kw, String lowerText, List<String> unitTopics) {
        if (kw == null || kw.isBlank()) return true;
        String cleanKw = kw.toLowerCase(Locale.ROOT).trim();
        if (lowerText.contains(cleanKw)) return true;
        String[] tokens = cleanKw.split("\\s+");
        for (String t : tokens) {
            if (t.length() >= 4 && lowerText.contains(t)) return true;
        }
        if (unitTopics != null) {
            for (String ut : unitTopics) {
                if (ut != null && ut.toLowerCase(Locale.ROOT).contains(cleanKw)) {
                    for (String utTok : ut.toLowerCase(Locale.ROOT).split("[\\s,;/-]+")) {
                        if (utTok.length() >= 5 && lowerText.contains(utTok)) return true;
                    }
                }
            }
        }
        return false;
    }

    private String findVerbTier(String verb) {
        if (verb == null || verb.isBlank()) return "";
        for (Map.Entry<Integer, List<String>> e : validatorService.getBloomVerbsByTier().entrySet()) {
            if (e.getValue().contains(verb.toLowerCase(Locale.ROOT))) {
                return "K" + e.getKey();
            }
        }
        return "";
    }

    private String detectVerbTierOrSlot(String flatText, String fallbackBloom) {
        String lead = validatorService.extractLeadingWord(flatText);
        String tier = findVerbTier(lead);
        return !tier.isEmpty() ? tier : (fallbackBloom != null ? fallbackBloom : "K2");
    }

    private int parseTier(String kLevel) {
        if (kLevel == null || kLevel.isBlank()) return 2;
        Matcher m = Pattern.compile("([1-6])").matcher(kLevel);
        return m.find() ? Integer.parseInt(m.group(1)) : 2;
    }

    private String normalizeFlat(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private int countWords(String s) {
        if (s == null || s.isBlank()) return 0;
        return s.trim().split("\\s+").length;
    }

    private void appendReason(StringBuilder sb, String msg) {
        if (sb.length() > 0) sb.append("; ");
        sb.append(msg);
    }

    private String cap(String s) {
        return (s == null || s.isEmpty()) ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private String compact(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : (s.substring(0, max - 1) + "\u2026");
    }
}
