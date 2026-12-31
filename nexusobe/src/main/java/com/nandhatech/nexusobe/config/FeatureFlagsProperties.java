package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.features")
public class FeatureFlagsProperties {

    private boolean questionBank = true;
    private boolean courseAllocation = true;
    private boolean figures = true;

    public boolean isQuestionBank() { return questionBank; }
    public void setQuestionBank(boolean questionBank) { this.questionBank = questionBank; }

    public boolean isCourseAllocation() { return courseAllocation; }
    public void setCourseAllocation(boolean courseAllocation) { this.courseAllocation = courseAllocation; }

    public boolean isFigures() { return figures; }
    public void setFigures(boolean figures) { this.figures = figures; }
}
