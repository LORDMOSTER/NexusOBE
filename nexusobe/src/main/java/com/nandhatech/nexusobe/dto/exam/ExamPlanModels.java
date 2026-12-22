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
    public static class BlueprintDef {
        public String examType;
        public int pattern;
        public int totalMarks;
        public String unitScope;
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExamPlan {
        public String examType;
        public int pattern;
        public String courseId;
        public String courseName;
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
        public int marks;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotTable {
        public List<String> headers = new ArrayList<>();
        public List<List<String>> rows = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotContent {
        public String stem;
        public List<SubpartItem> subparts = new ArrayList<>();
        public SlotTable table;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SlotAttemptLog {
        public int attempt;
        public boolean valid;
        public List<String> violations = new ArrayList<>();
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
        public int totalAttempts;
        public double maxSimilarity;
        public String matchedDuplicate;
        public String modelUsed;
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
        public List<String> violations = new ArrayList<>();
        public double maxSimilarity;
        public String matchedDuplicate;
        public int wordCount;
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
        public boolean addEquation;
        public boolean newTopic;
        public boolean rephrase;
        public String summary;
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
        public List<SlotComplianceSummary> slotLogs = new ArrayList<>();
    }
}
