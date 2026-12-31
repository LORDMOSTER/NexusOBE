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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic series-parallel DC resistor circuit generator:
 * picks clean values (Req <= 1 decimal, 0.1A <= Itotal <= 10A), computes exact answers
 * using BigDecimal, and computes non-overlapping series-parallel coordinates + wires.
 */
@Component
public class CircuitDiagramGenerator implements DiagramGenerator {

    private static final Logger logger = LoggerFactory.getLogger(CircuitDiagramGenerator.class);
    private static final MathContext MC = MathContext.DECIMAL64;
    private static final Pattern NUMBER_OR_LABEL = Pattern.compile("(?i)\\b(?:R\\d+|Fig\\.\\s*\\d+|\\d+(?:\\.\\d+)?)\\b");

    private final DiagramProperties props;
    private final ExamSlotValidatorService validatorService;
    private final NemotronService nemotronService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private List<CircuitTemplate> templates = Collections.emptyList();

    @Value("${nexus.eg.use-ai-wording:true}")
    private boolean useAiWording = true;

    @Autowired
    public CircuitDiagramGenerator(@Autowired(required = false) DiagramProperties props,
                                   @Autowired(required = false) ExamSlotValidatorService validatorService,
                                   @Autowired(required = false) NemotronService nemotronService) {
        this.props = props != null ? props : new DiagramProperties();
        this.validatorService = validatorService;
        this.nemotronService = nemotronService;
    }

    @PostConstruct
    public void loadTemplates() {
        try (InputStream is = new ClassPathResource("circuit-templates.json").getInputStream()) {
            templates = objectMapper.readValue(is, new TypeReference<List<CircuitTemplate>>() {});
            logger.info("Loaded {} circuit diagram templates.", templates.size());
        } catch (Exception e) {
            logger.error("Failed to load circuit-templates.json", e);
            templates = Collections.emptyList();
        }
    }

    public List<CircuitTemplate> getTemplates() {
        if (templates.isEmpty()) loadTemplates();
        return templates;
    }

    @Override
    public DiagramType type() {
        return DiagramType.CIRCUIT;
    }

    @Override
    public DiagramSpec buildSpec(DiagramRequest req) {
        List<CircuitTemplate> pool = filterTemplates(req);
        if (pool.isEmpty()) {
            throw new IllegalStateException("No circuit templates available in circuit-templates.json.");
        }

        long baseSeed = (req != null && req.seed != null) ? req.seed : System.currentTimeMillis();
        Random masterRng = new Random(baseSeed);
        int startIdx = masterRng.nextInt(pool.size());
        int maxTries = props.getMaxCircuitTries();

        for (int tOffset = 0; tOffset < pool.size(); tOffset++) {
            CircuitTemplate tpl = pool.get((startIdx + tOffset) % pool.size());
            for (int attempt = 0; attempt < maxTries; attempt++) {
                long attemptSeed = baseSeed + (tOffset * 1000L) + attempt;
                Random rng = new Random(attemptSeed);
                CircuitSpec candidate = sampleCandidate(tpl, rng);
                if (candidate == null) continue;

                String sig = buildSignature(candidate);
                if (req != null && req.avoidSignatures != null && req.avoidSignatures.contains(sig)) {
                    continue;
                }

                DiagramSpec spec = new DiagramSpec();
                spec.type = DiagramType.CIRCUIT;
                spec.templateId = tpl.id;
                spec.title = tpl.title;
                spec.difficulty = tpl.difficulty;
                spec.seed = baseSeed;
                spec.signature = sig;
                spec.fromBuiltInLibrary = true;
                spec.circuitSpec = candidate;
                spec.suggestedAsks = tpl.asks != null ? new ArrayList<>(tpl.asks) : List.of("EQUIVALENT_RESISTANCE", "TOTAL_CURRENT");
                return spec;
            }
        }

        // Cooldown fallback if avoidSignatures blocked all tries
        CircuitTemplate fallbackTpl = pool.get(startIdx);
        CircuitSpec fallbackSpec = sampleCandidate(fallbackTpl, new Random(baseSeed + 77777L));
        if (fallbackSpec == null) {
            fallbackSpec = deterministicFallbackCandidate(fallbackTpl);
        }
        DiagramSpec spec = new DiagramSpec();
        spec.type = DiagramType.CIRCUIT;
        spec.templateId = fallbackTpl.id;
        spec.title = fallbackTpl.title;
        spec.difficulty = fallbackTpl.difficulty;
        spec.seed = baseSeed;
        spec.signature = buildSignature(fallbackSpec);
        spec.fromBuiltInLibrary = true;
        spec.circuitSpec = fallbackSpec;
        spec.suggestedAsks = fallbackTpl.asks != null ? new ArrayList<>(fallbackTpl.asks) : List.of("EQUIVALENT_RESISTANCE", "TOTAL_CURRENT");
        return spec;
    }

