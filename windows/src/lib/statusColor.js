// The colour of a task's status, for the coloured icon on its status button (docs/design.md, "Item
// forms"). Notion names its option colours; ClickUp gives a hex colour. Notion's own text colours, so
// a status looks as it does in Notion.
const NOTION = {
    default: '#787774',
    gray: '#787774',
    brown: '#9f6b53',
    orange: '#d9730d',
    yellow: '#cb912f',
    green: '#448361',
    blue: '#337ea9',
    purple: '#9065b0',
    pink: '#c14c8a',
    red: '#d44c47',
};

/** A CSS colour for a Notion colour name or a ClickUp hex colour; null when there is none. */
export function statusColor(color) {
    if (!color) return null;
    if (/^#([0-9a-f]{6}|[0-9a-f]{3})$/i.test(color)) return color;
    return NOTION[String(color).replace(/_background$/, '')] || null;
}
