import {start, ranges, measure, DAY} from "./study-timer-core.mjs";
import {picker} from "./material-options.mjs";
import {store} from "./study-timer-storage.mjs";

const $ = id => document.getElementById(id);
const mode = () => document.querySelector("[name=mode]:checked").value;
const labels = {RUNNING:"計測中", PAUSED:"一時停止中", WAITING_NEXT:"開始待ち", REVIEW:"計測終了",
    SUBMITTING:"登録処理中", UNKNOWN:"登録結果不明", RECOVERY_REQUIRED:"時計異常のため停止しました"};
const phases = {focus:"集中",short:"短い休憩",long:"長い休憩"};
let db, state, broken, audio, pending = false, wall = Date.now(), mono = performance.now();
const list = id => "/study-records?certificationId=" + id;

function message(text = "") {
    $("message").hidden = !text;
    $("message").textContent = text;
}
function audioError() {
    $("audioNote").textContent = "通知音を再生できません。画面で終了をご確認ください。";
}
function unlock() {
    if (!$("sound").checked) return;
    try {
        audio ??= new AudioContext();
        audio.resume().catch(audioError);
    } catch { audioError(); }
}
function ring() {
    try {
        if (audio?.state !== "running") return audioError();
        const tone = audio.createOscillator(), gain = audio.createGain();
        tone.frequency.value = 740;
        gain.gain.setValueAtTime(0.12,audio.currentTime);
        gain.gain.exponentialRampToValueAtTime(0.001,audio.currentTime + 0.65);
        tone.connect(gain).connect(audio.destination);
        tone.start();
        tone.stop(audio.currentTime + 0.7);
    } catch { audioError(); }
}

