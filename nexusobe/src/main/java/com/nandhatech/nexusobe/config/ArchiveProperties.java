package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalTime;

@Component
@ConfigurationProperties(prefix = "nexus.archive")
public class ArchiveProperties {

    private int workers = 1;
    private int queueCapacity = 20;
    private int pageParallelism = 2;
    private int lowDpi = 110;
    private boolean backfillCompleted = false;
    private SessionEnd sessionEnd = new SessionEnd();
    private Readiness readiness = new Readiness();

    public static class SessionEnd {
        private String fn = "12:30";
        private String an = "16:30";

        public String getFn() { return fn; }
        public void setFn(String fn) { this.fn = fn; }

        public String getFN() { return fn; }
        public void setFN(String fn) { this.fn = fn; }

        public String getAn() { return an; }
        public void setAn(String an) { this.an = an; }

        public String getAN() { return an; }
        public void setAN(String an) { this.an = an; }

        public LocalTime resolveEndTime(String session) {
            String raw = "AN".equalsIgnoreCase(session != null ? session.trim() : "") ? an : fn;
            try {
                return LocalTime.parse(raw != null ? raw.trim() : "12:30");
            } catch (Exception e) {
                return "AN".equalsIgnoreCase(session != null ? session.trim() : "")
                        ? LocalTime.of(16, 30)
                        : LocalTime.of(12, 30);
            }
        }
    }

    public static class Readiness {
        private double lowThreshold = 70.0;
        private double readyThreshold = 95.0;

        public double getLowThreshold() { return lowThreshold; }
        public void setLowThreshold(double lowThreshold) { this.lowThreshold = lowThreshold; }

        public double getReadyThreshold() { return readyThreshold; }
        public void setReadyThreshold(double readyThreshold) { this.readyThreshold = readyThreshold; }
    }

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

    public boolean isBackfillCompleted() {
        return backfillCompleted;
    }

    public void setBackfillCompleted(boolean backfillCompleted) {
        this.backfillCompleted = backfillCompleted;
    }

    public SessionEnd getSessionEnd() {
        return sessionEnd;
    }

    public void setSessionEnd(SessionEnd sessionEnd) {
        this.sessionEnd = sessionEnd != null ? sessionEnd : new SessionEnd();
    }

    public Readiness getReadiness() {
        return readiness;
    }

    public void setReadiness(Readiness readiness) {
        this.readiness = readiness != null ? readiness : new Readiness();
    }
}
