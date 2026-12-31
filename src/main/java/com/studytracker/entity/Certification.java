package com.studytracker.entity;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@EntityListeners(AuditingEntityListener.class)
@Entity
@Table(name = "certifications", schema = "study")
public class Certification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE)
    private LocalDate examDate;

    @Column(nullable = false)
    private int targetMinutes;

    @Column(nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private LearningStatus status;

    @Column(nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private ExamResult result;

    @Column(nullable = false, updatable = false)
    @CreatedDate
    private Instant createdAt;

    @Column(nullable = false)
    @LastModifiedDate
    private Instant updatedAt;

    protected Certification() {}

    public Certification(String name, LocalDate examDate, int targetMinutes,
                         LearningStatus status, ExamResult result) {
        setDetails(name, examDate, targetMinutes, status, result);
    }

    public void update(String name, LocalDate examDate, int targetMinutes,
                       LearningStatus status, ExamResult result) {
        setDetails(name, examDate, targetMinutes, status, result);
    }

    private void setDetails(String name, LocalDate examDate, int targetMinutes,
                            LearningStatus status, ExamResult result) {
        this.name = name;
        this.examDate = examDate;
        this.targetMinutes = targetMinutes;
        this.status = status;
        this.result = result;
    }

    public Instant getUpdatedAt() { return updatedAt; }
    public Long getId() { return id; }
    public String getName() { return name; }
    public LocalDate getExamDate() { return examDate; }
    public int getTargetMinutes() { return targetMinutes; }
    public LearningStatus getStatus() { return status; }
    public ExamResult getResult() { return result; }
}
