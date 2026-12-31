package com.nandhatech.nexusobe.diagram;

import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Pure-JDK Java2D PNG renderer over the shared DiagramLayout (for Word .docx export).
 * Uses headless AWT with zero external libraries.
 */
@Component
public class PngRenderer {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @PostConstruct
    public void ensureHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    public byte[] renderPng(DiagramLayout layout) throws IOException {
        if (layout == null) {
            throw new IllegalArgumentException("Diagram layout cannot be null.");
        }
        System.setProperty("java.awt.headless", "true");
        int w = Math.max(100, (int) Math.ceil(layout.canvasWidth));
        int h = Math.max(100, (int) Math.ceil(layout.canvasHeight));

        // 2x HiDPI scale for sharp Word .docx printing while storing crisp PNG pixels
        int scale = 2;
        BufferedImage image = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);

            Font labelFont = resolveTimesFont(Font.PLAIN, 14);
            Font boldFont = resolveTimesFont(Font.BOLD, 14);
            Font edgeFont = resolveTimesFont(Font.PLAIN, 13);
            BasicStroke lineStroke = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

            g.setColor(Color.BLACK);
            g.setStroke(lineStroke);

            for (LayoutEdge edge : layout.edges) {
                drawEdge(g, edge, edgeFont, lineStroke);
            }
            for (LayoutNode node : layout.nodes) {
                drawNode(g, node, labelFont, boldFont, lineStroke);
            }
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", baos)) {
            throw new IOException("PNG ImageIO writer is unavailable.");
        }
        return baos.toByteArray();
    }

    private Font resolveTimesFont(int style, int size) {
        Font times = new Font("Times New Roman", style, size);
        if (!"Dialog".equalsIgnoreCase(times.getFamily())) {
            return times;
        }
        return new Font(Font.SERIF, style, size);
    }

    private void drawEdge(Graphics2D g, LayoutEdge edge, Font edgeFont, BasicStroke lineStroke) {
        if (edge.points == null || edge.points.size() < 2) return;
        g.setColor(Color.BLACK);
        g.setStroke(lineStroke);
        Path2D path = new Path2D.Double();
        Pt p0 = edge.points.get(0);
        path.moveTo(p0.x, p0.y);
        for (int i = 1; i < edge.points.size(); i++) {
            Pt pi = edge.points.get(i);
            path.lineTo(pi.x, pi.y);
        }
        g.draw(path);

        if (edge.arrow) {
            Pt from = edge.points.get(edge.points.size() - 2);
            Pt to = edge.points.get(edge.points.size() - 1);
            drawArrowHead(g, from.x, from.y, to.x, to.y);
        }

        if (edge.label != null && !edge.label.isBlank()) {
            g.setFont(edgeFont);
            FontMetrics fm = g.getFontMetrics();
            int tw = fm.stringWidth(edge.label);
            int th = fm.getHeight();
            int rx = (int) Math.round(edge.labelX - tw / 2.0 - 2);
            int ry = (int) Math.round(edge.labelY - th + 3);
            g.setColor(Color.WHITE);
            g.fillRect(rx, ry, tw + 4, th);
            g.setColor(Color.BLACK);
            g.drawString(edge.label, (float) (edge.labelX - tw / 2.0), (float) edge.labelY);
        }
    }

    private void drawArrowHead(Graphics2D g, double x1, double y1, double x2, double y2) {
        double angle = Math.atan2(y2 - y1, x2 - x1);
        int len = 8;
        int wing = 4;
        double ax1 = x2 - len * Math.cos(angle) + wing * Math.sin(angle);
        double ay1 = y2 - len * Math.sin(angle) - wing * Math.cos(angle);
        double ax2 = x2 - len * Math.cos(angle) - wing * Math.sin(angle);
        double ay2 = y2 - len * Math.sin(angle) + wing * Math.cos(angle);
        Path2D poly = new Path2D.Double();
        poly.moveTo(x2, y2);
        poly.lineTo(ax1, ay1);
        poly.lineTo(ax2, ay2);
        poly.closePath();
        g.fill(poly);
    }

    private void drawNode(Graphics2D g, LayoutNode node, Font labelFont, Font boldFont, BasicStroke lineStroke) {
        if (node.kind == null) return;
        g.setStroke(lineStroke);
        switch (node.kind) {
            case JUNCTION -> {
                g.setColor(Color.BLACK);
                g.fillOval((int) Math.round(node.x - 3), (int) Math.round(node.y - 3), 6, 6);
            }
            case LABEL -> drawCenteredLines(g, node.x + node.width / 2.0, node.y + node.height / 2.0, node.label, labelFont);
            case RESISTOR -> {
                double cy = node.y + node.height / 2.0;
                double lead = 8.0;
                double zx0 = node.x + lead;
                double zx1 = node.x + node.width - lead;
                double span = Math.max(24.0, zx1 - zx0);
                int peaks = 6;
                double amp = Math.min(10.0, node.height * 0.42);
                double step = span / (peaks * 2.0);
                Path2D path = new Path2D.Double();
                path.moveTo(node.x, cy);
                path.lineTo(zx0, cy);
                for (int i = 0; i < peaks; i++) {
                    path.lineTo(zx0 + step * (2 * i + 0.5), cy - amp);
                    path.lineTo(zx0 + step * (2 * i + 1.5), cy + amp);
                }
                path.lineTo(zx1, cy);
                path.lineTo(node.x + node.width, cy);
                g.setColor(Color.BLACK);
                g.draw(path);
            }
            case DC_SOURCE -> {
                g.setColor(Color.WHITE);
                g.fillOval((int) Math.round(node.x), (int) Math.round(node.y),
                        (int) Math.round(node.width), (int) Math.round(node.height));
                g.setColor(Color.BLACK);
                g.drawOval((int) Math.round(node.x), (int) Math.round(node.y),
                        (int) Math.round(node.width), (int) Math.round(node.height));
                double cx = node.x + node.width / 2.0;
                double cy = node.y + node.height / 2.0;
                double r = Math.min(node.width, node.height) / 2.0;
                g.setFont(boldFont);
                FontMetrics fm = g.getFontMetrics();
                int pw = fm.stringWidth("+");
                g.drawString("+", (float) (cx - pw / 2.0), (float) (cy - r * 0.22));
                g.drawLine((int) Math.round(cx - 5), (int) Math.round(cy + r * 0.42),
                        (int) Math.round(cx + 5), (int) Math.round(cy + r * 0.42));
            }
            case START, END -> {
                double arc = Math.min(node.width, node.height);
                RoundRectangle2D shape = new RoundRectangle2D.Double(node.x, node.y, node.width, node.height, arc, arc);
                g.setColor(Color.WHITE);
                g.fill(shape);
                g.setColor(Color.BLACK);
                g.draw(shape);
                drawCenteredLines(g, node.x + node.width / 2.0, node.y + node.height / 2.0, node.label, labelFont);
            }
            case PROCESS -> {
                g.setColor(Color.WHITE);
                g.fillRect((int) Math.round(node.x), (int) Math.round(node.y),
                        (int) Math.round(node.width), (int) Math.round(node.height));
                g.setColor(Color.BLACK);
                g.drawRect((int) Math.round(node.x), (int) Math.round(node.y),
                        (int) Math.round(node.width), (int) Math.round(node.height));
                drawCenteredLines(g, node.x + node.width / 2.0, node.y + node.height / 2.0, node.label, labelFont);
            }
            case DECISION -> {
                double cx = node.x + node.width / 2.0;
                double cy = node.y + node.height / 2.0;
                Path2D poly = new Path2D.Double();
                poly.moveTo(cx, node.y);
                poly.lineTo(node.x + node.width, cy);
                poly.lineTo(cx, node.y + node.height);
                poly.lineTo(node.x, cy);
                poly.closePath();
                g.setColor(Color.WHITE);
                g.fill(poly);
                g.setColor(Color.BLACK);
                g.draw(poly);
                drawCenteredLines(g, cx, cy, node.label, labelFont);
            }
            case IO -> {
                double slant = Math.min(16.0, node.width * 0.14);
                Path2D poly = new Path2D.Double();
                poly.moveTo(node.x + slant, node.y);
                poly.lineTo(node.x + node.width, node.y);
                poly.lineTo(node.x + node.width - slant, node.y + node.height);
                poly.lineTo(node.x, node.y + node.height);
                poly.closePath();
                g.setColor(Color.WHITE);
                g.fill(poly);
                g.setColor(Color.BLACK);
                g.draw(poly);
                drawCenteredLines(g, node.x + node.width / 2.0, node.y + node.height / 2.0, node.label, labelFont);
            }
            case TREE_NODE -> {
                g.setColor(Color.WHITE);
                g.fillOval((int) Math.round(node.x), (int) Math.round(node.y),
                        (int) Math.round(node.width), (int) Math.round(node.height));
                g.setColor(Color.BLACK);
                g.drawOval((int) Math.round(node.x), (int) Math.round(node.y),
                        (int) Math.round(node.width), (int) Math.round(node.height));
                drawCenteredLines(g, node.x + node.width / 2.0, node.y + node.height / 2.0, node.label, boldFont);
            }
        }
    }

    private void drawCenteredLines(Graphics2D g, double cx, double cy, String text, Font font) {
        if (text == null || text.isBlank()) return;
        g.setColor(Color.BLACK);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        String[] lines = text.split("\\R");
        int lineH = fm.getHeight();
        double topBaseline = cy - ((lines.length * lineH) / 2.0) + fm.getAscent();
        for (int i = 0; i < lines.length; i++) {
            int tw = fm.stringWidth(lines[i]);
            g.drawString(lines[i], (float) (cx - tw / 2.0), (float) (topBaseline + i * lineH));
        }
    }
}
