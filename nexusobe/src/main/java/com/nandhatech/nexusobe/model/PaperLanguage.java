package com.nandhatech.nexusobe.model;

public enum PaperLanguage {
    EN,
    TA,
    BILINGUAL;

    public static PaperLanguage parseOrDefault(String raw) {
        if (raw == null || raw.isBlank()) return EN;
        String clean = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if ("TA".equals(clean) || "TAMIL".equals(clean)) return TA;
        if ("BILINGUAL".equals(clean) || "EN_TA".equals(clean) || "EN+TA".equals(clean)) return BILINGUAL;
        return EN;
    }
}
