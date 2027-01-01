// 専用テストDBの空状態からのみ生成。自分で投入した識別名の行だけを片付ける。
import {execFileSync} from "node:child_process";
import {readFileSync} from "node:fs";
import assert from "node:assert/strict";

export function sql(input, role="app") {
    return execFileSync("docker",["compose","exec","-T","db","psql","-XqAtw","-v","ON_ERROR_STOP=1",
        "-U","studytracker_test_"+role,"-d","studytracker_test"],{input,encoding:"utf8"}).trim();
}

export function setup(mode) {
    assert(["even","skew","large"].includes(mode));
    assert.equal(sql("select current_database(),current_user,(select count(*) from study.certifications),(select count(*) from study.study_records),(select count(*) from study.learning_materials)"),
        "studytracker_test|studytracker_test_app|0|0|0");
    assert.equal(sql("select count(*) from study.flyway_schema_history where success and version in ('1','2','3','4')","migration"),"4");
    const image=readFileSync("src/main/resources/static/images/default-certification.png").toString("base64");
    const big=mode==="large", even=mode==="even";
    // 通常採番と衝突しないよう、教材は高いID帯、資格・記録は使用済み範囲を利用する。
    assert.equal(sql("select bool_and(case sequencename when 'certifications_id_seq' then last_value>100 when 'study_records_id_seq' then last_value>10000 else coalesce(last_value,0)<999900 end) from pg_sequences where schemaname='study'","migration"),"t");
    sql(`begin;
    insert into study.certifications(id,name,target_minutes,status,result,created_at,updated_at) overriding system value
    select i,'CR004確認用資格 '||i,120,'NOT_STARTED','NOT_TAKEN',now(),now() from generate_series(1,100) i;
    insert into study.certification_icons select id,decode('${image}','base64') from study.certifications;
    insert into study.learning_materials(id,certification_id,name,material_type,status,created_at,updated_at) overriding system value
    select 1000000+i,case when i<=99 then i when ${even} then 1+(i-1)%99 else 1 end,
      'CR004教材 '||i,'WORKBOOK','IN_PROGRESS',now(),now() from generate_series(1,${big?5000:1000}) i;
    insert into study.learning_material_images
    select id,case when id<=${big?1001000:1000500} then decode('${image}','base64') end,
      case when id>${big?1001000:1000500} then 'https://example.invalid/test.png' end
      from study.learning_materials where id<=${big?1002000:1000750};
    insert into study.study_records(id,certification_id,study_date,duration_minutes,category,memo,created_at,updated_at,material_id)
      overriding system value select i,c,(now() at time zone 'Asia/Tokyo')::date - d,30,'OTHER','CR004試験メモ',now(),now(),
      case when c<>100 and ${even?'(d<80 and c<=99 or d=80 and c<=80)':'i>1000 and i<=9000'} then 1000000+c end
      from (select i,${even?'(i-1)%100+1':'case when i<=9000 then 1 else 2+(i-9001)%99 end'} c,
        ${even?'(i-1)/100':'case when i<=9000 then 0 else 1+(i-9001)%99 end'} d from generate_series(1,10000) i) entries;
    commit;`);
    assert.equal(sql('select count(*),count(material_id),sum(duration_minutes) from study.study_records'),'10000|8000|300000');
}

export function cleanup() {
    sql(`begin;
    delete from study.study_records where memo in ('CR004試験メモ','CR004タイマー') and certification_id in
      (select id from study.certifications where name like 'CR004確認用資格 %');
    delete from study.learning_materials where name like 'CR004教材 %' and certification_id in
      (select id from study.certifications where name like 'CR004確認用資格 %');
    delete from study.certifications where name like 'CR004確認用資格 %';
    commit;`);
}
