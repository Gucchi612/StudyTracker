"use strict";

const tip = document.createElement("div");
tip.className = "day-tip";
tip.hidden = true;
// 読み上げ用の同じ情報は各リンクのアクセシブル名に含めている。
tip.setAttribute("aria-hidden", "true");
document.body.append(tip);

function hideDayTip() {
    tip.hidden = true;
}

function showDayTip(event) {
    const link = event.currentTarget;
    tip.textContent = link.getAttribute("aria-label");
    tip.hidden = false;
    const rect = link.getBoundingClientRect();
    const center = rect.left + (rect.width - tip.offsetWidth) / 2;
    tip.style.left = Math.max(6, Math.min(center, innerWidth - tip.offsetWidth - 6)) + "px";
    const above = rect.top - tip.offsetHeight - 6;
    tip.style.top = (above < 0 ? rect.bottom + 6 : above) + "px";
}

for (const link of document.querySelectorAll(".month-grid a")) {
    link.addEventListener("mouseenter", showDayTip);
    link.addEventListener("focus", showDayTip);
    link.addEventListener("mouseleave", hideDayTip);
    link.addEventListener("blur", hideDayTip);
}
window.addEventListener("resize", hideDayTip);
window.addEventListener("scroll", () => {
    const link = document.activeElement;
    if (!tip.hidden && link.matches(".month-grid a:focus-visible")) {
        showDayTip({ currentTarget: link });
    } else {
        hideDayTip();
    }
});
document.addEventListener("keydown", event => {
    if (event.key === "Escape") hideDayTip();
});
