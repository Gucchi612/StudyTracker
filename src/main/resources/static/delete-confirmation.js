"use strict";

// 確認できない環境ではボタンを無効のままにする。
if (typeof window.confirm === "function") {
    for (const form of document.querySelectorAll(".delete-confirmation")) {
        const button = form.querySelector("button");
        const { target, confirmation, question } = form.dataset;
        if (!target || !confirmation || !question) continue;

        button.addEventListener("click", () => {
            if (window.confirm(target + "\n" + question) !== true) return;

            const field = document.createElement("input");
            field.type = "hidden";
            field.name = "confirmation";
            field.value = confirmation;
            form.append(field);
            button.disabled = true;
            form.submit();
        });
        button.disabled = false;
    }
}
