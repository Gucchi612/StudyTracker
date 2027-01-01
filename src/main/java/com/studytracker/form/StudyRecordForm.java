package com.studytracker.form;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Map;

import com.studytracker.entity.StudyCategory;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;
import org.hibernate.validator.constraints.Range;

public record StudyRecordForm(
        String certificationId,
        String studyDate,
        @NotEmpty(message = TIME_ERROR)
        @Pattern(regexp = "[0-9]+", message = TIME_ERROR)
        @Range(min = 1, max = 1440, message = TIME_ERROR)
        String durationMinutes,
        @CodePointLength(max = 1000, message = "学習内容は1,000文字以内で入力してください")
        @Pattern(regexp = "[^\\x00]*", message = "使用できない文字が含まれています")
        String memo,
        String category, String materialId) {
    public StudyRecordForm(String certificationId, String studyDate, String durationMinutes, String memo, String category) {
        this(certificationId, studyDate, durationMinutes, memo, category, null);
    }
    private static final String TIME_ERROR = "1件につき1〜1,440分の整数で入力してください";

    public StudyRecordForm {
        if (memo != null) {
            memo = memo.replace("\r\n", "\n").replace('\r', '\n');
        }
    }

    public String textareaMemo() {
        // HTMLのtextarea直後の改行はブラウザで1つ読み飛ばされる。
        return memo != null && memo.startsWith("\n") ? "\n" + memo : memo;
    }

    public static Long parseId(String input) {
        if (input == null || !input.matches("[0-9]{1,19}")) {
            return null;
        }
        try {
            long id = Long.parseLong(input);
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public void checkFields(Map<String, String> errors) {
        if (materialId != null && !materialId.isEmpty() && parseId(materialId) == null)
            errors.put("materialId","教材を選び直してください。");
        if (parseId(certificationId) == null) {
            errors.put("certificationId", "登録済みの資格を選択してください");
        }
        if (date() == null) {
            errors.put("studyDate", "実在する学習日を入力してください");
        }
        if (Arrays.stream(StudyCategory.values()).noneMatch(value -> value.name().equals(category))) {
            errors.put("category", "学習方法を一覧から1つ選択してください");
        }
    }

    public LocalDate date() {
        if (studyDate == null || !studyDate.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(studyDate);
            return date.getYear() > 0 ? date : null;
        } catch (DateTimeException ex) {
            return null;
        }
    }
}
