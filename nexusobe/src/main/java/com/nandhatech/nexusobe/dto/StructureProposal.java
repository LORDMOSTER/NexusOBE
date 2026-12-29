package com.nandhatech.nexusobe.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class StructureProposal {
    public String courseCodeGuess;
    public String examTypeGuess;
    public String summaryHeadline;
    public List<SectionProposal> sections = new ArrayList<>();

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SectionProposal {
        public String name;
        public Integer expectedCount;
        public Integer marksEach;
        public Integer totalMarks;
        public boolean hasAlternatives;

        public SectionProposal() {}

        public SectionProposal(String name, Integer expectedCount, Integer marksEach, Integer totalMarks, boolean hasAlternatives) {
            this.name = name;
            this.expectedCount = expectedCount;
            this.marksEach = marksEach;
            this.totalMarks = totalMarks;
            this.hasAlternatives = hasAlternatives;
        }
    }
}
