package com.studytracker.dto;

import java.time.Instant;

import com.studytracker.entity.StudyRecord;

public record StudyRecordView(long id, CertificationView certification, String studyDate,
                              String duration, String memo, String category, Instant updatedAt, String materialName, Long materialId) {
    public static StudyRecordView from(StudyRecord record) {
        return new StudyRecordView(record.getId(), CertificationView.from(record.getCertification()),
                record.getStudyDate().toString().replace('-', '/'),
                CertificationView.formatMinutes(record.getDurationMinutes()),
                record.getMemo(), record.getCategory().getLabel(), record.getUpdatedAt(),
                record.getMaterial() == null ? null : record.getMaterial().displayName(),
                record.getMaterial() == null ? null : record.getMaterial().getId());
    }
}
