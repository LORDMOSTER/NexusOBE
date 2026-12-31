package com.nandhatech.nexusobe.diagram;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.config.DiagramProperties;
import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SlotContent;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SubpartItem;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.FactValueItem;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService;
import com.nandhatech.nexusobe.service.NemotronService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Generates Flowchart specs via NemotronService (JSON-only, no coordinates) with strict structural
 * validation and automatic fallback to built-in classic flowcharts (`flowchart-library.json`),
 * followed by deterministic longest-path layered top-to-bottom Java layout.
 */
@Component
public class FlowchartDiagramGenerator implements DiagramGenerator {

    private static final Logger logger = LoggerFactory.getLogger(FlowchartDiagramGenerator.class);
    private static final Set<String> VALID_KINDS = Set.of("START", "END", "PROCESS", "DECISION", "IO");

    private final DiagramProperties props;
    private final NemotronService nemotronService;
    private final ExamSlotValidatorService validatorService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private List<FlowchartSpec> library = Collections.emptyList();

    @Autowired
    public FlowchartDiagramGenerator(@Autowired(required = false) DiagramProperties props,
                                     @Autowired(required = false) NemotronService nemotronService,
                                     @Autowired(required = false) ExamSlotValidatorService validatorService) {
        this.props = props != null ? props : new DiagramProperties();
        this.nemotronService = nemotronService;
        this.validatorService = validatorService;
    }

    @PostConstruct
    public void loadLibrary() {
        try (InputStream is = new ClassPathResource("flowchart-library.json").getInputStream()) {
            library = objectMapper.readValue(is, new TypeReference<List<FlowchartSpec>>() {});
            for (FlowchartSpec s : library) s.fromBuiltInLibrary = true;
            logger.info("Loaded {} built-in flowchart templates.", library.size());
        } catch (Exception e) {
            logger.error("Failed to load flowchart-library.json", e);
            library = Collections.emptyList();
        }
    }

    public List<FlowchartSpec> getLibrary() {
        if (library.isEmpty()) loadLibrary();
        return library;
    }

    @Override
    public DiagramType type() {
        return DiagramType.FLOWCHART;
    }

    @Override
    public DiagramSpec buildSpec(DiagramRequest req) {
        long seed = (req != null && req.seed != null) ? req.seed : System.currentTimeMillis();
        String topic = (req != null && req.topicHint != null && !req.topicHint.isBlank())
                ? req.topicHint.trim()
                : "Algorithm Logic";

        FlowchartSpec chosen = null;

        // If faculty explicitly asked for a specific built-in library templateId, return it directly
        if (req != null && req.templateId != null && !req.templateId.isBlank()) {
            for (FlowchartSpec lib : getLibrary()) {
                if (req.templateId.trim().equalsIgnoreCase(lib.id)) {
                    chosen = copyFlowchart(lib);
                    break;
                }
            }
        }

        // Try AI generation when topic is custom and no exact library ID requested
        if (chosen == null && nemotronService != null) {
            chosen = tryAiFlowchartSpec(topic);
        }

        // Deterministic fallback to built-in library
        if (chosen == null) {
            chosen = pickFromLibrary(topic, seed, req != null ? req.difficulty : null);
        }

        DiagramSpec spec = new DiagramSpec();
        spec.type = DiagramType.FLOWCHART;
        spec.templateId = chosen.id != null ? chosen.id : "custom-flowchart";
        spec.title = chosen.title != null && !chosen.title.isBlank() ? chosen.title : ("Flowchart: " + topic);
        spec.difficulty = chosen.difficulty;
        spec.seed = seed;
        spec.fromBuiltInLibrary = chosen.fromBuiltInLibrary;
        spec.flowchartSpec = chosen;
        spec.signature = buildSignature(chosen);
        spec.suggestedAsks = chosen.fromBuiltInLibrary
                ? List.of("WRITE_ALGORITHM", "TRACE_FLOWCHART", "EXPLAIN_BRANCHES")
                : List.of("WRITE_ALGORITHM", "EXPLAIN_BRANCHES");
        return spec;
    }

