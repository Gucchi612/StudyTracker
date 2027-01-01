package com.studytracker.config;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import javax.sql.DataSource;

import com.studytracker.dto.CalendarQuery;
import com.studytracker.dto.StudyCalendarView;
import com.studytracker.form.StudyRecordForm;
import com.studytracker.repository.CertificationRepository;
import com.studytracker.repository.CertificationIconRepository;
import com.studytracker.repository.StudyRecordRepository;
import com.studytracker.service.CertificationService;
import com.studytracker.service.StudyRecordService;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class StudyCalendarIntegrationTest {
    @Autowired DataSource source;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired CertificationRepository certifications;
    @Autowired CertificationIconRepository icons;
    @Autowired StudyRecordRepository records;
    @Autowired StudyRecordService writer;

    @BeforeEach
    void verifyTarget() throws Exception {
        CheckedDataSource.verify(DataSourceUtils.getConnection(source), "studytracker_test", "studytracker_test_app");
    }

    private long owner(String status, String result) {
        return jdbc.queryForObject("""
                insert into study.certifications(name,target_minutes,status,result,created_at,updated_at)
                values ('<同名>',120,?,?,now(),now()) returning id
                """, Long.class, status, result);
    }

    private void add(long id, int count, int minutes) {
        jdbc.update("""
                insert into study.study_records(certification_id,study_date,duration_minutes,category,memo,created_at,updated_at)
                select ?,date '2024-02-29',?,'OTHER','<script>危険</script>',now(),now() from generate_series(1,?)
                """, id, minutes, count);
    }

    private MockHttpServletRequestBuilder selected() {
        return get("/dashboard").param("month", "2024-02").param("date", "2024-02-29");
    }

    private StudyCalendarView view(MockHttpServletRequestBuilder request, int expected) throws Exception {
        em.flush();
        em.clear();
        var stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long start = stats.getPrepareStatementCount();
            var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
            assertEquals(expected, stats.getPrepareStatementCount() - start);
            return (StudyCalendarView) result.getModelAndView().getModel().get("calendar");
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void jstNewYear() {
        for (int second : new int[]{-1, 0}) {
            var clock = Clock.fixed(Instant.parse("2024-12-31T15:00:00Z").plusSeconds(second), ZoneOffset.UTC);
            var reader = new CertificationService(certifications, records, icons, clock);
            var calendar = reader.dashboard(new CalendarQuery(null, null, null, null)).calendar();
            assertEquals(YearMonth.of(2025, 1).plusMonths(second), calendar.month());
            assertNull(calendar.next());
            assertEquals(1, calendar.cells().stream().filter(StudyCalendarView.Day::today).count());
            if (second == 0) {
                assertEquals(YearMonth.of(2024, 12), calendar.previous());
                assertEquals(30, calendar.cells().stream().filter(StudyCalendarView.Day::future).count());
                assertEquals(calendar.month(), reader.dashboard(new CalendarQuery("2024-12", null, null, null)).calendar().next());
            }
        }
    }

    @Test
    void allAndFiltered() throws Exception {
        assertEquals(0, view(selected(), 1).details().count());
        long id = owner("NOT_STARTED", "NOT_TAKEN");
        add(id, 2, 800);
        add(owner("IN_PROGRESS", "FAILED"), 1, 30);
        add(owner("COMPLETED", "PASSED"), 1, 60);
        var all = view(selected(), 4);
        assertEquals(1690, all.minutes());
        assertEquals(1, all.studyDays());
        assertEquals(4, all.details().count());
        var filtered = view(selected().param("certificationId", "" + id), 4);
        assertEquals(1600, filtered.minutes());
        assertEquals("26時間40分", filtered.totalTime());
        assertEquals(2, filtered.details().count());
        assertTrue(filtered.details().records().stream().allMatch(r -> r.certification().id() == id));
        assertEquals(1600, filtered.cells().stream().filter(StudyCalendarView.Day::selected).findFirst().orElseThrow().minutes());
        var result = mvc.perform(selected().param("certificationId", "" + id)).andReturn();
        String html = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(html.contains("&lt;同名&gt;（1）（試験予定日 未設定）"));
        assertTrue(html.contains("&lt;script&gt;危険&lt;/script&gt;"));
        assertFalse(html.contains("<script>危険"));
        assertTrue(html.contains("2024/02/29（木） 26時間40分"));
        var summary = (CertificationService.Dashboard) result.getModelAndView().getModel().get("dashboard");
        assertEquals(1690, summary.totals().total());
        assertEquals(3, summary.items().size());
    }

    @ParameterizedTest
    @ValueSource(ints = {50, 51, 9000})
    void pagesAndQueryCount(int count) throws Exception {
        long id = owner("COMPLETED", "PASSED");
        add(id, count, 30);
        for (String page : new String[]{"0", "bad", "1", "2", "999999999999999999999"}) {
            var view = view(selected().param("detailPage", page).param("certificationId", "" + id), 4);
            var details = view.details();
            int pages = Math.ceilDiv(count, 50);
            int expected = page.startsWith("9") ? pages : page.equals("2") ? Math.min(2, pages) : 1;
            assertEquals(expected, details.page());
            assertEquals(pages, details.pages());
            assertEquals(count, details.count());
            assertEquals(30L * count, view.minutes());
            assertEquals(view.minutes(), details.minutes());
            assertEquals(1, view.studyDays());
            var rows = details.records();
            assertEquals(Math.min(50, count - (expected - 1) * 50), rows.size());
            long last = jdbc.queryForObject("select max(id) from study.study_records", Long.class);
            for (int i = 0; i < rows.size(); i++) assertEquals(last - (expected - 1) * 50 - i, rows.get(i).id());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0001-01", "2021-02", "2024-02", "2024-04", "2024-12"})
    void monthAndFilterUseThreeQueries(String month) throws Exception {
        long id = owner("IN_PROGRESS", "FAILED");
        add(id, 2, 30);
        var all = view(get("/dashboard").param("month", month), 3);
        var filtered = view(get("/dashboard").param("month", month).param("certificationId", "" + id), 3);
        assertEquals(YearMonth.parse(month), filtered.month());
        assertEquals(id, filtered.certificationId());
        assertEquals(month.equals("2024-02") ? 60 : 0, all.minutes());
        assertEquals(all.minutes(), filtered.minutes());
        assertNull(filtered.details());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "999999999999999999999", "x", "<script>", "9223372036854775807"})
    void invalidId(String id) throws Exception {
        var view = view(selected().param("certificationId", id), 1);
        assertNull(view.certificationId());
        assertNull(view.details());
        assertFalse(view.notices().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2024-02-30", "2024-03-01", "9999-01-01", "bad", ""})
    void invalidDate(String date) throws Exception {
        var view = view(get("/dashboard").param("month", "2024-02").param("date", date), 1);
        assertNull(view.details());
        assertFalse(view.notices().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"date", "month", "certificationId"})
    void duplicate(String key) throws Exception {
        var view = view(selected().param(key, "1", "2"), 1);
        assertFalse(view.notices().isEmpty());
        assertNull(view.details());
    }

    @Test
    void changesAndDeletion() throws Exception {
        long id = owner("NOT_STARTED", "NOT_TAKEN");
        var form = new StudyRecordForm("" + id, "2024-02-29", "30", "", "OTHER");
        assertEquals(StudyRecordService.Registration.SAVED, writer.register(form));
        var row = view(selected(), 4).details().records().getFirst();
        assertEquals(StudyRecordService.Update.SAVED, writer.update(row.id(),
                new StudyRecordForm("" + id, "2024-02-12", "60", "", "OTHER")));
        var moved = view(selected(), 3);
        assertEquals(0, moved.details().count());
        assertEquals(60, moved.minutes());
        var newRow = view(get("/dashboard?month=2024-02&date=2024-02-12"), 4).details().records().getFirst();
        assertEquals(StudyRecordService.Deletion.DELETED, writer.delete(row.id(), newRow.updatedAt()));
        assertEquals(0, view(selected(), 3).studyDays());
        jdbc.update("delete from study.certifications where id = ?", id);
        assertNull(view(selected().param("certificationId", "" + id), 1).details());
    }
}
