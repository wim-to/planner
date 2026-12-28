// The stages of the one calendar view (lib/calendarStage.js): which one is on screen, and the grip that
// moves between them. The grip is Fluent's GridSplitter (Windows Community Toolkit): a strip along the
// whole edge with a small grey thumb, that drags, takes the arrow keys and, with a click, goes one stage on.
import { useRef } from "react";
import { useStore } from "../store/useStore.js";
import { WIDE, currentStage, nextStage, releaseStage, stagesFor, stepStage } from "../lib/calendarStage.js";
import { pointerGesture } from "../lib/pointerGesture.js";
import { afterTouch } from "../lib/dragHold.js";
import { isKeyboardClick } from "../lib/uiHelpers.js";
import { useMedia, useT } from "./ui.jsx";

/** Whether the small month and the list stand beside the week. */
export const useWide = () => useMedia(`(min-width: ${WIDE}px)`);

/** The stage on screen: "month", "schedule" or "week". */
export function useStage() {
    // A window that gets wider or narrower draws again: the list is a stage of its own under WIDE only.
    useWide();
    return useStore((s) => currentStage(s.device.view, s.settings.view, window.innerWidth));
}

/** Less movement than this is a click on the grip (px). */
const CLICK = 4;

/**
 * The grip on the edge of the month. `stops()`: where that edge is in every stage (px), `onPull(at)`:
 * where it is while it is pulled, null once it is released.
 */
export function Grip({ stage, vertical = false, stops, onPull }) {
    const t = useT();
    const setView = useStore((s) => s.setView);
    const all = stagesFor(window.innerWidth);
    const next = nextStage(stage, window.innerWidth);
    const moved = useRef(false);
    const onPointerDown = (e) => {
        if (e.button !== 0 || !e.isPrimary) return;
        const places = stops();
        const from = vertical ? e.clientX : e.clientY;
        const values = Object.values(places);
        const [least, most] = [Math.min(...values), Math.max(...values)];
        let at = places[stage];
        moved.current = false;
        pointerGesture({
            onMove: (m) => {
                if (m.pointerId !== e.pointerId) return;
                const by = (vertical ? m.clientX : m.clientY) - from;
                if (!moved.current && Math.abs(by) < CLICK) return;
                moved.current = true;
                at = Math.min(most, Math.max(least, places[stage] + by));
                onPull(at);
            },
            onDone: () => {
                onPull(null);
                const to = moved.current ? releaseStage(places, stage, at) : next;
                if (to === stage) return;
                // The click after a tap must not land on what the new stage has under the finger.
                if (e.pointerType === "touch" && !moved.current) afterTouch(window, () => setView(to));
                else setView(to);
            },
            onCancel: () => onPull(null),
        });
    };
    const onKeyDown = (e) => {
        if (e.altKey || e.ctrlKey || e.metaKey) return;
        const [back, on] = vertical ? ["ArrowRight", "ArrowLeft"] : ["ArrowDown", "ArrowUp"];
        let to = null;
        if (e.key === "Enter" || e.key === " ") to = next;
        else if (e.key === back) to = stepStage(stage, -1, window.innerWidth);
        else if (e.key === on) to = stepStage(stage, 1, window.innerWidth);
        else if (e.key === "Home") to = all[0];
        else if (e.key === "End") to = all[all.length - 1];
        if (!to) return;
        e.preventDefault();
        e.stopPropagation();
        if (to !== stage) setView(to);
    };
    return (
        <div
            className={`stage-grip${vertical ? " vertical" : ""}`}
            role="separator"
            tabIndex={0}
            aria-orientation={vertical ? "vertical" : "horizontal"}
            aria-label={t("view.label")}
            aria-valuemin={0}
            aria-valuemax={all.length - 1}
            aria-valuenow={all.length - 1 - all.indexOf(stage)}
            aria-valuetext={t(`view.${stage}`)}
            title={t(`view.${next}`)}
            onPointerDown={onPointerDown}
            // Assistive technology clicks without a pointer.
            onClick={(e) => isKeyboardClick(e) && setView(next)}
            onKeyDown={onKeyDown}
        >
            <span aria-hidden="true" />
        </div>
    );
}
