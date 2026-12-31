package com.nandhatech.nexusobe.diagram;

import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Emits uncompressed draw.io XML (<mxfile><diagram><mxGraphModel><root>...) over DiagramLayout.
 * Uses bundled mxElectrical.js DC source shape (`mxgraph.electrical.signal_sources.dc_source_3_v2`),
 * clean rectangle fallback for resistors, and groups circuit symbols with their labels so moving one moves both.
 */
@Component
public class DrawioXmlRenderer {

    // Verified in bundled frontend/public/webapp/shapes/mxElectrical.js:
    public static final String DC_SOURCE_STYLE =
            "shape=mxgraph.electrical.signal_sources.dc_source_3_v2;html=1;whiteSpace=wrap;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;";
    // Resistor stencil fallback (resistors are not in uncompressed mxElectrical.js stencils):
    public static final String RESISTOR_STYLE =
            "rounded=0;whiteSpace=wrap;html=1;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;";

    private static final String START_END_STYLE =
            "rounded=1;arcSize=50;whiteSpace=wrap;html=1;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;fontFamily=Times New Roman;fontSize=14;fontColor=#000000;";
    private static final String PROCESS_STYLE =
            "rounded=0;whiteSpace=wrap;html=1;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;fontFamily=Times New Roman;fontSize=14;fontColor=#000000;";
    private static final String DECISION_STYLE =
            "rhombus;whiteSpace=wrap;html=1;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;fontFamily=Times New Roman;fontSize=14;fontColor=#000000;";
    private static final String IO_STYLE =
            "shape=parallelogram;perimeter=parallelogramPerimeter;fixedSize=1;size=14;whiteSpace=wrap;html=1;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;fontFamily=Times New Roman;fontSize=14;fontColor=#000000;";
    private static final String TREE_NODE_STYLE =
            "ellipse;whiteSpace=wrap;html=1;aspect=fixed;strokeWidth=2;strokeColor=#000000;fillColor=#FFFFFF;fontFamily=Times New Roman;fontSize=14;fontStyle=1;fontColor=#000000;";
    private static final String JUNCTION_STYLE =
            "ellipse;whiteSpace=wrap;html=1;aspect=fixed;fillColor=#000000;strokeColor=#000000;";
    private static final String LABEL_STYLE =
            "text;html=1;align=center;verticalAlign=middle;resizable=0;points=[];autosize=0;strokeColor=none;fillColor=none;fontFamily=Times New Roman;fontSize=14;fontColor=#000000;";

    public String render(DiagramLayout layout, String title) {
        if (layout == null) return "";
        int pw = Math.max(400, (int) Math.ceil(layout.canvasWidth));
        int ph = Math.max(250, (int) Math.ceil(layout.canvasHeight));

        StringBuilder xml = new StringBuilder();
        xml.append("<mxfile host=\"app.diagrams.net\" modified=\"2026-01-01T00:00:00.000Z\" agent=\"NexusOBE\" version=\"24.0.0\">");
        xml.append("<diagram id=\"diagram-1\" name=\"").append(escAttr(title != null && !title.isBlank() ? title : "Page-1")).append("\">");
        xml.append(String.format(Locale.ROOT,
                "<mxGraphModel dx=\"%d\" dy=\"%d\" grid=\"1\" gridSize=\"10\" guides=\"1\" tooltips=\"1\" connect=\"1\" arrows=\"1\" fold=\"1\" page=\"1\" pageScale=\"1\" pageWidth=\"%d\" pageHeight=\"%d\" math=\"0\" shadow=\"0\">",
                pw, ph, pw, ph));
        xml.append("<root>");
        xml.append("<mxCell id=\"0\"/>");
        xml.append("<mxCell id=\"1\" parent=\"0\"/>");

        // Index labels by groupId so circuit symbols and their labels share a draggable group
        Map<String, List<LayoutNode>> grouped = new LinkedHashMap<>();
        List<LayoutNode> standalone = new ArrayList<>();
        for (LayoutNode n : layout.nodes) {
            if (n.groupId != null && !n.groupId.isBlank()) {
                grouped.computeIfAbsent(n.groupId, k -> new ArrayList<>()).add(n);
            } else {
                standalone.add(n);
            }
        }

        // Emit grouped circuit components + labels inside relative group cells
        Map<String, LayoutNode> absNodeMap = new LinkedHashMap<>();
        for (LayoutNode n : layout.nodes) {
            absNodeMap.put(n.id, n);
        }

        for (Map.Entry<String, List<LayoutNode>> entry : grouped.entrySet()) {
            String grpId = entry.getKey();
            List<LayoutNode> members = entry.getValue();
            if (members.size() <= 1) {
                standalone.addAll(members);
                continue;
            }
            double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
            for (LayoutNode m : members) {
                minX = Math.min(minX, m.x);
                minY = Math.min(minY, m.y);
                maxX = Math.max(maxX, m.x + m.width);
                maxY = Math.max(maxY, m.y + m.height);
            }
            double gw = Math.max(10, maxX - minX);
            double gh = Math.max(10, maxY - minY);
            xml.append(String.format(Locale.ROOT,
                    "<mxCell id=\"%s\" value=\"\" style=\"group\" vertex=\"1\" connectable=\"0\" parent=\"1\">",
                    escAttr("grp_" + grpId)));
            xml.append(String.format(Locale.ROOT,
                    "<mxGeometry x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" as=\"geometry\"/>",
                    fmt(minX), fmt(minY), fmt(gw), fmt(gh)));
            xml.append("</mxCell>");

            for (LayoutNode m : members) {
                appendVertex(xml, m, "grp_" + grpId, m.x - minX, m.y - minY);
            }
        }

        for (LayoutNode n : standalone) {
            appendVertex(xml, n, "1", n.x, n.y);
        }

        for (LayoutEdge e : layout.edges) {
            appendEdge(xml, e, absNodeMap);
        }

        xml.append("</root></mxGraphModel></diagram></mxfile>");
        return xml.toString();
    }

