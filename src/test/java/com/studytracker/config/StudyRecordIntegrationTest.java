package com.studytracker.config;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.sql.DataSource;

import com.studytracker.dto.StudyRecordView;
import com.studytracker.entity.StudyCategory;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class StudyRecordIntegrationTest {
    private static final String PATH = "/study-records";
    private static final String NEW = PATH + "/new";
    private static final ZoneId JST = ZoneId.of("Asia/Tokyo");
    @Autowired DataSource source;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired Environment environment;
    @Autowired EntityManager entityManager;
    private Connection connection;

    @BeforeEach
    void verifyTestTarget() throws SQLException {
        connection = DataSourceUtils.getConnection(source);
        CheckedDataSource.verify(connection, "studytracker_test", "studytracker_test_app");
    }

    private long certification(String status, String result) {
        return jdbc.queryForObject("""
                insert into study.certifications(name,exam_date,target_minutes,status,result,created_at,updated_at)
                values ('同名資格','2027-01-01',120,?,?,now(),now()) returning id
                """, Long.class, status, result);
    }

    @Test
    void manualRegistrationWithoutTimerTicket() throws Exception {
        var data = fields(certification());
        mvc.perform(post(PATH).params(data).with(csrf())).andExpect(status().is3xxRedirection());
    }

    private long certification() {
        return certification("NOT_STARTED", "NOT_TAKEN");
    }

    private MultiValueMap<String, String> fields(long id) {
        var data = new LinkedMultiValueMap<String, String>();
        data.set("certificationId", Long.toString(id));
        data.set("studyDate", LocalDate.now(JST).toString());
        data.set("durationMinutes", "800");
        data.set("category", "PRACTICE");
        return data;
    }

    private void save(MultiValueMap<String, String> data) throws Exception {
        mvc.perform(post(PATH).params(data).with(csrf()))
                .andExpect(redirectedUrl(PATH + "?certificationId=" + data.getFirst("certificationId")))
                .andExpect(flash().attribute("success", "学習記録を登録しました"));
        entityManager.flush();
        entityManager.clear();
    }

    private List<Map<String, Object>> rows(long id) {
        return jdbc.queryForList("select * from study.study_records where certification_id=? order by id", id);
    }

    private List<List<Map<String, Object>>> snapshot() {
        entityManager.flush();
        return List.of(jdbc.queryForList("select * from study.certifications order by id"),
                jdbc.queryForList("select * from study.study_records order by id"));
    }

    @ParameterizedTest
    @CsvSource({"NOT_STARTED,NOT_TAKEN", "IN_PROGRESS,FAILED", "COMPLETED,PASSED", "COMPLETED,NOT_TAKEN"})
    void permitsIdenticalRecordsRegardlessOfStatus(String status, String result) throws Exception {
        long id = certification(status, result);
        var before = snapshot().getFirst();
        var data = fields(id);
        data.set("memo", "問1");
        save(data);
        save(data);
        assertEquals(before, snapshot().getFirst());
        var resultRows = rows(id);
        assertEquals(2, resultRows.size());
        for (var row : resultRows) {
            assertEquals(800, row.get("duration_minutes"));
            assertEquals("問1", row.get("memo"));
            assertNotNull(row.get("created_at"));
            assertEquals(row.get("created_at"), row.get("updated_at"));
        }
        var page = page(id, "1");
        assertEquals(resultRows.getLast().get("id"), page.getContent().getFirst().id());
        assertEquals(resultRows.getFirst().get("id"), page.getContent().getLast().id());
        assertEquals("13時間20分", page.getContent().getFirst().duration());
        mvc.perform(get("/certifications/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("累計<strong>26時間40分")));
        mvc.perform(get("/dashboard")).andExpect(status().isOk())
                .andExpect(content().string(containsString("累計<strong>26時間40分")));
    }

    @ParameterizedTest
    @EnumSource(StudyCategory.class)
    void acceptsAllCategoriesWithoutMemo(StudyCategory category) throws Exception {
        long id = certification();
        var data = fields(id);
        data.set("category", category.name());
        save(data);
        assertNull(rows(id).getFirst().get("memo"));
        assertEquals(category.getLabel(), page(id, "1").getContent().getFirst().category());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 1440})
    void acceptsDurationAndNormalizedMemoBoundaries(int minutes) throws Exception {
        long id = certification();
        var data = fields(id);
        data.set("studyDate", LocalDate.now(JST).minusDays(1).toString());
        data.set("durationMinutes", Integer.toString(minutes));
        data.set("memo", "📘".repeat(995) + "\r\nA\rB\n");
        save(data);
        assertEquals("📘".repeat(995) + "\nA\nB\n", rows(id).getFirst().get("memo"));
        assertEquals(minutes, rows(id).getFirst().get("duration_minutes"));
    }

    @Test
    void selectsFromDetailButSavesFinalTarget() throws Exception {
        long a = certification();
        long b = certification();
        mvc.perform(get("/certifications/" + a)).andExpect(content().string(containsString(NEW + "?certificationId=" + a)));
        mvc.perform(get(NEW).param("certificationId", "" + a).param("from", "detail"))
                .andExpect(content().string(matchesPattern("(?s).*value=\"" + a + "\"\\s+selected=\"selected\".*")))
                .andExpect(content().string(containsString("value=\"" + LocalDate.now(JST) + "\"")))
                .andExpect(content().string(containsString("href=\"/certifications/" + a + "\"")));
        var data = fields(b);
        data.set("originId", "" + a);
        data.set("from", "detail");
        data.set("durationMinutes", "0");
        mvc.perform(post(PATH).params(data).with(csrf()))
                .andExpect(content().string(containsString("href=\"/certifications/" + a + "\"")));
        data.set("durationMinutes", "60");
        data.set("memo", "<script>危険</script>");
        save(data);
        assertTrue(rows(a).isEmpty());
        assertEquals(1, rows(b).size());
        mvc.perform(get(PATH).param("certificationId", "" + b))
                .andExpect(content().string(containsString("&lt;script&gt;")))
                .andExpect(content().string(containsString("1時間")))
                .andExpect(content().string(containsString("記録ID " + rows(b).getFirst().get("id"))));
    }

    @Test
    void missingOriginDoesNotBlockFinalSelection() throws Exception {
        var data = fields(certification());
        data.set("originId", "9223372036854775807");
        data.set("from", "detail");
        save(data);
    }

    static Stream<Arguments> invalid() {
        return Stream.of(Arguments.of("certificationId", ""), Arguments.of("certificationId", "x"),
                Arguments.of("studyDate", ""), Arguments.of("studyDate", "2025-02-29"),
                Arguments.of("studyDate", "0000-01-01"), Arguments.of("studyDate", "not-a-date"),
                Arguments.of("studyDate", LocalDate.now(JST).plusDays(1).toString()),
                Arguments.of("durationMinutes", "0"), Arguments.of("durationMinutes", "-1"),
                Arguments.of("durationMinutes", "1441"), Arguments.of("durationMinutes", ""),
                Arguments.of("durationMinutes", "2.5"), Arguments.of("durationMinutes", "1e2"),
                Arguments.of("durationMinutes", "abc"), Arguments.of("durationMinutes", "99999999999999"),
                Arguments.of("memo", "📘".repeat(1001)), Arguments.of("memo", "字".repeat(1001)),
                Arguments.of("category", "INVALID"), Arguments.of("category", ""));
    }

    private void reject(MultiValueMap<String, String> data, String field) throws Exception {
        var before = snapshot();
        mvc.perform(post(PATH).params(data).with(csrf()))
                .andExpect(status().isOk()).andExpect(view().name("study-records/form"))
                .andExpect(model().attribute("issues", hasKey(field)))
                .andExpect(content().string(containsString("入力内容に誤りがあります")));
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void rejectsInvalidInput(String field, String value) throws Exception {
        var data = fields(certification());
        save(data);
        data.set(field, value);
        reject(data, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"certificationId", "studyDate", "durationMinutes", "category"})
    void rejectsMissingAndMultipleFields(String field) throws Exception {
        var data = fields(certification());
        data.add(field, data.getFirst(field));
        reject(data, field);
        data.remove(field);
        reject(data, field);
    }

    @Test
    void rejectsCsrfAndMissingTarget() throws Exception {
        var data = fields(certification());
        save(data);
        var before = snapshot();
        mvc.perform(post(PATH).params(data)).andExpect(status().isForbidden());
        assertEquals(before, snapshot());
        mvc.perform(post(PATH).params(data).with(csrf().useInvalidToken())).andExpect(status().isForbidden());
        assertEquals(before, snapshot());
        mvc.perform(post(PATH).params(fields(Long.MAX_VALUE)).with(csrf()))
                .andExpect(redirectedUrl("/certifications")).andExpect(flash().attributeExists("notice"));
        assertEquals(before, snapshot());
    }

    @SuppressWarnings("unchecked")
    private Page<StudyRecordView> page(long id, String number) throws Exception {
        return (Page<StudyRecordView>) mvc.perform(get(PATH).param("certificationId", "" + id).param("page", number))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel().get("records");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 49, 50, 51})
    void filtersAndPaginates(int count) throws Exception {
        long id = certification();
        long other = certification();
        save(fields(other));
        jdbc.update("""
                insert into study.study_records(certification_id,study_date,duration_minutes,memo,category,created_at,updated_at)
                select ?, date '2024-01-01' + (i % 2), 30, '記録' || i, 'OTHER', now(), now()
                from generate_series(1,?) as i
                """, id, count);
        var ids = jdbc.queryForList("""
                select id from study.study_records where certification_id=? order by study_date desc,id desc
                """, Long.class, id);
        var first = page(id, "1");
        assertEquals(count, first.getTotalElements());
        assertEquals(ids.subList(0, Math.min(count, 50)), first.map(StudyRecordView::id).getContent());
        var last = page(id, "9999999999999999999999");
        assertEquals(count > 50 ? 1 : 0, last.getNumber());
        if (count == 51) {
            assertEquals(ids.getLast(), last.getContent().getFirst().id());
            mvc.perform(get(PATH).param("certificationId", "" + id))
                    .andExpect(content().string(containsString("certificationId=" + id + "&amp;page=2")));
            mvc.perform(get(NEW).param("certificationId", "" + id).param("from", "list").param("page", "2"))
                    .andExpect(content().string(containsString("certificationId=" + id + "&amp;page=2")));
        }
        if (count == 0) {
            mvc.perform(get(PATH).param("certificationId", "" + id))
                    .andExpect(content().string(containsString("学習記録がありません")))
                    .andExpect(content().string(not(containsString("学習記録のページ"))));
        }
        mvc.perform(get(PATH)).andExpect(content().string(containsString("同名資格（1）（試験予定日 2027/01/01）")))
                .andExpect(content().string(containsString("同名資格（2）（試験予定日 2027/01/01）")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "x", "", "1.5"})
    void invalidPageShowsFirstWithExplanation(String page) throws Exception {
        long id = certification();
        save(fields(id));
        mvc.perform(get(PATH).param("page", page)).andExpect(model().attributeExists("notice"))
                .andExpect(content().string(containsString("先頭ページ")));
        assertEquals(0, page(id, page).getNumber());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "9223372036854775807", "9223372036854775808", ""})
    void invalidFilterCannotFallBackToAll(String id) throws Exception {
        for (String path : List.of(PATH, NEW)) {
            mvc.perform(get(path).param("certificationId", id)).andExpect(redirectedUrl("/certifications"))
                    .andExpect(flash().attributeExists("notice"));
        }
    }

    @Test
    void checksMigrationAndPrivileges() {
        var migration = new CheckedDataSource("studytracker_test", "studytracker_test_migration",
                environment.getRequiredProperty("spring.flyway.password"));
        var history = new JdbcTemplate(migration);
        assertEquals(List.of("1", "2", "3", "4"), history.queryForList(
                "select version from study.flyway_schema_history where success order by installed_rank", String.class));
        assertTrue(history.queryForObject("select tableowner=current_user from pg_tables where schemaname='study' and tablename='study_records'", Boolean.class));
        assertEquals(4, jdbc.queryForObject("select count(*) from pg_indexes where schemaname='study' and tablename='study_records'", Integer.class));
        for (String privilege : List.of("SELECT","INSERT","UPDATE","DELETE")) {
            assertTrue(jdbc.queryForObject("select has_table_privilege('study.study_records',?)", Boolean.class, privilege));
        }
        assertFalse(jdbc.queryForObject("select has_table_privilege('study.study_records','TRUNCATE')", Boolean.class));
        assertFalse(jdbc.queryForObject("select has_sequence_privilege('study.study_records_id_seq','UPDATE')", Boolean.class));
    }

    @Test
    void databaseRejectsBrokenReferencesAndInvalidValues() throws Exception {
        long id = certification();
        save(fields(id));
        var before = snapshot();
        rejectedSql("delete from study.certifications where id=" + id, "23503");
        rejectedSql("update study.study_records set certification_id=9223372036854775807 where certification_id=" + id, "23503");
        for (String value : List.of("0","1441")) {
            rejectedSql("update study.study_records set duration_minutes=" + value + " where certification_id=" + id, "23514");
        }
        rejectedSql("update study.study_records set category='UNKNOWN' where certification_id=" + id, "23514");
        rejectedSql("update study.study_records set study_date=null where certification_id=" + id, "23502");
        rejectedSql("update study.study_records set memo=repeat('a',1001) where certification_id=" + id, "22001");
        assertEquals(before, snapshot());
    }

    private void rejectedSql(String sql, String state) throws SQLException {
        var point = connection.setSavepoint();
        try (var statement = connection.createStatement()) {
            assertEquals(state, assertThrows(SQLException.class, () -> statement.execute(sql)).getSQLState());
        } finally {
            connection.rollback(point);
            connection.releaseSavepoint(point);
        }
    }

    private long addRecord(long owner) throws Exception {
        var data = fields(owner);
        data.set("memo", "問1\r\n問2");
        save(data);
        return (long) rows(owner).getLast().get("id");
    }

    private String edit(long id) {
        return PATH + "/" + id + "/edit";
    }

    private String remove(long id) {
        return PATH + "/" + id + "/delete";
    }

    private MultiValueMap<String, String> changes() {
        var data = new LinkedMultiValueMap<String, String>();
        data.set("studyDate", "2024-02-29");
        data.set("durationMinutes", "60");
        data.set("memo", "変更\r後");
        data.set("category", "OTHER");
        return data;
    }

    private String confirmation(MockHttpSession session, long owner, long id, int number) throws Exception {
        var result = mvc.perform(get(PATH).session(session).param("certificationId", "" + owner)
                        .param("page", "" + number)).andExpect(status().isOk()).andReturn();
        var tokens = (Map<?, ?>) result.getModelAndView().getModel().get("deleteTokens");
        String token = (String) tokens.get(id);
        assertNotNull(token);
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("data-confirmation=\"" + token + "\""));
        assertTrue(html.contains("data-target=\"記録ID " + id + "　"));
        assertFalse(html.contains("name=\"confirmation\""));
        return token;
    }

    @Test
    void editFormShowsReadOnlyOwnerAndCancelLink() throws Exception {
        long owner = certification();
        long id = addRecord(owner);
        var before = snapshot();
        mvc.perform(get(edit(id)).param("filterId", "" + owner).param("page", "2"))
                .andExpect(content().string(containsString("学習記録編集")))
                .andExpect(content().string(containsString("記録ID " + id)))
                .andExpect(content().string(containsString("同名資格（試験予定日 2027/01/01）")))
                .andExpect(content().string(not(containsString("name=\"certificationId\""))))
                .andExpect(content().string(containsString("value=\"800\"")))
                .andExpect(content().string(containsString("問1\n問2")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"PRACTICE\"\\s+selected=.*")))
                .andExpect(content().string(containsString("href=\"/study-records?certificationId=" + owner + "&amp;page=2\"")));
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"same", "other", "empty", "malformed", "multiple", "query", "indexed"})
    void rejectsOwnerBeforeFieldConversion(String kind) throws Exception {
        long a = certification();
        long b = certification();
        long id = addRecord(a);
        addRecord(b);
        var before = snapshot();
        var data = changes();
        var request = post(edit(id));
        switch (kind) {
            case "same" -> data.set("certificationId", "" + a);
            case "other" -> data.set("certificationId", "" + b);
            case "empty" -> data.set("certificationId", "");
            case "malformed" -> {
                data.set("certificationId", "not-a-long");
                data.set("durationMinutes", "not-an-integer");
                data.set("studyDate", "invalid");
            }
            case "multiple" -> data.put("certificationId", List.of("" + a, "" + b));
            case "query" -> request.queryParam("certificationId", "" + a);
            case "indexed" -> data.set("certificationId[0]", "" + a);
        }
        mvc.perform(request.params(data).with(csrf()))
                .andExpect(view().name("study-records/form"))
                .andExpect(model().attribute("issues", aMapWithSize(1)))
                .andExpect(content().string(containsString("編集時に対象資格は指定できません")))
                .andExpect(content().string(containsString("value=\"800\"")));
        assertEquals(before, snapshot());
    }

    @Test
    void editsFourFieldsAndPreservesOwnerAndCreationTime() throws Exception {
        long owner = certification();
        long id = addRecord(owner);
        addRecord(owner);
        var before = snapshot();
        var original = rows(owner);
        mvc.perform(post(edit(id)).params(changes()).with(csrf()))
                .andExpect(redirectedUrl(PATH + "?page=1"))
                .andExpect(flash().attribute("success", "学習記録を更新しました"));
        assertEquals(before.getFirst(), snapshot().getFirst());
        var saved = rows(owner);
        assertEquals(original.getLast(), saved.getLast());
        var row = saved.getFirst();
        assertEquals(id, row.get("id"));
        assertEquals(owner, row.get("certification_id"));
        assertEquals("2024-02-29", row.get("study_date").toString());
        assertEquals(60, row.get("duration_minutes"));
        assertEquals("変更\n後", row.get("memo"));
        assertEquals("OTHER", row.get("category"));
        assertEquals(original.getFirst().get("created_at"), row.get("created_at"));
        assertTrue(((Timestamp) row.get("updated_at")).after((Timestamp) original.getFirst().get("updated_at")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"問1\n問2", "問1\r\n問2", "問1\r問2", "", "null"})
    void unchangedEditKeepsAllColumns(String memo) throws Exception {
        long owner = certification();
        var data = fields(owner);
        if (!memo.equals("null")) {
            data.set("memo", memo);
        }
        save(data);
        long id = (long) rows(owner).getFirst().get("id");
        var before = snapshot();
        data.remove("certificationId");
        data.set("memo", memo.equals("null") ? "" : memo);
        data.set("durationMinutes", "0800");
        mvc.perform(post(edit(id)).params(data).with(csrf()))
                .andExpect(flash().attribute("success", "学習記録を更新しました"));
        assertEquals(before, snapshot());
    }

    @Test
    void preservesInitialBlankLineInTextarea() throws Exception {
        var data = fields(certification());
        data.set("memo", "\n問1");
        save(data);
        long id = (long) rows(Long.parseLong(data.getFirst("certificationId"))).getFirst().get("id");
        mvc.perform(get(edit(id))).andExpect(content().string(containsString(">\n\n問1</textarea>")));
        var before = snapshot();
        data.remove("certificationId");
        data.set("memo", "\r\n問1");
        mvc.perform(post(edit(id)).params(data).with(csrf())).andExpect(status().is3xxRedirection());
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"studyDate", "durationMinutes", "category"})
    void missingOrMultipleEditValuesAreRejected(String field) throws Exception {
        long id = addRecord(certification());
        var before = snapshot();
        var data = changes();
        data.add(field, data.getFirst(field));
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(edit(id)).params(data).with(csrf()))
                    .andExpect(model().attribute("issues", hasKey(field)));
            assertEquals(before, snapshot());
            data.remove(field);
        }
    }

    static Stream<Arguments> invalidEdits() {
        return invalid().filter(args -> !args.get()[0].equals("certificationId"));
    }

    @ParameterizedTest
    @MethodSource("invalidEdits")
    void invalidEditDoesNotWrite(String field, String value) throws Exception {
        long id = addRecord(certification());
        var before = snapshot();
        var data = changes();
        data.set(field, value);
        mvc.perform(post(edit(id)).params(data).with(csrf()))
                .andExpect(view().name("study-records/form"))
                .andExpect(model().attribute("issues", hasKey(field)))
                .andExpect(content().string(containsString("action=\"" + edit(id) + "\"")));
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "empty", "wrong", "duplicate", "other", "session"})
    void csrfAloneCannotDelete(String kind) throws Exception {
        long owner = certification();
        long id = addRecord(owner);
        long other = addRecord(owner);
        var session = new MockHttpSession();
        String value = confirmation(session, owner, id, 1);
        var request = post(remove(kind.equals("other") ? other : id));
        switch (kind) {
            case "empty" -> request.param("confirmation", "");
            case "wrong" -> request.param("confirmation", "true");
            case "duplicate" -> request.param("confirmation", value, value);
            case "other", "session" -> request.param("confirmation", value);
        }
        var before = snapshot();
        mvc.perform(request.session(kind.equals("session") ? new MockHttpSession() : session).with(csrf()))
                .andExpect(redirectedUrl(PATH + "?page=1"))
                .andExpect(flash().attribute("notice", "削除の確認が必要です"));
        assertEquals(before, snapshot());
    }

    @Test
    void confirmationCannotReplaceCsrf() throws Exception {
        long owner = certification();
        long id = addRecord(owner);
        var session = new MockHttpSession();
        String token = confirmation(session, owner, id, 1);
        var before = snapshot();
        for (var request : List.of(post(edit(id)).params(changes()), post(remove(id)).param("confirmation", token))) {
            mvc.perform(request.session(session)).andExpect(status().isForbidden());
            assertEquals(before, snapshot());
            mvc.perform(request.with(csrf().useInvalidToken())).andExpect(status().isForbidden());
            assertEquals(before, snapshot());
        }
        mvc.perform(post(remove(id)).param("confirmation", token).session(session).with(csrf()))
                .andExpect(flash().attribute("success", "学習記録を削除しました"));
        assertTrue(snapshot().getLast().stream().noneMatch(row -> row.get("id").equals(id)));
    }

    @Test
    void staleAndConsumedConfirmationCannotDelete() throws Exception {
        long owner = certification();
        long id = addRecord(owner);
        long other = addRecord(owner);
        var session = new MockHttpSession();
        String old = confirmation(session, owner, id, 1);
        mvc.perform(post(edit(id)).params(changes()).with(csrf())).andExpect(status().is3xxRedirection());
        entityManager.flush();
        entityManager.clear();
        var before = snapshot();
        String fresh = confirmation(session, owner, id, 1);
        for (var pair : List.of(Map.entry(id, old), Map.entry(other, fresh), Map.entry(id, fresh))) {
            mvc.perform(post(remove(pair.getKey())).session(session).param("confirmation", pair.getValue()).with(csrf()))
                    .andExpect(flash().attribute("notice", "削除の確認が必要です"));
            assertEquals(before, snapshot());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "9223372036854775807", "9223372036854775808"})
    void missingRecordPreservesFilterAndData(String id) throws Exception {
        long owner = certification();
        addRecord(owner);
        var before = snapshot();
        String base = PATH + "/" + id;
        for (var request : List.of(get(base + "/edit"), post(base + "/edit").params(changes()).with(csrf()),
                post(base + "/delete").with(csrf()))) {
            mvc.perform(request.param("filterId", "" + owner).param("page", "2"))
                    .andExpect(redirectedUrl(PATH + "?certificationId=" + owner + "&page=2"))
                    .andExpect(flash().attribute("notice", "学習記録が見つかりません"));
            assertEquals(before, snapshot());
        }
    }

    @Test
    void keepsOriginalPageAfterMoveAndCorrectsVanishedLastPage() throws Exception {
        long owner = certification();
        long other = certification();
        addRecord(other);
        var unrelated = rows(other);
        jdbc.update("""
                insert into study.study_records(certification_id,study_date,duration_minutes,memo,category,created_at,updated_at)
                select ?, date '2024-01-01', 30, '同一記録', 'OTHER', now(), now() from generate_series(1,51)
                """, owner);
        long moved = page(owner, "2").getContent().getFirst().id();
        String back = PATH + "?certificationId=" + owner + "&page=2";
        mvc.perform(post(edit(moved)).params(changes()).param("filterId", "" + owner).param("page", "2").with(csrf()))
                .andExpect(redirectedUrl(back));
        entityManager.flush();
        entityManager.clear();
        assertEquals(moved, page(owner, "1").getContent().getFirst().id());
        var last = page(owner, "2").getContent().getFirst();
        assertNotEquals(moved, last.id());
        var session = new MockHttpSession();
        String token = confirmation(session, owner, last.id(), 2);
        mvc.perform(post(remove(last.id())).session(session).param("confirmation", token)
                        .param("filterId", "" + owner).param("page", "2").with(csrf()))
                .andExpect(redirectedUrl(back)).andExpect(flash().attribute("success", "学習記録を削除しました"));
        entityManager.flush();
        entityManager.clear();
        var corrected = page(owner, "2");
        assertEquals(0, corrected.getNumber());
        assertEquals(50, corrected.getTotalElements());
        assertTrue(corrected.stream().noneMatch(row -> row.id() == last.id()));
        assertEquals(unrelated, rows(other));
    }
}
