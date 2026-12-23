// The icon picker of routines and compact calendars (Android: ui/common/IconPicker.kt): a search
// field, the groups (chips in a narrow panel, a list on the left from 480 px) and a grid of icons.
// "In gebruik" (the icons routines and compact calendars already have) comes first.
import { useMemo, useState } from 'react';
import { Search20Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { resolveLang } from '../i18n.js';
import { ICON } from './iconSet.jsx';
import { ICON_GROUPS, groupIcons, iconName, isIcon, searchIcons, usedIcons } from '../lib/icons.js';
import { keepEnter } from '../lib/uiHelpers.js';
import { useT } from './ui.jsx';

/** Icon `name` of the set at `size` px; `fallback` (a Fluent icon) for none or an unknown key. */
export function SetIcon({ name, size = 20, color, fallback: Fallback, ...rest }) {
  const Icon = ICON[name] || Fallback;
  if (!Icon) return null;
  // The icons are drawn 20 px wide whatever their font size: the size is set as width and height.
  return <Icon style={{ fontSize: size, width: size, height: size, flex: 'none', color }} aria-hidden="true" {...rest} />;
}

/**
 * Pick one icon. `value` is the chosen key, `used` the keys already in use, `color` tints the
 * chosen icon, `clearable` lets a second click on the chosen icon clear it ('').
 */
export function IconPicker({ value, onChange, used = [], label, color, clearable = false }) {
  const t = useT();
  const lang = resolveLang(useStore((s) => s.settings.lang));
  const [query, setQuery] = useState('');
  const inUse = useMemo(() => used.filter(isIcon), [used]);
  const groups = useMemo(() => (inUse.length ? ['used', ...ICON_GROUPS] : ICON_GROUPS), [inUse]);
  const [group, setGroup] = useState(() => (inUse.length ? 'used' : isIcon(value) ? groupOf(value) : ICON_GROUPS[0]));
  const shown = groups.includes(group) ? group : groups[0];
  const found = searchIcons(query, lang);
  const keys = found ?? (shown === 'used' ? inUse : groupIcons(shown));
  const groupName = (g) => t(g === 'used' ? 'icons.used' : `icons.group.${g}`);
  return (
    <div className="ip">
      <label className="ip-search">
        <Search20Regular aria-hidden="true" />
        <input type="search" value={query} placeholder={t('icons.search')} aria-label={t('icons.search')} onChange={(e) => setQuery(e.target.value)} onKeyDown={(e) => keepEnter(e)} />
      </label>
      <div className="ip-body">
        {!found && (
          <div className="ip-groups" role="tablist" aria-label={label}>
            {groups.map((g) => (
              <button key={g} type="button" role="tab" aria-selected={g === shown} className={g === shown ? 'ip-group on' : 'ip-group'} onClick={() => setGroup(g)}>
                {groupName(g)}
              </button>
            ))}
          </div>
        )}
        <div className="icon-grid ip-grid" role="radiogroup" aria-label={found ? label : `${label}: ${groupName(shown)}`}>
          {keys.map((k) => {
            const name = iconName(k, lang);
            return (
              <button key={k} type="button" role="radio" aria-checked={value === k} aria-label={name} title={name} className={value === k ? 'icon-pick on' : 'icon-pick'} onClick={() => onChange(clearable && value === k ? '' : k)}>
                <SetIcon name={k} color={value === k ? color : undefined} />
              </button>
            );
          })}
          {found && !found.length && <p className="muted small ip-none">{t('icons.none')}</p>}
        </div>
      </div>
    </div>
  );
}

/** The icons routines and compact calendars already have, routines first. */
export function useUsedIcons() {
  const list = useStore((s) => s.routines?.list);
  const cal = useStore((s) => s.settings.cal);
  return useMemo(() => usedIcons((list || []).map((r) => r.icon), Object.values(cal || {}).map((c) => c?.icon)), [list, cal]);
}

const groupOf = (key) => ICON_GROUPS.find((g) => groupIcons(g).includes(key)) || ICON_GROUPS[0];
