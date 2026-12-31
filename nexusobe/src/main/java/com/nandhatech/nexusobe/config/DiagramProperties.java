package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.diagrams")
public class DiagramProperties {

    private boolean enabled = true;
    private int cooldownExams = 2;
    private boolean autoInPlanner = false;
    private int canvasMaxWidth = 800;
    private int canvasMaxHeight = 500;
    private int canvasMargin = 20;
    private int maxCircuitTries = 200;
    private int maxFlowchartAiRetries = 2;
    private int maxFlowchartNodes = 12;
    private int maxLabelLength = 24;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public int getCooldownExams() { return Math.max(0, cooldownExams); }
    public void setCooldownExams(int cooldownExams) { this.cooldownExams = cooldownExams; }

    public boolean isAutoInPlanner() { return autoInPlanner; }
    public void setAutoInPlanner(boolean autoInPlanner) { this.autoInPlanner = autoInPlanner; }

    public int getCanvasMaxWidth() { return Math.max(320, Math.min(800, canvasMaxWidth)); }
    public void setCanvasMaxWidth(int canvasMaxWidth) { this.canvasMaxWidth = canvasMaxWidth; }

    public int getCanvasMaxHeight() { return Math.max(220, Math.min(500, canvasMaxHeight)); }
    public void setCanvasMaxHeight(int canvasMaxHeight) { this.canvasMaxHeight = canvasMaxHeight; }

    public int getCanvasMargin() { return Math.max(10, Math.min(40, canvasMargin)); }
    public void setCanvasMargin(int canvasMargin) { this.canvasMargin = canvasMargin; }

    public int getMaxCircuitTries() { return Math.max(10, maxCircuitTries); }
    public void setMaxCircuitTries(int maxCircuitTries) { this.maxCircuitTries = maxCircuitTries; }

    public int getMaxFlowchartAiRetries() { return Math.max(0, Math.min(4, maxFlowchartAiRetries)); }
    public void setMaxFlowchartAiRetries(int maxFlowchartAiRetries) { this.maxFlowchartAiRetries = maxFlowchartAiRetries; }

    public int getMaxFlowchartNodes() { return Math.max(4, Math.min(12, maxFlowchartNodes)); }
    public void setMaxFlowchartNodes(int maxFlowchartNodes) { this.maxFlowchartNodes = maxFlowchartNodes; }

    public int getMaxLabelLength() { return Math.max(8, Math.min(32, maxLabelLength)); }
    public void setMaxLabelLength(int maxLabelLength) { this.maxLabelLength = maxLabelLength; }
}
