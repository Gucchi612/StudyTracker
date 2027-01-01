package com.studytracker.config;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.sql.DataSource;

import com.studytracker.form.CertificationForm;
import com.studytracker.service.CertificationIconService.Change;
import com.studytracker.service.CertificationService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Propagation;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class CertificationIntegrationTest {
    private static final String PATH = "/certifications";

    @Autowired EntityManager entityManager;
    @Autowired DataSource source;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void verifyTestConnection() throws Exception {
        var connection = DataSourceUtils.getConnection(source);
        try {
            CheckedDataSource.verify(connection, "studytracker_test", "studytracker_test_app");
        } finally {
            DataSourceUtils.releaseConnection(connection, source);
        }
    }

    private MultiValueMap<String, String> fields() {
        var data = new LinkedMultiValueMap<String, String>();
        data.set("name", "資格A");
        data.set("targetMinutes", "90");
        data.set("status", "NOT_STARTED");
        data.set("result", "NOT_TAKEN");
        return data;
    }

    private List<Map<String, Object>> snapshot() {
        return jdbc.queryForList("select * from study.certifications order by id");
    }

    private long register(MultiValueMap<String, String> fields) throws Exception {
        var response = mvc.perform(post(PATH).params(fields).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", "資格を登録しました"))
                .andReturn().getResponse();
        String url = response.getRedirectedUrl();
        assertNotNull(url);
        assertTrue(url.matches("/certifications/[0-9]+"));
        return Long.parseLong(url.substring(PATH.length() + 1));
    }

    @Test
    void topAndNewForm() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/dashboard"));
        mvc.perform(get(PATH + "/new")).andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(matchesPattern("(?s).*<option value=\"NOT_STARTED\"\\s+selected=\"selected\">未着手</option>.*")))
                .andExpect(content().string(matchesPattern("(?s).*<option value=\"NOT_TAKEN\"\\s+selected=\"selected\">未受験</option>.*")))
                .andExpect(content().string(containsString("キャンセル")));
    }

    @Test
    void listsAllRowsWithoutPagination() throws Exception {
        jdbc.update("""
                insert into study.certifications(name,target_minutes,status,result,created_at,updated_at)
                select '一覧検証' || i, 30, 'NOT_STARTED', 'NOT_TAKEN', now(), now()
                from generate_series(1,101) as i
                """);
        var ids = jdbc.queryForList("select id from study.certifications order by id", Long.class);
        String page = mvc.perform(get(PATH)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        int previous = -1;
        for (long id : ids) {
            int position = page.indexOf("href=\"/certifications/" + id + "\"");
            assertTrue(position > previous);
            previous = position;
        }
    }

    @Test
    void duplicatesRemainDistinctAndOrdered() throws Exception {
        var form = fields();
        form.set("name", " \t　資格A　\t ");
        form.set("examDate", "2000-02-29");
        long first = register(form);
        form.set("targetMinutes", "1500");
        long second = register(form);
        assertTrue(first < second);
        flushChanges();
        String page = mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(content().string(containsString("1時間30分")))
                .andExpect(content().string(containsString("25時間")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String firstLabel = "資格A（1）（試験予定日 2000/02/29）";
        String secondLabel = "資格A（2）（試験予定日 2000/02/29）";
        assertFalse(page.contains("ID " + first));
        assertTrue(page.contains(firstLabel) && page.indexOf(firstLabel) < page.indexOf(secondLabel));
        mvc.perform(get(PATH + "/" + first)).andExpect(status().isOk())
                .andExpect(content().string(containsString(firstLabel)))
                .andExpect(content().string(containsString("1時間30分")))
                .andExpect(content().string(containsString("未着手")))
                .andExpect(content().string(containsString("未受験")));
        mvc.perform(get(PATH + "/" + second)).andExpect(content().string(containsString("25時間")));
        var row = jdbc.queryForMap("select * from study.certifications where id=?", first);
        assertEquals("資格A", row.get("name"));
        assertEquals("2000-02-29", row.get("exam_date").toString());
        assertNotNull(row.get("created_at"));
        assertEquals(row.get("created_at"), row.get("updated_at"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void codePointAndTimeBoundaries(int size) throws Exception {
        var form = fields();
        String name = "📘".repeat(size);
        form.set("name", "　" + name + "\t");
        form.set("examDate", "");
        form.set("targetMinutes", size == 1 ? "1" : "60000");
        form.set("status", size == 1 ? "COMPLETED" : "IN_PROGRESS");
        form.set("result", size == 1 ? "FAILED" : "PASSED");
        long id = register(form);
        var row = jdbc.queryForMap("select * from study.certifications where id=?", id);
        assertEquals(name, row.get("name"));
        assertNull(row.get("exam_date"));
        assertEquals(form.getFirst("status"), row.get("status"));
        assertEquals(form.getFirst("result"), row.get("result"));
        mvc.perform(get(PATH + "/" + id)).andExpect(content().string(containsString("未設定")))
                .andExpect(content().string(containsString(size == 1 ? "1分" : "1000時間")));
    }

    @Test
    void escapesMarkup() throws Exception {
        var form = fields();
        form.set("name", "<script>alert(1)</script>");
        long id = register(form);
        for (String path : List.of(PATH, PATH + "/" + id)) {
            mvc.perform(get(path)).andExpect(content().string(containsString("&lt;script&gt;")))
                    .andExpect(content().string(not(containsString("<script>"))));
        }
    }

    static Stream<Arguments> invalid() {
        return Stream.of(
                Arguments.of("name", "　 \t"), Arguments.of("name", "📘".repeat(101)),
                Arguments.of("name", ""), Arguments.of("name", "あ".repeat(101)),
                Arguments.of("examDate", "2025-02-29"), Arguments.of("examDate", "2000-13-01"),
                Arguments.of("examDate", "0000-01-01"), Arguments.of("examDate", "5874898-01-01"),
                Arguments.of("examDate", "abc"), Arguments.of("targetMinutes", "0"),
                Arguments.of("targetMinutes", "60001"), Arguments.of("targetMinutes", "-1"),
                Arguments.of("targetMinutes", "1.2"), Arguments.of("targetMinutes", "1e2"),
                Arguments.of("targetMinutes", ""), Arguments.of("targetMinutes", "abc"),
                Arguments.of("targetMinutes", "9999999999999999999"),
                Arguments.of("result", "INVALID"), Arguments.of("status", "INVALID"),
                Arguments.of("result", ""), Arguments.of("status", ""));
    }

    private void reject(MultiValueMap<String, String> form, String field) throws Exception {
        register(fields());
        var before = snapshot();
        var result = mvc.perform(post(PATH).params(form).with(csrf())).andExpect(status().isOk())
                .andExpect(view().name("certifications/form"))
                .andExpect(content().string(containsString("入力内容に誤りがあります")))
                .andReturn();
        var issues = (Map<?, ?>) result.getModelAndView().getModel().get("issues");
        assertTrue(issues.containsKey(field));
        assertTrue(result.getResponse().getContentAsString(StandardCharsets.UTF_8).contains(issues.get(field).toString()));
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void rejectsInvalidValues(String field, String value) throws Exception {
        var form = fields();
        form.set(field, value);
        reject(form, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "targetMinutes", "status", "result"})
    void rejectsMissingFields(String field) throws Exception {
        var form = fields();
        form.remove(field);
        reject(form, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "targetMinutes", "status", "result", "examDate"})
    void rejectsMultipleValues(String field) throws Exception {
        var form = fields();
        form.set("examDate", "2020-01-01");
        form.add(field, form.getFirst(field));
        reject(form, field);
    }

    @Test
    void rejectsCsrfWithoutChangingRows() throws Exception {
        register(fields());
        var before = snapshot();
        mvc.perform(post(PATH).params(fields())).andExpect(status().isForbidden());
        assertEquals(before, snapshot());
        mvc.perform(post(PATH).params(fields()).with(csrf().useInvalidToken())).andExpect(status().isForbidden());
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "9223372036854775807", "9223372036854775808"})
    void missingOrInvalidId(String id) throws Exception {
        mvc.perform(get(PATH + "/" + id)).andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("notice", "資格が見つかりません"));
    }

    private String editPath(long id) {
        return PATH + "/" + id + "/edit";
    }

    private void flushChanges() {
        // テストの外側のトランザクションが終了する前に実際のSQLと監査処理を確認する。
        entityManager.flush();
        entityManager.clear();
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select * from study.certifications where id=?", id);
    }

    private void update(long id, MultiValueMap<String, String> form) throws Exception {
        mvc.perform(post(editPath(id)).params(form).with(csrf()))
                .andExpect(redirectedUrl(PATH + "/" + id))
                .andExpect(flash().attribute("success", "資格を更新しました"));
        flushChanges();
    }

    @Test
    void editLinksAndStoredValuesAndCancel() throws Exception {
        var form = fields();
        form.set("examDate", "2024-02-29");
        form.set("status", "IN_PROGRESS");
        form.set("result", "FAILED");
        long id = register(form);
        flushChanges();
        var before = snapshot();
        for (var path : List.of(PATH, PATH + "/" + id)) {
            mvc.perform(get(path)).andExpect(content().string(containsString("href=\"" + editPath(id) + "\"")));
        }
        mvc.perform(get(editPath(id))).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("ID " + id))))
                .andExpect(content().string(containsString("action=\"" + editPath(id) + "\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(not(containsString("name=\"id\""))))
                .andExpect(content().string(containsString("value=\"資格A\"")))
                .andExpect(content().string(containsString("value=\"2024-02-29\"")))
                .andExpect(content().string(containsString("value=\"90\"")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"IN_PROGRESS\"\\s+selected=\"selected\">学習中.*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"FAILED\"\\s+selected=\"selected\">不合格.*")))
                .andExpect(content().string(containsString("href=\"" + PATH + "/" + id + "\"")));
        mvc.perform(get(PATH + "/" + id)).andExpect(status().isOk());
        flushChanges();
        assertEquals(before, snapshot());
    }

    @Test
    void changesAllFieldsOnlyOnPathIdAndAllowsDuplicateNames() throws Exception {
        long other = register(fields());
        var initial = fields();
        initial.set("name", "資格B");
        long id = register(initial);
        flushChanges();
        var before = row(id);
        var untouched = row(other);
        var form = fields();
        form.set("name", "　資格A\t");
        form.set("examDate", "2000-02-29");
        form.set("targetMinutes", "60000");
        form.set("status", "COMPLETED");
        form.set("result", "PASSED");
        form.set("id", Long.toString(other));
        update(id, form);
        var after = row(id);
        assertEquals("資格A", after.get("name"));
        assertEquals("2000-02-29", after.get("exam_date").toString());
        assertEquals(60000, after.get("target_minutes"));
        assertEquals("COMPLETED", after.get("status"));
        assertEquals("PASSED", after.get("result"));
        assertEquals(before.get("created_at"), after.get("created_at"));
        assertTrue(((Timestamp) after.get("updated_at")).after((Timestamp) before.get("updated_at")));
        assertEquals(untouched, row(other));
        form.set("examDate", "");
        update(id, form);
        assertNull(row(id).get("exam_date"));
    }

    @Test
    void changesStatusAndResultIndependently() throws Exception {
        var form = fields();
        form.set("status", "IN_PROGRESS");
        long id = register(form);
        form.set("status", "COMPLETED");
        update(id, form);
        assertEquals("COMPLETED", row(id).get("status"));
        assertEquals("NOT_TAKEN", row(id).get("result"));
        form.set("result", "PASSED");
        update(id, form);
        assertEquals("COMPLETED", row(id).get("status"));
        assertEquals("PASSED", row(id).get("result"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void acceptsEditBoundaries(int length) throws Exception {
        long id = register(fields());
        var form = fields();
        String name = "📘".repeat(length);
        int minutes = length == 1 ? 1 : 60000;
        form.set("name", " " + name + "　");
        form.set("targetMinutes", Integer.toString(minutes));
        update(id, form);
        assertEquals(name, row(id).get("name"));
        assertEquals(minutes, row(id).get("target_minutes"));
    }

    @Test
    void sameValuesPreserveBothTimestamps() throws Exception {
        long id = register(fields());
        flushChanges();
        var before = snapshot();
        update(id, fields());
        assertEquals(before, snapshot());
        var form = fields();
        form.set("name", " \t資格A　");
        form.set("targetMinutes", "090");
        form.set("examDate", "");
        update(id, form);
        assertEquals(before, snapshot());
    }

    private void rejectEdit(MultiValueMap<String, String> form, String field) throws Exception {
        var original = fields();
        original.set("name", "変更前");
        original.set("targetMinutes", "5");
        long id = register(original);
        register(fields());
        flushChanges();
        var before = snapshot();
        mvc.perform(post(editPath(id)).params(form).with(csrf()))
                .andExpect(status().isOk()).andExpect(view().name("certifications/form"))
                .andExpect(model().attribute("editId", id))
                .andExpect(model().attribute("issues", org.hamcrest.Matchers.hasKey(field)))
                .andExpect(content().string(containsString("action=\"" + editPath(id) + "\"")))
                .andExpect(content().string(containsString("入力内容に誤りがあります")));
        flushChanges();
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void rejectsInvalidEdit(String field, String value) throws Exception {
        var form = fields();
        form.set(field, value);
        rejectEdit(form, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "status", "result", "targetMinutes"})
    void rejectsMissingEditField(String field) throws Exception {
        var form = fields();
        form.remove(field);
        rejectEdit(form, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "status", "result", "targetMinutes", "examDate"})
    void rejectsDuplicateEditField(String field) throws Exception {
        var form = fields();
        form.set("examDate", "2000-02-29");
        form.add(field, form.getFirst(field));
        rejectEdit(form, field);
    }

    @Test
    void editCsrfRejectionLeavesAllColumnsUnchanged() throws Exception {
        long id = register(fields());
        flushChanges();
        var before = snapshot();
        var form = fields();
        form.set("name", "拒否する値");
        mvc.perform(post(editPath(id)).params(form)).andExpect(status().isForbidden());
        flushChanges();
        assertEquals(before, snapshot());
        mvc.perform(post(editPath(id)).params(form).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
        flushChanges();
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "9223372036854775807", "9223372036854775808"})
    void missingEditTargetReturnsToList(String id) throws Exception {
        register(fields());
        flushChanges();
        var before = snapshot();
        String path = PATH + "/" + id + "/edit";
        for (var request : List.of(get(path), post(path).params(fields()).with(csrf()), post(path).with(csrf()))) {
            mvc.perform(request).andExpect(redirectedUrl(PATH))
                    .andExpect(flash().attribute("notice", "資格が見つかりません"));
        }
        flushChanges();
        assertEquals(before, snapshot());
    }

    private String deletePath(long id) {
        return PATH + "/" + id + "/delete";
    }

    private List<List<Map<String, Object>>> allRows() {
        flushChanges();
        return List.of(snapshot(), jdbc.queryForList("select * from study.study_records order by id"));
    }

    private String deletionToken(long id, MockHttpSession session) throws Exception {
        flushChanges();
        String suffix = snapshot().size() > 1 ? "（1）" : "";
        var result = mvc.perform(get(PATH + "/" + id).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"" + deletePath(id) + "\"")))
                .andExpect(content().string(containsString("data-target=\"資格A" + suffix + "（試験予定日 未設定）\"")))
                .andExpect(content().string(not(containsString("name=\"confirmation\""))))
                .andReturn();
        String token = (String) result.getModelAndView().getModel().get("deleteToken");
        assertNotNull(token);
        assertTrue(result.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .contains("data-confirmation=\"" + token + "\""));
        return token;
    }

    @Test
    void confirmedDeleteOnlyRemovesRequestedCertification() throws Exception {
        long id = register(fields());
        long other = register(fields());
        var before = allRows();
        var session = new MockHttpSession();
        String token = deletionToken(id, session);
        assertEquals(before, allRows());
        mvc.perform(post(deletePath(id)).session(session).param("confirmation", token).with(csrf()))
                .andExpect(redirectedUrl(PATH)).andExpect(flash().attribute("success", "資格を削除しました"));
        var after = allRows();
        assertEquals(before.getFirst().stream().filter(c -> !c.get("id").equals(id)).toList(), after.getFirst());
        assertTrue(after.getFirst().stream().anyMatch(c -> c.get("id").equals(other)));
        assertEquals(before.getLast(), after.getLast());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void refusesEvenConfirmedDeleteUntilLastRecordIsRemoved(int count) throws Exception {
        long id = register(fields());
        register(fields());
        var session = new MockHttpSession();
        // 詳細表示後に記録が追加された場合も削除処理内で再判定する。
        String token = deletionToken(id, session);
        jdbc.update("""
                insert into study.study_records(certification_id,study_date,duration_minutes,memo,category,created_at,updated_at)
                select ?,date '2024-01-01',30,'記録','TEXTBOOK',now(),now() from generate_series(1,?)
                """, id, count);
        for (int remaining = count; remaining > 0; remaining--) {
            var before = allRows();
            mvc.perform(post(deletePath(id)).session(session).param("confirmation", token).with(csrf()))
                    .andExpect(redirectedUrl(PATH + "/" + id))
                    .andExpect(flash().attribute("notice", "学習記録があるため削除できません"));
            assertEquals(before, allRows());
            var listing = mvc.perform(get("/study-records").session(session).param("certificationId", "" + id))
                    .andReturn().getModelAndView();
            var tokens = (Map<?, ?>) listing.getModel().get("deleteTokens");
            assertEquals(remaining, tokens.size());
            var record = tokens.entrySet().iterator().next();
            mvc.perform(post("/study-records/" + record.getKey() + "/delete").session(session)
                            .param("confirmation", record.getValue().toString()).with(csrf()))
                    .andExpect(flash().attribute("success", "学習記録を削除しました"));
            token = deletionToken(id, session);
        }
        var before = allRows();
        mvc.perform(post(deletePath(id)).session(session).with(csrf()))
                .andExpect(flash().attribute("notice", "削除の確認が必要です"));
        assertEquals(before, allRows());
        mvc.perform(post(deletePath(id)).session(session).param("confirmation", token).with(csrf()))
                .andExpect(redirectedUrl(PATH)).andExpect(flash().attribute("success", "資格を削除しました"));
        assertEquals(before.getFirst().size() - 1, allRows().getFirst().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "empty", "wrong", "multiple", "differentId", "differentSession"})
    void requiresSingleMatchingConfirmation(String mode) throws Exception {
        long id = register(fields());
        long other = register(fields());
        var session = new MockHttpSession();
        String token = deletionToken(id, session);
        long target = mode.equals("differentId") ? other : id;
        var request = post(deletePath(target));
        switch (mode) {
            case "empty" -> request.param("confirmation", "");
            case "wrong" -> request.param("confirmation", "true");
            case "multiple" -> request.param("confirmation", token, token);
            case "differentId", "differentSession" -> request.param("confirmation", token);
        }
        var before = allRows();
        mvc.perform(request.with(csrf()).session(mode.equals("differentSession") ? new MockHttpSession() : session))
                .andExpect(redirectedUrl(PATH + "/" + target))
                .andExpect(flash().attribute("notice", "削除の確認が必要です"));
        assertEquals(before, allRows());
    }

    @Test
    void confirmationCannotReplaceCsrfOrBeUsedWithGet() throws Exception {
        long id = register(fields());
        var session = new MockHttpSession();
        String token = deletionToken(id, session);
        var before = allRows();
        mvc.perform(get(deletePath(id)).session(session)).andExpect(status().isMethodNotAllowed());
        assertEquals(before, allRows());
        mvc.perform(post(deletePath(id)).session(session).param("confirmation", token))
                .andExpect(status().isForbidden());
        assertEquals(before, allRows());
        mvc.perform(post(deletePath(id)).session(session).param("confirmation", token).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
        assertEquals(before, allRows());
        mvc.perform(post(deletePath(id)).session(session).param("confirmation", token).with(csrf()))
                .andExpect(flash().attribute("success", "資格を削除しました"));
    }

    @Test
    void rejectsStaleAndConsumedConfirmation() throws Exception {
        long id = register(fields());
        long other = register(fields());
        var session = new MockHttpSession();
        String old = deletionToken(id, session);
        var changed = fields();
        changed.set("targetMinutes", "42");
        update(id, changed);
        String fresh = deletionToken(id, session);
        var before = allRows();
        for (var entry : List.of(Map.entry(id, old), Map.entry(other, fresh), Map.entry(id, fresh))) {
            mvc.perform(post(deletePath(entry.getKey())).session(session)
                            .param("confirmation", entry.getValue()).with(csrf()))
                    .andExpect(flash().attribute("notice", "削除の確認が必要です"));
            assertEquals(before, allRows());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-1", "0", "9223372036854775807", "9223372036854775808"})
    void missingDeletionTargetNotifiesList(String id) throws Exception {
        register(fields());
        var before = allRows();
        mvc.perform(post(PATH + "/" + id + "/delete").with(csrf()))
                .andExpect(redirectedUrl(PATH)).andExpect(flash().attribute("notice", "資格が見つかりません"));
        assertEquals(before, allRows());
    }

    @Test
    void iconLifecycle() throws Exception {
        byte[] png;
        try (var resource = getClass().getResourceAsStream("/static/images/default-certification.png")) {
            assertNotNull(resource);
            png = resource.readAllBytes();
        }
        var file = new MockMultipartFile("icon", "book.png", "image/png", png);
        var session = new MockHttpSession();
        var response = mvc.perform(multipart(PATH).file(file).params(fields()).with(csrf()))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse();
        String path = response.getRedirectedUrl();
        long id = Long.parseLong(path.substring(PATH.length() + 1));
        String url = path + "/icon";
        flushChanges();
        var saved = mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", containsString("no-cache")))
                .andReturn().getResponse().getContentAsByteArray();
        var before = snapshot();
        for (var request : List.of(multipart(editPath(id)).file(file), multipart(editPath(id)))) {
            mvc.perform(request.params(fields()).with(csrf())).andExpect(status().is3xxRedirection());
            flushChanges();
            assertEquals(before, snapshot());
            mvc.perform(get(url)).andExpect(content().bytes(saved));
        }
        mvc.perform(multipart(editPath(id)).file(file).params(fields())).andExpect(status().isForbidden());
        mvc.perform(multipart(editPath(id)).file(file).params(fields()).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(PATH).file(file).params(fields())).andExpect(status().isForbidden());
        mvc.perform(multipart(PATH).file(file).params(fields()).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(editPath(id)).file(file).params(fields()).param("removeIcon", "true").with(csrf()))
                .andExpect(content().string(containsString("同時に指定できません")));
        var invalid = fields();
        invalid.set("name", "");
        mvc.perform(multipart(editPath(id)).file(file).params(invalid).with(csrf())).andExpect(view().name("certifications/form"));
        mvc.perform(multipart(PATH).file(file).params(invalid).with(csrf())).andExpect(view().name("certifications/form"));
        mvc.perform(multipart(editPath(id)).file("icon", new byte[]{1}).params(fields()).with(csrf()))
                .andExpect(view().name("certifications/form"));
        flushChanges();
        assertEquals(before, snapshot());
        mvc.perform(get(url)).andExpect(content().bytes(saved));
        String stale = deletionToken(id, session);
        mvc.perform(multipart(editPath(id)).params(fields()).param("removeIcon", "true").with(csrf()))
                .andExpect(status().is3xxRedirection());
        flushChanges();
        assertNotEquals(before, snapshot());
        mvc.perform(get(url)).andExpect(redirectedUrl("/images/default-certification.png"));
        mvc.perform(post(deletePath(id)).session(session).param("confirmation", stale).with(csrf()))
                .andExpect(flash().attribute("notice", "削除の確認が必要です"));
        mvc.perform(multipart(editPath(id)).file(file).params(fields()).with(csrf())).andExpect(status().is3xxRedirection());
        flushChanges();
        mvc.perform(get(url)).andExpect(content().bytes(saved));
        jdbc.update("delete from study.certifications where id=?", id);
        assertEquals(0, jdbc.queryForObject("select count(*) from study.certification_icons where certification_id=?", Integer.class, id));
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(multipart(editPath(id)).file(file).params(fields()).with(csrf()))
                .andExpect(flash().attribute("notice", "資格が見つかりません"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void iconConstraintRollsBackParent(@Autowired CertificationService service) {
        var before = snapshot();
        var form = new CertificationForm("画像保存失敗", "", "90", "NOT_STARTED", "NOT_TAKEN");
        var invalid = new Change(new byte[524289], false);
        assertThrows(DataIntegrityViolationException.class, () -> service.register(form, invalid));
        assertEquals(before, snapshot());
    }
}
