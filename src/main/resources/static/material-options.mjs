// 資格切替が連続しても、古い応答で選択を戻さない。
export function picker(select, notice) {
    let revision = 0;
    return async (owner, selected = null) => {
        const current = ++revision;
        select.disabled = true;
        select.replaceChildren(new Option("教材を指定しない",""));
        notice.textContent = "";
        if (!owner) return false;
        try {
            const response = await fetch("/materials/options?certificationId="+encodeURIComponent(owner),
                {cache:"no-store",signal:AbortSignal.timeout(10000)});
            if (!response.ok) throw new Error();
            const items = await response.json();
            if (current !== revision) return;
            const options = items.map(item => new Option(item.label,item.id));
            select.append(...options);
            select.disabled = false;
            if (selected != null && selected !== "") {
                if (items.some(item => item.id === selected)) select.value = selected;
                else {
                    const missing = new Option("選び直してください","?",true,true);
                    missing.disabled = true;
                    select.prepend(missing);
                    select.value = "?";
                    notice.textContent = "教材を選び直すか「教材を指定しない」で解除してください。";
                    return false;
                }
            }
            return true;
        } catch {
            if (current !== revision) return;
            notice.textContent = "教材を取得できません。資格を確認して再読み込みしてください。";
            return false;
        }
    };
}

const select = document.getElementById("materialId");
if (select) {
    const notice = document.getElementById("materialNotice");
    const owner = document.getElementById("certificationId");
    const load = picker(select,notice);
    const button = select.form.querySelector('[type="submit"]');
    const refresh = async (id, value) => {
        button.disabled = !!id;
        const ok = await load(id,value);
        if (ok !== undefined) button.disabled = !!id && !ok;
    };
    owner?.addEventListener("change",()=>refresh(owner.value,null));
    select.onchange = () => { notice.textContent = ""; button.disabled = false; };
    select.form.onsubmit = () => !button.disabled;
    refresh(owner?.value ?? select.dataset.owner,select.dataset.selected);
}
