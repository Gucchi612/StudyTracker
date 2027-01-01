package com.studytracker.config;

import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import jakarta.persistence.EntityManager;
import com.studytracker.service.LearningMaterialService;
import com.studytracker.service.CertificationService;
import com.studytracker.form.LearningMaterialForm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.mock.web.MockMultipartFile;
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
class LearningMaterialIntegrationTest {
    @Autowired DataSource source;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired LearningMaterialService service;
    @Autowired CertificationService certifications;
    long owner;

    @BeforeEach
    void setup() throws Exception {
        CheckedDataSource.verify(DataSourceUtils.getConnection(source),"studytracker_test","studytracker_test_app");
        owner = cert();
    }
    long cert() {
        return jdbc.queryForObject("""
            insert into study.certifications(name,target_minutes,status,result,created_at,updated_at)
            values('試験資格',60,'NOT_STARTED','NOT_TAKEN',now(),now()) returning id
            """,Long.class);
    }
    LinkedMultiValueMap<String,String> fields() {
        var p = new LinkedMultiValueMap<String,String>();
        p.set("certificationId",""+owner);
        p.set("name","　学習入門 ");
        p.set("materialType","REFERENCE_BOOK");
        p.set("status","NOT_STARTED");
        p.set("operation","keep");
        return p;
    }
    long create() throws Exception {
        String path = mvc.perform(post("/materials").params(fields()).with(csrf()))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        em.clear();
        return Long.parseLong(path.substring(path.lastIndexOf('/')+1));
    }
    void reject(String sql,String code) throws Exception {
        var conn = DataSourceUtils.getConnection(source);
        var save = conn.setSavepoint();
        try (var st = conn.createStatement()) {
            assertEquals(code,assertThrows(SQLException.class,()->st.execute(sql)).getSQLState());
        } finally { conn.rollback(save); }
    }

    @Test
    void selectionHistoryAndConstraints() throws Exception {
        long id = create(), other = cert();
        create();
        assertEquals("学習入門（1）",service.get(id).displayName());
        for (String path : List.of("/materials","/materials/new","/materials/"+id,"/materials/"+id+"/edit",
                "/certifications/"+owner,"/materials?type=REFERENCE_BOOK&q=入門"))
            mvc.perform(get(path)).andExpect(status().isOk());
        mvc.perform(get("/materials/options?certificationId="+owner)).andExpect(content().string(containsString("学習入門（2）")));
        assertTrue(service.options(other).isEmpty());
        assertEquals(CertificationService.Deletion.HAS_MATERIALS,certifications.delete(owner,certifications.find(owner).get().updatedAt()));
        reject("delete from study.certifications where id="+owner,"23503");
        var record = new LinkedMultiValueMap<String,String>();
        record.set("category","OTHER");
        record.set("studyDate","2024-01-01");
        record.set("durationMinutes","50");
        record.set("materialId",""+id);
        record.set("certificationId",""+other);
        mvc.perform(post("/study-records").params(record).with(csrf())).andExpect(status().isOk());
        assertEquals(0,service.get(id).count());
        record.set("certificationId",""+owner);
        mvc.perform(post("/study-records").params(record).with(csrf())).andExpect(status().is3xxRedirection());
        em.flush();
        em.clear();
        assertEquals(50,service.get(id).minutes());
        assertEquals("2024-01-01",service.get(id).lastDay().toString());
        for (var path : List.of("/study-records","/materials/"+id,"/dashboard?month=2024-01&date=2024-01-01"))
            mvc.perform(get(path)).andExpect(content().string(containsString("学習入門（1）")));
        reject("delete from study.learning_materials where id="+id,"23503");
        reject("update study.study_records set certification_id="+other+" where material_id="+id,"23503");
        long row = service.history(id,1).getContent().getFirst().id();
        record.remove("certificationId");
        record.set("materialId","");
        mvc.perform(post("/study-records/"+row+"/edit").params(record).with(csrf())).andExpect(status().is3xxRedirection());
        em.flush();
        assertEquals(0,service.get(id).minutes());
        assertEquals(50,certifications.detail(owner).get().totals().total());
    }

