package com.studytracker.config;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Import(FoundationTest.Probe.class)
class FoundationTest {
    private static final String DB = "studytracker_test";
    private static final String APP = DB + "_app";

    @Autowired DataSource source;
    @Autowired JdbcTemplate jdbc;
    @Autowired Environment environment;
    @Autowired MockMvc mvc;
    @Autowired Probe probe;

    @Test
    void migrationAppliedAndHistoryProtected() throws SQLException {
        var migration = new CheckedDataSource(DB, DB + "_migration",
                environment.getRequiredProperty("spring.flyway.password"));
        var admin = new JdbcTemplate(migration);
        assertEquals(1, admin.queryForObject(
                "select count(*) from study.flyway_schema_history where version='1' and success", Integer.class));
        assertEquals(true, admin.queryForObject("select has_schema_privilege('study','CREATE')", Boolean.class));
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            CheckedDataSource.verify(connection, DB, APP);
            for (String sql : new String[]{"create table study.forbidden(id int)",
                    "delete from study.flyway_schema_history where false",
                    "create temporary table forbidden(id int)"}) {
                assertEquals("42501", assertThrows(SQLException.class, () -> statement.execute(sql)).getSQLState());
            }
        }
        assertEquals(false, jdbc.queryForObject(
                "select has_sequence_privilege('study.certifications_id_seq','UPDATE')", Boolean.class));
    }

    @Test
    void crossDatabaseLoginDenied() {
        for (String role : new String[]{APP, DB + "_migration"}) {
            String key = role.equals(APP) ? "spring.datasource.password" : "spring.flyway.password";
            var other = new CheckedDataSource("studytracker", role, environment.getRequiredProperty(key));
            assertEquals("42501", assertThrows(SQLException.class, other::getConnection).getSQLState());
        }
    }

    @Test
    void rejectsWrongActualDatabaseAndUser() throws SQLException {
        try (var connection = source.getConnection()) {
            assertThrows(SQLException.class, () -> CheckedDataSource.verify(connection, "studytracker", APP));
            assertThrows(SQLException.class, () -> CheckedDataSource.verify(connection, DB, DB + "_migration"));
        }
    }

    @Test
    @Transactional
    void testFixtureUsesVerifiedTransaction() throws SQLException {
        CheckedDataSource.verify(DataSourceUtils.getConnection(source), DB, APP);
        Long id = jdbc.queryForObject("""
                insert into study.certifications(name,target_minutes,status,result,created_at,updated_at)
                values ('基盤確認',1,'NOT_STARTED','NOT_TAKEN',now(),now()) returning id
                """, Long.class);
        assertNotNull(id);
        assertEquals(1, jdbc.update("update study.certifications set target_minutes=60000 where id=?", id));
        assertEquals(60000, jdbc.queryForObject("select target_minutes from study.certifications where id=?", Integer.class, id));
        assertEquals(1, jdbc.update("delete from study.certifications where id=?", id));
    }

    @RestController
    static class Probe {
        final AtomicInteger writes = new AtomicInteger();

        @GetMapping("/probe")
        int read() { return writes.get(); }

        @PostMapping("/probe")
        int write() { return writes.incrementAndGet(); }
    }

    @Test
    void anonymousGetAndValidPost() throws Exception {
        int before = probe.writes.get();
        mvc.perform(get("/probe")).andExpect(status().isOk());
        assertEquals(before, probe.writes.get());
        mvc.perform(post("/probe").with(csrf())).andExpect(status().isOk());
        assertEquals(before + 1, probe.writes.get());
    }

    @Test
    void missingAndInvalidTokensNeverReachHandler() throws Exception {
        int before = probe.writes.get();
        mvc.perform(post("/probe")).andExpect(status().isForbidden());
        mvc.perform(post("/probe").with(csrf().useInvalidToken())).andExpect(status().isForbidden());
        assertEquals(before, probe.writes.get());
    }
}
