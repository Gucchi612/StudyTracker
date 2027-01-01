package com.studytracker.dto;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public record StudyCalendarView(YearMonth month, YearMonth current, Long certificationId,
                                List<Day> cells, int studyDays, long minutes,
                                DayDetails details, List<String> notices) {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu/MM/dd（E）", Locale.JAPANESE);

    public record Day(LocalDate date, long minutes, int level, boolean today, boolean future, boolean selected) {
        public String label() { return DATE.format(date) + " " + CertificationView.formatMinutes(minutes); }
    }

    public record DayDetails(LocalDate date, long minutes, long count, int page, int pages,
                             List<StudyRecordView> records) {
        public String label() { return DATE.format(date); }
        public String totalTime() { return CertificationView.formatMinutes(minutes); }
    }

    public String totalTime() { return CertificationView.formatMinutes(minutes); }
    public YearMonth previous() { return month.equals(YearMonth.of(1, 1)) ? null : month.minusMonths(1); }
    public YearMonth next() { return month.equals(current) ? null : month.plusMonths(1); }

    // 値は検証済みの年月・日付・数値だけに限定する。
    public String monthUrl(YearMonth target) {
        return "/dashboard?month=" + target + (certificationId == null ? "" : "&certificationId=" + certificationId);
    }

    public String dateUrl(LocalDate date) { return monthUrl(month) + "&date=" + date; }
    public String pageUrl(int page) { return dateUrl(details.date()) + "&detailPage=" + page; }
}