    @Test
    void uploadKeepSwitchAndDelete() throws Exception {
        long id = create();
        String edit = "/materials/"+id+"/edit";
        var p = fields();
        p.set("operation","file");
        byte[] png = getClass().getResourceAsStream("/static/images/default-certification.png").readAllBytes();
        var file = new MockMultipartFile("image","book.png","image/png",png);
        mvc.perform(multipart(edit).file(file).params(p).with(csrf())).andExpect(status().is3xxRedirection());
        em.flush();
        var saved = service.image(id).orElseThrow();
        mvc.perform(get("/materials/"+id+"/image")).andExpect(content().bytes(saved));
        p.set("imageUrl","https://example.org/book.png");
        mvc.perform(multipart(edit).file(file).params(p).with(csrf())).andExpect(status().isOk());
        assertArrayEquals(saved,service.image(id).get());
        mvc.perform(post(edit).params(fields()).with(csrf())).andExpect(status().is3xxRedirection());
        assertArrayEquals(saved,service.image(id).get());
        p.set("operation","url");
        mvc.perform(post(edit).params(p).with(csrf())).andExpect(status().is3xxRedirection());
        assertEquals(p.getFirst("imageUrl"),service.get(id).image());
        assertTrue(service.image(id).isEmpty());
        reject("update study.learning_material_images set image_data='a' where material_id="+id,"23514");
        p.remove("imageUrl");
        p.set("operation","file");
        mvc.perform(multipart(edit).file(file).params(p).with(csrf())).andExpect(status().is3xxRedirection());
        assertArrayEquals(saved,service.image(id).orElseThrow());
        p.set("operation","remove");
        mvc.perform(post(edit).params(p).with(csrf())).andExpect(status().is3xxRedirection());
        assertNull(service.get(id).image());
        p.set("operation","file");
        mvc.perform(multipart(edit).file(file).params(p).with(csrf())).andExpect(status().is3xxRedirection());
        em.flush();
        em.clear();
        service.delete(id,service.get(id).updatedAt());
        assertEquals(0,jdbc.queryForObject("select count(*) from study.learning_material_images where material_id=?",Integer.class,id));
    }

    @Test
    void validationAndCsrf() throws Exception {
        var p = fields();
        for (String field : List.of("name","materialType","status","certificationId")) {
            mvc.perform(post("/materials").params(fields()).param(field,"bad").with(csrf())).andExpect(status().isOk());
            var missing = fields();
            missing.remove(field);
            mvc.perform(post("/materials").params(missing).with(csrf())).andExpect(status().isOk());
        }
        for (String path : List.of("/materials","/materials/1/edit","/materials/1/delete")) {
            mvc.perform(post(path).params(p)).andExpect(status().isForbidden());
            mvc.perform(post(path).params(p).with(csrf().useInvalidToken())).andExpect(status().isForbidden());
        }
        assertTrue(service.options(owner).isEmpty());
        p.set("name","📕".repeat(101));
        mvc.perform(post("/materials").params(p).with(csrf())).andExpect(status().isOk());
        p.set("name","📕".repeat(100));
        p.set("memo","<script>alert(1)</script>");
        mvc.perform(post("/materials").params(p).with(csrf())).andExpect(status().is3xxRedirection());
        mvc.perform(get("/materials/"+service.options(owner).getFirst().id()))
                .andExpect(content().string(containsString("&lt;script&gt;")));
    }

    @ParameterizedTest
    @ValueSource(strings={"http://example.org","javascript:alert(1)","data:image/png,a","https://127.0.0.1",
            "https://[::1]","https://localhost","https://a.local","https://a:b@example.org","//example.org",
            "https://example.org/%0d","https://2130706433","https://example.org:70000"})
    void rejectsUrls(String value) { assertFalse(LearningMaterialForm.safeUrl(value)); }

