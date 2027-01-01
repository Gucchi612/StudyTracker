package com.studytracker.dto;

import java.time.Instant;

import com.studytracker.entity.Certification;
import com.studytracker.entity.LearningStatus;

public record CertificationView(long id, String name, String examDate, String targetTime,
                                LearningStatus status, String result, Instant updatedAt, long ordinal, boolean icon) {
    public static CertificationView from(Certification entity) {
        var date = entity.getExamDate();
        return new CertificationView(entity.getId(), entity.getName(),
                date == null ? "未設定" : date.toString().replace("+", "").replace('-', '/'),
                formatMinutes(entity.getTargetMinutes()), entity.getStatus(), entity.getResult().getLabel(), entity.getUpdatedAt(),
                entity.getOrdinal(), entity.hasIcon());
    }

    public String displayName() {
        return ordinal == 0 ? name : name + "（" + ordinal + "）";
    }

    public String label() {
        return displayName() + "（試験予定日 " + examDate + "）";
    }

    static String formatMinutes(long minutes) {
        if (minutes < 60) {
            return minutes + "分";
        }
        return minutes / 60 + "時間" + (minutes % 60 == 0 ? "" : minutes % 60 + "分");
    }
}
