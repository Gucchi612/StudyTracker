import {DAY, jst, ranges, limit, transition} from "./study-timer-core.mjs";

const KEY = "studytracker.timer";
const uuid = x => typeof x === "string" && /^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(x);
const integer = (x,min,max) => Number.isSafeInteger(x) && min <= x && x <= max;

export function valid(s) {
    const c = s?.config;
    if (!c || s.version !== 1 || !uuid(s.id) || !integer(s.revision,0,Number.MAX_SAFE_INTEGER)
        || !["watch","count","pomo"].includes(c.mode) || typeof s.sound !== "boolean"
        || typeof c.owner !== "string" || !/^[1-9]\d{0,18}$/.test(c.owner)
        || !["TEXTBOOK","VIDEO_COURSE","PRACTICE","MOCK_EXAM","HANDS_ON","OTHER"].includes(c.category)
        || !Object.entries(ranges).every(([key,max]) => integer(c[key],1,max))
        || !integer(s.started,0,253402268399999) || !integer(s.updated,s.started,253402268399999)
        || s.date !== jst(s.started) || !integer(s.total,0,DAY)
        || !["focus","short","long"].includes(s.phase) || !integer(s.set,1,c.sets)
        || !integer(s.elapsed,0,limit(s))) return false;
    const result = ["REVIEW","SUBMITTING","UNKNOWN","COMPLETED"].includes(s.status);
    if (!result && !["RUNNING","PAUSED","WAITING_NEXT","RECOVERY_REQUIRED"].includes(s.status)) return false;
    if (s.status === "RUNNING" ? !integer(s.since,s.started,s.updated) : s.since !== null) return false;
    if (!result && (s.total === DAY || s.elapsed === limit(s))) return false;
    if (c.mode !== "pomo") {
        if (s.phase !== "focus" || s.set !== 1 || s.status === "WAITING_NEXT" || s.total !== s.elapsed) return false;
    } else {
        if (s.phase === "short" && s.set === c.sets || s.phase === "long" && s.set !== c.sets) return false;
        if (s.status === "WAITING_NEXT" && (s.elapsed || s.phase === "focus" && s.set === 1)) return false;
        const focus = c.focus * 60000;
        if (s.total !== (s.set-1)*focus + (s.phase === "focus" ? s.elapsed : focus)) return false;
    }
    if (result && (typeof s.memo !== "string" || typeof s.duration !== "string")) return false;
    return !result || s.status === "REVIEW" || s.total > 0 && uuid(s.request);
}

export function store(storage, locks) {
    function read() {
        const raw = storage.getItem(KEY);
        if (raw === null) return null;
        const s = JSON.parse(raw);
        if (!valid(s)) throw new Error("保存形式または内容が不正です。");
        return s;
    }
    function change(expected, action, value, clock = Date.now) {
        return locks.request(KEY, () => {
            const old = read();
            if (expected?.id !== old?.id || expected?.revision !== old?.revision) {
                throw new Error("別の操作で更新されました。最新の状態をご確認ください。");
            }
            const now = clock();
            const next = old ? transition(old,action,now,value) : action === "start" ? value(now) : null;
            if (next) {
                next.updated = Math.max(next.updated,now);
                next.revision++;
                if (!valid(next)) throw new Error("資格・学習方法・時間設定を確認してください。");
            }
            if (!next || next.status === "COMPLETED") storage.removeItem(KEY);
            else storage.setItem(KEY,JSON.stringify(next));
            return next;
        });
    }
    function resetBroken(raw) {
        return locks.request(KEY, () => {
            if (raw !== null && storage.getItem(KEY) === raw) storage.removeItem(KEY);
        });
    }
    return {read,change,resetBroken,key:KEY};
}
