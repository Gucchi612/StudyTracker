package com.studytracker.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "study_records", schema = "study")
@EntityListeners(AuditingEntityListener.class)
public class StudyRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "certification_id", nullable = false, updatable = false)
    private Certification certification;

    @Column(nullable = false)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE)
    private LocalDate studyDate;

    @Column(nullable = false)
    private int durationMinutes;

    @Column(length = 1000)
    private String memo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private StudyCategory category;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(nullable = false)
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "material_id")
    private LearningMaterial material;

    public LearningMaterial getMaterial() { return material; }
    public void setMaterial(LearningMaterial material) { this.material = material; }

    protected StudyRecord() {}

    public StudyRecord(Certification certification, LocalDate studyDate, int durationMinutes,
                       String memo, StudyCategory category) {
        this.certification = certification;
        this.studyDate = studyDate;
        this.durationMinutes = durationMinutes;
        this.memo = memo;
        this.category = category;
    }

    public void update(LocalDate studyDate, int durationMinutes, String memo, StudyCategory category) {
        this.studyDate = studyDate;
        this.durationMinutes = durationMinutes;
        // 空のテキスト欄を再送しただけなら既存のNULLと空文字の区別を維持する。
        if (!Objects.toString(this.memo, "").equals(Objects.toString(memo, ""))) {
            this.memo = memo;
        }
        this.category = category;
    }

    public Instant getUpdatedAt() { return updatedAt; }
    public Long getId() { return id; }
    public Certification getCertification() { return certification; }
    public LocalDate getStudyDate() { return studyDate; }
    public int getDurationMinutes() { return durationMinutes; }
    public String getMemo() { return memo; }
    public StudyCategory getCategory() { return category; }
}
