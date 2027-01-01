package com.studytracker.config;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.studytracker.controller.DeleteConfirmations;
import com.studytracker.form.CertificationForm;
import com.studytracker.service.CertificationIconService.Change;
import com.studytracker.form.StudyRecordForm;
import com.studytracker.repository.StudyRecordRepository;
import com.studytracker.service.CertificationService;
import com.studytracker.service.StudyRecordService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class CertificationDeletionTest {
    @Autowired TransactionTemplate transaction;
    @Autowired CertificationService certifications;
    @Autowired StudyRecordService records;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoSpyBean StudyRecordRepository recordRepository;

    private final String name = "R5-" + UUID.randomUUID();
    private long id;
    private java.time.Instant updatedAt;
    private StudyRecordForm form;

    private void verifyConnection() {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            CheckedDataSource.verify(connection, "studytracker_test", "studytracker_test_app");
            return null;
        });
    }

    @BeforeEach
    void createFixture() {
        // 別トランザクションにも見えるよう、このテスト専用の資格だけを確定する。
        id = transaction.execute(status -> {
            verifyConnection();
            return certifications.register(new CertificationForm(name, "", "100", "IN_PROGRESS", "NOT_TAKEN"), new Change(null, false));
        });
        updatedAt = certifications.find(id).orElseThrow().updatedAt();
        form = new StudyRecordForm(Long.toString(id), "2024-03-01", "40", name, "PRACTICE");
    }

    @AfterEach
    void removeFixture() {
        if (id == 0) return;
        transaction.executeWithoutResult(status -> {
            verifyConnection();
            jdbc.update("delete from study.study_records where certification_id=? and memo=?", id, name);
            jdbc.update("delete from study.certifications where id=? and name=?", id, name);
        });
    }

    private List<List<Map<String, Object>>> snapshot() {
        return List.of(jdbc.queryForList("select * from study.certifications order by id"),
                jdbc.queryForList("select * from study.study_records order by id"));
    }

    @Test
    void realForeignKeyViolationRollsBackAndNotifiesDetail() throws Exception {
        assertEquals(StudyRecordService.Registration.SAVED, records.register(form));
        var before = snapshot();
        // 事前照会の見落としだけを再現する。DELETE・外部キー検査・ロールバックは実DBで実行。
        doReturn(false).when(recordRepository).existsByCertificationId(id);
        var failure = assertThrows(CertificationService.ReferencedCertificationException.class,
                () -> certifications.delete(id, updatedAt));
        Throwable cause = failure;
        while (cause.getCause() != null) cause = cause.getCause();
        assertEquals("23503", assertInstanceOf(SQLException.class, cause).getSQLState());
        assertEquals(before, snapshot());

        var session = new MockHttpSession();
        String detail = "/certifications/" + id;
        String value = (String) mvc.perform(get(detail).session(session)).andReturn()
                .getModelAndView().getModel().get("deleteToken");
        mvc.perform(post(detail + "/delete").session(session).param("confirmation", value).with(csrf()))
                .andExpect(redirectedUrl(detail))
                .andExpect(flash().attribute("notice", "学習記録があるため削除できません"));
        assertEquals(before, snapshot());
    }

    @Test
    void recordAndCertificationTokensCannotBeInterchanged() {
        var tokens = new DeleteConfirmations();
        String record = tokens.issue(DeleteConfirmations.Kind.STUDY_RECORD, id, updatedAt);
        String certification = tokens.issue(DeleteConfirmations.Kind.CERTIFICATION, id, updatedAt);
        assertNull(tokens.consume(DeleteConfirmations.Kind.CERTIFICATION, id, List.of(record)));
        assertNull(tokens.consume(DeleteConfirmations.Kind.STUDY_RECORD, id, List.of(certification)));
    }

    @Test
    void registrationFirstMakesDeletionWaitThenRefuse() throws Exception {
        var original = snapshot().getFirst();
        var result = compete(() -> assertEquals(StudyRecordService.Registration.SAVED, records.register(form)),
                () -> certifications.delete(id, updatedAt));
        assertEquals(CertificationService.Deletion.HAS_RECORDS, result);
        assertEquals(original, snapshot().getFirst());
        assertEquals(1, jdbc.queryForObject("select count(*) from study.study_records where certification_id=? and memo=?",
                Integer.class, id, name));
    }

    @Test
    void deletionFirstMakesRegistrationWaitThenRefuse() throws Exception {
        var children = snapshot().getLast();
        var result = compete(() -> assertEquals(CertificationService.Deletion.DELETED, certifications.delete(id, updatedAt)),
                () -> records.register(form));
        assertEquals(StudyRecordService.Registration.MISSING_CERTIFICATION, result);
        assertTrue(certifications.find(id).isEmpty());
        assertEquals(children, snapshot().getLast());
    }

    private <T> T compete(Runnable first, Supplier<T> second) throws Exception {
        var secondPid = new CompletableFuture<Integer>();
        var result = new CompletableFuture<T>();
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            transaction.executeWithoutResult(status -> {
                verifyConnection();
                int firstPid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                first.run();
                result.completeAsync(() -> transaction.execute(other -> {
                    verifyConnection();
                    jdbc.execute("set local lock_timeout = '10s'");
                    secondPid.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return second.get();
                }), executor);
                // スレッド開始だけで競合とみなさず、DBが先行接続を待っている間に確定する。
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (System.nanoTime() < deadline && !result.isDone()) {
                    Integer pid = secondPid.getNow(null);
                    if (pid != null && Boolean.TRUE.equals(jdbc.queryForObject(
                            "select ? = any(pg_blocking_pids(?))", Boolean.class, firstPid, pid))) {
                        return;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
                fail("先行トランザクションに対するロック待ちを確認できませんでした");
            });
            return result.get(10, TimeUnit.SECONDS);
        }
    }
}
