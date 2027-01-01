package com.studytracker.entity;

import java.time.Instant;
import jakarta.persistence.*;
import org.hibernate.annotations.Formula;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(schema="study", name="learning_materials")
@EntityListeners(AuditingEntityListener.class)
public class LearningMaterial {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(nullable=false, updatable=false)
    private long certificationId;
    @Column(nullable=false, length=100)
    private String name;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=32)
    private MaterialType materialType;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=32)
    private LearningStatus status;
    @Column(length=2048)
    private String materialUrl;
    @Column(length=100)
    private String author;
    @Column(length=1000)
    private String memo;
    @CreatedDate @Column(updatable=false, nullable=false)
    private Instant createdAt;
    @LastModifiedDate @Column(nullable=false)
    private Instant updatedAt;

    @Formula("""
            (select case when count(*) > 1 then count(case when m.id <= id then 1 end) else 0 end
             from study.learning_materials m where m.certification_id = certification_id and m.name = name)
            """)
    private long ordinal;

    protected LearningMaterial() {}
    public LearningMaterial(long certificationId) { this.certificationId = certificationId; }

    public void update(String name, MaterialType type, LearningStatus status, String url, String author, String memo) {
        this.name = name;
        this.materialType = type;
        this.status = status;
        this.materialUrl = url;
        this.author = author;
        this.memo = memo;
    }
    public void markImageChanged(Instant time) { updatedAt = time; }
    public Long getId() { return id; }
    public long getCertificationId() { return certificationId; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String displayName() { return ordinal == 0 ? name : name + "（" + ordinal + "）"; }
}
