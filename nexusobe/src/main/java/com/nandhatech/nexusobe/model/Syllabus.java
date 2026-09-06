package com.nandhatech.nexusobe.model;
import jakarta.persistence.*;

@Entity
@Table(name="syllabuses")
public class Syllabus {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name="module_name", nullable=false)
    private String moduleName;

    @Column(name="description", columnDefinition="TEXT")
    private String description;

    @ManyToOne
    @JoinColumn(name="subject_code", nullable=false)
    private Subject subject;

    public Syllabus() {}

    public Syllabus(String moduleName, String description, Subject subject) {
        this.moduleName = moduleName;
        this.description = description;
        this.subject = subject;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getModuleName() { return moduleName; }
    public void setModuleName(String moduleName) { this.moduleName = moduleName; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Subject getSubject() { return subject; }
    public void setSubject(Subject subject) { this.subject = subject; }
}
