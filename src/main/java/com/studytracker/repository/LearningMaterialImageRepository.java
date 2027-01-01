package com.studytracker.repository;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LearningMaterialImageRepository {
    private final JdbcClient db;
    public LearningMaterialImageRepository(JdbcClient db) { this.db = db; }

    public Optional<byte[]> find(long id) {
        return db.sql("select image_data from study.learning_material_images where material_id=? and image_data is not null")
                .param(id).query((rs,n) -> rs.getBytes(1)).optional();
    }

    public boolean change(long id, byte[] data, String url) {
        if (data == null && url == null)
            return db.sql("delete from study.learning_material_images where material_id=?").param(id).update() == 1;
        return db.sql("""
                insert into study.learning_material_images as i(material_id,image_data,image_url) values (?,?,?)
                on conflict(material_id) do update set image_data=excluded.image_data,image_url=excluded.image_url
                where (i.image_data,i.image_url) is distinct from (excluded.image_data,excluded.image_url)
                """).param(1,id).param(2,data, java.sql.Types.BINARY).param(3,url, java.sql.Types.VARCHAR).update() == 1;
    }
}
