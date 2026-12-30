package com.studytracker.form;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Map;

import com.studytracker.entity.ExamResult;
import com.studytracker.entity.LearningStatus;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;
import org.hibernate.validator.constraints.Range;

public record CertificationForm(
        @NotEmpty(message = NAME_ERROR)
        @CodePointLength(max = 100, message = NAME_ERROR)
        @Pattern(regexp = "[^\\x00]*", message = "資格名に使用できない文字が含まれています")
        String name,
        String examDate,
        @NotEmpty(message = TIME_ERROR)
        @Pattern(regexp = "[0-9]+", message = TIME_ERROR)
        @Range(min = 1, max = 60000, message = TIME_ERROR)
        String targetMinutes,
        String status,
        String result) {
    private static final String NAME_ERROR = "資格名は1〜100文字で入力してください";
    private static final String TIME_ERROR = "目標は1〜60,000分の整数で入力してください";

    public CertificationForm {
        // DEC-018で指定された3文字だけを両端から取り除く。
        if (name != null) {
            int start = 0;
            int end = name.length();
            while (start < end && " 　\t".indexOf(name.charAt(start)) >= 0) {
                start++;
            }
            while (start < end && " 　\t".indexOf(name.charAt(end - 1)) >= 0) {
                end--;
            }
            name = name.substring(start, end);
        }
    }

    public void checkSelectionsAndDate(Map<String, String> errors) {
        if (Arrays.stream(LearningStatus.values()).noneMatch(value -> value.name().equals(status))) {
            errors.put("status", "未着手・学習中・完了から選択してください");
        }
        if (Arrays.stream(ExamResult.values()).noneMatch(value -> value.name().equals(result))) {
            errors.put("result", "未受験・合格・不合格から選択してください");
        }
        try {
            date();
        } catch (DateTimeException ex) {
            errors.put("examDate", "実在する日付を入力してください");
        }
    }

    public LocalDate date() {
        if (examDate == null || examDate.isEmpty()) {
            return null;
        }
        if (!examDate.matches("[0-9]{4,7}-[0-9]{2}-[0-9]{2}")) {
            throw new DateTimeException("日付の形式が不正です");
        }
        LocalDate date = LocalDate.parse(examDate.length() > 10 ? "+" + examDate : examDate);
        // HTML日付入力とPostgreSQL DATEの両方で扱える範囲に限る。
        if (date.getYear() < 1 || date.getYear() > 5874897) {
            throw new DateTimeException("日付を保存できません");
        }
        return date;
    }

    public LearningStatus learningStatus() { return LearningStatus.valueOf(status); }
    public ExamResult examResult() { return ExamResult.valueOf(result); }
}