    private FlowchartSpec tryAiFlowchartSpec(String topic) {
        int maxRetries = props.getMaxFlowchartAiRetries();
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "title", Map.of("type", "string"),
                        "nodes", Map.of(
                                "type", "array",
                                "items", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "id", Map.of("type", "string"),
                                                "kind", Map.of("type", "string", "enum", List.of("START", "END", "PROCESS", "DECISION", "IO")),
                                                "text", Map.of("type", "string")
                                        ),
                                        "required", List.of("id", "kind", "text")
                                )
                        ),
                        "edges", Map.of(
                                "type", "array",
                                "items", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "from", Map.of("type", "string"),
                                                "to", Map.of("type", "string"),
                                                "label", Map.of("type", "string")
                                        ),
                                        "required", List.of("from", "to", "label")
                                )
                        )
                ),
                "required", List.of("title", "nodes", "edges")
        );

        String sys = "Return ONLY flowchart JSON with nodes (START, END, PROCESS, DECISION, IO) and edges. "
                + "No coordinates. Rules: maximum " + props.getMaxFlowchartNodes() + " nodes; "
                + "exactly one START and at least one END; each node text <= 6 words and <= 24 characters; "
                + "every DECISION node must have exactly 2 outgoing edges labelled 'Yes' and 'No'; every node must reach END.";

        String lastErr = "";
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                String usr = "Draw a flowchart for: " + topic
                        + (lastErr.isBlank() ? "" : ("\nFix these structure errors: " + lastErr));
                String raw = nemotronService.generateStructuredJson(sys, usr, schema, null, 0.2, 600);
                if (raw == null || raw.isBlank()) continue;
                int s = raw.indexOf('{');
                int e = raw.lastIndexOf('}');
                if (s == -1 || e <= s) continue;

                JsonNode root = objectMapper.readTree(raw.substring(s, e + 1));
                FlowchartSpec cand = new FlowchartSpec();
                cand.id = "ai-" + Math.abs(topic.hashCode());
                cand.title = root.path("title").asText(topic).trim();
                cand.difficulty = 2;
                cand.fromBuiltInLibrary = false;
                if (root.has("nodes") && root.get("nodes").isArray()) {
                    for (JsonNode n : root.get("nodes")) {
                        FlowchartNodeSpec ns = new FlowchartNodeSpec();
                        ns.id = n.path("id").asText("").trim();
                        ns.kind = n.path("kind").asText("PROCESS").trim().toUpperCase(Locale.ROOT);
                        ns.text = n.path("text").asText("").trim();
                        cand.nodes.add(ns);
                    }
                }
                if (root.has("edges") && root.get("edges").isArray()) {
                    for (JsonNode ed : root.get("edges")) {
                        FlowchartEdgeSpec es = new FlowchartEdgeSpec();
                        es.from = ed.path("from").asText("").trim();
                        es.to = ed.path("to").asText("").trim();
                        es.label = ed.path("label").asText("").trim();
                        cand.edges.add(es);
                    }
                }

                List<String> errs = validateFlowchartSpec(cand);
                if (errs.isEmpty()) {
                    return cand;
                }
                lastErr = String.join("; ", errs);
            } catch (Exception ex) {
                lastErr = ex.getMessage();
            }
        }
        return null;
    }

    private List<String> validateFlowchartSpec(FlowchartSpec spec) {
        List<String> errs = new ArrayList<>();
        if (spec == null || spec.nodes == null || spec.nodes.isEmpty()) {
            errs.add("Flowchart has no nodes.");
            return errs;
        }
        if (spec.nodes.size() > props.getMaxFlowchartNodes()) {
            errs.add("Node count exceeds " + props.getMaxFlowchartNodes() + ".");
        }

        Map<String, FlowchartNodeSpec> nodeMap = new LinkedHashMap<>();
        String startId = null;
        int startCount = 0;
        Set<String> endIds = new HashSet<>();

        for (FlowchartNodeSpec n : spec.nodes) {
            if (n.id == null || n.id.isBlank()) {
                errs.add("Node missing id.");
                continue;
            }
            if (nodeMap.containsKey(n.id)) {
                errs.add("Duplicate node id: " + n.id);
            }
            nodeMap.put(n.id, n);
            if (!VALID_KINDS.contains(n.kind)) {
                errs.add("Invalid node kind: " + n.kind);
            }
            if ("START".equals(n.kind)) {
                startCount++;
                startId = n.id;
            } else if ("END".equals(n.kind)) {
                endIds.add(n.id);
            }
            if (n.text == null || n.text.isBlank()) {
                errs.add("Node " + n.id + " text cannot be empty.");
            } else {
                int words = n.text.trim().split("\\s+").length;
                if (words > 8) errs.add("Node " + n.id + " exceeds 8 words.");
                if (wrapLines(n.text, props.getMaxLabelLength()).stream().anyMatch(l -> l.length() > props.getMaxLabelLength())) {
                    errs.add("Node " + n.id + " line exceeds " + props.getMaxLabelLength() + " chars.");
                }
            }
        }

        if (startCount != 1) errs.add("Flowchart must have exactly 1 START node.");
        if (endIds.isEmpty()) errs.add("Flowchart must have at least 1 END node.");

        Map<String, List<FlowchartEdgeSpec>> outAdj = new LinkedHashMap<>();
        Map<String, List<String>> revAdj = new LinkedHashMap<>();
        for (FlowchartEdgeSpec e : spec.edges) {
            if (!nodeMap.containsKey(e.from) || !nodeMap.containsKey(e.to)) {
                errs.add("Edge references unknown node: " + e.from + " -> " + e.to);
                continue;
            }
            outAdj.computeIfAbsent(e.from, k -> new ArrayList<>()).add(e);
            revAdj.computeIfAbsent(e.to, k -> new ArrayList<>()).add(e.from);
        }

        for (FlowchartNodeSpec n : spec.nodes) {
            if ("DECISION".equals(n.kind)) {
                List<FlowchartEdgeSpec> outs = outAdj.getOrDefault(n.id, Collections.emptyList());
                if (outs.size() != 2) {
                    errs.add("DECISION node " + n.id + " must have exactly 2 outgoing edges.");
                } else {
                    Set<String> lbls = new HashSet<>();
                    for (FlowchartEdgeSpec e : outs) {
                        String norm = e.label == null ? "" : e.label.trim().toLowerCase(Locale.ROOT);
                        if ("yes".equals(norm) || "true".equals(norm)) e.label = "Yes";
                        else if ("no".equals(norm) || "false".equals(norm)) e.label = "No";
                        lbls.add(e.label);
                    }
                    if (!lbls.containsAll(List.of("Yes", "No"))) {
                        errs.add("DECISION node " + n.id + " must label branches Yes and No.");
                    }
                }
            }
        }

        if (startId != null) {
            Set<String> reachable = new HashSet<>();
            Deque<String> q = new ArrayDeque<>();
            q.add(startId);
            reachable.add(startId);
            while (!q.isEmpty()) {
                String cur = q.poll();
                for (FlowchartEdgeSpec e : outAdj.getOrDefault(cur, Collections.emptyList())) {
                    if (reachable.add(e.to)) q.add(e.to);
                }
            }
            if (reachable.size() != nodeMap.size()) {
                errs.add("Not all nodes are reachable from START.");
            }
        }

        if (!endIds.isEmpty()) {
            Set<String> canReachEnd = new HashSet<>(endIds);
            Deque<String> q = new ArrayDeque<>(endIds);
            while (!q.isEmpty()) {
                String cur = q.poll();
                for (String prev : revAdj.getOrDefault(cur, Collections.emptyList())) {
                    if (canReachEnd.add(prev)) q.add(prev);
                }
            }
            if (canReachEnd.size() != nodeMap.size()) {
                errs.add("Some nodes cannot reach an END node.");
            }
        }

        return errs;
    }

    private FlowchartSpec pickFromLibrary(String topic, long seed, Integer difficulty) {
        List<FlowchartSpec> all = getLibrary();
        String lower = topic.toLowerCase(Locale.ROOT);
        FlowchartSpec bestMatch = null;
        int bestScore = 0;
        for (FlowchartSpec s : all) {
            int score = 0;
            if (s.topicKeywords != null) {
                for (String kw : s.topicKeywords) {
                    if (lower.contains(kw.toLowerCase(Locale.ROOT))) score += 2;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestMatch = s;
            }
        }
        if (bestMatch != null) return copyFlowchart(bestMatch);

        List<FlowchartSpec> filtered = (difficulty != null)
                ? all.stream().filter(s -> s.difficulty == difficulty).toList()
                : all;
        if (filtered.isEmpty()) filtered = all;
        return copyFlowchart(filtered.get(Math.floorMod(seed, filtered.size())));
    }

    private FlowchartSpec copyFlowchart(FlowchartSpec src) {
        try {
            return objectMapper.readValue(objectMapper.writeValueAsString(src), FlowchartSpec.class);
        } catch (Exception e) {
            return src;
        }
    }

    // ── Layered Top-to-Bottom Flowchart Layout ───────────────────────────────

    @Override
    public DiagramLayout buildLayout(DiagramSpec spec) {
        FlowchartSpec fs = spec.flowchartSpec;
        Map<String, FlowchartNodeSpec> nodeMap = new LinkedHashMap<>();
        String startId = null;
        for (FlowchartNodeSpec n : fs.nodes) {
            nodeMap.put(n.id, n);
            if ("START".equals(n.kind) && startId == null) startId = n.id;
        }
        if (startId == null) startId = fs.nodes.get(0).id;

        Map<String, List<FlowchartEdgeSpec>> outAdj = new LinkedHashMap<>();
        for (FlowchartEdgeSpec e : fs.edges) {
            outAdj.computeIfAbsent(e.from, k -> new ArrayList<>()).add(e);
        }

        // 1. Identify back-edges via DFS so forward layering is acyclic
        Set<FlowchartEdgeSpec> backEdges = new HashSet<>();
        dfsClassifyEdges(startId, outAdj, new HashSet<>(), new HashSet<>(), backEdges);

        // 2. Longest-path layering on DAG
        Map<String, Integer> layer = new LinkedHashMap<>();
        for (FlowchartNodeSpec n : fs.nodes) layer.put(n.id, 0);
        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 40) {
            changed = false;
            for (FlowchartEdgeSpec e : fs.edges) {
                if (backEdges.contains(e)) continue;
                int cand = layer.getOrDefault(e.from, 0) + 1;
                if (cand > layer.getOrDefault(e.to, 0)) {
                    layer.put(e.to, cand);
                    changed = true;
                }
            }
        }

        // Group nodes by layer; orient DECISION children (Yes left/center, No right)
        int maxLayer = layer.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<List<FlowchartNodeSpec>> layers = new ArrayList<>();
        for (int i = 0; i <= maxLayer; i++) layers.add(new ArrayList<>());
        for (FlowchartNodeSpec n : fs.nodes) {
            layers.get(layer.getOrDefault(n.id, 0)).add(n);
        }

        // Build LayoutNodes per layer centered around canvas center
        DiagramLayout layout = new DiagramLayout();
        Map<String, LayoutNode> placed = new LinkedHashMap<>();
        double hGap = 36.0;
        double vGap = 28.0;
        double curY = props.getCanvasMargin() + 6.0;
        double maxRowW = 0;

        List<double[]> rowWidths = new ArrayList<>();
        for (List<FlowchartNodeSpec> row : layers) {
            double rowW = 0;
            double rowH = 0;
            for (int i = 0; i < row.size(); i++) {
                double[] dim = computeNodeDimensions(row.get(i));
                rowW += dim[0] + (i > 0 ? hGap : 0);
                rowH = Math.max(rowH, dim[1]);
            }
            maxRowW = Math.max(maxRowW, rowW);
            rowWidths.add(new double[]{rowW, rowH});
        }

        double centerOriginX = props.getCanvasMargin() + (Math.max(360.0, maxRowW) / 2.0);
        for (int lIdx = 0; lIdx < layers.size(); lIdx++) {
            List<FlowchartNodeSpec> row = layers.get(lIdx);
            double rowW = rowWidths.get(lIdx)[0];
            double rowH = rowWidths.get(lIdx)[1];
            double curX = centerOriginX - (rowW / 2.0);

            for (FlowchartNodeSpec n : row) {
                double[] dim = computeNodeDimensions(n);
                LayoutNode ln = new LayoutNode();
                ln.id = n.id;
                ln.kind = NodeKind.valueOf(n.kind);
                ln.width = dim[0];
                ln.height = dim[1];
                ln.x = curX;
                ln.y = curY + (rowH - ln.height) / 2.0;
                ln.label = String.join("\n", wrapLines(n.text, props.getMaxLabelLength()));
                layout.nodes.add(ln);
                placed.put(n.id, ln);
                curX += ln.width + hGap;
            }
            curY += rowH + vGap;
        }

        // Route edges cleanly (loop back-edges along dedicated right lane outside boxes)
        double maxShapeRight = layout.nodes.stream().mapToDouble(n -> n.x + n.width).max().orElse(400.0);
        double rightLoopLaneX = maxShapeRight + 34.0;
        int eSeq = 0;
        int backLaneIdx = 0;

        for (FlowchartEdgeSpec e : fs.edges) {
            LayoutNode from = placed.get(e.from);
            LayoutNode to = placed.get(e.to);
            if (from == null || to == null) continue;

            LayoutEdge le = new LayoutEdge();
            le.id = "edge_" + (++eSeq);
            le.sourceId = from.id;
            le.targetId = to.id;
            le.label = e.label != null ? e.label : "";
            le.arrow = true;
            le.styleHint = "flow";

            if (backEdges.contains(e)) {
                double laneX = rightLoopLaneX + (backLaneIdx++ * 22.0);
                Pt start = new Pt(from.x + from.width, from.y + from.height / 2.0);
                Pt p2 = new Pt(laneX, start.y);
                Pt p3 = new Pt(laneX, to.y + to.height / 2.0);
                Pt end = new Pt(to.x + to.width, to.y + to.height / 2.0);
                le.points.addAll(List.of(start, p2, p3, end));
                le.labelX = (start.x + laneX) / 2.0;
                le.labelY = start.y - 6.0;
            } else if ("DECISION".equals(nodeMap.get(e.from).kind)) {
                boolean goSide = ("No".equalsIgnoreCase(e.label) && Math.abs((from.x + from.width / 2.0) - (to.x + to.width / 2.0)) > 12)
                        || (to.x > from.x + from.width * 0.55)
                        || (to.x + to.width < from.x + from.width * 0.45);
                if (goSide && Math.abs((to.x + to.width / 2.0) - (from.x + from.width / 2.0)) > 20) {
                    boolean rightSide = (to.x + to.width / 2.0) > (from.x + from.width / 2.0);
                    Pt start = new Pt(rightSide ? (from.x + from.width) : from.x, from.y + from.height / 2.0);
                    double midX = to.x + to.width / 2.0;
                    Pt corner = new Pt(midX, start.y);
                    Pt end = new Pt(midX, to.y);
                    le.points.addAll(List.of(start, corner, end));
                    le.labelX = rightSide ? start.x + 18.0 : start.x - 18.0;
                    le.labelY = start.y - 6.0;
                } else {
                    routeOrthogonalDown(from, to, le);
                }
            } else {
                routeOrthogonalDown(from, to, le);
            }
            layout.edges.add(le);
        }

        double maxX = layout.nodes.stream().mapToDouble(n -> n.x + n.width).max().orElse(400.0);
        for (LayoutEdge le : layout.edges) {
            for (Pt p : le.points) maxX = Math.max(maxX, p.x);
        }
        double rawW = maxX + props.getCanvasMargin() + 10.0;
        double rawH = curY - vGap + props.getCanvasMargin() + 6.0;
        fitWithinCanvas(layout, rawW, rawH);
        return layout;
    }

    private void routeOrthogonalDown(LayoutNode from, LayoutNode to, LayoutEdge le) {
        double sx = from.x + from.width / 2.0;
        double sy = from.y + from.height;
        double tx = to.x + to.width / 2.0;
        double ty = to.y;
        if (Math.abs(sx - tx) < 3.0) {
            le.points.addAll(List.of(new Pt(sx, sy), new Pt(tx, ty)));
        } else {
            double midY = sy + Math.min(14.0, Math.max(6.0, (ty - sy) / 2.0));
            le.points.addAll(List.of(new Pt(sx, sy), new Pt(sx, midY), new Pt(tx, midY), new Pt(tx, ty)));
        }
        le.labelX = sx + (le.label.isBlank() ? 0 : 16.0);
        le.labelY = sy + 13.0;
    }

    private void dfsClassifyEdges(String nodeId,
                                  Map<String, List<FlowchartEdgeSpec>> outAdj,
                                  Set<String> visited,
                                  Set<String> onStack,
                                  Set<FlowchartEdgeSpec> backEdges) {
        visited.add(nodeId);
        onStack.add(nodeId);
        for (FlowchartEdgeSpec e : outAdj.getOrDefault(nodeId, Collections.emptyList())) {
            if (onStack.contains(e.to)) {
                backEdges.add(e);
            } else if (!visited.contains(e.to)) {
                dfsClassifyEdges(e.to, outAdj, visited, onStack, backEdges);
            }
        }
        onStack.remove(nodeId);
    }

    private double[] computeNodeDimensions(FlowchartNodeSpec n) {
        List<String> lines = wrapLines(n.text, props.getMaxLabelLength());
        int maxLen = lines.stream().mapToInt(String::length).max().orElse(6);
        if ("DECISION".equals(n.kind)) {
            double w = Math.max(130.0, maxLen * 9.0 + 48.0);
            double h = Math.max(64.0, lines.size() * 18.0 + 34.0);
            return new double[]{w, h};
        }
        if ("START".equals(n.kind) || "END".equals(n.kind)) {
            return new double[]{Math.max(96.0, maxLen * 8.5 + 32.0), 38.0};
        }
        if ("IO".equals(n.kind)) {
            return new double[]{Math.max(126.0, maxLen * 8.5 + 42.0), Math.max(40.0, lines.size() * 18.0 + 18.0)};
        }
        return new double[]{Math.max(124.0, maxLen * 8.5 + 26.0), Math.max(40.0, lines.size() * 18.0 + 18.0)};
    }

    private List<String> wrapLines(String text, int maxLen) {
        if (text == null || text.isBlank()) return List.of("");
        String clean = text.trim().replaceAll("\\s+", " ");
        if (clean.length() <= maxLen) return List.of(clean);
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : clean.split(" ")) {
            if (cur.length() == 0) {
                cur.append(w.length() > maxLen ? w.substring(0, maxLen) : w);
            } else if (cur.length() + 1 + w.length() <= maxLen) {
                cur.append(' ').append(w);
            } else {
                out.add(cur.toString());
                cur = new StringBuilder(w.length() > maxLen ? w.substring(0, maxLen) : w);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private void fitWithinCanvas(DiagramLayout layout, double rawW, double rawH) {
        int m = props.getCanvasMargin();
        double availW = props.getCanvasMaxWidth() - (2.0 * m);
        double availH = props.getCanvasMaxHeight() - (2.0 * m);
        double scale = Math.min(1.0, Math.min(availW / Math.max(1.0, rawW - 2.0 * m), availH / Math.max(1.0, rawH - 2.0 * m)));
        for (LayoutNode n : layout.nodes) {
            n.x = m + (n.x - m) * scale;
            n.y = m + (n.y - m) * scale;
            n.width *= scale;
            n.height *= scale;
        }
        for (LayoutEdge e : layout.edges) {
            for (Pt p : e.points) {
                p.x = m + (p.x - m) * scale;
                p.y = m + (p.y - m) * scale;
            }
            e.labelX = m + (e.labelX - m) * scale;
            e.labelY = m + (e.labelY - m) * scale;
        }
        layout.canvasWidth = Math.min(props.getCanvasMaxWidth(), Math.max(360.0, (rawW - 2.0 * m) * scale + 2.0 * m));
        layout.canvasHeight = Math.min(props.getCanvasMaxHeight(), Math.max(240.0, (rawH - 2.0 * m) * scale + 2.0 * m));
    }

    @Override
    public DiagramFacts buildFacts(DiagramSpec spec) {
        DiagramFacts facts = new DiagramFacts();
        FlowchartSpec fs = spec.flowchartSpec;
        if (fs == null) return facts;

        int step = 1;
        for (FlowchartNodeSpec n : fs.nodes) {
            facts.labels.add(n.text);
            facts.numberedSteps.add((step++) + ". [" + n.kind + "] " + n.text);
        }
        for (FlowchartEdgeSpec e : fs.edges) {
            if (e.label != null && !e.label.isBlank()) {
                FactValueItem item = new FactValueItem();
                item.name = e.from + " -> " + e.to;
                item.value = e.label;
                item.unit = "branch";
                facts.values.add(item);
            }
        }
        facts.structure = "Flowchart for " + spec.title + ": " + String.join(" ", facts.numberedSteps);
        return facts;
    }

    @Override
    public DiagramComputed computeAnswers(DiagramSpec spec) {
        DiagramComputed c = new DiagramComputed();
        FlowchartSpec fs = spec.flowchartSpec;
        if (fs == null) return c;
        if (fs.fromBuiltInLibrary) {
            c.traceInput = fs.traceSampleInput;
            c.traceOutput = fs.traceExpectedOutput;
            c.answerKeySummary.put("traceInput", fs.traceSampleInput);
            c.answerKeySummary.put("traceOutput", fs.traceExpectedOutput);
        }
        c.answerKeySummary.put("steps", fs.nodes.size());
        return c;
    }

    @Override
    public SlotQuestionDraft buildQuestionDraft(DiagramSpec spec, DiagramComputed computed, DiagramRequest req) {
        SlotQuestionDraft draft = new SlotQuestionDraft();
        SlotContent sc = new SlotContent();
        String figRef = "Fig. " + (req != null && req.figureNumber > 0 ? req.figureNumber : 1);
        String kLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank())
                ? req.bloomLevel.trim().toUpperCase(Locale.ROOT) : "K3";
        int totalMarks = (req != null && req.marks > 0) ? req.marks : 13;
        List<Integer> subMarks = (req != null && req.subMarks != null) ? req.subMarks : Collections.emptyList();

        DiagramFacts facts = buildFacts(spec);
        boolean canTrace = spec.fromBuiltInLibrary && computed.traceInput != null && !computed.traceInput.isBlank();

        if ("K1".equals(kLevel) || "K2".equals(kLevel)) {
            String verb = "K1".equals(kLevel) ? "Identify" : "Explain";
            sc.stem = verb + " the control flow steps and decision branches shown in " + figRef + ".";
            draft.answerText = String.join("\n", facts.numberedSteps);
            draft.answerScheme.add(new AnswerSchemeEntry("Explain step sequence and decision conditions", totalMarks));
        } else if (subMarks.size() >= 2 && canTrace) {
            sc.stem = "";
            SubpartItem s1 = new SubpartItem();
            s1.marks = subMarks.get(0);
            s1.text = "Construct the step-by-step algorithm corresponding to the flowchart shown in " + figRef + ".";
            SubpartItem s2 = new SubpartItem();
            s2.marks = subMarks.get(1);
            s2.text = "Trace the flowchart shown in " + figRef + " for input " + computed.traceInput + ".";
            sc.subparts.add(s1);
            sc.subparts.add(s2);

            draft.answerText = "Algorithm:\n" + String.join("\n", facts.numberedSteps)
                    + "\nTrace (" + computed.traceInput + "): " + computed.traceOutput;
            draft.answerScheme.add(new AnswerSchemeEntry("Complete numbered algorithm matching flowchart", s1.marks));
            draft.answerScheme.add(new AnswerSchemeEntry("Step-by-step trace yielding: " + computed.traceOutput, s2.marks));
        } else if (canTrace && totalMarks >= 8) {
            String verb = pickVerb(kLevel, "Trace");
            sc.stem = verb + " the flowchart shown in " + figRef + " for input " + computed.traceInput + " and write the equivalent algorithm.";
            draft.answerText = "Trace: " + computed.traceOutput + "\nSteps: " + String.join("; ", facts.numberedSteps);
            int half = Math.max(1, totalMarks / 2);
            draft.answerScheme.add(new AnswerSchemeEntry("Algorithm steps from flowchart", half));
            draft.answerScheme.add(new AnswerSchemeEntry("Execution trace: " + computed.traceOutput, totalMarks - half));
        } else {
            // Non-library AI flowchart: do not fabricate trace answers
            String verb = pickVerb(kLevel, "Develop");
            sc.stem = verb + " the complete pseudocode or program logic for the flowchart shown in " + figRef + ".";
            draft.answerText = String.join("\n", facts.numberedSteps);
            draft.answerScheme.add(new AnswerSchemeEntry("Control flow logic and branch translation", totalMarks));
        }

        draft.content = sc;
        return draft;
    }

    private String pickVerb(String kLevel, String preferred) {
        if (validatorService == null) return preferred;
        List<String> permitted = validatorService.getPermittedVerbs(kLevel);
        if (permitted.contains(preferred.toLowerCase(Locale.ROOT))) return preferred;
        return permitted.isEmpty() ? preferred : Character.toUpperCase(permitted.get(0).charAt(0)) + permitted.get(0).substring(1);
    }

    private String buildSignature(FlowchartSpec fs) {
        StringBuilder sb = new StringBuilder();
        for (FlowchartNodeSpec n : fs.nodes) {
            sb.append(n.kind).append(':').append(n.text).append(';');
        }
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6; i++) hex.append(String.format("%02x", dig[i]));
            return "FLOWCHART|" + (fs.id != null ? fs.id : "custom") + "|" + fs.nodes.size() + "|" + hex;
        } catch (Exception e) {
            return "FLOWCHART|" + (fs.id != null ? fs.id : "custom") + "|" + fs.nodes.size();
        }
    }
}
