package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.archive")
public class ArchiveProperties {

    private int workers = 2;
    private int queueCapacity = 20;
    private int pageParallelism = 2;
    private int lowDpi = 110;

    public int getWorkers() {
        return Math.max(1, workers);
    }

    public void setWorkers(int workers) {
        this.workers = workers;
    }

    public int getQueueCapacity() {
        return Math.max(1, queueCapacity);
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public int getPageParallelism() {
        return Math.max(1, pageParallelism);
    }

    public void setPageParallelism(int pageParallelism) {
        this.pageParallelism = pageParallelism;
    }

    public int getLowDpi() {
        return Math.max(72, lowDpi);
    }

    public void setLowDpi(int lowDpi) {
        this.lowDpi = lowDpi;
    }
}
