package com.studytracker.entity;

public enum StudyCategory {
    TEXTBOOK("参考書"), VIDEO_COURSE("動画講座"), PRACTICE("問題演習"),
    MOCK_EXAM("模擬試験"), HANDS_ON("ハンズオン"), OTHER("その他");

    private final String label;

    StudyCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
