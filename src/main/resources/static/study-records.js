"use strict";

// 確認できない環境ではボタンを無効のままにする。
if (typeof window.confirm === "function") {
    for (const form of document.querySelectorAll(".delete-record")) {
        const button = form.querySelector("button");
        const { target, confirmation } = form.dataset;
        if (!target || !confirmation) continue;

        button.addEventListener("click", () => {
            if (window.confirm(target + "\nこの学習記録を削除しますか？") !== true) return;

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