    private List<CircuitTemplate> filterTemplates(DiagramRequest req) {
        List<CircuitTemplate> all = getTemplates();
        if (req == null) return all;
        if (req.templateId != null && !req.templateId.isBlank()) {
            List<CircuitTemplate> exact = all.stream()
                    .filter(t -> req.templateId.trim().equalsIgnoreCase(t.id))
                    .toList();
            if (!exact.isEmpty()) return exact;
        }
        if (req.difficulty != null && req.difficulty >= 1 && req.difficulty <= 3) {
            int d = req.difficulty;
            List<CircuitTemplate> byDiff = all.stream().filter(t -> t.difficulty == d).toList();
            if (!byDiff.isEmpty()) return byDiff;
        }
        return all;
    }

    private CircuitSpec sampleCandidate(CircuitTemplate tpl, Random rng) {
        List<Integer> sources = (tpl.sourceOptions != null && !tpl.sourceOptions.isEmpty())
                ? tpl.sourceOptions : List.of(12, 20, 24);
        List<Integer> vals = (tpl.valueSets != null && !tpl.valueSets.isEmpty())
                ? tpl.valueSets : List.of(2, 3, 4, 6, 8, 10, 12);

        BigDecimal sourceV = BigDecimal.valueOf(sources.get(rng.nextInt(sources.size())));
        CircuitNode cloned = cloneAndAssign(tpl.topology, vals, tpl.allowEqualParallelPairs, new HashSet<>(), rng);
        if (cloned == null) return null;

        BigDecimal rEq = computeEquivalentResistance(cloned);
        if (rEq == null || rEq.compareTo(BigDecimal.ZERO) <= 0) return null;

        // Rule: Equivalent resistance has at most 1 decimal place
        BigDecimal scaledReq = rEq.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros();
        if (scaledReq.scale() > 1) return null;

        // Rule: Total current between 0.1 A and 10 A
        BigDecimal totalI = sourceV.divide(rEq, MC).setScale(4, RoundingMode.HALF_UP);
        if (totalI.compareTo(new BigDecimal("0.1")) < 0 || totalI.compareTo(new BigDecimal("10.0")) > 0) {
            return null;
        }

        CircuitSpec spec = new CircuitSpec();
        spec.templateId = tpl.id;
        spec.title = tpl.title;
        spec.sourceVoltageV = sourceV;
        spec.topology = cloned;
        spec.availableAsks = tpl.asks != null ? new ArrayList<>(tpl.asks) : Collections.emptyList();
        collectLeafValues(cloned, spec.resistorValues);
        return spec;
    }

    private CircuitSpec deterministicFallbackCandidate(CircuitTemplate tpl) {
        CircuitNode copy = cloneFixed(tpl.topology, BigDecimal.valueOf(6));
        CircuitSpec spec = new CircuitSpec();
        spec.templateId = tpl.id;
        spec.title = tpl.title;
        spec.sourceVoltageV = BigDecimal.valueOf(12);
        spec.topology = copy;
        spec.availableAsks = tpl.asks != null ? new ArrayList<>(tpl.asks) : Collections.emptyList();
        collectLeafValues(copy, spec.resistorValues);
        return spec;
    }

    private CircuitNode cloneFixed(CircuitNode src, BigDecimal val) {
        CircuitNode n = new CircuitNode();
        n.op = src.op;
        n.label = src.label;
        if ("LEAF".equalsIgnoreCase(src.op)) {
            n.resistanceOhm = val;
        } else if (src.children != null) {
            for (CircuitNode c : src.children) n.children.add(cloneFixed(c, val));
        }
        return n;
    }

    private CircuitNode cloneAndAssign(CircuitNode src,
                                       List<Integer> pool,
                                       boolean allowEqualParallelPairs,
                                       Set<Integer> usedGlobally,
                                       Random rng) {
        if (src == null) return null;
        CircuitNode copy = new CircuitNode();
        copy.op = src.op;
        copy.label = src.label;
        if ("LEAF".equalsIgnoreCase(src.op)) {
            int chosen = pickResistorValue(pool, usedGlobally, rng);
            if (chosen < 0) return null;
            copy.resistanceOhm = BigDecimal.valueOf(chosen);
            return copy;
        }

        boolean isParallelParent = "PARALLEL".equalsIgnoreCase(src.op);
        Set<Integer> parallelPicked = new HashSet<>();
        if (src.children != null) {
            for (int i = 0; i < src.children.size(); i++) {
                CircuitNode ch = src.children.get(i);
                if (isParallelParent && allowEqualParallelPairs && "LEAF".equalsIgnoreCase(ch.op) && i > 0 && rng.nextInt(3) == 0 && !parallelPicked.isEmpty()) {
                    Integer reuse = parallelPicked.iterator().next();
                    CircuitNode leafCopy = new CircuitNode();
                    leafCopy.op = "LEAF";
                    leafCopy.label = ch.label;
                    leafCopy.resistanceOhm = BigDecimal.valueOf(reuse);
                    copy.children.add(leafCopy);
                } else {
                    CircuitNode built = cloneAndAssign(ch, pool, allowEqualParallelPairs, usedGlobally, rng);
                    if (built == null) return null;
                    if ("LEAF".equalsIgnoreCase(built.op) && built.resistanceOhm != null) {
                        parallelPicked.add(built.resistanceOhm.intValue());
                    }
                    copy.children.add(built);
                }
            }
        }
        return copy;
    }

