package com.studytracker.repository;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CertificationIconRepository {
    private final JdbcClient jdbc;

    public CertificationIconRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<byte[]> find(long id) {
        return jdbc.sql("select image_data from study.certification_icons where certification_id=?")
                .param(id).query((rs, row) -> rs.getBytes(1)).optional();
    }

    public boolean replace(long id, byte[] png) {
        return jdbc.sql("""
                insert into study.certification_icons as icons (certification_id, image_data) values (?, ?)
                on conflict (certification_id) do update set image_data=excluded.image_data
                where icons.image_data <> excluded.image_data
                """).param(id).param(png).update() == 1;
    }

    public boolean delete(long id) {
        return jdbc.sql("delete from study.certification_icons where certification_id=?")
                .param(id).update() == 1;
    }
}
