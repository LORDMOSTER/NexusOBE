package com.nandhatech.nexusobe.diagram;

public enum DiagramType {
    CIRCUIT,
    FLOWCHART,
    TREE;

    public String toFigureType() {
        return switch (this) {
            case CIRCUIT -> "CIRCUIT";
            case FLOWCHART -> "FLOWCHART";
            case TREE -> "DATA_STRUCTURE";
        };
    }

    public static DiagramType parseNullable(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase().replace('-', '_').replace(' ', '_');
        for (DiagramType dt : values()) {
            if (dt.name().equals(norm)) return dt;
        }
        if (norm.contains("CIRCUIT")) return CIRCUIT;
        if (norm.contains("FLOW")) return FLOWCHART;
        if (norm.contains("TREE") || norm.contains("BST")) return TREE;
        return null;
    }
}
