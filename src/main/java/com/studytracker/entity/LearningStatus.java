package com.studytracker.entity;

public enum LearningStatus {
    NOT_STARTED("未着手"), IN_PROGRESS("学習中"), COMPLETED("完了");

    private final String label;

    LearningStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
