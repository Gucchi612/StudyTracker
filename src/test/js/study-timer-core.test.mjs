import test from "node:test";
import assert from "node:assert/strict";
import {DAY,start,transition,measure,minutes,jst} from "../../main/resources/static/study-timer-core.mjs";

const make = (mode="watch",sets=4,focus=25) => start("id",{mode,duration:25,focus,short:5,long:15,sets},0);
for (const [ms,expected] of [[0,0],[1,1],[999,1],[29000,1],[30000,1],[59000,1],[60000,1],
    [89000,1],[89999,1],[90000,2],[1469000,24],[1470000,25],[DAY-30000,1440],[DAY,1440]]) {
    test("丸め "+ms,()=>assert.equal(minutes(ms),expected));
}
for (const ms of [0,1,59000,60000,3599000,3600000,DAY-1,DAY,DAY+1]) {
    test("経過 "+ms,()=>assert.equal(measure(make(),ms).total,Math.min(ms,DAY)));
}
for (const mode of ["watch","count","pomo"]) {
    test(mode+" 停止と再開",()=>{
        let s = transition(make(mode),"pause",60000);
        assert.equal(measure(s,3600000).total,60000);
        s = transition(s,"resume",3600000);
        s = transition(s,"end",3660000);
        assert.equal(measure(s,DAY).total,120000);
        assert.equal(s.duration,"2");
    });
    test(mode+" 時計逆行",()=>assert.equal(transition(make(mode),"pause",-1).status,"RECOVERY_REQUIRED"));
    test(mode+" 自然終了",()=>{
        const s = transition(make(mode),"expire",DAY+1000);
        assert.equal(s.total,mode==="watch"?DAY:1500000);
        assert.equal(s.status,mode==="pomo"?"WAITING_NEXT":"REVIEW");
    });
}
for (const action of ["send","retry","edit","start","resume","success","lost","expire"]) {
    test("遷移拒否 "+action,()=>assert.throws(()=>transition(make(),action,1)));
}
test("ゼロ秒",()=>assert.throws(()=>transition(transition(make(),"end",0),"send",1)));
test("JST年境界",()=>{
    const t = Date.parse("2026-12-31T14:59:59Z");
    assert.equal(jst(t+1000),"2027-01-01");
    assert.equal(transition(start("id",{mode:"watch"},t),"end",t+3000).date,"2026-12-31");
});
for (const [sets,focus] of [[1,1],[4,25],[12,120]]) {
    test("集中と休憩 "+sets,()=>{
        let s = make("pomo",sets,focus), now = 0;
        for (let i=1;i<=sets;i++) {
            assert.equal(s.phase,"focus");
            assert.equal(s.set,i);
            now += focus*60000;
            s = transition(s,"expire",now);
            assert.equal(s.total,i*focus*60000);
            if (s.total === DAY) break;
            assert.equal(s.phase,i===sets?"long":"short");
            assert.equal(measure(s,now+=DAY).total,s.total);
            assert.equal(transition(s,"end",now).total,s.total);
            s = transition(s,"resume",now);
            assert.equal(transition(s,"end",now+1).total,s.total);
            s = transition(s,"expire",now+=900000);
            if (i<sets) s = transition(s,"resume",now);
        }
        assert.equal(s.status,"REVIEW");
        assert.equal(s.duration,String(sets*focus));
    });
}
test("結果不明から明示確認",()=>{
    let s = transition(make(),"end",500);
    s = transition(s,"edit",500,{duration:"12",memo:"保存"});
    s = transition(s,"send",500,"request");
    assert.throws(()=>transition(s,"send",500));
    s = transition(s,"lost",600);
    assert.throws(()=>transition(s,"discard",600));
    assert.equal(transition(s,"retry",600).memo,"保存");
    assert.equal(transition(s,"success",600).status,"COMPLETED");
});
