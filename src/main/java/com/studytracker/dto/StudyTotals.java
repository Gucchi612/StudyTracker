package com.studytracker.dto;

public record StudyTotals(long total, long week, long month) {
    public String totalTime() { return CertificationView.formatMinutes(total); }
    public String weekTime() { return CertificationView.formatMinutes(week); }
    public String monthTime() { return CertificationView.formatMinutes(month); }
}
