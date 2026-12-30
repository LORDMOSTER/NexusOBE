package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalTime;

@Component
@ConfigurationProperties(prefix = "nexus.vault")
public class VaultProperties {

    private SessionStart sessionStart = new SessionStart();

    public static class SessionStart {
        private String fn = "09:30";
        private String an = "14:00";

        public String getFn() { return fn; }
        public void setFn(String fn) { this.fn = fn; }

        public String getFN() { return fn; }
        public void setFN(String fn) { this.fn = fn; }

        public String getAn() { return an; }
        public void setAn(String an) { this.an = an; }

        public String getAN() { return an; }
        public void setAN(String an) { this.an = an; }

        public LocalTime resolveStartTime(String session) {
            boolean isAn = session != null && "AN".equalsIgnoreCase(session.trim());
            String raw = isAn ? an : fn;
            try {
                return LocalTime.parse(raw != null ? raw.trim() : (isAn ? "14:00" : "09:30"));
            } catch (Exception e) {
                return isAn ? LocalTime.of(14, 0) : LocalTime.of(9, 30);
            }
        }
    }

    public SessionStart getSessionStart() {
        return sessionStart;
    }

    public void setSessionStart(SessionStart sessionStart) {
        if (sessionStart != null) {
            this.sessionStart = sessionStart;
        }
    }
}
