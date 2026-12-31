package com.nandhatech.nexusobe.diagram;

import com.nandhatech.nexusobe.config.DiagramProperties;
import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Validates every generated diagram build before saving:
 * well-formed hardened XML, unique IDs, valid endpoints, zero node overlaps,
 * everything within canvas margins, label length <= 24 chars, and clean SVG.
 */
@Component
public class DiagramBuildValidator {

    private static final Pattern SVG_DANGEROUS = Pattern.compile(
            "(?is)<\\s*(script|foreignObject|iframe|object|embed)\\b|on[a-z]+\\s*=|javascript\\s*:"
    );

    private final DiagramProperties props;

    @Autowired
    public DiagramBuildValidator(@Autowired(required = false) DiagramProperties props) {
        this.props = props != null ? props : new DiagramProperties();
    }

    public List<String> validate(DiagramLayout layout, String drawioXml, String svg) {
        List<String> errors = new ArrayList<>();
        if (layout == null) {
            errors.add("Diagram layout is missing.");
            return errors;
        }

        int maxW = props.getCanvasMaxWidth();
        int maxH = props.getCanvasMaxHeight();
        int margin = props.getCanvasMargin();
        int maxLabel = props.getMaxLabelLength();

        if (layout.canvasWidth > maxW || layout.canvasHeight > maxH) {
            errors.add("Canvas size exceeds maximum " + maxW + "x" + maxH + ".");
        }

        Set<String> nodeIds = new HashSet<>();
        List<LayoutNode> solidShapes = new ArrayList<>();

        for (LayoutNode node : layout.nodes) {
            if (node.id == null || node.id.isBlank()) {
                errors.add("Diagram contains a node without an ID.");
                continue;
            }
            if (!nodeIds.add(node.id)) {
                errors.add("Duplicate node ID detected: " + node.id);
            }

            if (node.label != null && !node.label.isBlank()) {
                for (String line : node.label.split("\\R")) {
                    if (line.length() > maxLabel) {
                        errors.add("Label exceeds " + maxLabel + " characters: '" + line + "'");
                    }
                }
            }

            boolean isPointLike = node.kind == NodeKind.JUNCTION;
            if (!isPointLike) {
                if (node.x < margin - 1 || node.y < margin - 1
                        || node.x + node.width > layout.canvasWidth - margin + 1
                        || node.y + node.height > layout.canvasHeight - margin + 1) {
                    errors.add("Node '" + node.id + "' extends outside canvas margins.");
                }
            } else {
                if (node.x < margin - 2 || node.y < margin - 2
                        || node.x > layout.canvasWidth - margin + 2
                        || node.y > layout.canvasHeight - margin + 2) {
                    errors.add("Junction '" + node.id + "' extends outside canvas margins.");
                }
            }

            if (node.kind != NodeKind.JUNCTION && node.kind != NodeKind.LABEL) {
                solidShapes.add(node);
            }
        }

        // Check shape overlaps (no non-wire shape boxes may overlap)
        for (int i = 0; i < solidShapes.size(); i++) {
            LayoutNode a = solidShapes.get(i);
            for (int j = i + 1; j < solidShapes.size(); j++) {
                LayoutNode b = solidShapes.get(j);
                boolean xOverlap = a.x < b.x + b.width - 1 && a.x + a.width - 1 > b.x;
                boolean yOverlap = a.y < b.y + b.height - 1 && a.y + a.height - 1 > b.y;
                if (xOverlap && yOverlap) {
                    errors.add("Nodes overlap: '" + a.id + "' and '" + b.id + "'.");
                }
            }
        }

        Set<String> edgeIds = new HashSet<>();
        for (LayoutEdge edge : layout.edges) {
            if (edge.id == null || edge.id.isBlank()) {
                errors.add("Edge missing ID.");
                continue;
            }
            if (!edgeIds.add(edge.id) || nodeIds.contains(edge.id)) {
                errors.add("Duplicate ID on edge: " + edge.id);
            }
            if (edge.sourceId != null && !edge.sourceId.isBlank() && !nodeIds.contains(edge.sourceId)) {
                errors.add("Edge source does not exist: " + edge.sourceId);
            }
            if (edge.targetId != null && !edge.targetId.isBlank() && !nodeIds.contains(edge.targetId)) {
                errors.add("Edge target does not exist: " + edge.targetId);
            }
            if (edge.label != null && edge.label.length() > maxLabel) {
                errors.add("Edge label exceeds " + maxLabel + " characters: '" + edge.label + "'");
            }
            for (Pt p : edge.points) {
                if (p.x < 1 || p.y < 1 || p.x > layout.canvasWidth - 1 || p.y > layout.canvasHeight - 1) {
                    errors.add("Edge '" + edge.id + "' has point outside canvas.");
                    break;
                }
            }
        }

        validateXmlHardened(drawioXml, errors);
        validateSvgClean(svg, errors);
        return errors;
    }

    private void validateXmlHardened(String drawioXml, List<String> errors) {
        if (drawioXml == null || drawioXml.isBlank()) {
            errors.add("Generated draw.io XML is empty.");
            return;
        }
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);
            Document doc = dbf.newDocumentBuilder().parse(new InputSource(new StringReader(drawioXml)));

            NodeList cells = doc.getElementsByTagName("mxCell");
            Set<String> xmlCellIds = new HashSet<>();
            List<Element> edges = new ArrayList<>();
            for (int i = 0; i < cells.getLength(); i++) {
                Element el = (Element) cells.item(i);
                String id = el.getAttribute("id");
                if (id == null || id.isBlank()) {
                    errors.add("draw.io mxCell missing id attribute.");
                    continue;
                }
                if (!xmlCellIds.add(id)) {
                    errors.add("Duplicate mxCell id in draw.io XML: " + id);
                }
                if ("1".equals(el.getAttribute("edge"))) {
                    edges.add(el);
                }
            }
            if (!xmlCellIds.contains("0") || !xmlCellIds.contains("1")) {
                errors.add("draw.io XML must contain root cells 0 and 1.");
            }
            for (Element edge : edges) {
                String src = edge.getAttribute("source");
                String tgt = edge.getAttribute("target");
                if (!src.isBlank() && !xmlCellIds.contains(src)) {
                    errors.add("draw.io edge missing source cell: " + src);
                }
                if (!tgt.isBlank() && !xmlCellIds.contains(tgt)) {
                    errors.add("draw.io edge missing target cell: " + tgt);
                }
            }
        } catch (Exception e) {
            errors.add("Malformed draw.io XML: " + e.getMessage());
        }
    }

    private void validateSvgClean(String svg, List<String> errors) {
        if (svg == null || !svg.toLowerCase(Locale.ROOT).contains("<svg")) {
            errors.add("Generated SVG output is invalid.");
            return;
        }
        if (SVG_DANGEROUS.matcher(svg).find()) {
            errors.add("Generated SVG failed safety sanitization check.");
        }
    }
}
