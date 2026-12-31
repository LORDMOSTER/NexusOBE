package com.nandhatech.nexusobe.dto.exam;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.*;

public class ExamPlanModels {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BlueprintRules {
        public double maxK1K2Percent = 40.0;
        public double minK3PlusPercent = 60.0;
        public double relaxStepPercent = 5.0;
        public List<String> partADefaultAllowedLevels = List.of("K1", "K2");
        public List<String> partAExtendedAllowedLevels = List.of("K1", "K2", "K3");
        public int partAMaxWords = 15;
        public int partAHardRejectWords = 20;
        public int partBSingleMaxWords = 30;
        public int partBSubpartMaxWords = 18;
        public int partCSingleMaxWords = 25;
        public int partCCaseMaxWords = 60;
        public int partAMaxSentences = 1;
        public int subpartMaxSentences = 1;
        public int partBCSingleMaxSentences = 2;
        public int maxTasksPerSentence = 2;
        public double maxSubpartWordOverlap = 0.60;
        public boolean partASubpartsAllowed = false;
        public double duplicateThreshold = 0.82;
        public int historicalLookbackYears = 3;
        public int partANumPredict = 200;
        public int partBNumPredict = 300;
        public int partCNumPredict = 400;
        public int partBLongAnswerMinWords = 14;
        public List<String> longAnswerVerbs = List.of(
                "explain", "discuss", "illustrate", "outline", "describe",
                "compare", "contrast", "analyze", "analyse", "evaluate",
                "justify", "derive", "prove", "design", "write");
        public List<String> shortAnswerVerbs = List.of(
                "find", "state", "list", "define", "name", "what");
        public List<String> calculationVerbs = List.of(
                "calculate", "find", "determine", "solve", "compute");
        public List<String> headingTrailingWords = List.of(
                "overview", "introduction", "basics", "concepts", "fundamentals");
        public double maxHeadingSimilarity = 0.80;
        public List<String> phantomDataPhrases = List.of(
                "given data", "provided data", "the following table", "the table below",
                "the dataset above", "given figure", "the diagram", "as shown");
        public int numericalK3MinTableRows = 3;
        public double maxSubpartSimilarity = 0.75;
        public int partBMaxSameVerbCount = 3;
        public int partBMaxSameTopicCount = 1;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BlueprintSlot {
        public String id;
        public String part;
        public String qNo;
        public int marks;
        public int unit;
        public List<Integer> unitPool;
        public String unitHalf = "FULL"; // FULL | FIRST | SECOND
        public String co;
        public List<String> coPool;
        public String pairId;
        public String choice; // "a" | "b" | null
        public List<String> allowedKLevels = new ArrayList<>();
        public List<List<Integer>> subMarksOptions = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BlueprintGroup {
        public int number;
        public int unit;
        public int marks = 20;
        public int alternatives = 2;
        public String co;
        public List<String> allowedKLevels = List.of("K1", "K3");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BlueprintDef {
        public String examType;
        public int pattern;
        public String patternCode;
        public int totalMarks;
        public String unitScope;
        public List<BlueprintGroup> groups = new ArrayList<>();
        public List<BlueprintSlot> slots = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BlueprintFile {
        public BlueprintRules rules = new BlueprintRules();
        public Map<String, List<String>> seedStyleExamples = new LinkedHashMap<>();
        public Map<String, List<List<Integer>>> subMarksOptions = new LinkedHashMap<>();
        public Map<String, Map<String, BlueprintDef>> blueprints = new LinkedHashMap<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PlannedSlot {
        public String id;
        public String part;
        public String qNo;
        public int marks;
        public int unit;
        public String unitHalf;
        public String co;
        public String pairId;
        public String choice;
        public String bloomLevel;
        public List<Integer> subMarks = new ArrayList<>();
        public String topic;
        public List<String> subtopics = new ArrayList<>();
        public String unitTitle;
        public int historicalCoverageCount;
        public List<String> allowedKLevels = new ArrayList<>();
        public List<String> styleExamples = new ArrayList<>();
        public List<String> avoidQuestions = new ArrayList<>();
        public String problemType;
        public String templateId;
        public Integer difficulty;
        public Long seed;
        public Map<String, String> templateParams;
        public String templateSignature;
        public String plainTemplateStatement;
        public boolean aiWordingUsed;
        public String templateCooldownWarning;
        public String difficultyParityWarning;
        public String subTopic;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExamPlan {
        public String examType;
        public int pattern;
        public String courseId;
        public String courseName;
        public String paperLanguage = "EN"; // EN | TA | BILINGUAL
        public int totalMarks;
        public double maxK1K2PercentRule;
        public double minK3PlusPercentRule;
        public double effectiveMaxK1K2Percent;
        public double effectiveMinK3PlusPercent;
        public List<String> ruleRelaxations = new ArrayList<>();
        public String partAAllowedLevels;
        public int confirmedHistoricalCount;
        public int ignoredSuggestedCount;
        public Map<Integer, Integer> unitSlotCounts = new LinkedHashMap<>();
        public List<PlannedSlot> slots = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SubpartItem {
        public String text;
        public String textTa;
        public int marks;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotTable {
        public List<String> headers = new ArrayList<>();
        public List<String> headersTa = new ArrayList<>();
        public List<List<String>> rows = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class McqOption {
        public String label;
        public String text;
        public String textTa;

        public McqOption() {}

        public McqOption(String label, String text) {
            this.label = label;
            this.text = text;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotFigureRef {
        public Long figureId;
        public String caption;
        public String widthSize = "M"; // S | M | L
        public Integer widthPercent = 65;
        public String alignment = "center"; // left | center | right
        public boolean generated;
        public boolean verifiedByFaculty;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotContent {
        public String stem;
        public String stemTa;
        public List<SubpartItem> subparts = new ArrayList<>();
        public SlotTable table;
        public SlotFigureRef figure;
        public List<McqOption> options = new ArrayList<>();
        public String correctLabel;
        public String explanation;
        public boolean translationNeedsReview;
        public boolean translationVerified;
        public String translationReason;
        public int translationAttempts;
        public String templateId;
        public String problemType;
        public Long seed;
        public String templateSignature;
        public Map<String, String> templateParams;
        public boolean aiWordingUsed;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotAttemptLog {
        public int attempt;
        public boolean valid;
        public List<String> violations = new ArrayList<>();
        public List<String> warnings = new ArrayList<>();
        public List<String> warningCodes = new ArrayList<>();
        public double maxSimilarity;
        public String matchedDuplicate;
        public String rawOutput;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GeneratedSlotResult {
        public PlannedSlot slot;
        public SlotContent content;
        public boolean finalValid;
        public boolean needsReview;
        public String reviewReason;
        public boolean translationNeedsReview;
        public String translationReason;
        public int translationAttempts;
        public int totalAttempts;
        public double maxSimilarity;
        public String matchedDuplicate;
        public String modelUsed;
        public boolean templateCooldownRelaxed;
        public String templateCooldownWarning;
        public String difficultyParityWarning;
        public long seed;
        public String status; // VALID | RULE_WARNING | FAILED | CLARIFY
        public String honestMessage;
        public String secondOpinionNote;
        public List<CheckResult> checks = new ArrayList<>();
        public List<String> failedCheckCodes = new ArrayList<>();
        public List<SlotAttemptLog> attemptLogs = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotComplianceSummary {
        public String slotId;
        public String part;
        public String qNo;
        public int unit;
        public String co;
        public String bloomLevel;
        public int marks;
        public List<Integer> subMarks;
        public String topic;
        public int attempts;
        public boolean finalValid;
        public boolean needsReview;
        public boolean translationNeedsReview;
        public boolean translationVerified;
        public String translationReason;
        public List<String> violations = new ArrayList<>();
        public List<String> warnings = new ArrayList<>();
        public List<String> warningCodes = new ArrayList<>();
        public double maxSimilarity;
        public String matchedDuplicate;
        public int wordCount;
    }

    public enum EditAction {
        REWRITE,
        REPLACE_TOPIC,
        NEW_QUESTION,
        EASIER,
        HARDER,
        SHORTEN,
        CHANGE_VERB,
        ADD_TABLE,
        REMOVE_TABLE,
        ADD_FIGURE,
        FIGURE_QUESTION,
        GENERATE_DIAGRAM,
        SPLIT,
        MERGE,
        KEEP,
        UNKNOWN
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EditConstraints {
        public List<String> topicKeywords = new ArrayList<>();
        public List<String> mustInclude = new ArrayList<>();
        public List<String> mustExclude = new ArrayList<>();
        public String verb;
        public Integer kLevelDelta;
        public boolean numerical;
        public Boolean tableRequired;
        public Boolean figureRequired;
        public Integer maxWords;
        public Integer unitOverride;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EditIntent {
        public List<String> targetSlots = new ArrayList<>();
        public EditAction action = EditAction.UNKNOWN;
        public EditConstraints constraints = new EditConstraints();
        public String clarifyingQuestion;
        public boolean requestedMoreThanCap;
        public boolean paperWideFigure;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CheckResult {
        public String code;
        public String label;
        public boolean passed;
        public String reason;

        public CheckResult() {}

        public CheckResult(String code, String label, boolean passed, String reason) {
            this.code = code;
            this.label = label;
            this.passed = passed;
            this.reason = reason;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CheckReport {
        public boolean allPassed;
        public List<CheckResult> checks = new ArrayList<>();
        public List<String> failedCodes = new ArrayList<>();
        public List<String> failureReasons = new ArrayList<>();
        public List<String> warnings = new ArrayList<>();
        public List<String> warningCodes = new ArrayList<>();
        public String matchedSubTopic;
        public double maxSimilarity;
        public String matchedDuplicate;
        public int wordCount;
        public String openingVerb;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CoverageImpact {
        public Map<String, Integer> marksPerCo = new LinkedHashMap<>();
        public double k1k2Percent;
        public double k3PlusPercent;
        public boolean bloomRuleSatisfied = true;
        public int duplicateCount;
        public boolean breaksCoverage;
        public boolean requiresConfirmation;
        public String warning;
        public List<String> changedChips = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ParsedInstruction {
        public String rawInstruction;
        public String shape = "KEEP"; // KEEP | SINGLE | SPLIT
        public int subpartCount = 0;
        public List<Integer> subMarks = new ArrayList<>();
        public Integer marks;
        public String kLevel;
        public boolean harder;
        public boolean easier;
        public boolean addTable;
        public boolean removeTable;
        public boolean addEquation;
        public boolean newTopic;
        public boolean rephrase;
        public String summary;
        public EditIntent intent;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ComplianceReport {
        public Long examId;
        public String examType;
        public int pattern;
        public String courseId;
        public int totalMarks;
        public double maxK1K2PercentRule;
        public double minK3PlusPercentRule;
        public double actualK1K2Percent;
        public double actualK3PlusPercent;
        public boolean bloomRuleSatisfied;
        public List<String> relaxations = new ArrayList<>();
        public Map<String, Integer> marksPerBloom = new LinkedHashMap<>();
        public Map<String, Double> percentPerBloom = new LinkedHashMap<>();
        public Map<String, Integer> marksPerCo = new LinkedHashMap<>();
        public Map<Integer, Integer> unitCoverage = new LinkedHashMap<>();
        public int duplicateCount;
        public int needsReviewCount;
        public boolean overallNeedsReview;
        public double duplicateThresholdUsed;
        public String modelUsed;
        public Map<String, Double> avgWordsPerPart = new LinkedHashMap<>();
        public Map<String, Integer> maxWordsPerPart = new LinkedHashMap<>();
        public boolean isEgPattern;
        public boolean egUnitsComplete;
        public boolean egParityValid;
        public List<String> egWarnings = new ArrayList<>();
        public List<SlotComplianceSummary> slotLogs = new ArrayList<>();
    }
}
