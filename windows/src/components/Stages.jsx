// The stages of the one calendar view (lib/calendarStage.js): which one is on screen, and the grip that
// moves between them on a phone-width window. The grip is Fluent's GridSplitter (Windows Community Toolkit): a strip along the
// whole edge with a small grey thumb, that drags, takes the arrow keys and, with a click, goes to the other stage.
import { useRef } from "react";
import { useStore } from "../store/useStore.js";
import { DOCKED, PHONE, STAGES, otherStage, releaseStage, stageIn } from "../lib/calendarStage.js";
import { pointerGesture } from "../lib/pointerGesture.js";
import { afterTouch } from "../lib/dragHold.js";
import { isKeyboardClick } from "../lib/uiHelpers.js";
import { useMedia, useT } from "./ui.jsx";

/** The stage on screen: "month" or "week" (the hours). */
export function useStage() {
    const docked = useMedia(`(max-width: ${DOCKED - 1}px)`);
    const phone = useMedia(`(max-width: ${PHONE - 1}px)`);
    return useStore((s) => stageIn(s, phone ? 0 : docked ? PHONE : DOCKED));
}

/** Less movement than this is a click on the grip (px). */
const CLICK = 4;

/**
 * The grip on the edge of the month. `stops()`: where that edge is in both stages (px), `onPull(at)`:
 * where it is while it is pulled, null once it is released.
 */
export function Grip({ stage, stops, onPull }) {
    const t = useT();
    const setView = useStore((s) => s.setView);
    const next = otherStage(stage);
    const moved = useRef(false);
    const onPointerDown = (e) => {
        if (e.button !== 0 || !e.isPrimary) return;
        const places = stops();
        const from = e.clientY;
        const values = Object.values(places);
        const [least, most] = [Math.min(...values), Math.max(...values)];
        let at = places[stage];
        moved.current = false;
        pointerGesture({
            onMove: (m) => {
                if (m.pointerId !== e.pointerId) return;
                const by = m.clientY - from;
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
        let to = null;
        if (e.key === "Enter" || e.key === " ") to = next;
        else if (e.key === "ArrowDown") to = "month";
        else if (e.key === "ArrowUp") to = "week";
        else if (e.key === "Home") to = STAGES[0];
        else if (e.key === "End") to = STAGES[1];
        if (!to) return;
        e.preventDefault();
        e.stopPropagation();
        if (to !== stage) setView(to);
    };
    return (
        <div
            className="stage-grip"
            role="separator"
            tabIndex={0}
            aria-orientation="horizontal"
            aria-label={t("view.label")}
            aria-valuemin={0}
            aria-valuemax={1}
            aria-valuenow={stage === "month" ? 1 : 0}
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
