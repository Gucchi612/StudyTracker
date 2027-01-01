import test from "node:test";
import assert from "node:assert/strict";
import {start} from "../../main/resources/static/study-timer-core.mjs";
import {store,valid} from "../../main/resources/static/study-timer-storage.mjs";

const make = now => start(crypto.randomUUID(),{mode:"count",owner:"1",category:"OTHER",
    duration:25,focus:25,short:5,long:15,sets:4,sound:true},now);

function tabs() {
    const data = new Map();
    const storage = {getItem:k=>data.get(k)??null,setItem:(k,v)=>data.set(k,v),removeItem:k=>data.delete(k)};
    let queue = Promise.resolve();
    const locks = {request(k,fn) {
        const task = queue.then(fn);
        queue = task.catch(()=>{});
        return task;
    }};
    return [store(storage,locks),store(storage,locks),data];
}
for (const [field,value] of Object.entries({id:"a",version:2,revision:-1,phase:"short",status:"INVALID",
    set:0,elapsed:1,total:-1,date:"2025-01-01",started:Infinity,since:null,updated:-1,sound:"1",config:null})) {
    test("破損 "+field,()=>assert.equal(valid({...make(0),[field]:value}),false));
}
for (const [key,max] of Object.entries({duration:1440,focus:120,short:60,long:120,sets:12})) {
    test("設定 "+key,()=>{
        for (const n of [0,1,max,max+1,1.5]) {
            const s = make(0);
            s.config[key] = n;
            assert.equal(valid(s),n===1||n===max);
        }
    });
}
test("同時開始・古い操作・復元",async()=>{
    const [a,b] = tabs();
    const attempts = await Promise.allSettled([a,b].map(t=>t.change(null,"start",make,()=>0)));
    assert.equal(attempts.filter(r=>r.status==="fulfilled").length,1);
    const s = b.read();
    await a.change(s,"pause",null,()=>100);
    await assert.rejects(b.change(s,"end"));
    assert.equal(b.read().total,100);
    await b.change(b.read(),"discard");
    assert.equal(a.read(),null);
});
test("破損・上書き防止",async()=>{
    const [a,b,data] = tabs();
    data.set(a.key,"{");
    assert.throws(a.read);
    await b.resetBroken("different");
    assert.throws(a.read);
    await b.resetBroken("{");
    assert.equal(a.read(),null);
});
test("保存不能",async()=>{
    const db = store({getItem:()=>null,setItem(){throw Error("拒否");}},{request:async(k,f)=>f()});
    await assert.rejects(db.change(null,"start",make));
});
test("同時送信・結果保持・削除",async()=>{
    const [a,b] = tabs();
    let s = await a.change(null,"start",make,()=>0);
    s = await b.change(s,"end",null,()=>1);
    await a.change(s,"send",crypto.randomUUID());
    await assert.rejects(b.change(s,"send",crypto.randomUUID()));
    await b.change(b.read(),"lost");
    assert.equal(a.read().status,"UNKNOWN");
    await a.change(a.read(),"success");
    assert.equal(b.read(),null);
});

for (const actions of [["pause","end"],["end","discard"],["discard","pause"]]) {
    test("競合 " + actions.join("/"), async () => {
        const [a,b] = tabs();
        const s = await a.change(null,"start",make,()=>0);
        const attempts = await Promise.allSettled([a,b].map((t,i)=>t.change(s,actions[i],null,()=>500)));
        assert.equal(attempts.filter(r=>r.status==="fulfilled").length,1);
        assert.deepEqual(a.read(),b.read());
        assert.equal(a.read()?.status,({pause:"PAUSED",end:"REVIEW"})[actions[0]]);
    });
}

test("再起動後の超過分を除き集計",async()=>{
    const [a,b] = tabs();
    await a.change(null,"start",make,()=>0);
    await b.change(b.read(),"expire",null,()=>3600000);
    assert.equal(a.read().duration,"25");
    assert.equal(a.read().status,"REVIEW");
});