    private int pickResistorValue(List<Integer> pool, Set<Integer> usedGlobally, Random rng) {
        List<Integer> candidates = new ArrayList<>();
        for (Integer v : pool) {
            if (!usedGlobally.contains(v)) candidates.add(v);
        }
        if (candidates.isEmpty()) return -1;
        int picked = candidates.get(rng.nextInt(candidates.size()));
        usedGlobally.add(picked);
        return picked;
    }

    private void collectLeafValues(CircuitNode node, Map<String, BigDecimal> map) {
        if (node == null) return;
        if ("LEAF".equalsIgnoreCase(node.op)) {
            map.put(node.label, node.resistanceOhm);
            return;
        }
        for (CircuitNode c : node.children) collectLeafValues(c, map);
    }

    private BigDecimal computeEquivalentResistance(CircuitNode node) {
        if (node == null) return BigDecimal.ZERO;
        if ("LEAF".equalsIgnoreCase(node.op)) {
            return node.resistanceOhm;
        }
        if ("SERIES".equalsIgnoreCase(node.op)) {
            BigDecimal sum = BigDecimal.ZERO;
            for (CircuitNode c : node.children) {
                sum = sum.add(computeEquivalentResistance(c), MC);
            }
            return sum;
        }
        if ("PARALLEL".equalsIgnoreCase(node.op)) {
            BigDecimal invSum = BigDecimal.ZERO;
            for (CircuitNode c : node.children) {
                BigDecimal rc = computeEquivalentResistance(c);
                if (rc.compareTo(BigDecimal.ZERO) <= 0) return null;
                invSum = invSum.add(BigDecimal.ONE.divide(rc, MC), MC);
            }
            if (invSum.compareTo(BigDecimal.ZERO) <= 0) return null;
            return BigDecimal.ONE.divide(invSum, MC);
        }
        return BigDecimal.ZERO;
    }

    @Override
    public DiagramComputed computeAnswers(DiagramSpec spec) {
        DiagramComputed out = new DiagramComputed();
        if (spec == null || spec.circuitSpec == null) return out;
        CircuitSpec cs = spec.circuitSpec;

        BigDecimal rEq = computeEquivalentResistance(cs.topology);
        BigDecimal totalI = cs.sourceVoltageV.divide(rEq, MC);
        BigDecimal totalP = cs.sourceVoltageV.multiply(totalI, MC);

        out.equivalentResistanceOhm = rEq.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
        out.totalCurrentA = totalI.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
        out.totalPowerW = totalP.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();

        solveBranches(cs.topology, cs.sourceVoltageV, totalI, out.resistorSolutions);
        out.answerKeySummary.put("Req_ohm", out.equivalentResistanceOhm);
        out.answerKeySummary.put("I_total_A", out.totalCurrentA);
        out.answerKeySummary.put("P_total_W", out.totalPowerW);
        return out;
    }

    private void solveBranches(CircuitNode node, BigDecimal voltageAcross, BigDecimal currentInto, List<ResistorSolution> list) {
        if (node == null) return;
        if ("LEAF".equalsIgnoreCase(node.op)) {
            ResistorSolution rs = new ResistorSolution();
            rs.label = node.label;
            rs.resistanceOhm = node.resistanceOhm.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
            rs.currentA = currentInto.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
            rs.voltageV = currentInto.multiply(node.resistanceOhm, MC).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
            rs.powerW = rs.voltageV.multiply(currentInto, MC).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
            list.add(rs);
            return;
        }
        if ("SERIES".equalsIgnoreCase(node.op)) {
            for (CircuitNode c : node.children) {
                BigDecimal rc = computeEquivalentResistance(c);
                BigDecimal vc = currentInto.multiply(rc, MC);
                solveBranches(c, vc, currentInto, list);
            }
        } else if ("PARALLEL".equalsIgnoreCase(node.op)) {
            for (CircuitNode c : node.children) {
                BigDecimal rc = computeEquivalentResistance(c);
                BigDecimal ic = voltageAcross.divide(rc, MC);
                solveBranches(c, voltageAcross, ic, list);
            }
        }
    }

