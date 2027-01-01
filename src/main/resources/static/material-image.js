"use strict";
(() => {
    const fallback = "/images/default-material.svg";
    for (const image of document.querySelectorAll(".book-cover")) {
        const failed = () => {
            if (image.getAttribute("src") === fallback) return;
            image.src = fallback;
            if (image.id === "bookPreview") document.getElementById("previewNotice").textContent = "画像を取得できません。";
        };
        image.addEventListener("error", failed);
        if (image.complete && !image.naturalWidth) failed();
    }
    const form = document.querySelector(".book-form");
    if (!form) return;
    const {operation, image, imageUrl} = form.elements;
    const preview = document.getElementById("bookPreview");
    const notice = document.getElementById("previewNotice");
    const original = preview.src;
    const button = document.getElementById("previewButton");
    let local;
    function reset() {
        if (local) URL.revokeObjectURL(local);
        notice.textContent = "";
        preview.src = operation.value === "remove" ? fallback : original;
        for (const [input, mode] of [[image,"file"],[imageUrl,"url"]]) {
            input.disabled = operation.value !== mode;
            input.required = !input.disabled;
            input.parentElement.hidden = input.disabled;
        }
        button.hidden = image.disabled && imageUrl.disabled;
    }
    operation.onchange = reset;
    image.onchange = imageUrl.oninput = reset;
    reset();
    button.onclick = () => {
        reset();
        if (!image.disabled) {
            const file = image.files[0];
            if (!file || file.size > 2097152 || !["image/png","image/jpeg"].includes(file.type)) {
                notice.textContent = "2MiB以内のJPEG・PNGを選択してください。";
                return;
            }
            local = URL.createObjectURL(file);
            preview.src = local;
        } else {
            try {
                const u = new URL(imageUrl.value);
                if (u.protocol !== "https:" || u.username || u.password || !/\.[a-z][a-z0-9-]*$/.test(u.hostname)
                    || /\.(localhost|internal|local|lan|home|home\.arpa)$/.test(u.hostname)
                    || imageUrl.value.length > 2048) throw new Error();
                preview.src = u.href;
            } catch { notice.textContent = "公開サイトのHTTPS画像URLを確認してください。"; }
        }
    };
})();
