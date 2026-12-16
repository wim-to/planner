// The up and down arrows at the end of a row that set an order (Wim, 2026-12-16: no order pages).
// Android: ui/components/MoveArrows.kt.
import { ArrowDown16Regular, ArrowUp16Regular } from '@fluentui/react-icons';
import { IconButton, useT } from './ui.jsx';

/** Moves row [index] of [count] rows named [name] one place up or down with onMove(from, to); nothing with one row. */
export function MoveArrows({ index, count, name, onMove }) {
  const t = useT();
  if (count < 2) return null;
  return (
    <span className="move-arrows">
      <IconButton label={t('settings.moveUp', { name })} disabled={index === 0} onClick={() => onMove(index, index - 1)}>
        <ArrowUp16Regular />
      </IconButton>
      <IconButton label={t('settings.moveDown', { name })} disabled={index === count - 1} onClick={() => onMove(index, index + 1)}>
        <ArrowDown16Regular />
      </IconButton>
    </span>
  );
}
