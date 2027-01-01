package com.studytracker.dto;

import java.time.Instant;
import java.time.LocalDate;
import com.studytracker.entity.LearningStatus;
import com.studytracker.entity.MaterialType;

public record LearningMaterialView(long id, long certificationId, String name, long ordinal,
        MaterialType type, LearningStatus status, String author, String materialUrl, String memo,
        Instant updatedAt, String image, long minutes, long count, LocalDate lastDay) {
    public String displayName() { return ordinal == 0 ? name : name + "（" + ordinal + "）"; }
    public String duration() { return CertificationView.formatMinutes(minutes); }
    public String statusLabel() { return status == LearningStatus.COMPLETED ? "学習完了" : status.getLabel(); }
}
