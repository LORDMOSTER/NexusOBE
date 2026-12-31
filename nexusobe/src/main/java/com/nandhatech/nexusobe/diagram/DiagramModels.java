package com.nandhatech.nexusobe.diagram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SlotContent;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.FactValueItem;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.FigureFactsDto;

import java.math.BigDecimal;
import java.util.*;

public class DiagramModels {

    public enum NodeKind {
        DC_SOURCE,
        RESISTOR,
        JUNCTION,
        LABEL,
        START,
        END,
        PROCESS,
        DECISION,
        IO,
        TREE_NODE
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DiagramRequest {
        public DiagramType type;
        public String courseId;
        public Long examId;
        public String slotId;
        public String templateId;
        public Long seed;
        public Integer difficulty;
        public String topicHint;
        public String bloomLevel = "K3";
        public int marks = 13;
        public List<Integer> subMarks = new ArrayList<>();
        public String co = "CO1";
        public Integer unit = 1;
        public int figureNumber = 1;
        public Set<String> avoidSignatures = new HashSet<>();
        public String additionalInstruction;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CircuitNode {
        public String op; // SERIES | PARALLEL | LEAF
        public String label;
        public BigDecimal resistanceOhm;
        public List<CircuitNode> children = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CircuitTemplate {
        public String id;
        public String title;
        public int difficulty = 1;
        public boolean allowEqualParallelPairs = false;
        public CircuitNode topology;
        public List<Integer> sourceOptions = new ArrayList<>();
        public List<Integer> valueSets = new ArrayList<>();
        public List<String> asks = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CircuitSpec {
        public String templateId;
        public String title;
        public BigDecimal sourceVoltageV;
        public CircuitNode topology;
        public Map<String, BigDecimal> resistorValues = new LinkedHashMap<>();
        public List<String> availableAsks = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FlowchartNodeSpec {
        public String id;
        public String kind; // START | END | PROCESS | DECISION | IO
        public String text;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FlowchartEdgeSpec {
        public String from;
        public String to;
        public String label = "";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FlowchartSpec {
        public String id;
        public String title;
        public int difficulty = 1;
        public boolean fromBuiltInLibrary = false;
        public List<String> topicKeywords = new ArrayList<>();
        public String traceSampleInput;
        public String traceExpectedOutput;
        public List<FlowchartNodeSpec> nodes = new ArrayList<>();
        public List<FlowchartEdgeSpec> edges = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TreeNodeData {
        public int key;
        public TreeNodeData left;
        public TreeNodeData right;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TreeSpec {
        public String kind; // BST | BINARY_TREE
        public List<Integer> keys = new ArrayList<>();
        public List<Integer> levelOrderArray = new ArrayList<>();
        public TreeNodeData root;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DiagramSpec {
        public DiagramType type;
        public String templateId;
        public String title;
        public int difficulty = 1;
        public long seed;
        public String signature;
        public boolean fromBuiltInLibrary;
        public CircuitSpec circuitSpec;
        public FlowchartSpec flowchartSpec;
        public TreeSpec treeSpec;
        public List<String> suggestedAsks = new ArrayList<>();
    }

    public static class Pt {
        public double x;
        public double y;

        public Pt() {}
        public Pt(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }

    public static class LayoutNode {
        public String id;
        public NodeKind kind;
        public double x;
        public double y;
        public double width;
        public double height;
        public String label = "";
        public String groupId;
        public String valueText; // optional e.g. "+/-" or voltage inside group
    }

    public static class LayoutEdge {
        public String id;
        public String sourceId;
        public String targetId;
        public List<Pt> points = new ArrayList<>();
        public String label = "";
        public double labelX;
        public double labelY;
        public boolean arrow;
        public String styleHint = "wire"; // wire | flow | tree
    }

    public static class DiagramLayout {
        public double canvasWidth = 640;
        public double canvasHeight = 360;
        public List<LayoutNode> nodes = new ArrayList<>();
        public List<LayoutEdge> edges = new ArrayList<>();
    }

    public static class DiagramFacts {
        public List<String> labels = new ArrayList<>();
        public List<FactValueItem> values = new ArrayList<>();
        public String structure = "";
        public List<String> numberedSteps = new ArrayList<>();

        public FigureFactsDto toFigureFactsDto() {
            FigureFactsDto dto = new FigureFactsDto();
            dto.labels = new ArrayList<>(labels);
            dto.values = new ArrayList<>(values);
            dto.structure = structure;
            return dto;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ResistorSolution {
        public String label;
        public BigDecimal resistanceOhm;
        public BigDecimal currentA;
        public BigDecimal voltageV;
        public BigDecimal powerW;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DiagramComputed {
        // Circuit
        public BigDecimal equivalentResistanceOhm;
        public BigDecimal totalCurrentA;
        public BigDecimal totalPowerW;
        public List<ResistorSolution> resistorSolutions = new ArrayList<>();

        // Flowchart trace (populated only for built-in library flowcharts)
        public String traceInput;
        public String traceOutput;

        // Tree
        public List<Integer> inorder = new ArrayList<>();
        public List<Integer> preorder = new ArrayList<>();
        public List<Integer> postorder = new ArrayList<>();
        public List<Integer> levelOrder = new ArrayList<>();
        public int height;
        public int leafCount;
        public Integer searchKey;
        public List<Integer> searchPath = new ArrayList<>();
        public Integer insertKey;
        public String insertDescription;
        public Integer deleteKey;
        public String deleteDescription;

        public Map<String, Object> answerKeySummary = new LinkedHashMap<>();
    }

    public static class AnswerSchemeEntry {
        public String point;
        public int marks;

        public AnswerSchemeEntry() {}
        public AnswerSchemeEntry(String point, int marks) {
            this.point = point;
            this.marks = marks;
        }
    }

    public static class SlotQuestionDraft {
        public SlotContent content;
        public String answerText;
        public List<AnswerSchemeEntry> answerScheme = new ArrayList<>();
    }

    public static class GeneratedDiagramBundle {
        public DiagramSpec spec;
        public DiagramLayout layout;
        public DiagramFacts facts;
        public DiagramComputed computed;
        public String drawioXml;
        public String svg;
        public SlotQuestionDraft questionDraft;
        public List<String> warnings = new ArrayList<>();
    }
}
