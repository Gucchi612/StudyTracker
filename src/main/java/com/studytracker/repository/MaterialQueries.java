package com.studytracker.repository;

import java.util.List;
import java.time.LocalDate;
import com.studytracker.dto.LearningMaterialView;
import com.studytracker.entity.MaterialType;
import com.studytracker.entity.LearningStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MaterialQueries {
    private final JdbcClient db;
    public MaterialQueries(JdbcClient db) { this.db = db; }

    // 絞り込み前の所属資格・同名グループで連番を確定する。
    private static final String NUMBERED = """
            select m.*, case when count(*) over(partition by certification_id,name)>1
              then row_number() over(partition by certification_id,name order by id) else 0 end ordinal
            from study.learning_materials m
            """;

    public record Option(String id, String label) {}
    public List<Option> options(long owner) {
        return db.sql("select id,name,ordinal from (" + NUMBERED + " where certification_id=?) m order by name,id")
                .param(owner).query((rs,n) -> new Option(rs.getString(1),
                        rs.getString(2) + (rs.getLong(3)==0 ? "" : "（"+rs.getLong(3)+"）"))).list();
    }

    public record Filter(Long owner, String type, String status, String q, Long id) {}
    private static final String FILTER = """
            where (:owner=0 or certification_id=:owner) and (:type='' or material_type=:type)
            and (:status='' or status=:status) and strpos(lower(name),lower(:q))>0 and (:id=0 or id=:id)
            """;

    private JdbcClient.StatementSpec select(String sql, Filter f) {
        return db.sql(sql).param("owner", f.owner()==null ? 0L : f.owner())
                .param("type", f.type()).param("status", f.status()).param("q", f.q())
                .param("id", f.id()==null ? 0L : f.id());
    }

    public long count(Filter f) {
        return select("select count(*) from study.learning_materials " + FILTER,f).query(Long.class).single();
    }

    public List<LearningMaterialView> list(Filter f, int limit, long offset) {
        String sql = "with numbered as (" + NUMBERED + "), selected as (select * from numbered " + FILTER + """
                order by updated_at desc,id desc limit :size offset :offset)
                select m.*, i.material_id as image_id,i.image_url, s.minutes,s.entries,s.last_day
                from selected m left join study.learning_material_images i on m.id=i.material_id
                left join (select material_id,sum(duration_minutes) minutes,count(*) entries,max(study_date) last_day
                  from study.study_records where material_id in (select id from selected) group by material_id) s
                  on s.material_id=m.id order by m.updated_at desc,m.id desc
                """;
        return select(sql,f).param("size",limit).param("offset",offset).query((rs,n) -> {
            long id = rs.getLong("id");
            String image = rs.getString("image_url");
            if (image == null && rs.getObject("image_id") != null) image = "/materials/"+id+"/image";
            return new LearningMaterialView(id,rs.getLong("certification_id"),rs.getString("name"),
                    rs.getLong("ordinal"),MaterialType.valueOf(rs.getString("material_type")),
                    LearningStatus.valueOf(rs.getString("status")),rs.getString("author"),rs.getString("material_url"),
                    rs.getString("memo"),rs.getTimestamp("updated_at").toInstant(),image,
                    rs.getLong("minutes"),rs.getLong("entries"),rs.getObject("last_day",LocalDate.class));
        }).list();
    }
}
