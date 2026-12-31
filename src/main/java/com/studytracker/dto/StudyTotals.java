package com.studytracker.dto;

public record StudyTotals(long total, long week, long month) {
    public static final StudyTotals ZERO = new StudyTotals(0, 0, 0);

    public StudyTotals plus(StudyTotals other) {
        return new StudyTotals(Math.addExact(total, other.total), Math.addExact(week, other.week),
                Math.addExact(month, other.month));
    }

    public String totalTime() { return CertificationView.formatMinutes(total); }
    public String weekTime() { return CertificationView.formatMinutes(week); }
    public String monthTime() { return CertificationView.formatMinutes(month); }
}
