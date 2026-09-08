package com.nandhatech.nexusobe.dto;

public class FacultyStatsDTO {
    private long coursesAssigned;
    private long questionsContributed;
    private long examsDrafted;

    public FacultyStatsDTO() {}

    public FacultyStatsDTO(long coursesAssigned, long questionsContributed, long examsDrafted) {
        this.coursesAssigned = coursesAssigned;
        this.questionsContributed = questionsContributed;
        this.examsDrafted = examsDrafted;
    }

    public long getCoursesAssigned() { return coursesAssigned; }
    public void setCoursesAssigned(long coursesAssigned) { this.coursesAssigned = coursesAssigned; }
    public long getQuestionsContributed() { return questionsContributed; }
    public void setQuestionsContributed(long questionsContributed) { this.questionsContributed = questionsContributed; }
    public long getExamsDrafted() { return examsDrafted; }
    public void setExamsDrafted(long examsDrafted) { this.examsDrafted = examsDrafted; }
}