    @Override
    public DiagramFacts buildFacts(DiagramSpec spec) {
        DiagramFacts facts = new DiagramFacts();
        if (spec == null || spec.circuitSpec == null) return facts;
        CircuitSpec cs = spec.circuitSpec;

        facts.labels.add("V");
        FactValueItem srcItem = new FactValueItem();
        srcItem.name = "V";
        srcItem.value = fmtNum(cs.sourceVoltageV);
        srcItem.unit = "V";
        facts.values.add(srcItem);

        for (Map.Entry<String, BigDecimal> e : cs.resistorValues.entrySet()) {
            facts.labels.add(e.getKey());
            FactValueItem item = new FactValueItem();
            item.name = e.getKey();
            item.value = fmtNum(e.getValue());
            item.unit = "\u03A9";
            facts.values.add(item);
        }
        facts.structure = fmtNum(cs.sourceVoltageV) + " V DC source connected across: " + describeTopology(cs.topology) + ".";
        return facts;
    }

    private String describeTopology(CircuitNode node) {
        if (node == null) return "";
        if ("LEAF".equalsIgnoreCase(node.op)) {
            return node.label + " (" + fmtNum(node.resistanceOhm) + " \u03A9)";
        }
        String joiner = "SERIES".equalsIgnoreCase(node.op) ? " in series with " : " in parallel with ";
        List<String> parts = new ArrayList<>();
        for (CircuitNode ch : node.children) {
            String d = describeTopology(ch);
            if (!"LEAF".equalsIgnoreCase(ch.op)) d = "(" + d + ")";
            parts.add(d);
        }
        return String.join(joiner, parts);
    }

    // ── Recursive Series-Parallel Layout ─────────────────────────────────────

    private static class BoxMetric {
        double width;
        double height;
        double busY; // relative from top of block
    }

    @Override
    public DiagramLayout buildLayout(DiagramSpec spec) {
        CircuitSpec cs = spec.circuitSpec;
        BoxMetric netMetric = measureBlock(cs.topology);

        double leftMargin = props.getCanvasMargin() + 72.0; // space for source + "V = 12 V" label
        double topMargin = props.getCanvasMargin() + 14.0;
        double netX = leftMargin + 44.0;
        double netY = topMargin;
        double netBottom = netY + netMetric.height;
        double busY = netY + netMetric.busY;

        double sourceX = leftMargin - 21.0;
        double sourceW = 42.0;
        double sourceH = 42.0;
        double bottomReturnY = netBottom + 28.0;
        double sourceY = Math.max(busY + 12.0, (busY + bottomReturnY) / 2.0 - (sourceH / 2.0));
        if (sourceY + sourceH > bottomReturnY - 12.0) {
            bottomReturnY = sourceY + sourceH + 18.0;
        }

        DiagramLayout layout = new DiagramLayout();
        int[] seq = {0};

        // DC Source & grouped label
        LayoutNode srcNode = new LayoutNode();
        srcNode.id = "src_V";
        srcNode.kind = NodeKind.DC_SOURCE;
        srcNode.x = sourceX;
        srcNode.y = sourceY;
        srcNode.width = sourceW;
        srcNode.height = sourceH;
        srcNode.groupId = "src_V";
        layout.nodes.add(srcNode);

        LayoutNode srcLbl = new LayoutNode();
        srcLbl.id = "lbl_src_V";
        srcLbl.kind = NodeKind.LABEL;
        srcLbl.label = "V = " + fmtNum(cs.sourceVoltageV) + " V";
        srcLbl.width = Math.min(82.0, Math.max(54.0, srcLbl.label.length() * 8.5));
        srcLbl.height = 20.0;
        srcLbl.x = Math.max(props.getCanvasMargin(), sourceX - srcLbl.width - 6.0);
        srcLbl.y = sourceY + (sourceH - srcLbl.height) / 2.0;
        srcLbl.groupId = "src_V";
        layout.nodes.add(srcLbl);

        // Place network recursively
        placeBlock(cs.topology, netX, netY, netMetric, layout, seq);

        double srcCenterX = sourceX + sourceW / 2.0;
        double netRightX = netX + netMetric.width;
        double returnRightX = netRightX + 26.0;

        // Supply wire: source top -> busY -> network entry
        LayoutEdge topFeed = new LayoutEdge();
        topFeed.id = "wire_top_" + (++seq[0]);
        topFeed.points.addAll(List.of(
                new Pt(srcCenterX, sourceY),
                new Pt(srcCenterX, busY),
                new Pt(netX, busY)
        ));
        layout.edges.add(topFeed);

        // Return wire: network exit -> right vertical drop -> bottom rail -> source bottom
        LayoutEdge retWire = new LayoutEdge();
        retWire.id = "wire_ret_" + (++seq[0]);
        retWire.points.addAll(List.of(
                new Pt(netRightX, busY),
                new Pt(returnRightX, busY),
                new Pt(returnRightX, bottomReturnY),
                new Pt(srcCenterX, bottomReturnY),
                new Pt(srcCenterX, sourceY + sourceH)
        ));
        layout.edges.add(retWire);

        double rawW = returnRightX + props.getCanvasMargin() + 6.0;
        double rawH = bottomReturnY + props.getCanvasMargin() + 6.0;
        layout.canvasWidth = Math.min(props.getCanvasMaxWidth(), Math.max(360.0, rawW));
        layout.canvasHeight = Math.min(props.getCanvasMaxHeight(), Math.max(240.0, rawH));

        fitWithinCanvas(layout, rawW, rawH);
        return layout;
    }

