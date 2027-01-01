package com.studytracker.config;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;

import com.studytracker.dto.StudyTotals;
import com.studytracker.entity.ExamResult;
import com.studytracker.entity.LearningStatus;
import com.studytracker.repository.CertificationRepository;
import com.studytracker.repository.CertificationIconRepository;
import com.studytracker.repository.StudyRecordRepository;
import com.studytracker.service.CertificationService;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class ProgressIntegrationTest {
    @Autowired DataSource source;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired CertificationRepository certifications;
    @Autowired CertificationIconRepository icons;
    @Autowired StudyRecordRepository records;
    @Autowired CertificationService service;

    @BeforeEach
    void verifyTarget() throws Exception {
        CheckedDataSource.verify(DataSourceUtils.getConnection(source), "studytracker_test", "studytracker_test_app");
    }

    private CertificationService at(String instant) {
        return new CertificationService(certifications, records, icons, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private long owner(String status, String result) {
        return jdbc.queryForObject("""
                insert into study.certifications(name,exam_date,target_minutes,status,result,created_at,updated_at)
                values ('同名','2024-01-01',120,?,?,now(),now()) returning id
                """, Long.class, status, result);
    }

    private long owner() { return owner("NOT_STARTED", "NOT_TAKEN"); }

    private void add(long id, String date, int minutes) {
        jdbc.update("""
                insert into study.study_records(certification_id,study_date,duration_minutes,category,created_at,updated_at)
                values (?,?,?,'OTHER',now(),now())
                """, id, LocalDate.parse(date), minutes);
    }

    private void check(CertificationService reader, long id, long total, long week, long month) {
        var expected = new StudyTotals(total, week, month);
        assertEquals(expected, reader.detail(id).orElseThrow().totals());
        assertEquals(expected, reader.overallTotals());
        var dashboard = reader.dashboard();
        assertEquals(expected, dashboard.totals());
        assertEquals(List.of(reader.detail(id).orElseThrow()), dashboard.items());
    }

    @Test
    void jstMidnightAtYearMonthAndWeekBoundary() {
        long id = owner();
        add(id, "2023-11-30", 1);
        add(id, "2023-12-01", 2);
        add(id, "2023-12-24", 4);
        add(id, "2023-12-25", 8);
        add(id, "2023-12-31", 16);
        var before = at("2023-12-31T14:59:59Z");
        check(before, id, 31, 24, 30);
        assertEquals("残り1日", before.detail(id).orElseThrow().examInfo());
        var after = at("2023-12-31T15:00:00Z");
        check(after, id, 31, 0, 0);
        assertEquals("試験当日", after.detail(id).orElseThrow().examInfo());
        add(id, "2024-01-01", 32);
        check(after, id, 63, 32, 32);
    }

    @Test
    void sundayAndMonthEndUseIndependentRanges() {
        long id = owner();
        add(id, "2024-02-29", 10);
        add(id, "2024-03-01", 20);
        add(id, "2024-03-31", 30);
        var sunday = at("2024-03-31T14:59:59Z");
        var monday = at("2024-03-31T15:00:00Z");
        check(sunday, id, 60, 30, 50);
        check(monday, id, 60, 0, 0);
        add(id, "2024-03-24", 10);
        add(id, "2024-03-25", 20);
        check(sunday, id, 90, 50, 80);
        check(monday, id, 90, 0, 0);
    }

    @Test
    void sameNameMixedResultsRemainSeparateWhenOneIsEmpty() {
        long a = owner("COMPLETED", "PASSED");
        long b = owner("IN_PROGRESS", "FAILED");
        var reader = at("2024-03-06T00:00:00Z");
        add(a, "2024-03-06", 30);
        assertEquals(new StudyTotals(30, 30, 30), reader.detail(a).orElseThrow().totals());
        assertEquals(StudyTotals.ZERO, reader.detail(b).orElseThrow().totals());
        assertEquals(new StudyTotals(30, 30, 30), reader.dashboard().totals());
        add(b, "2024-03-06", 20);
        assertEquals(new StudyTotals(20, 20, 20), reader.detail(b).orElseThrow().totals());
        assertEquals(new StudyTotals(50, 50, 50), reader.overallTotals());
        assertEquals(reader.overallTotals(), reader.dashboard().totals());
    }

    @Test
    void getCannotDeleteStudyRecord() throws Exception {
        long id = owner();
        long other = owner();
        add(id, "2024-03-06", 60);
        long key = jdbc.queryForObject("select id from study.study_records where certification_id=?", Long.class, id);
        var before = snapshot(id, other);
        mvc.perform(get("/study-records/{id}/delete", key)).andExpect(status().isMethodNotAllowed());
        assertEquals(before, snapshot(id, other));
    }

    @Test
    void sameNameSameDayAllStatesAndResults() {
        var reader = at("2024-02-29T14:59:59Z");
        for (var state : LearningStatus.values()) {
            for (var result : ExamResult.values()) {
                long id = owner(state.name(), result.name());
                add(id, "2024-02-29", 1440);
                add(id, "2024-02-29", 1440);
                assertEquals(new StudyTotals(2880, 2880, 2880), reader.detail(id).orElseThrow().totals());
            }
        }
        assertEquals(new StudyTotals(25920, 25920, 25920), reader.overallTotals());
        assertEquals(new StudyTotals(25920, 25920, 0), at("2024-02-29T15:00:00Z").overallTotals());
    }

    @ParameterizedTest
    @CsvSource({"2024-03-06,2024-03-01,0,30", "2024-03-02,2024-02-29,30,0", "2024-03-06,2024-03-05,30,30"})
    void movingStudyDate(String date, String moved, long week, long month) throws Exception {
        long id = owner();
        var reader = at(date + "T00:00:00Z");
        var original = jdbc.queryForList("select * from study.certifications order by id");
        check(reader, id, 0, 0, 0);
        mvc.perform(post("/study-records").with(csrf()).param("certificationId", "" + id)
                .param("studyDate", date).param("durationMinutes", "30").param("category", "OTHER"))
                .andExpect(status().is3xxRedirection());
        em.flush();
        em.clear();
        check(reader, id, 30, 30, 30);
        long record = jdbc.queryForObject("select id from study.study_records where certification_id=?", Long.class, id);
        mvc.perform(post("/study-records/{id}/edit", record).with(csrf())
                .param("studyDate", moved).param("durationMinutes", "30").param("category", "OTHER"))
                .andExpect(status().is3xxRedirection());
        em.flush();
        em.clear();
        assertEquals(LocalDate.parse(moved), records.findById(record).orElseThrow().getStudyDate());
        check(reader, id, 30, week, month);
        assertEquals("25", reader.detail(id).orElseThrow().percentage().toString());
        var session = new MockHttpSession();
        var page = mvc.perform(get("/study-records").session(session).param("certificationId", "" + id))
                .andReturn().getResponse().getContentAsString();
        var token = java.util.regex.Pattern.compile("data-confirmation=\"([^\"]+)\"").matcher(page);
        assertTrue(token.find());
        mvc.perform(post("/study-records/{id}/delete", record).session(session).with(csrf())
                .param("confirmation", token.group(1))).andExpect(status().is3xxRedirection());
        em.flush();
        em.clear();
        check(reader, id, 0, 0, 0);
        assertEquals("0", reader.detail(id).orElseThrow().percentage().toString());
        assertEquals(original, jdbc.queryForList("select * from study.certifications order by id"));
    }

    @Test
    void includesRecordsBeyondFirstPageAndKeepsParentUnchanged() {
        long id = owner("COMPLETED", "PASSED");
        for (int i = 0; i < 51; i++) add(id, "2024-03-31", 30);
        var before = jdbc.queryForList("select * from study.certifications order by id");
        var reader = at("2024-03-31T14:59:59Z");
        check(reader, id, 1530, 1530, 1530);
        assertEquals("25時間30分", reader.overallTotals().totalTime());
        check(at("2024-03-31T15:00:00Z"), id, 1530, 0, 0);
        em.flush();
        assertEquals(before, jdbc.queryForList("select * from study.certifications order by id"));
    }

    @Test
    void latestGoalAndExamResult() throws Exception {
        long id = owner();
        add(id, "2023-12-31", 60);
        var reader = at("2023-12-31T00:00:00Z");
        assertEquals("50", reader.detail(id).orElseThrow().percentage().toString());
        for (var result : List.of(ExamResult.PASSED, ExamResult.FAILED, ExamResult.NOT_TAKEN)) {
            mvc.perform(post("/certifications/{id}/edit", id).with(csrf()).param("name", "同名")
                    .param("status", "NOT_STARTED").param("result", result.name())
                    .param("examDate", "2024-01-01").param("targetMinutes", "90"))
                    .andExpect(status().is3xxRedirection());
            em.flush();
            em.clear();
            var detail = reader.detail(id).orElseThrow();
            assertEquals(List.of(detail), reader.dashboard().items());
            assertEquals("67", detail.percentage().toString());
            assertEquals(result == ExamResult.NOT_TAKEN ? "残り1日" : result.getLabel(), detail.examInfo());
        }
    }

    private List<?> snapshot(long id, long other) {
        em.flush();
        em.clear();
        return List.of(service.detail(id), service.detail(other), service.overallTotals(), service.dashboard(),
                jdbc.queryForList("select * from study.certifications order by id"),
                jdbc.queryForList("select * from study.study_records order by id"));
    }

    @Test
    void rejectionPreservesBothTablesAndComputedValues() throws Exception {
        long id = owner();
        long other = owner();
        add(id, "2024-02-29", 60);
        long record = jdbc.queryForObject("select id from study.study_records where certification_id=?", Long.class, id);
        var before = snapshot(id, other);
        mvc.perform(post("/study-records/{id}/edit", record).with(csrf()).param("certificationId", "" + other)
                .param("studyDate", "2024-01-01").param("durationMinutes", "90").param("category", "OTHER"))
                .andExpect(status().isOk());
        assertEquals(before, snapshot(id, other));
        mvc.perform(post("/study-records/{id}/delete", record).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
        assertEquals(before, snapshot(id, other));
        mvc.perform(post("/study-records/{id}/delete", record).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertEquals(before, snapshot(id, other));
        mvc.perform(post("/certifications/{id}/edit", id).with(csrf()).param("name", "変更")
                .param("status", "COMPLETED").param("result", "FAILED").param("targetMinutes", "0"))
                .andExpect(status().isOk());
        assertEquals(before, snapshot(id, other));
    }

    @Test
    void emptyProgressAndConstantQueryCount() throws Exception {
        long id = owner();
        mvc.perform(get("/certifications/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("累計<strong>0分")))
                .andExpect(content().string(containsString("今週<strong>0分")))
                .andExpect(content().string(containsString("今月<strong>0分")))
                .andExpect(content().string(containsString("達成率<strong>0%")));
        add(id, "2024-01-01", 150);
        var stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            for (int size : List.of(1, 100)) {
                if (size == 100) {
                    for (int i = 1; i < size; i++) owner();
                }
                em.clear();
                long start = stats.getPrepareStatementCount();
                mvc.perform(get("/certifications")).andExpect(status().isOk())
                        .andExpect(content().string(containsString("/certifications/" + id + "\"")))
                        .andExpect(content().string(containsString(size + "件")));
                assertEquals(1, stats.getPrepareStatementCount() - start);
            }
            em.clear();
            long start = stats.getPrepareStatementCount();
            mvc.perform(get("/certifications/{id}", id)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("累計<strong>2時間30分")))
                    .andExpect(content().string(containsString("達成率<strong>125%")));
            assertEquals(2, stats.getPrepareStatementCount() - start);
            start = stats.getPrepareStatementCount();
            assertEquals(150, service.overallTotals().total());
            assertEquals(1, stats.getPrepareStatementCount() - start);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void dashboardNavigationAndEmptyState() throws Exception {
        mvc.perform(get("/dashboard")).andExpect(content().string(containsString("学習を開始")))
                .andExpect(content().string(containsString("/study-timer")));
        mvc.perform(get("/")).andExpect(redirectedUrl("/dashboard"));
        mvc.perform(get("/dashboard")).andExpect(status().isOk())
                .andExpect(content().string(containsString("累計<strong>0分")))
                .andExpect(content().string(containsString("今週<strong>0分")))
                .andExpect(content().string(containsString("今月<strong>0分")))
                .andExpect(content().string(containsString("資格がありません")))
                .andExpect(content().string(not(containsString("資格別の進捗"))))
                .andExpect(content().string(containsString("href=\"/certifications\"")))
                .andExpect(content().string(containsString("href=\"/study-records\"")));
        for (String path : List.of("/certifications", "/certifications/new", "/study-records")) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("href=\"/dashboard\"")))
                    .andExpect(content().string(not(containsString("全資格の学習時間"))));
        }
        long id = owner();
        mvc.perform(get("/dashboard")).andExpect(content().string(containsString("記録なし")))
                .andExpect(content().string(containsString("<strong>0%</strong>")))
                .andExpect(content().string(containsString("href=\"/certifications/" + id + "\"")));
    }

    @Test
    void dashboardMatchesSameNameDetailsAndLeavesRowsIntact() throws Exception {
        long a = owner("COMPLETED", "PASSED");
        long b = owner("IN_PROGRESS", "FAILED");
        long c = owner();
        add(a, "2023-12-31", 30);
        add(a, "2024-01-01", 120);
        add(b, "2024-01-08", 20);
        add(b, "2024-01-08", 40);
        var reader = at("2024-01-08T00:00:00Z");
        var before = snapshot(a, b);
        var dashboard = reader.dashboard();
        assertEquals(new StudyTotals(210, 60, 180), dashboard.totals());
        assertEquals(reader.overallTotals(), dashboard.totals());
        assertEquals(List.of(a, b, c).stream().map(id -> reader.detail(id).orElseThrow()).toList(), dashboard.items());
        String html = mvc.perform(get("/dashboard")).andExpect(status().isOk())
                .andExpect(content().string(containsString("3時間30分")))
                .andExpect(content().string(containsString("125%")))
                .andExpect(content().string(containsString("50%")))
                .andExpect(content().string(containsString("記録なし")))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        int pos = -1;
        for (long id : List.of(a, b, c)) {
            int next = html.indexOf("href=\"/certifications/" + id + "\"");
            assertTrue(next > pos);
            pos = next;
        }
        assertEquals(before, snapshot(a, b));
    }

    @ParameterizedTest
    @CsvSource({"994,99", "995,100", "1004,100", "1005,101", "1200,120"})
    void dashboardRounding(int minutes, int percent) throws Exception {
        long id = owner();
        jdbc.update("update study.certifications set target_minutes=1000 where id=?", id);
        add(id, "2024-01-01", minutes);
        for (String path : List.of("/dashboard", "/certifications/" + id)) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("<strong>" + percent + "%</strong>")));
        }
    }

    @ParameterizedTest
    @CsvSource({"NOT_TAKEN,,未設定", "NOT_TAKEN,2023-12-31,試験予定日経過", "NOT_TAKEN,2024-01-01,試験当日",
            "NOT_TAKEN,2024-01-02,残り1日", "PASSED,2024-01-02,合格", "FAILED,2024-01-01,不合格"})
    void dashboardExamDisplay(String result, LocalDate date, String expected) {
        long id = owner("NOT_STARTED", result);
        jdbc.update("update study.certifications set exam_date=? where id=?", date, id);
        var reader = at("2023-12-31T15:00:00Z");
        var item = reader.dashboard().items().getFirst();
        assertEquals(expected, item.examInfo());
        assertEquals(reader.detail(id).orElseThrow(), item);
    }

    @Test
    void deletedQualificationDisappears() throws Exception {
        long id = owner();
        long other = owner();
        add(other, "2024-01-01", 60);
        var session = new MockHttpSession();
        var page = mvc.perform(get("/certifications/{id}", id).session(session)).andReturn();
        String token = (String) page.getModelAndView().getModel().get("deleteToken");
        mvc.perform(post("/certifications/{id}/delete", id).session(session).with(csrf())
                .param("confirmation", token)).andExpect(redirectedUrl("/certifications"));
        em.flush();
        em.clear();
        mvc.perform(get("/dashboard")).andExpect(content().string(not(containsString("href=\"/certifications/" + id + "\""))))
                .andExpect(content().string(containsString("href=\"/certifications/" + other + "\"")))
                .andExpect(content().string(containsString("累計<strong>1時間")));
    }

    @Test
    void dashboardQueryCountIsIndependentOfVolume() throws Exception {
        var stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            for (int size : List.of(0, 1, 100)) {
                if (size == 1) owner();
                if (size == 100) {
                    for (int i = 1; i < size; i++) owner();
                    jdbc.update("""
                            insert into study.study_records(certification_id,study_date,duration_minutes,category,created_at,updated_at)
                            select id, date '2024-01-01' - n, 30, 'OTHER', now(), now()
                            from study.certifications cross join generate_series(0,99) n
                            """);
                }
                em.clear();
                long start = stats.getPrepareStatementCount();
                var response = mvc.perform(get("/dashboard")).andExpect(status().isOk()).andReturn();
                assertEquals(size == 0 ? 1 : 3, stats.getPrepareStatementCount() - start);
                em.clear();
                start = stats.getPrepareStatementCount();
                service.dashboard();
                assertEquals(size == 0 ? 1 : 2, stats.getPrepareStatementCount() - start);
                var dashboard = (CertificationService.Dashboard) response.getModelAndView().getModel().get("dashboard");
                assertEquals(size, dashboard.items().size());
                assertEquals(size == 100 ? 300000 : 0, dashboard.totals().total());
                if (size == 100) {
                    assertTrue(dashboard.items().stream().allMatch(row -> row.totals().total() == 3000));
                }
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }
}