    @ParameterizedTest
    @ValueSource(ints={1,10,50})
    void constantQueryCount(int size) throws Exception {
        jdbc.update("""
            insert into study.learning_materials(certification_id,name,material_type,status,created_at,updated_at)
            select ?,'教材 '||i,'WORKBOOK','IN_PROGRESS',now(),now() from generate_series(1,?) i
            """,owner,size);
        jdbc.update("""
            insert into study.study_records(certification_id,material_id,study_date,duration_minutes,category,created_at,updated_at)
            select certification_id,id,date '2024-01-01',30,'OTHER',now(),now() from study.learning_materials where certification_id=?
            """,owner);
        var stats = em.getEntityManagerFactory().unwrap(org.hibernate.SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long start = stats.getPrepareStatementCount();
            mvc.perform(get("/study-records")).andExpect(status().isOk()).andExpect(content().string(containsString("教材 1")));
            assertEquals(size==50 ? 3 : 2,stats.getPrepareStatementCount()-start);
            em.clear();
            start = stats.getPrepareStatementCount();
            mvc.perform(get("/dashboard?month=2024-01&date=2024-01-01")).andExpect(status().isOk());
            assertEquals(4,stats.getPrepareStatementCount()-start);
        } finally { stats.setStatisticsEnabled(enabled); }
        var calls = new java.util.ArrayList<String>();
        var client = org.springframework.jdbc.core.simple.JdbcClient.create(jdbc);
        var queries = new com.studytracker.repository.MaterialQueries(query -> {
            calls.add(query);
            return client.sql(query);
        });
        var filter = new com.studytracker.repository.MaterialQueries.Filter(owner,"","","",null);
        assertEquals(size,queries.count(filter));
        assertEquals(size,queries.list(filter,50,0).size());
        assertEquals(2,calls.size());
        assertEquals(size,queries.options(owner).size());
        assertEquals(3,calls.size());
        assertTrue(calls.stream().noneMatch(q -> q.contains("image_data") || q.contains("i.*")));
    }

    @Test
    void fixedOwnerAndInvalidFiles() throws Exception {
        long id = create();
        var p = fields();
        p.set("certificationId",""+cert());
        p.set("name","変更拒否");
        String edit = "/materials/"+id+"/edit";
        mvc.perform(post(edit).params(p).with(csrf())).andExpect(status().isOk());
        p.set("certificationId",""+owner);
        p.set("operation","file");
        for (byte[] data : List.of(new byte[]{1,2,3},new byte[0])) {
            var file = new MockMultipartFile("image","book.jpg","image/jpeg",data);
            mvc.perform(multipart(edit).file(file).params(p).with(csrf())).andExpect(status().isOk());
        }
        assertEquals("学習入門",service.get(id).name());
        assertEquals(owner,service.get(id).certificationId());
        assertNull(service.get(id).image());
    }

    @Test
    void editAndFilter() throws Exception {
        long id = create();
        var p = fields();
        p.set("name","第二版");
        p.set("memo","\r\nメモ");
        p.set("author","講師");
        p.set("status","COMPLETED");
        p.set("materialUrl","https://example.org/lesson");
        mvc.perform(post("/materials/"+id+"/edit").params(p).with(csrf())).andExpect(status().is3xxRedirection());
        em.flush();
        assertEquals("\nメモ",service.get(id).memo());
        assertEquals("講師",service.get(id).author());
        var filter = new com.studytracker.repository.MaterialQueries.Filter(owner,"REFERENCE_BOOK","COMPLETED","二版",null);
        assertEquals(id,service.list(filter,1).getContent().getFirst().id());
        mvc.perform(get("/materials/"+id+"/edit")).andExpect(content().string(containsString("\n\nメモ")));
        for(String invalid: List.of("　 ","\t","a".repeat(101))) {
            p.set("name",invalid);
            mvc.perform(post("/materials/"+id+"/edit").params(p).with(csrf())).andExpect(status().isOk());
        }
        assertEquals("第二版",service.get(id).name());
    }
}
