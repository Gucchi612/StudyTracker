package com.studytracker.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.studytracker.dto.CalendarQuery;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class StudyCalendarServiceTest {
    private final StudyCalendarService service = new StudyCalendarService(null);
    private final LocalDate today = LocalDate.of(2026, 12, 15);

    @ParameterizedTest
    @CsvSource({"0,0", "1,1", "29,1", "30,2", "59,2", "60,3", "119,3", "120,4", "1440,4", "1600,4",
            "2147483648,4"})
    void fixedLevels(long minutes, int level) {
        assertEquals(level, StudyCalendarService.level(minutes));
    }

    @ParameterizedTest
    @CsvSource({"2021-02,28,4", "2024-02,29,5", "2026-04,30,5", "2026-08,31,6",
            "1900-02,28,5", "2000-02,29,5", "0001-01,31,5", "2026-12,31,5"})
    void grid(String month, int days, int weeks) {
        var view = service.calendar(new CalendarQuery(month, null, month + "-01", null), today, List.of());
        assertEquals(weeks * 7, view.cells().size());
        int count = 0;
        for (int i = 0; i < view.cells().size(); i++) {
            var cell = view.cells().get(i);
            if (cell.date() == null) continue;
            assertEquals(YearMonth.parse(month).atDay(++count), cell.date());
            assertEquals(i % 7 + 1, cell.date().getDayOfWeek().getValue());
            assertEquals(today.equals(cell.date()), cell.today());
            assertEquals(today.isBefore(cell.date()), cell.future());
            assertEquals(0, cell.minutes());
            assertEquals(count == 1, cell.selected());
        }
        assertEquals(days, count);
        assertEquals(0, view.details().count());
        assertEquals(month.equals("0001-01"), view.previous() == null);
        assertEquals(month.equals("2026-12"), view.next() == null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0000-01", "2027-01", "2026-13", "2026-00", "2026-1", "x", "", "-001-12"})
    void invalidMonthClearsSelection(String month) {
        var view = service.calendar(new CalendarQuery(month, null, "2026-12-01", "2"), today, List.of());
        assertEquals(YearMonth.from(today), view.month());
        assertNull(view.details());
        assertFalse(view.notices().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"0,1", "-1,1", "1,1", "2,2", "3,3", "4,3", "0002,2", "x,1", "999x,1", "999999999999999999999,3"})
    void pageBounds(String input, int page) {
        assertEquals(page, StudyCalendarService.page(input, 3));
    }
}
