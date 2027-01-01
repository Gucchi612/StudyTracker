export const DAY = 86400000;
export const jst = ms => new Date(ms + 32400000).toISOString().slice(0, 10);
export const minutes = ms => ms > 0 ? Math.max(1, Math.floor((ms + 30000) / 60000)) : 0;
export const ranges = {duration:1440, focus:120, short:60, long:120, sets:12};

export function start(id, config, now) {
    return {version:2, id, revision:0, config:{materialId:null,...config}, date:jst(now), started:now, updated:now,
        status:"RUNNING", phase:"focus", set:1, total:0, elapsed:0, since:now, sound:config.sound};
}

export function limit(s) {
    const c = s.config;
    return c.mode === "watch" ? DAY : (c.mode === "count" ? c.duration : c[s.phase]) * 60000;
}

export function measure(s, now) {
    const delta = s.status === "RUNNING" ? Math.max(0, now - s.since) : 0;
    const elapsed = Math.min(limit(s), s.elapsed + delta);
    const total = s.total + (s.phase === "focus" ? elapsed - s.elapsed : 0);
    return {elapsed, total, left:limit(s) - elapsed};
}

function review(s) {
    return {...s, status:"REVIEW", duration:String(minutes(s.total)), memo:"", since:null};
}

export function transition(state, action, now, value) {
    const s = {...state};
    const status = s.status;
    if (status === "RUNNING") {
        if (action === "clock" || now < s.updated) {
            return {...s, status:"RECOVERY_REQUIRED", since:null};
        }
        const {elapsed,total,left} = measure(s, now);
        if (!left || action === "pause" || action === "end") {
            Object.assign(s, {elapsed,total,since:null});
        }
        if (!left && action !== "end") {
            if (s.config.mode !== "pomo" || total === DAY || s.phase === "long") return review(s);
            if (s.phase === "short") {
                s.set++;
                s.phase = "focus";
            } else s.phase = s.set === s.config.sets ? "long" : "short";
            return {...s, elapsed:0, status:"WAITING_NEXT"};
        }
        if (action === "pause") return {...s, status:"PAUSED"};
    }
    if (action === "resume" && ["PAUSED","WAITING_NEXT"].includes(status)) {
        if (now < s.updated) return {...s, status:"RECOVERY_REQUIRED"};
        return {...s, since:now, status:"RUNNING"};
    }
    if (action === "end" && ["RUNNING","PAUSED","WAITING_NEXT","RECOVERY_REQUIRED"].includes(status)) return review(s);
    if (action === "sound" && ["RUNNING","PAUSED","WAITING_NEXT"].includes(status)) return {...s,sound:value};
    if (status === "REVIEW") {
        if (action === "material") return {...s,config:{...s.config,materialId:value}};
        if (action === "edit") return {...s,duration:value.duration,memo:value.memo};
        if (action === "send" && s.total > 0) return {...s,status:"SUBMITTING",request:value};
    }
    if (status === "SUBMITTING" && action === "lost") return {...s,status:"UNKNOWN"};
    if (["SUBMITTING","UNKNOWN"].includes(status)) {
        if (action === "success") return {...s,status:"COMPLETED"};
        if (action === "retry") {
            delete s.request;
            return {...s,status:"REVIEW"};
        }
    } else if (action === "discard") return null;
    throw new Error("現在の状態では操作できません。");
}
