package com.nandhatech.nexusobe.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "nexus.features")
public class FeatureFlagsProperties {

    private boolean questionBank = false;
    private boolean courseAllocation = false;

    public boolean isQuestionBank() { return questionBank; }
    public void setQuestionBank(boolean questionBank) { this.questionBank = questionBank; }

    public boolean isCourseAllocation() { return courseAllocation; }
    public void setCourseAllocation(boolean courseAllocation) { this.courseAllocation = courseAllocation; }
}