    private BoxMetric measureBlock(CircuitNode node) {
        BoxMetric m = new BoxMetric();
        if ("LEAF".equalsIgnoreCase(node.op)) {
            m.width = 104.0;
            m.height = 56.0;
            m.busY = 38.0; // top 24px reserved cleanly for label "R1 = 12 Ω"
            return m;
        }
        if ("SERIES".equalsIgnoreCase(node.op)) {
            double hGap = 24.0;
            double totalW = 0;
            double maxAbove = 0;
            double maxBelow = 0;
            for (int i = 0; i < node.children.size(); i++) {
                BoxMetric cm = measureBlock(node.children.get(i));
                totalW += cm.width + (i > 0 ? hGap : 0);
                maxAbove = Math.max(maxAbove, cm.busY);
                maxBelow = Math.max(maxBelow, cm.height - cm.busY);
            }
            m.width = totalW;
            m.busY = maxAbove;
            m.height = maxAbove + maxBelow;
            return m;
        }
        // PARALLEL
        double leadPad = 24.0;
        double vGap = 16.0;
        double maxChildW = 0;
        double sumH = 0;
        for (int i = 0; i < node.children.size(); i++) {
            BoxMetric cm = measureBlock(node.children.get(i));
            maxChildW = Math.max(maxChildW, cm.width);
            sumH += cm.height + (i > 0 ? vGap : 0);
        }
        m.width = maxChildW + (2 * leadPad);
        m.height = sumH;
        m.busY = sumH / 2.0;
        return m;
    }