    private void appendVertex(StringBuilder xml, LayoutNode n, String parentId, double x, double y) {
        String style = switch (n.kind) {
            case DC_SOURCE -> DC_SOURCE_STYLE;
            case RESISTOR -> RESISTOR_STYLE;
            case START, END -> START_END_STYLE;
            case PROCESS -> PROCESS_STYLE;
            case DECISION -> DECISION_STYLE;
            case IO -> IO_STYLE;
            case TREE_NODE -> TREE_NODE_STYLE;
            case JUNCTION -> JUNCTION_STYLE;
            case LABEL -> LABEL_STYLE;
        };

        String visibleValue = (n.kind == NodeKind.RESISTOR || n.kind == NodeKind.DC_SOURCE)
                ? ""
                : (n.label != null ? n.label.replace("\n", "<br>") : "");
        double vx = (n.kind == NodeKind.JUNCTION) ? x - 3 : x;
        double vy = (n.kind == NodeKind.JUNCTION) ? y - 3 : y;
        double vw = (n.kind == NodeKind.JUNCTION) ? 6 : n.width;
        double vh = (n.kind == NodeKind.JUNCTION) ? 6 : n.height;

        xml.append(String.format(Locale.ROOT,
                "<mxCell id=\"%s\" value=\"%s\" style=\"%s\" vertex=\"1\" parent=\"%s\">",
                escAttr(n.id), escAttr(visibleValue), escAttr(style), escAttr(parentId)));
        xml.append(String.format(Locale.ROOT,
                "<mxGeometry x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" as=\"geometry\"/>",
                fmt(vx), fmt(vy), fmt(vw), fmt(vh)));
        xml.append("</mxCell>");
    }

    private void appendEdge(StringBuilder xml, LayoutEdge e, Map<String, LayoutNode> absNodeMap) {
        String baseStyle = e.arrow
                ? "edgeStyle=orthogonalEdgeStyle;rounded=0;orthogonalLoop=1;jettySize=auto;html=1;strokeWidth=2;strokeColor=#000000;endArrow=classic;endFill=1;fontFamily=Times New Roman;fontSize=13;fontColor=#000000;"
                : ("tree".equals(e.styleHint)
                    ? "html=1;strokeWidth=2;strokeColor=#000000;endArrow=none;"
                    : "edgeStyle=orthogonalEdgeStyle;rounded=0;orthogonalLoop=1;jettySize=auto;html=1;strokeWidth=2;strokeColor=#000000;endArrow=none;");

        String srcAttr = (e.sourceId != null && absNodeMap.containsKey(e.sourceId))
                ? (" source=\"" + escAttr(e.sourceId) + "\"") : "";
        String tgtAttr = (e.targetId != null && absNodeMap.containsKey(e.targetId))
                ? (" target=\"" + escAttr(e.targetId) + "\"") : "";

        xml.append(String.format(Locale.ROOT,
                "<mxCell id=\"%s\" value=\"%s\" style=\"%s\" edge=\"1\" parent=\"1\"%s%s>",
                escAttr(e.id), escAttr(e.label != null ? e.label : ""), escAttr(baseStyle), srcAttr, tgtAttr));
        xml.append("<mxGeometry relative=\"1\" as=\"geometry\">");

        if (e.points != null && e.points.size() >= 2) {
            if (srcAttr.isEmpty()) {
                Pt p0 = e.points.get(0);
                xml.append(String.format(Locale.ROOT, "<mxPoint x=\"%s\" y=\"%s\" as=\"sourcePoint\"/>", fmt(p0.x), fmt(p0.y)));
            }
            if (tgtAttr.isEmpty()) {
                Pt pLast = e.points.get(e.points.size() - 1);
                xml.append(String.format(Locale.ROOT, "<mxPoint x=\"%s\" y=\"%s\" as=\"targetPoint\"/>", fmt(pLast.x), fmt(pLast.y)));
            }
            if (e.points.size() > 2) {
                xml.append("<Array as=\"points\">");
                for (int i = 1; i < e.points.size() - 1; i++) {
                    Pt mid = e.points.get(i);
                    xml.append(String.format(Locale.ROOT, "<mxPoint x=\"%s\" y=\"%s\"/>", fmt(mid.x), fmt(mid.y)));
                }
                xml.append("</Array>");
            }
        }
        xml.append("</mxGeometry></mxCell>");
    }

    private String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private String escAttr(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