function format(seconds) {
    return [Math.floor(seconds/3600),Math.floor(seconds/60)%60,seconds%60]
        .map(n => String(n).padStart(2,"0")).join(":");
}
function paint(now) {
    const s = state;
    const m = s ? measure(s,now) : null;
    const result = s && "memo" in s;
    let seconds = 0;
    if (s) seconds = result || s.config.mode === "watch" ? Math.floor(m.total/1000) : Math.ceil(m.left/1000);
    else if (mode() !== "watch") {
        const key = mode() === "count" ? "duration" : "focus";
        const n = Number($(key).value);
        if (Number.isInteger(n) && n > 0 && n <= ranges[key]) seconds = n*60;
    }
    $("clock").textContent = format(seconds);
    $("summary").textContent = s ? s.date + "（日本時間）・累計学習時間 " +
        (m.total && m.total < 1000 ? "1秒未満" : format(Math.floor(m.total/1000))) : "";
}
const startPicker = picker($("startMaterial"),$("materialNotice"));
const reviewPicker = picker($("reviewMaterial"),$("materialNotice"));
let selectionKey, selectionReady = false, blocked = false;
function showMaterials(s) {
    const review = s && "memo" in s;
    const owner = $("owner").value;
    // 送信直後の遷移で候補通信が切断されないよう、表示先・選択値の変更時だけ取得する。
    const key = JSON.stringify([owner,s?.id,!!review,s?.config.materialId]);
    if (selectionKey === key) return;
    selectionKey = key;
    selectionReady = false;
    const load = review ? reviewPicker : startPicker;
    load(owner,s?.config.materialId).then(ok => {
        if (selectionKey !== key || blocked || ok === undefined) return;
        selectionReady = ok;
        $("send").disabled = !ok || state?.migrationPending || state?.status !== "REVIEW" || !state.total || !owner;
    });
}
function render(s) {
    // 時計の比較は同じ計測区間内に限定する。停止中の時刻補正を次の計測に持ち込まない。
    if (s?.status === "RUNNING" && (s.id !== state?.id || s.since !== state.since)) {
        wall = Date.now();
        mono = performance.now();
    }
    state = s;
    const status = s?.status;
    const result = !!s && "memo" in s;
    const waiting = status === "WAITING_NEXT";
    const recovery = status === "RECOVERY_REQUIRED";
    const active = ["RUNNING","PAUSED","WAITING_NEXT"].includes(status);
    if (s) {
        for (const key of ["owner","category",...Object.keys(ranges)]) $(key).value = s.config[key];
        $(s.config.mode === "watch" ? "mode0" : s.config.mode === "count" ? "mode1" : "mode2").checked = true;
        $("sound").checked = s.sound;
        $("list").href = list(s.config.owner);
    }
    $("owner").dispatchEvent(new Event("change"));
    $("reset").hidden = true;
    $("settings").disabled = !!s;
    $("pomo").hidden = mode() !== "pomo";
    $("count").hidden = mode() !== "count";
    $("phase").textContent = s ? (mode() === "pomo" && !result ?
        phases[s.phase] + " " + s.set + " / " + s.config.sets + " ・ " : "") + labels[status] : "未開始";
    $("start").hidden = !!s;
    $("start").disabled = !$("owner").value || !$("category").value;
    $("pause").hidden = status !== "RUNNING";
    $("resume").hidden = !waiting && status !== "PAUSED";
    $("resume").textContent = waiting ? phases[s.phase] + "を開始" : "再開";
    $("end").hidden = !(active || recovery);
    $("end").textContent = recovery ? "時間を確認して終了" : "学習終了";
    $("discard").hidden = !(active || recovery || status === "REVIEW");
    $("audio").hidden = result || recovery;
    $("review").hidden = !result;
    $("review").disabled = status !== "REVIEW";
    $("send").hidden = status !== "REVIEW";
    showMaterials(s);
    $("migration").hidden = !s?.migrationPending || status !== "REVIEW";
    $("send").disabled = !!s?.migrationPending || !selectionReady || !s?.total || !$("owner").value;
    $("unknown").hidden = status !== "UNKNOWN";
    for (const [key,value] of [["minutes",s?.duration],["memo",s?.memo]]) {
        if ($(key).value !== (value ?? "")) $(key).value = value ?? "";
    }
    if (s && !$("owner").value) message("保存された資格を選択できません。再読み込みし、削除済みなら結果を控えて手動登録してください。");
    else if (result && !s.total) message("計測時間が0秒のため登録できません。");
    else if (recovery) message("時計の変更を検知しました。確定済みの時間をご確認ください。");
    paint(Date.now());
}
function block(error) {
    blocked = true;
    state = null;
    $("settings").disabled = $("review").disabled = true;
    for (const id of ["migration","start","send","resume","end","discard","pause","reset","unknown"]) $(id).hidden = true;
    message(error.message);
}
function refresh() {
    try {
        message();
        const saved = db.read();
        blocked = false;
        render(saved);
    } catch {
        $("settings").disabled = $("start").disabled = true;
        message("保存内容を読み取れません。未対応の形式・破損・ブラウザ設定をご確認ください。");
        try {
            if (localStorage.getItem(db.legacy) !== null) {
                return block(new Error(localStorage.getItem(db.key) !== null ?
                    "旧版と新版の計測が競合しています。両方を保持しています。各タブの結果と登録状況を確認してください。" :
                    "旧版の計測が残っています。旧版タブを閉じて再読み込みしてください。"));
            }
            broken = localStorage.getItem(db.key);
            $("reset").hidden = broken === null;
        } catch { /* 保存領域へアクセスできない場合は破棄も行わない。 */ }
    }
}
async function change(action, value, expected = state) {
    const next = await db.change(expected,action,value);
    message();
    render(next?.status === "COMPLETED" ? null : next);
    return next;
}
function failed(error) {
    refresh();
    message("操作を完了できません。保存設定と現在の状態をご確認ください。" + error.message);
}
function click(id, fn) {
    $(id).onclick = async () => {
        if (pending) return;
        pending = true;
        try { await edits; await fn(); } catch (error) { failed(error); }
        finally { pending = false; }
    };
}
function begin() {
    const config = {materialId:$("startMaterial").value || null,owner:$("owner").value,category:$("category").value,mode:mode(),sound:$("sound").checked};
    for (const [key,max] of Object.entries(ranges)) {
        const input = $(key);
        if (!input.closest("[hidden]") && (!/^[0-9]+$/.test(input.value) || +input.value < 1 || +input.value > max)) {
            input.focus();
            return message("設定は1〜" + max + "の半角整数で入力してください。");
        }
        config[key] = input.closest("[hidden]") ? Number(input.defaultValue) : Number(input.value);
    }
    unlock();
    return change("start", now => start(crypto.randomUUID(),config,now),null);
}