    private void placeBlock(CircuitNode node, double x, double y, BoxMetric metric, DiagramLayout layout, int[] seq) {
        if ("LEAF".equalsIgnoreCase(node.op)) {
            double resW = 84.0;
            double resH = 22.0;
            double resX = x + (metric.width - resW) / 2.0;
            double busY = y + metric.busY;
            double resY = busY - (resH / 2.0);
            String resId = "res_" + node.label;

            // Lead wires inside block so block connects tightly at x and x + metric.width
            LayoutEdge leftLead = new LayoutEdge();
            leftLead.id = "wire_l_" + (++seq[0]);
            leftLead.points.addAll(List.of(new Pt(x, busY), new Pt(resX, busY)));
            layout.edges.add(leftLead);

            LayoutEdge rightLead = new LayoutEdge();
            rightLead.id = "wire_r_" + (++seq[0]);
            rightLead.points.addAll(List.of(new Pt(resX + resW, busY), new Pt(x + metric.width, busY)));
            layout.edges.add(rightLead);

            LayoutNode rn = new LayoutNode();
            rn.id = resId;
            rn.kind = NodeKind.RESISTOR;
            rn.x = resX;
            rn.y = resY;
            rn.width = resW;
            rn.height = resH;
            rn.groupId = resId;
            layout.nodes.add(rn);

            LayoutNode lbl = new LayoutNode();
            lbl.id = "lbl_" + node.label;
            lbl.kind = NodeKind.LABEL;
            lbl.label = node.label + " = " + fmtNum(node.resistanceOhm) + " \u03A9";
            lbl.width = Math.min(96.0, Math.max(60.0, lbl.label.length() * 8.2));
            lbl.height = 18.0;
            lbl.x = x + (metric.width - lbl.width) / 2.0;
            lbl.y = resY - lbl.height - 4.0;
            lbl.groupId = resId;
            layout.nodes.add(lbl);
            return;
        }

        if ("SERIES".equalsIgnoreCase(node.op)) {
            double hGap = 24.0;
            double curX = x;
            double busY = y + metric.busY;
            for (int i = 0; i < node.children.size(); i++) {
                CircuitNode ch = node.children.get(i);
                BoxMetric cm = measureBlock(ch);
                double childY = busY - cm.busY;
                placeBlock(ch, curX, childY, cm, layout, seq);
                if (i < node.children.size() - 1) {
                    LayoutEdge join = new LayoutEdge();
                    join.id = "wire_ser_" + (++seq[0]);
                    join.points.addAll(List.of(
                            new Pt(curX + cm.width, busY),
                            new Pt(curX + cm.width + hGap, busY)
                    ));
                    layout.edges.add(join);
                }
                curX += cm.width + hGap;
            }
            return;
        }

        // PARALLEL
        double leadPad = 24.0;
        double vGap = 16.0;
        double innerMaxW = metric.width - (2 * leadPad);
        double leftRailX = x + (leadPad / 2.0);
        double rightRailX = x + metric.width - (leadPad / 2.0);
        double outerBusY = y + metric.busY;

        double curY = y;
        double firstBranchY = 0;
        double lastBranchY = 0;
        for (int i = 0; i < node.children.size(); i++) {
            CircuitNode ch = node.children.get(i);
            BoxMetric cm = measureBlock(ch);
            double childX = leftRailX + (leadPad / 2.0) + (innerMaxW - cm.width) / 2.0;
            double branchBusY = curY + cm.busY;
            if (i == 0) firstBranchY = branchBusY;
            lastBranchY = branchBusY;

            placeBlock(ch, childX, curY, cm, layout, seq);

            LayoutEdge inTap = new LayoutEdge();
            inTap.id = "wire_pin_" + (++seq[0]);
            inTap.points.addAll(List.of(new Pt(leftRailX, branchBusY), new Pt(childX, branchBusY)));
            layout.edges.add(inTap);

            LayoutEdge outTap = new LayoutEdge();
            outTap.id = "wire_pout_" + (++seq[0]);
            outTap.points.addAll(List.of(new Pt(childX + cm.width, branchBusY), new Pt(rightRailX, branchBusY)));
            layout.edges.add(outTap);

            curY += cm.height + vGap;
        }

        // Vertical rails + main horizontal leads + junction dots
        LayoutEdge leftRail = new LayoutEdge();
        leftRail.id = "wire_lrail_" + (++seq[0]);
        leftRail.points.addAll(List.of(new Pt(leftRailX, firstBranchY), new Pt(leftRailX, lastBranchY)));
        layout.edges.add(leftRail);

        LayoutEdge rightRail = new LayoutEdge();
        rightRail.id = "wire_rrail_" + (++seq[0]);
        rightRail.points.addAll(List.of(new Pt(rightRailX, firstBranchY), new Pt(rightRailX, lastBranchY)));
        layout.edges.add(rightRail);

        LayoutEdge entryWire = new LayoutEdge();
        entryWire.id = "wire_pe_" + (++seq[0]);
        entryWire.points.addAll(List.of(new Pt(x, outerBusY), new Pt(leftRailX, outerBusY)));
        layout.edges.add(entryWire);

        LayoutEdge exitWire = new LayoutEdge();
        exitWire.id = "wire_px_" + (++seq[0]);
        exitWire.points.addAll(List.of(new Pt(rightRailX, outerBusY), new Pt(x + metric.width, outerBusY)));
        layout.edges.add(exitWire);

        LayoutNode jL = new LayoutNode();
        jL.id = "junc_l_" + (++seq[0]);
        jL.kind = NodeKind.JUNCTION;
        jL.x = leftRailX;
        jL.y = outerBusY;
        layout.nodes.add(jL);

        LayoutNode jR = new LayoutNode();
        jR.id = "junc_r_" + (++seq[0]);
        jR.kind = NodeKind.JUNCTION;
        jR.x = rightRailX;
        jR.y = outerBusY;
        layout.nodes.add(jR);
    }

    private void fitWithinCanvas(DiagramLayout layout, double rawW, double rawH) {
        int m = props.getCanvasMargin();
        double availW = props.getCanvasMaxWidth() - (2.0 * m);
        double availH = props.getCanvasMaxHeight() - (2.0 * m);
        double innerRawW = Math.max(1.0, rawW - (2.0 * m));
        double innerRawH = Math.max(1.0, rawH - (2.0 * m));
        double scale = Math.min(1.0, Math.min(availW / innerRawW, availH / innerRawH));
        if (scale < 0.999) {
            for (LayoutNode n : layout.nodes) {
                n.x = m + (n.x - m) * scale;
                n.y = m + (n.y - m) * scale;
                if (n.kind != NodeKind.JUNCTION) {
                    n.width *= scale;
                    n.height *= scale;
                }
            }
            for (LayoutEdge e : layout.edges) {
                for (Pt p : e.points) {
                    p.x = m + (p.x - m) * scale;
                    p.y = m + (p.y - m) * scale;
                }
            }
            layout.canvasWidth = Math.min(props.getCanvasMaxWidth(), (rawW - 2.0 * m) * scale + 2.0 * m);
            layout.canvasHeight = Math.min(props.getCanvasMaxHeight(), (rawH - 2.0 * m) * scale + 2.0 * m);
        }
    }

