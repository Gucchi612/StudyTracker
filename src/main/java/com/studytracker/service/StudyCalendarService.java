package com.studytracker.service;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.studytracker.dto.CalendarQuery;
import com.studytracker.dto.StudyCalendarView;
import com.studytracker.dto.StudyCalendarView.Day;
import com.studytracker.dto.StudyCalendarView.DayDetails;
import com.studytracker.dto.StudyRecordView;
import com.studytracker.form.StudyRecordForm;
import com.studytracker.repository.StudyRecordRepository;
import com.studytracker.repository.StudyRecordRepository.DailyTotal;
import org.springframework.data.domain.PageRequest;

final class StudyCalendarService {
    private static final int PAGE_SIZE = 50;
    private final StudyRecordRepository records;

    StudyCalendarService(StudyRecordRepository records) {
        this.records = records;
    }

    StudyCalendarView calendar(CalendarQuery query, LocalDate today, List<CertificationService.Detail> items) {
        var notices = new ArrayList<String>();
        var current = YearMonth.from(today);
        var month = current;
        if (query.month() != null) {
            try {
                if (!query.month().matches("[0-9]{4}-[0-9]{2}")) throw new DateTimeException("年月形式");
                var requested = YearMonth.parse(query.month());
                if (requested.getYear() < 1 || requested.isAfter(current)) throw new DateTimeException("年月範囲");
                month = requested;
            } catch (DateTimeException ex) {
                notices.add("指定の年月は表示できないため、今月を表示しました。");
            }
        }
        Long id = StudyRecordForm.parseId(query.certificationId());
        if (query.certificationId() != null && (id == null || !contains(items, id))) {
            notices.add("指定の資格が見つからないため、すべての資格を表示しました。");
            id = null;
        }

        LocalDate selected = null;
        if (notices.isEmpty() && query.date() != null) {
            try {
                var date = LocalDate.parse(query.date());
                if (!YearMonth.from(date).equals(month)
                        || date.isAfter(today) || !date.toString().equals(query.date())) {
                    throw new DateTimeException("日付範囲");
                }
                selected = date;
            } catch (DateTimeException ex) {
                notices.add("指定の日付は選択できません。");
            }
        }

        var totals = new HashMap<LocalDate, DailyTotal>();
        long minutes = 0;
        if (!items.isEmpty()) {
            var start = month.atDay(1);
            var end = month.equals(current) ? today : month.atEndOfMonth();
            var rows = id == null ? records.daily(start, end) : records.dailyFor(start, end, id);
            for (var row : rows) {
                totals.put(row.date(), row);
                minutes = Math.addExact(minutes, row.minutes());
            }
        }
        var cells = new ArrayList<Day>();
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        int size = Math.ceilDiv(offset + month.lengthOfMonth(), 7) * 7;
        for (int i = 0; i < size; i++) {
            int number = i - offset + 1;
            if (!month.isValidDay(number)) {
                cells.add(new Day(null, 0, 0, false, false, false));
                continue;
            }
            var date = month.atDay(number);
            var row = totals.get(date);
            long value = row == null ? 0 : row.minutes();
            cells.add(new Day(date, value, level(value), date.equals(today), date.isAfter(today), date.equals(selected)));
        }
        var details = selected == null ? null : details(selected, id, totals.get(selected), query.detailPage());
        return new StudyCalendarView(month, current, id, cells, totals.size(), minutes, details, notices);
    }

    private static boolean contains(List<CertificationService.Detail> items, long id) {
        return items.stream().anyMatch(detail -> detail.item().id() == id);
    }

    static int level(long minutes) {
        if (minutes == 0) return 0;
        if (minutes < 30) return 1;
        if (minutes < 60) return 2;
        return minutes < 120 ? 3 : 4;
    }

    static int page(String input, int pages) {
        if (input == null || !input.matches("[0-9]+")) return 1;
        long value = 0;
        for (int i = 0; i < input.length(); i++) {
            value = value * 10 + input.charAt(i) - '0';
            if (value >= pages) return pages;
        }
        return Math.max(1, (int) value);
    }

    private DayDetails details(LocalDate date, Long id, DailyTotal row, String requested) {
        if (row == null) return new DayDetails(date, 0, 0, 1, 1, List.of());
        // 同一スナップショットの日別件数で補正し、範囲外ページの再検索を避ける。
        int pages = Math.toIntExact(Math.ceilDiv(row.count(), PAGE_SIZE));
        int page = page(requested, pages);
        var request = PageRequest.of(page - 1, PAGE_SIZE);
        var results = id == null ? records.onDate(date, request) : records.onDateFor(date, id, request);
        return new DayDetails(date, row.minutes(), row.count(), page, pages,
                results.stream().map(StudyRecordView::from).toList());
    }
}
