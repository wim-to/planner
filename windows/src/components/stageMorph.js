// The movement between the full month and a week's hours (Wim, 2026-12-28): the week grows over the calendar,
// its items slide to their hour and the other weeks are pushed out; back the same way. The picture of the
// stage that goes is a copy that is only there for the movement.
import { useEffect, useLayoutEffect, useRef } from "react";
import { useStore } from "../store/useStore.js";
import { stageIn } from "../lib/calendarStage.js";
import { morphFrames, pushed } from "../lib/stageMorph.js";

export const MORPH_MS = 320;
const MOVE = { duration: MORPH_MS, easing: "cubic-bezier(0.2, 0, 0, 1)", fill: "backwards" };
const FADE = { duration: MORPH_MS / 2, easing: "linear", fill: "both" };

const rectOf = (el) => {
    const { left, top, width, height } = el.getBoundingClientRect();
    return { left, top, width, height };
};
/** The items in `box` by their id; an item drawn twice (past midnight) counts where it starts. */
function itemsIn(box) {
    const all = new Map();
    for (const el of box.querySelectorAll("[data-item]")) if (!el.closest("[inert]") && !all.has(el.dataset.item)) all.set(el.dataset.item, el);
    return all;
}

function capture(box, stage) {
    const copy = box.cloneNode(true);
    copy.className += " stage-ghost";
    copy.inert = true;
    copy.setAttribute("aria-hidden", "true");
    for (const el of copy.querySelectorAll("[data-drop-id]")) delete el.dataset.dropId;
    const scroller = box.querySelector(".month, .scroller");
    return {
        stage,
        copy,
        scroll: scroller ? scroller.scrollTop : 0,
        focused: box.contains(document.activeElement),
        items: new Map([...itemsIn(box)].map(([id, el]) => [id, rectOf(el)])),
        rows: new Map([...box.querySelectorAll("[data-week]")].map((el) => [el.dataset.week, rectOf(el)])),
    };
}

function play(box, was, stage) {
    const week = box.querySelector("[data-open-week]")?.dataset.openWeek || was.week;
    if (was.focused) (box.querySelector(stage === "month" ? `[data-week="${week}"] .week-toggle` : ".week-toggle") || box.querySelector(".week-toggle"))?.focus({ preventScroll: true });
    if (matchMedia("(prefers-reduced-motion: reduce)").matches || !box.animate) return;
    const { copy } = was;
    box.parentElement.appendChild(copy);
    copy.querySelector(".month, .scroller").scrollTop = was.scroll;
    const area = rectOf(box);
    const opening = stage === "week";
    const month = opening ? copy : box;
    const rows = opening ? was.rows : new Map([...box.querySelectorAll("[data-week]")].map((el) => [el.dataset.week, rectOf(el)]));
    const open = rows.get(week);
    if (open)
        for (const el of month.querySelectorAll("[data-week]")) {
            const by = pushed(rows.get(el.dataset.week).top, open, area);
            const out = { transform: `translateY(${by}px)` };
            if (by) el.animate(opening ? [{ transform: "none" }, out] : [out, { transform: "none" }], { ...MOVE, fill: "both" });
            else if (opening) el.animate([{ opacity: 1 }, { opacity: 0 }], FADE);
        }
    const gone = itemsIn(copy);
    for (const [id, el] of itemsIn(box)) {
        const from = was.items.get(id);
        const frames = from && morphFrames(from, rectOf(el));
        if (gone.has(id)) gone.get(id).style.visibility = "hidden";
        if (frames) el.animate(frames, MOVE);
        else if (!from && opening) el.animate([{ opacity: 0 }, { opacity: 1 }], FADE);
    }
    for (const el of copy.querySelectorAll(".month-names, .week-head, .cal-grid")) el.animate([{ opacity: 1 }, { opacity: 0 }], FADE);
    setTimeout(() => copy.remove(), MORPH_MS);
}

/** Plays the movement in `box` whenever `stage` changes. */
export function useStageMorph(box, stage) {
    const was = useRef(null);
    useEffect(
        () =>
            // Before React draws the new stage: what is on screen now.
            useStore.subscribe((s, old) => {
                const from = stageIn(old, window.innerWidth);
                if (from === stageIn(s, window.innerWidth) || !box.current) return;
                was.current = { ...capture(box.current, from), week: box.current.querySelector("[data-open-week]")?.dataset.openWeek };
            }),
        [box],
    );
    useLayoutEffect(() => {
        if (!was.current) return undefined;
        // The new month measures itself first; this still comes before it is painted.
        const frame = requestAnimationFrame(() => {
            const before = was.current;
            was.current = null;
            if (before && before.stage !== stage && box.current) play(box.current, before, stage);
        });
        return () => cancelAnimationFrame(frame);
    }, [box, stage]);
}
