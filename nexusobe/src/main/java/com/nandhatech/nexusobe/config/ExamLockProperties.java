package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.exam-lock")
public class ExamLockProperties {

    private long ttlSeconds = 90L;

    public long getTtlSeconds() {
        return Math.max(15L, ttlSeconds);
    }

    public void setTtlSeconds(long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }
}
