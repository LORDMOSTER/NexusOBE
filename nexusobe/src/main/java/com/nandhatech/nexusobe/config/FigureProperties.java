package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.figures")
public class FigureProperties {

    private String storagePath = "./uploads/figures";
    private long maxBytes = 2L * 1024L * 1024L;
    private int maxDimensionPx = 4000;
    private int courseCapDefault = 4;

    public String getStoragePath() { return storagePath; }
    public void setStoragePath(String storagePath) { this.storagePath = storagePath; }

    public long getMaxBytes() { return Math.max(65536L, maxBytes); }
    public void setMaxBytes(long maxBytes) { this.maxBytes = maxBytes; }

    public int getMaxDimensionPx() { return Math.max(100, maxDimensionPx); }
    public void setMaxDimensionPx(int maxDimensionPx) { this.maxDimensionPx = maxDimensionPx; }

    public int getCourseCapDefault() { return Math.max(1, courseCapDefault); }
    public void setCourseCapDefault(int courseCapDefault) { this.courseCapDefault = courseCapDefault; }
}
