import {DAY, jst, ranges, limit, transition} from "./study-timer-core.mjs";

const LEGACY = "studytracker.timer";
const KEY = "studytracker.timer.v2";
const conflict = "旧版と新版の計測結果が両方あります。自動処理を停止しました。各タブの結果と登録状況を確認してください。";
const materialId = id => id === null || (typeof id === "string" && /^[1-9]\d{0,18}$/.test(id)
    && BigInt(id) <= 9223372036854775807n);
const uuid = x => typeof x === "string" && /^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(x);
const integer = (x,min,max) => Number.isSafeInteger(x) && min <= x && x <= max;

function validBody(s) {
    const c = s?.config;
    if (!c || ![1,2].includes(s.version) || !uuid(s.id) || !integer(s.revision,0,Number.MAX_SAFE_INTEGER)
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

export function valid(s) {
    return validBody(s) && (s.version === 1 || materialId(s.config.materialId));
}

export function store(storage, locks) {
    function read() {
        const raw = storage.getItem(KEY);
        if (storage.getItem(LEGACY) !== null) throw new Error(raw === null ? "旧版の計測があります。再読み込みしてください。" : conflict);
        if (raw === null) return null;
        const s = JSON.parse(raw);
        if (!validBody(s) || s.version !== 2) throw new Error("保存形式または内容が不正です。");
        // 教材部分のみ異常なら計測を継続し、送信前に明示的な再選択を求める。
        if (!materialId(s.config.materialId)) s.config.materialId = "?";
        return s;
    }

    function migrate() {
        return locks.request(LEGACY, () => {
            const raw = storage.getItem(LEGACY);
            if (raw === null) return read();
            if (storage.getItem(KEY) !== null) throw new Error(conflict);
            const s = JSON.parse(raw);
            if (!valid(s) || s.version !== 1) throw new Error("旧版の計測を確認できません。");
            // 中断中に旧版が登録・削除した可能性を、再読込後にも識別する。
            const migrated = {...s,version:2,config:{...s.config,materialId:null}};
            const next = JSON.stringify({...migrated,migrationPending:true});
            storage.setItem(KEY,next);
            if (storage.getItem(KEY) !== next || storage.getItem(LEGACY) !== raw) {
                throw new Error("移行結果を確認できません。旧データを保持しました。");
            }
            storage.removeItem(LEGACY);
            if (storage.getItem(LEGACY) !== null) throw new Error(conflict);
            storage.setItem(KEY,JSON.stringify(migrated));
            return read();
        });
    }

    function change(expected, action, value, clock = Date.now) {
        return locks.request(LEGACY, () => {
            const old = read();
            if (expected?.id !== old?.id || expected?.revision !== old?.revision) {
                throw new Error("別の操作で更新されました。最新の状態をご確認ください。");
            }
            if (action === "send" && !materialId(old?.config.materialId)) throw new Error("教材を再確認してください。");
            const now = clock();
            if (action === "send" && old.migrationPending) throw new Error("旧版での登録状況を確認してください。");
            const next = action === "confirmMigration" && old?.migrationPending && old.status === "REVIEW"
                ? {...old,migrationPending:false}
                : old ? transition(old,action,now,value) : action === "start" ? value(now) : null;
            if (next) {
                next.updated = Math.max(next.updated,now);
                next.revision++;
                if (!valid(next) && !(next.config.materialId === "?" && old?.config.materialId === "?" && validBody(next))) throw new Error("資格・学習方法・時間設定を確認してください。");
            }
            if (!next || next.status === "COMPLETED") storage.removeItem(KEY);
            else storage.setItem(KEY,JSON.stringify(next));
            return next;
        });
    }
    function resetBroken(raw) {
        return locks.request(LEGACY, () => {
            if (raw !== null && storage.getItem(KEY) === raw && storage.getItem(LEGACY) === null)
                storage.removeItem(KEY);
        });
    }
    return {read,change,resetBroken,migrate,key:KEY,legacy:LEGACY};
}