    // ── Fixed Wording Templates + Answer Key ─────────────────────────────────

    @Override
    public SlotQuestionDraft buildQuestionDraft(DiagramSpec spec, DiagramComputed computed, DiagramRequest req) {
        SlotQuestionDraft draft = new SlotQuestionDraft();
        SlotContent sc = new SlotContent();
        String figRef = "Fig. " + (req != null && req.figureNumber > 0 ? req.figureNumber : 1);
        String kLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank())
                ? req.bloomLevel.trim().toUpperCase(Locale.ROOT) : "K3";
        int totalMarks = (req != null && req.marks > 0) ? req.marks : 13;
        List<Integer> subMarks = (req != null && req.subMarks != null) ? req.subMarks : Collections.emptyList();

        CircuitSpec cs = spec.circuitSpec;
        String firstRes = cs.resistorValues.keySet().stream().findFirst().orElse("R1");
        String targetRes = cs.resistorValues.size() >= 2
                ? cs.resistorValues.keySet().stream().skip(1).findFirst().orElse(firstRes)
                : firstRes;

        if ("K1".equals(kLevel) || "K2".equals(kLevel)) {
            String verb = "K1".equals(kLevel) ? "Identify" : "Outline";
            String rawStem = "K1".equals(kLevel)
                    ? verb + " the series and parallel resistor combinations and the equivalent resistance of the circuit shown in " + figRef + "."
                    : verb + " the procedure to find the equivalent resistance and total current of the circuit shown in " + figRef + ".";
            sc.stem = maybeControlledReword(rawStem, kLevel);
            draft.content = sc;
            draft.answerText = "Equivalent Resistance R_eq = " + computed.equivalentResistanceOhm
                    + " \u03A9; Total Current I_total = " + computed.totalCurrentA + " A.";
            draft.answerScheme.add(new AnswerSchemeEntry("Identify circuit connections (" + cs.title + ")", Math.max(1, totalMarks / 2)));
            draft.answerScheme.add(new AnswerSchemeEntry("Computed R_eq = " + computed.equivalentResistanceOhm + " \u03A9", totalMarks - Math.max(1, totalMarks / 2)));
            return draft;
        }

        // K3+ multi-part or single calculation question
        boolean wantMulti = subMarks.size() >= 2 || totalMarks >= 13;
        if (wantMulti) {
            List<Integer> splits = (subMarks.size() >= 2 && subMarks.stream().mapToInt(Integer::intValue).sum() == totalMarks)
                    ? subMarks
                    : buildThreeSplit(totalMarks);
            List<String> askTexts = new ArrayList<>();
            askTexts.add(pickVerb(kLevel, "Calculate") + " the equivalent resistance of the circuit shown in " + figRef + ".");
            askTexts.add(pickVerb(kLevel, "Determine") + " the total current supplied by the " + fmtNum(cs.sourceVoltageV) + " V source in " + figRef + ".");
            if (splits.size() >= 3) {
                askTexts.add(pickVerb(kLevel, "Find") + " the current through and voltage drop across resistor " + targetRes + " in " + figRef + ".");
            }

            sc.stem = "";
            for (int i = 0; i < splits.size(); i++) {
                SubpartItem sp = new SubpartItem();
                sp.marks = splits.get(i);
                sp.text = maybeControlledReword(askTexts.get(Math.min(i, askTexts.size() - 1)), kLevel);
                sc.subparts.add(sp);
            }

            ResistorSolution targetSol = computed.resistorSolutions.stream()
                    .filter(r -> targetRes.equalsIgnoreCase(r.label))
                    .findFirst()
                    .orElse(computed.resistorSolutions.isEmpty() ? null : computed.resistorSolutions.get(0));

            StringBuilder ans = new StringBuilder();
            ans.append("(i) R_eq = ").append(computed.equivalentResistanceOhm).append(" \u03A9. ");
            ans.append("(ii) I_total = ").append(computed.totalCurrentA).append(" A (P_total = ").append(computed.totalPowerW).append(" W). ");
            if (splits.size() >= 3 && targetSol != null) {
                ans.append("(iii) ").append(targetSol.label).append(": I = ").append(targetSol.currentA)
                        .append(" A, V = ").append(targetSol.voltageV).append(" V, P = ").append(targetSol.powerW).append(" W.");
            }
            draft.answerText = ans.toString().trim();
            draft.answerScheme.add(new AnswerSchemeEntry("Compute equivalent resistance R_eq = " + computed.equivalentResistanceOhm + " \u03A9", splits.get(0)));
            draft.answerScheme.add(new AnswerSchemeEntry("Compute total current I = " + fmtNum(cs.sourceVoltageV) + " / " + computed.equivalentResistanceOhm + " = " + computed.totalCurrentA + " A", splits.get(1)));
            if (splits.size() >= 3 && targetSol != null) {
                draft.answerScheme.add(new AnswerSchemeEntry("Find branch current (" + targetSol.currentA + " A) & voltage drop (" + targetSol.voltageV + " V) in " + targetSol.label, splits.get(2)));
            }
        } else {
            String rawStem = pickVerb(kLevel, "Calculate") + " the equivalent resistance and total current of the " + fmtNum(cs.sourceVoltageV) + " V circuit shown in " + figRef + ".";
            sc.stem = maybeControlledReword(rawStem, kLevel);
            draft.answerText = "R_eq = " + computed.equivalentResistanceOhm + " \u03A9; I_total = " + computed.totalCurrentA + " A.";
            draft.answerScheme.add(new AnswerSchemeEntry("Equivalent resistance R_eq = " + computed.equivalentResistanceOhm + " \u03A9", Math.max(1, totalMarks / 2)));
            draft.answerScheme.add(new AnswerSchemeEntry("Total current I_total = " + computed.totalCurrentA + " A", totalMarks - Math.max(1, totalMarks / 2)));
        }

