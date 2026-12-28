// The one way to tick something off (Wim, 2026-12-16; Android ui/components/TickCircle.kt), for tasks
// and routines alike, drawn as Fluent's circular checkbox (as Microsoft To Do): a thin ring in the
// item's colour that shows a faint check on hover. `progress` (0..1) fills it as a pie (a task in
// progress, a routine's moments, a count routine's +1s), `done` fills it with a check, or a cross
// when it was `skipped`. `inner` (a
// routine's icon) sits in the ring while it isn't done. Without `onClick` it only shows the state.
import { Checkmark12Filled, Dismiss12Filled } from '@fluentui/react-icons';
import { readableOn } from '../lib/uiHelpers.js';

/** The pie of `p` (0..1) in a circle of radius `r` around (r, r), as an SVG path. */
function pie(p, r) {
  if (p >= 1) return null;
  const a = 2 * Math.PI * p - Math.PI / 2;
  const x = r + r * Math.cos(a);
  const y = r + r * Math.sin(a);
  return `M${r} ${r} L${r} 0 A${r} ${r} 0 ${p > 0.5 ? 1 : 0} 1 ${x.toFixed(3)} ${y.toFixed(3)} Z`;
}

export function TickCircle({ color, progress = 0, done = false, skipped = false, label, state, onClick, inner = null, disabled = false }) {
  const R = 10;
  const p = Math.max(0, Math.min(1, progress || 0));
  const Mark = skipped ? Dismiss12Filled : Checkmark12Filled;
  const ring = (
    <span className="tick-ring" style={{ '--c': color }} aria-hidden="true">
      <svg width={2 * R} height={2 * R} viewBox={`0 0 ${2 * R} ${2 * R}`}>
        {done ? (
          <circle cx={R} cy={R} r={R} className="tick-fill" />
        ) : (
          <>
            {p > 0 && (p >= 1 ? <circle cx={R} cy={R} r={R} className="tick-part" /> : <path d={pie(p, R)} className="tick-part" />)}
            <circle cx={R} cy={R} r={R - 1} className="tick-line" />
          </>
        )}
      </svg>
      {done ? (
        <Mark className="tick-check" style={{ color: readableOn(color) }} />
      ) : inner ? (
        <span className="tick-inner">{inner}</span>
      ) : (
        onClick && <Checkmark12Filled className="tick-check tick-hover" />
      )}
    </span>
  );
  if (!onClick) {
    return (
      <span className="tick-circle" role="img" aria-label={state ? `${label}, ${state}` : label}>
        {ring}
      </span>
    );
  }
  return (
    <button type="button" className="tick-circle" aria-label={label} aria-description={state || undefined} title={label} disabled={disabled} aria-busy={disabled || undefined} onClick={onClick}>
      {ring}
    </button>
  );
}
