package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.layout")
public class LayoutProperties {

    private int minFragmentPercent = 15;
    private int maxFigureHeightPercent = 30;
    private int lowFillWarnPercent = 60;

    public int getMinFragmentPercent() { return minFragmentPercent; }
    public void setMinFragmentPercent(int minFragmentPercent) {
        this.minFragmentPercent = Math.max(5, Math.min(40, minFragmentPercent));
    }

    public int getMaxFigureHeightPercent() { return maxFigureHeightPercent; }
    public void setMaxFigureHeightPercent(int maxFigureHeightPercent) {
        this.maxFigureHeightPercent = Math.max(15, Math.min(50, maxFigureHeightPercent));
    }

    public int getLowFillWarnPercent() { return lowFillWarnPercent; }
    public void setLowFillWarnPercent(int lowFillWarnPercent) {
        this.lowFillWarnPercent = Math.max(20, Math.min(90, lowFillWarnPercent));
    }
}
