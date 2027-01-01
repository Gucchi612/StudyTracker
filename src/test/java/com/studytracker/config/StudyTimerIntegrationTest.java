package com.studytracker.config;

import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class StudyTimerIntegrationTest {
    @Autowired DataSource source;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    private final MockHttpSession session = new MockHttpSession();
    private final LinkedMultiValueMap<String,String> data = new LinkedMultiValueMap<>();
    private static final String REGISTER = "/study-timer/register";
    private static final String TOKEN = "/study-timer/registration-token";

    @BeforeEach
    void prepare() throws Exception {
        try (var connection = source.getConnection()) {
            CheckedDataSource.verify(connection,"studytracker_test","studytracker_test_app");
        }
        var id = jdbc.queryForObject("""
                insert into study.certifications(name,target_minutes,status,result,created_at,updated_at)
                values ('<timer>',120,'NOT_STARTED','NOT_TAKEN',now(),now()) returning id
                """,Long.class);
        data.set("certificationId",id.toString());
        data.set("studyDate","2024-02-29");
        data.set("durationMinutes","25");
        data.set("category","OTHER");
        data.set("elapsedMs","1500000");
        data.set("memo","記録");
        ticket();
    }

    private void ticket() throws Exception {
        data.set("requestId",UUID.randomUUID().toString());
        String body = mvc.perform(post(TOKEN).session(session).with(csrf()).param("requestId",data.getFirst("requestId")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        data.set("token",body.split("\"")[3]);
    }

    private int count() {
        return jdbc.queryForObject("select count(*) from study.study_records",Integer.class);
    }

    private void submit(String result) throws Exception {
        mvc.perform(post(REGISTER).session(session).params(data).with(csrf()))
                .andExpect(status().isOk()).andExpect(content().string(containsString(result)));
    }

    @Test
    void screen() throws Exception {
        mvc.perform(get("/study-timer")).andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;timer&gt;")));
        mvc.perform(get("/study-timer-core.mjs")).andExpect(status().isOk());
    }

    @Test
    void replayAndIndependentDuplicate() throws Exception {
        int n = count();
        submit("SAVED");
        submit("SAVED");
        mvc.perform(get("/study-timer/registration-status").param("requestId",data.getFirst("requestId"))
                .session(session)).andExpect(content().string(containsString("SAVED")));
        assertEquals(n+1,count());
        ticket();
        submit("SAVED");
        assertEquals(n+2,count());
    }

    @ParameterizedTest
    @CsvSource({"elapsedMs,0","elapsedMs,86400001","elapsedMs,-1","elapsedMs,x","elapsedMs,1.5",
            "durationMinutes,0","durationMinutes,-2","durationMinutes,1441","durationMinutes,1.2",
            "durationMinutes,abc","durationMinutes,''","category,XXX","category,''","studyDate,9999-01-01",
            "studyDate,2025-02-29","certificationId,0","certificationId,9223372036854775807"})
    void invalid(String key,String value) throws Exception {
        int n = count();
        data.set(key,value);
        submit("REJECTED");
        assertEquals(n,count());
    }

    @ParameterizedTest
    @ValueSource(strings={"studyDate","durationMinutes","memo","category","certificationId","elapsedMs"})
    void multiple(String key) throws Exception {
        int n = count();
        data.add(key,data.getFirst(key));
        submit("REJECTED");
        assertEquals(n,count());
    }

    @ParameterizedTest
    @ValueSource(strings={"1","1440"})
    void boundaries(String minutes) throws Exception {
        data.set("durationMinutes",minutes);
        data.set("memo","😀".repeat(1000));
        submit("SAVED");
        ticket();
        data.set("memo","😀".repeat(1001));
        submit("REJECTED");
    }

    @Test
    void csrfAndSession() throws Exception {
        int n = count();
        for (var path : new String[]{TOKEN,REGISTER}) {
            mvc.perform(post(path).session(session).params(data)).andExpect(status().isForbidden());
            mvc.perform(post(path).session(session).params(data).with(csrf().useInvalidToken())).andExpect(status().isForbidden());
        }
        mvc.perform(post(REGISTER).params(data).with(csrf())).andExpect(content().string(containsString("UNKNOWN")));
        assertEquals(n,count());
    }
}
