package com.studytracker.entity;

public enum MaterialType {
    REFERENCE_BOOK("参考書"), WORKBOOK("問題集"), UDEMY("Udemy"), YOUTUBE("YouTube"),
    WEBSITE("Webサイト"), PAST_EXAM("過去問"), OTHER("その他");

    private final String label;
    MaterialType(String label) { this.label = label; }
    public String getLabel() { return label; }
}
