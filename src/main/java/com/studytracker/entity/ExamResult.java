package com.studytracker.entity;

public enum ExamResult {
    NOT_TAKEN("未受験"), PASSED("合格"), FAILED("不合格");

    private final String label;

    ExamResult(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