        draft.content = sc;
        return draft;
    }

    private List<Integer> buildThreeSplit(int totalMarks) {
        if (totalMarks == 16) return List.of(4, 6, 6);
        if (totalMarks == 13) return List.of(5, 4, 4);
        if (totalMarks == 15) return List.of(5, 5, 5);
        int a = Math.max(1, totalMarks / 3);
        int b = Math.max(1, (totalMarks - a) / 2);
        return List.of(a, b, totalMarks - a - b);
    }

    private String pickVerb(String kLevel, String preferred) {
        if (validatorService == null) return preferred;
        List<String> permitted = validatorService.getPermittedVerbs(kLevel);
        if (permitted.contains(preferred.toLowerCase(Locale.ROOT))) return preferred;
        return permitted.isEmpty() ? preferred : capitalize(permitted.get(0));
    }

    private String maybeControlledReword(String baseText, String kLevel) {
        if (!useAiWording || nemotronService == null || baseText == null) return baseText;
        try {
            Map<String, Object> schema = Map.of(
                    "type", "object",
                    "properties", Map.of("text", Map.of("type", "string")),
                    "required", List.of("text")
            );
            String sys = "Rewrite the exam question slightly for natural academic phrasing. "
                    + "Keep ALL numbers, units (V, A, W, ohm), Fig. references, resistor labels (R1, R2..), and starter action verb intact.";
            String raw = nemotronService.generateStructuredJson(sys, "Question: " + baseText, schema, null, 0.2, 120);
            if (raw != null && !raw.isBlank()) {
                int s = raw.indexOf('{');
                int e = raw.lastIndexOf('}');
                if (s != -1 && e > s) {
                    JsonNode node = objectMapper.readTree(raw.substring(s, e + 1));
                    String rew = node.path("text").asText("").trim();
                    if (!rew.isBlank() && preservesTokens(baseText, rew) && startsWithValidVerb(rew, kLevel)) {
                        return rew;
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall back safely to plain template text
        }
        return baseText;
    }

    private boolean preservesTokens(String orig, String cand) {
        Set<String> origTokens = new HashSet<>();
        Matcher m1 = NUMBER_OR_LABEL.matcher(orig);
        while (m1.find()) origTokens.add(m1.group().toLowerCase(Locale.ROOT));

        Set<String> candTokens = new HashSet<>();
        Matcher m2 = NUMBER_OR_LABEL.matcher(cand);
        while (m2.find()) candTokens.add(m2.group().toLowerCase(Locale.ROOT));
        return candTokens.equals(origTokens);
    }

    private boolean startsWithValidVerb(String text, String kLevel) {
        if (validatorService == null) return true;
        String lead = validatorService.extractLeadingWord(text);
        return validatorService.getPermittedVerbs(kLevel).contains(lead);
    }

    private String buildSignature(CircuitSpec cs) {
        List<String> items = new ArrayList<>();
        cs.resistorValues.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> items.add(e.getKey() + "=" + fmtNum(e.getValue())));
        return "CIRCUIT|" + cs.templateId + "|V=" + fmtNum(cs.sourceVoltageV) + "|" + String.join(",", items);
    }

    private String fmtNum(BigDecimal v) {
        if (v == null) return "0";
        return v.stripTrailingZeros().toPlainString();
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
