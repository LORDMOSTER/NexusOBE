package com.nandhatech.nexusobe.diagram;

import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Renders a DiagramLayout into crisp black-on-white Times New Roman 14px standalone SVG.
 */
@Component
public class SvgRenderer {

    private static final String FONT = "'Times New Roman', Times, serif";

    public String render(DiagramLayout layout) {
        if (layout == null) return "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>";
        int w = (int) Math.ceil(layout.canvasWidth);
        int h = (int) Math.ceil(layout.canvasHeight);

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT,
                "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 %d %d\" width=\"%d\" height=\"%d\" style=\"background:#FFFFFF;font-family:%s;\">",
                w, h, w, h, FONT));

        // White background + arrowhead marker
        sb.append(String.format(Locale.ROOT,
                "<defs><marker id=\"nxArrow\" viewBox=\"0 0 10 10\" refX=\"9\" refY=\"5\" markerWidth=\"7\" markerHeight=\"7\" orient=\"auto-start-reverse\">"
                        + "<path d=\"M 0 1 L 10 5 L 0 9 z\" fill=\"#000000\"/></marker></defs>"));
        sb.append(String.format(Locale.ROOT,
                "<rect x=\"0\" y=\"0\" width=\"%d\" height=\"%d\" fill=\"#FFFFFF\"/>", w, h));

        // Draw edges first so tree circles and flowchart nodes cleanly sit on endpoints
        for (LayoutEdge edge : layout.edges) {
            renderEdge(sb, edge);
        }

        // Draw nodes
        for (LayoutNode node : layout.nodes) {
            renderNode(sb, node);
        }

        sb.append("</svg>");
        return sb.toString();
    }

    private void renderEdge(StringBuilder sb, LayoutEdge edge) {
        if (edge.points == null || edge.points.size() < 2) return;
        StringBuilder pts = new StringBuilder();
        for (int i = 0; i < edge.points.size(); i++) {
            Pt p = edge.points.get(i);
            if (i > 0) pts.append(' ');
            pts.append(fmt(p.x)).append(',').append(fmt(p.y));
        }
        String marker = edge.arrow ? " marker-end=\"url(#nxArrow)\"" : "";
        sb.append(String.format(Locale.ROOT,
                "<polyline points=\"%s\" fill=\"none\" stroke=\"#000000\" stroke-width=\"1.8\" stroke-linejoin=\"round\" stroke-linecap=\"round\"%s/>",
                pts, marker));

        if (edge.label != null && !edge.label.isBlank()) {
            sb.append(String.format(Locale.ROOT,
                    "<rect x=\"%s\" y=\"%s\" width=\"%s\" height=\"16\" fill=\"#FFFFFF\"/>",
                    fmt(edge.labelX - (edge.label.length() * 4.0) - 2),
                    fmt(edge.labelY - 12),
                    fmt((edge.label.length() * 8.0) + 4)));
            sb.append(String.format(Locale.ROOT,
                    "<text x=\"%s\" y=\"%s\" font-family=\"%s\" font-size=\"13\" text-anchor=\"middle\" fill=\"#000000\">%s</text>",
                    fmt(edge.labelX), fmt(edge.labelY), FONT, esc(edge.label)));
        }
    }

    private void renderNode(StringBuilder sb, LayoutNode node) {
        if (node.kind == null) return;
        switch (node.kind) {
            case JUNCTION -> sb.append(String.format(Locale.ROOT,
                    "<circle cx=\"%s\" cy=\"%s\" r=\"3.2\" fill=\"#000000\"/>",
                    fmt(node.x), fmt(node.y)));
            case LABEL -> renderLabelLines(sb, node.x + node.width / 2.0, node.y + node.height / 2.0, node.label);
            case RESISTOR -> renderResistor(sb, node);
            case DC_SOURCE -> renderDcSource(sb, node);
            case START, END -> {
                double rx = Math.min(node.width, node.height) / 2.0;
                sb.append(String.format(Locale.ROOT,
                        "<rect x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" rx=\"%s\" ry=\"%s\" fill=\"#FFFFFF\" stroke=\"#000000\" stroke-width=\"1.8\"/>",
                        fmt(node.x), fmt(node.y), fmt(node.width), fmt(node.height), fmt(rx), fmt(rx)));
                renderCenteredText(sb, node, node.label);
            }
            case PROCESS -> {
                sb.append(String.format(Locale.ROOT,
                        "<rect x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" fill=\"#FFFFFF\" stroke=\"#000000\" stroke-width=\"1.8\"/>",
                        fmt(node.x), fmt(node.y), fmt(node.width), fmt(node.height)));
                renderCenteredText(sb, node, node.label);
            }
            case DECISION -> {
                double cx = node.x + node.width / 2.0;
                double cy = node.y + node.height / 2.0;
                String poly = String.format(Locale.ROOT, "%s,%s %s,%s %s,%s %s,%s",
                        fmt(cx), fmt(node.y),
                        fmt(node.x + node.width), fmt(cy),
                        fmt(cx), fmt(node.y + node.height),
                        fmt(node.x), fmt(cy));
                sb.append(String.format(Locale.ROOT,
                        "<polygon points=\"%s\" fill=\"#FFFFFF\" stroke=\"#000000\" stroke-width=\"1.8\" stroke-linejoin=\"round\"/>",
                        poly));
                renderCenteredText(sb, node, node.label);
            }
            case IO -> {
                double slant = Math.min(16.0, node.width * 0.14);
                String poly = String.format(Locale.ROOT, "%s,%s %s,%s %s,%s %s,%s",
                        fmt(node.x + slant), fmt(node.y),
                        fmt(node.x + node.width), fmt(node.y),
                        fmt(node.x + node.width - slant), fmt(node.y + node.height),
                        fmt(node.x), fmt(node.y + node.height));
                sb.append(String.format(Locale.ROOT,
                        "<polygon points=\"%s\" fill=\"#FFFFFF\" stroke=\"#000000\" stroke-width=\"1.8\" stroke-linejoin=\"round\"/>",
                        poly));
                renderCenteredText(sb, node, node.label);
            }
            case TREE_NODE -> {
                double r = Math.min(node.width, node.height) / 2.0;
                double cx = node.x + node.width / 2.0;
                double cy = node.y + node.height / 2.0;
                sb.append(String.format(Locale.ROOT,
                        "<circle cx=\"%s\" cy=\"%s\" r=\"%s\" fill=\"#FFFFFF\" stroke=\"#000000\" stroke-width=\"1.8\"/>",
                        fmt(cx), fmt(cy), fmt(r)));
                sb.append(String.format(Locale.ROOT,
                        "<text x=\"%s\" y=\"%s\" font-family=\"%s\" font-size=\"14\" font-weight=\"bold\" text-anchor=\"middle\" dominant-baseline=\"central\" fill=\"#000000\">%s</text>",
                        fmt(cx), fmt(cy), FONT, esc(node.label)));
            }
        }
    }

    private void renderResistor(StringBuilder sb, LayoutNode node) {
        double cy = node.y + node.height / 2.0;
        double x0 = node.x;
        double x1 = node.x + node.width;
        double lead = 8.0;
        double zx0 = x0 + lead;
        double zx1 = x1 - lead;
        double span = Math.max(24.0, zx1 - zx0);
        int peaks = 6;
        double amp = Math.min(10.0, node.height * 0.42);

        StringBuilder d = new StringBuilder();
        d.append("M ").append(fmt(x0)).append(' ').append(fmt(cy))
                .append(" L ").append(fmt(zx0)).append(' ').append(fmt(cy));
        double step = span / (peaks * 2.0);
        for (int i = 0; i < peaks; i++) {
            double pxUp = zx0 + step * (2 * i + 0.5);
            double pxDn = zx0 + step * (2 * i + 1.5);
            d.append(" L ").append(fmt(pxUp)).append(' ').append(fmt(cy - amp));
            d.append(" L ").append(fmt(pxDn)).append(' ').append(fmt(cy + amp));
        }
        d.append(" L ").append(fmt(zx1)).append(' ').append(fmt(cy))
                .append(" L ").append(fmt(x1)).append(' ').append(fmt(cy));

        sb.append(String.format(Locale.ROOT,
                "<path d=\"%s\" fill=\"none\" stroke=\"#000000\" stroke-width=\"1.8\" stroke-linejoin=\"round\" stroke-linecap=\"round\"/>",
                d));
    }

    private void renderDcSource(StringBuilder sb, LayoutNode node) {
        double cx = node.x + node.width / 2.0;
        double cy = node.y + node.height / 2.0;
        double r = Math.min(node.width, node.height) / 2.0;
        sb.append(String.format(Locale.ROOT,
                "<circle cx=\"%s\" cy=\"%s\" r=\"%s\" fill=\"#FFFFFF\" stroke=\"#000000\" stroke-width=\"1.8\"/>",
                fmt(cx), fmt(cy), fmt(r)));
        // Plus sign near top
        sb.append(String.format(Locale.ROOT,
                "<text x=\"%s\" y=\"%s\" font-family=\"%s\" font-size=\"14\" font-weight=\"bold\" text-anchor=\"middle\" fill=\"#000000\">+</text>",
                fmt(cx), fmt(cy - r * 0.28), FONT));
        // Minus sign near bottom
        sb.append(String.format(Locale.ROOT,
                "<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#000000\" stroke-width=\"1.8\"/>",
                fmt(cx - 5), fmt(cy + r * 0.45), fmt(cx + 5), fmt(cy + r * 0.45)));
    }

    private void renderCenteredText(StringBuilder sb, LayoutNode node, String text) {
        if (text == null || text.isBlank()) return;
        renderLabelLines(sb, node.x + node.width / 2.0, node.y + node.height / 2.0, text);
    }

    private void renderLabelLines(StringBuilder sb, double cx, double cy, String text) {
        if (text == null || text.isBlank()) return;
        List<String> lines = List.of(text.split("\\R"));
        double lineH = 16.0;
        double startY = cy - ((lines.size() - 1) * lineH) / 2.0;
        for (int i = 0; i < lines.size(); i++) {
            sb.append(String.format(Locale.ROOT,
                    "<text x=\"%s\" y=\"%s\" font-family=\"%s\" font-size=\"14\" text-anchor=\"middle\" dominant-baseline=\"central\" fill=\"#000000\">%s</text>",
                    fmt(cx), fmt(startY + i * lineH), FONT, esc(lines.get(i))));
        }
    }

    private String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private String esc(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
