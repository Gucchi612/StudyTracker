(() => {
    const fallback = "/images/default-certification.png";
    for (const image of document.querySelectorAll(".cert-icon")) {
        const recover = () => {
            if (image.getAttribute("src") !== fallback) image.src = fallback;
        };
        image.addEventListener("error", recover);
        if (image.complete && !image.naturalWidth) recover();
    }
    for (const select of document.querySelectorAll(".icon-select select")) {
        const image = select.parentElement.querySelector("img");
        const sync = () => {
            const url = select.selectedOptions[0]?.dataset.icon === "true"
                ? "/certifications/" + select.value + "/icon" : fallback;
            if (image.getAttribute("src") !== url) image.src = url;
        };
        select.addEventListener("change", sync);
        window.addEventListener("pageshow", sync);
        sync();
    }
    const input = document.querySelector("#icon");
    if (!input) return;
    const image = document.querySelector(".icon-picker img");
    const original = image.src;
    const remove = document.querySelector("[name=removeIcon]");
    const reset = document.querySelector("#reset-icon");
    const error = document.querySelector("#icon-error");
    let url;
    function preview() {
        if (url) URL.revokeObjectURL(url);
        url = null;
        error.textContent = "";
        const file = input.files[0];
        reset.hidden = !file;
        image.src = remove?.checked ? fallback : original;
        if (!file) return;
        if (!/\.(png|jpe?g)$/i.test(file.name) || !file.size || file.size > 2097152) {
            error.textContent = "2MiB以内のJPEGまたはPNGを選択してください。";
            return;
        }
        url = URL.createObjectURL(file);
        const probe = new Image();
        probe.onload = () => {
            if (probe.src !== url) return;
            if (probe.width > 4096 || probe.height > 4096 || probe.width * probe.height > 16000000) {
                error.textContent = "画像の解像度が上限を超えています。";
            } else image.src = url;
        };
        probe.onerror = () => {
            if (probe.src === url) error.textContent = "画像を読み込めません。";
        };
        probe.src = url;
    }
    input.onchange = () => {
        if (remove && input.files.length) remove.checked = false;
        preview();
    };
    reset.onclick = () => { input.value = ""; preview(); };
    remove?.addEventListener("change", () => { input.value = ""; preview(); });
})();