async function post(path, data) {
    const response = await fetch("/study-timer/" + path,{method:"POST",
        body:new URLSearchParams({...data,_csrf:$("csrf").value}),signal:AbortSignal.timeout(15000)});
    if (response.status === 403) return {state:"REJECTED",errors:{csrf:"画面を再読み込みしてから登録してください。"}};
    if (!response.ok) throw new Error("登録結果を確認できません。");
    return response.json();
}
// 状態更新の排他とは別に送信元の生存を示す。タブ消失時にはブラウザが解放する。
function submit() {
    if (blocked || !selectionReady || $("reviewMaterial").value !== (state.config.materialId ?? ""))
        return message("教材を再確認してください。");
    const original = state, request = crypto.randomUUID();
    return navigator.locks.request("studytracker.submit." + request, async () => {
        const s = await change("send",request,original);
        await sendRecord(s);
    });
}
function recoverSubmission() {
    const s = state;
    if (s?.status !== "SUBMITTING") return;
    navigator.locks.request("studytracker.submit." + s.request,{ifAvailable:true}, lock => {
        if (lock) return change("lost",null,s);
    }).catch(failed);
}
async function sendRecord(s) {
    const requestId = s.request;
    try {
        const ticket = await post("registration-token",{requestId});
        const answer = ticket.token ? await post("register",{requestId,token:ticket.token,
            certificationId:s.config.owner,materialId:s.config.materialId ?? "",category:s.config.category,studyDate:s.date,
            elapsedMs:s.total,durationMinutes:s.duration,memo:s.memo}) : ticket;
        if (answer.state === "SAVED") {
            // 一覧へ直接遷移するので開始画面の候補を再取得しない。
            await db.change(s,"success");
            location.assign(list(s.config.owner));
        } else if (answer.state === "REJECTED") {
            selectionKey = null;
            await change("retry",null,s);
            message(Object.values(answer.errors ?? {}).join(" ") || "登録を拒否されました。");
            if (answer.errors?.certificationId) $("send").disabled = true;
        } else await change("lost",null,s);
    } catch {
        await change("lost",null,s);
    }
}
async function check(retry = false) {
    const s = state;
    const response = await fetch("/study-timer/registration-status?requestId=" + s.request,{cache:"no-store"});
    const result = (await response.json()).state;
    if (result === "SAVED") {
        if (confirm("登録済みです。計測結果をクリアしますか？")) await change("success",null,s);
    } else if (retry && result !== "PROCESSING") {
        if (confirm("重複する可能性があります。処理が終了し、未登録であることを一覧で確認しましたか？")) {
            selectionKey = null;
            await change("retry",null,s);
        }
    } else message(result === "PROCESSING" ? "サーバーで処理中です。再登録しないでください。" :
        result === "REJECTED" ? "登録は拒否されました。" : "登録の成否を確定できません。一覧をご確認ください。");
}
let edits = Promise.resolve();
function edit() {
    const original = state;
    const value = {duration:$("minutes").value,memo:$("memo").value};
    edits = edits.then(async () => {
        if (state?.id !== original.id || state.status !== "REVIEW") return;
        state = await db.change(state,"edit",value);
    }).catch(error => {
        $("send").disabled = true;
        message("入力を保存できません。内容を控えて再読み込みしてください。" + error.message);
    });
}
async function tick() {
    const now = Date.now(), current = performance.now();
    const abnormal = now < wall || (!document.hidden && current - mono < 3000 && Math.abs(now-wall-current+mono) >= 5000);
    wall = now;
    mono = current;
    const s = state;
    if (pending) return;
    if (s?.status === "SUBMITTING" && now - s.updated > 32000) recoverSubmission();
    if (s?.status !== "RUNNING") return;
    if (!abnormal && now >= s.updated && measure(s,now).left) return paint(now);
    pending = true;
    try {
        const next = await change(abnormal || now < s.updated ? "clock" : "expire");
        // 終了遷移を保存できたタブだけが通知する。
        if (next.status !== "RECOVERY_REQUIRED" && s.sound && s.config.mode !== "watch" && now - s.since <= DAY) ring();
        if (now - s.since > DAY) message("長時間経過したため上限を適用しました。時間をご確認ください。");
    } catch (error) { failed(error); }
    finally { pending = false; }
}

try {
    if (!navigator.locks || !crypto.randomUUID) throw new Error();
    const probe = "studytracker.probe." + crypto.randomUUID();
    localStorage.setItem(probe,"1");
    localStorage.removeItem(probe);
    db = store(localStorage,navigator.locks);
    try { await db.migrate(); }
    catch (error) {
        if (localStorage.getItem(db.legacy) !== null) block(error);
    }
    refresh();
    recoverSubmission();
    $("settings").oninput = () => { if (!state) render(null); };
    for (const b of document.querySelectorAll("[data-minutes]")) b.onclick = () => {
        $("duration").value = b.dataset.minutes;
        paint(Date.now());
    };
    click("start",begin);
    click("pause",() => change("pause"));
    click("resume",() => { unlock(); return change("resume"); });
    click("sound",() => { unlock(); if (state) return change("sound",$("sound").checked); });
    click("end",() => change("end"));
    click("discard",() => confirm("計測結果と入力内容を破棄しますか？") && change("discard"));
    click("reset",async () => {
        if (confirm("保存内容を破棄しますか？ 登録状況が不明な場合は先に一覧を確認してください。")) {
            await db.resetBroken(broken);
            location.reload();
        }
    });
    $("reviewMaterial").onchange = () => {
        const value = $("reviewMaterial").value || null;
        $("send").disabled = true;
        selectionReady = false;
        edits = edits.then(() => change("material",value)).catch(failed);
    };
    $("minutes").oninput = $("memo").oninput = edit;
    click("migration",() => confirm("旧版タブを閉じ、一覧でこの結果が未登録と確認しましたか？") && change("confirmMigration"));
    click("send",submit);
    click("check",check);
    click("done",() => confirm("一覧で登録済みと確認しましたか？") && change("success"));
    click("retry",() => check(true));
    addEventListener("storage",e => { if (!e.key || e.key === db.key || e.key === db.legacy) refresh(); });
    addEventListener("pageshow",e => { if (e.persisted) { refresh(); recoverSubmission(); } });
    document.addEventListener("visibilitychange",tick);
    setInterval(tick,250);
    tick();
} catch {
    message("保存領域またはWeb Locksが利用できないため開始できません。ブラウザ設定をご確認ください。");
}
