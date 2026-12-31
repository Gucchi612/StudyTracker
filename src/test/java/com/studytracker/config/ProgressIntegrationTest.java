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
    @Autowired StudyRecordRepository records;
    @Autowired CertificationService service;

    @BeforeEach
    void verifyTarget() throws Exception {
        CheckedDataSource.verify(DataSourceUtils.getConnection(source), "studytracker_test", "studytracker_test_app");
    }

    private CertificationService at(String instant) {
        return new CertificationService(certifications, records, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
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
            assertEquals("67", detail.percentage().toString());
            assertEquals(result == ExamResult.NOT_TAKEN ? "残り1日" : result.getLabel(), detail.examInfo());
        }
    }

    private List<?> snapshot(long id, long other) {
        em.flush();
        em.clear();
        return List.of(service.detail(id), service.detail(other), service.overallTotals(),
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
}
