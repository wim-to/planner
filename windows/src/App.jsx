// The shell: top bar, calendar, the Taken / Tijd sidebar (wide) or dock (narrow), panels,
// dialogs, the search palette, keyboard shortcuts, settings and the first-run setup.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Add20Regular, ArrowClockwise20Regular, ChevronDown16Regular, ChevronLeft20Regular, ChevronRight20Regular, ChevronUp16Regular, Filter20Filled, Filter20Regular, PictureInPicture20Regular, Search20Regular, Settings20Regular } from '@fluentui/react-icons';
import { useStore } from './store/useStore.js';
import { parseYMD, periodTitle, shiftAnchor, viewRange } from './lib/dates.js';
import { SHORTCUTS, search, shortcutFor } from './lib/commands.js';
import { ONBOARDING_KEY, currentStep } from './lib/onboarding.js';
import { intlLocale, resolveLang } from './i18n.js';
import { BrandMark, Confirm, Dialog, IconButton, Segmented, Toasts, fmtDate, fmtTime, useLocale, useMedia, useT } from './components/ui.jsx';
import { Calendar } from './components/Calendar.jsx';
import { Board, FilterDialog, TaskList, TasksToolbar } from './components/Tasks.jsx';
import { MiniTimer, TimePane, TimerChip } from './components/Time.jsx';
import { Panel } from './components/Panels.jsx';
import { Settings } from './components/Settings.jsx';
import { Onboarding } from './components/Onboarding.jsx';
import { defaultView } from './lib/settings.js';

function useTheme() {
  const theme = useStore((s) => s.settings.theme);
  const lang = useStore((s) => s.settings.lang);
  const platform = useStore((s) => s.platform);
  const dark = useMedia('(prefers-color-scheme: dark)');
  useEffect(() => {
    document.documentElement.dataset.theme = theme === 'system' ? (dark ? 'dark' : 'light') : theme;
  }, [theme, dark]);
  useEffect(() => {
    document.documentElement.lang = intlLocale(lang);
    // The tray menu and the sign-in page (main process) use the same language; "system" is resolved here.
    platform?.setLocale(resolveLang(lang));
  }, [lang, platform]);
}

export function App() {
  useTheme();
  const t = useT();
  const ready = useStore((s) => s.ready);
  const accounts = useStore((s) => s.accounts);
  const platform = useStore((s) => s.platform);
  const settingsOpen = useStore((s) => s.settingsOpen);
  const board = useStore((s) => s.device.board);
  const mini = useStore((s) => s.mini);
  const [onboarding, setOnboarding] = useState(null);
  const [palette, setPalette] = useState(false);
  const [help, setHelp] = useState(false);

  useEffect(() => {
    if (ready && platform) setOnboarding(platform.storage.get(ONBOARDING_KEY) || {});
  }, [ready, platform]);
  const settings = useStore((s) => s.settings);
  const step = onboarding ? currentStep(onboarding, accounts, settings) : null;
  const saveOnboarding = (next) => {
    platform.storage.set(ONBOARDING_KEY, next);
    setOnboarding(next);
  };
  // A returning user who just signed in: remember the setup as done on this device.
  const returning = !!(onboarding && !onboarding.done && step === null);
  useEffect(() => {
    if (returning) {
      platform.storage.set(ONBOARDING_KEY, { done: true });
      setOnboarding({ done: true });
    }
  }, [returning, platform]);

  useShortcuts({ blocked: step !== null || settingsOpen || palette || help, openSearch: () => setPalette(true), openHelp: () => setHelp(true) });

  if (!ready) return <p className="empty">{t('common.loading')}</p>;
  if (step !== null) return <Onboarding step={step} onChange={saveOnboarding} />;
  if (mini) {
    return (
      <div className="app">
        <MiniTimer />
        <Panel />
        <Confirm />
        <Toasts />
      </div>
    );
  }
  return (
    <div className="app">
      <TopBar onSearch={() => setPalette(true)} />
      <Main />
      {board && <Board />}
      <Panel />
      {settingsOpen && <Settings />}
      {palette && <Palette onClose={() => setPalette(false)} />}
      {help && <HelpDialog onClose={() => setHelp(false)} />}
      <Confirm />
      <Toasts />
    </div>
  );
}

function useShortcuts({ blocked, openSearch, openHelp }) {
  const ref = useRef({});
  useEffect(() => {
    ref.current = { blocked, openSearch, openHelp };
  });
  useEffect(() => {
    const onKey = (e) => {
      const action = shortcutFor(e);
      if (!action) return;
      const s = useStore.getState();
      const { blocked: isBlocked, openSearch: search, openHelp: helpOpen } = ref.current;
      if (action === 'escape') {
        if (s.confirm || isBlocked) return;
        if (s.panel) s.closePanel();
        else if (s.device.board) s.setDevice({ board: false });
        return;
      }
      if (isBlocked || s.confirm) return;
      if (action === 'search') {
        e.preventDefault();
        search();
        return;
      }
      if (s.panel && action !== 'help') return;
      e.preventDefault();
      const view = s.device.view || defaultView(s.settings.view, window.innerWidth);
      if (action.startsWith('view:')) s.setView(action.slice(5));
      else if (action === 'today') s.setAnchor(new Date());
      else if (action === 'next' || action === 'prev') s.setAnchor(shiftAnchor(view, parseYMD(s.device.anchor), action === 'next' ? 1 : -1));
      else if (action === 'new') s.openPanel({ type: 'new' });
      else if (action === 'help') helpOpen();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);
}

function TopBar({ onSearch }) {
  const t = useT();
  const locale = useLocale();
  const view = useStore((s) => s.device.view || defaultView(s.settings.view, window.innerWidth));
  const anchor = useStore((s) => s.device.anchor);
  const weekStart = useStore((s) => s.settings.weekStart);
  const { setView, setAnchor, openPanel, refreshNow, platform } = useStore.getState();
  const google = useStore((s) => s.accounts.google.connected);
  const [refreshing, setRefreshing] = useState(false);
  const refresh = async () => {
    setRefreshing(true);
    try {
      await refreshNow();
    } finally {
      setRefreshing(false);
    }
  };
  // A dot on "Tonen" when a calendar or project is hidden.
  const filtered = useStore((s) => s.calendars.some((c) => !s.calOn(c.id)) || s.settings.projects.some((p) => p.hidden));
  const [filter, setFilter] = useState(false);
  const a = parseYMD(anchor);
  const title = periodTitle(view, a, viewRange(view, a, weekStart).days, locale);
  const views = [
    ['day', t('view.day')],
    ['3day', t('view.3day')],
    ['week', t('view.week')],
    ['month', t('view.month')],
  ];
  return (
    <header className="topbar">
      <div className="brand">
        <BrandMark />
        <span>Planner</span>
      </div>
      <button type="button" className="btn" onClick={() => setAnchor(new Date())}>
        {t('view.today')}
      </button>
      <IconButton label={t('view.prev')} onClick={() => setAnchor(shiftAnchor(view, a, -1))}>
        <ChevronLeft20Regular />
      </IconButton>
      <IconButton label={t('view.next')} onClick={() => setAnchor(shiftAnchor(view, a, 1))}>
        <ChevronRight20Regular />
      </IconButton>
      <h1 className="period grow ellipsis" aria-live="polite">
        {title}
      </h1>
      <TimerChip />
      <span className="topbar-break" aria-hidden="true" />
      <span className="wide-only">
        <Segmented label={t('view.label')} value={view} options={views} onChange={setView} />
      </span>
      <select className="input narrow-only" aria-label={t('view.label')} value={view} onChange={(e) => setView(e.target.value)} style={{ width: 'auto' }}>
        {views.map(([v, l]) => (
          <option key={v} value={v}>
            {l}
          </option>
        ))}
      </select>
      <IconButton label={t('search.open')} onClick={onSearch}>
        <Search20Regular />
      </IconButton>
      {google && (
        <IconButton label={filtered ? t('filter.titleActive') : t('filter.title')} className={`icon-btn${filtered ? ' has-dot' : ''}`} onClick={() => setFilter(true)}>
          {filtered ? <Filter20Filled /> : <Filter20Regular />}
        </IconButton>
      )}
      {filter && <FilterDialog onClose={() => setFilter(false)} />}
      {google && (
        <IconButton label={t('new.title')} onClick={() => openPanel({ type: 'new' })}>
          <Add20Regular />
        </IconButton>
      )}
      {google && (
        <IconButton label={t('common.refresh')} onClick={refresh} disabled={refreshing}>
          <ArrowClockwise20Regular />
        </IconButton>
      )}
      {platform && platform.kind === 'windows' && (
        <IconButton label={t('mini.open')} onClick={() => platform.setMini(true)}>
          <PictureInPicture20Regular />
        </IconButton>
      )}
      <IconButton label={t('settings.title')} onClick={() => useStore.setState({ settingsOpen: true })}>
        <Settings20Regular />
      </IconButton>
    </header>
  );
}

function Main() {
  const t = useT();
  const wide = useMedia('(min-width: 900px)');
  const google = useStore((s) => s.accounts.google.connected);
  const signIn = useStore((s) => s.signIn);
  const signingIn = useStore((s) => s.signingIn);
  if (!google) {
    return (
      <main className="welcome">
        <div className="card-s">
          <h2>{t('signin.title')}</h2>
          <p className="muted" style={{ margin: 0 }}>{t('signin.body')}</p>
          <div className="row">
            <button type="button" className="btn primary" onClick={() => signIn('google')} disabled={signingIn === 'google'}>
              {signingIn === 'google' ? t('settings.signingIn') : t('signin.google')}
            </button>
          </div>
        </div>
      </main>
    );
  }
  return (
    <div className="main">
      <main className="cal-wrap" aria-label={t('cal.label')}>
        <Calendar />
      </main>
      {wide ? <Sidebar /> : <Dock />}
    </div>
  );
}

function SideTabs() {
  const t = useT();
  const tab = useStore((s) => s.device.tab);
  const setDevice = useStore((s) => s.setDevice);
  return (
    <div className="tabs" role="tablist">
      {['tasks', 'time'].map((x) => (
        <button key={x} type="button" role="tab" id={`tab-${x}`} aria-selected={tab === x} aria-controls="side-pane" onClick={() => setDevice({ tab: x, dockOpen: true })}>
          {t(`tabs.${x}`)}
        </button>
      ))}
    </div>
  );
}

function SidePane() {
  const tab = useStore((s) => s.device.tab);
  return (
    <>
      {tab === 'tasks' && <TasksToolbar />}
      <div className="pane" id="side-pane" role="tabpanel" aria-labelledby={`tab-${tab}`}>
        {tab === 'tasks' ? <TaskList /> : <TimePane />}
      </div>
    </>
  );
}

function Sidebar() {
  const t = useT();
  return (
    <aside className="sidebar" aria-label={t('tabs.label')}>
      <SideTabs />
      <SidePane />
    </aside>
  );
}

function Dock() {
  const t = useT();
  const open = useStore((s) => s.device.dockOpen);
  const setDevice = useStore((s) => s.setDevice);
  return (
    <section className={`dock ${open ? '' : 'closed'}`} aria-label={t('tabs.label')}>
      <div className="row" style={{ paddingRight: 8 }}>
        <div className="grow">
          <SideTabs />
        </div>
        <IconButton label={open ? t('dock.close') : t('dock.open')} aria-expanded={open} onClick={() => setDevice({ dockOpen: !open })}>
          {open ? <ChevronDown16Regular /> : <ChevronUp16Regular />}
        </IconButton>
      </div>
      {open && <SidePane />}
    </section>
  );
}

/** Ctrl+K: tasks and events by title. */
function Palette({ onClose }) {
  const t = useT();
  const locale = useLocale();
  const [q, setQ] = useState('');
  const [sel, setSel] = useState(0);
  const tasksMap = useStore((s) => s.tasks);
  const events = useStore((s) => s.events);
  const slotCal = useStore((s) => s.settings.slotCal);
  const results = useMemo(() => {
    const seen = new Set();
    const tasks = Object.values(tasksMap)
      .flatMap((v) => v.list)
      .filter((x) => !seen.has(x.key) && seen.add(x.key));
    return search(q, { tasks, events: events.filter((e) => e.status !== 'cancelled') }, 20);
  }, [q, tasksMap, events]);
  const open = (r) => {
    const s = useStore.getState();
    onClose();
    if (r.type === 'task') s.openPanel({ type: 'task', key: r.item.key });
    else {
      s.setAnchor(r.item.start);
      s.openPanel({ type: 'event', calId: r.item.calId, id: r.item.id });
    }
  };
  const onKey = (e) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setSel((i) => Math.min(i + 1, results.length - 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setSel((i) => Math.max(i - 1, 0));
    } else if (e.key === 'Enter' && results[sel]) {
      e.preventDefault();
      open(results[sel]);
    }
  };
  const when = (r) => {
    if (!r.when) return '';
    const d = r.when instanceof Date ? r.when : new Date(r.when.length === 10 ? `${r.when}T00:00:00` : r.when);
    return r.type === 'event' && !r.item.allDay ? `${fmtDate(d, locale)} ${fmtTime(d)}` : fmtDate(d, locale);
  };
  return (
    <Dialog title={t('search.title')} onClose={onClose} className="palette">
      <input
        className="input"
        role="combobox"
        aria-expanded={results.length > 0}
        aria-controls="palette-list"
        aria-activedescendant={results[sel] ? `pr-${sel}` : undefined}
        aria-label={t('search.title')}
        placeholder={t('search.placeholder')}
        value={q}
        onChange={(e) => {
          setQ(e.target.value);
          setSel(0);
        }}
        onKeyDown={onKey}
      />
      <div id="palette-list" role="listbox" aria-label={t('search.results')}>
        {results.map((r, i) => (
          <button key={`${r.type}:${r.key}`} id={`pr-${i}`} type="button" role="option" aria-selected={i === sel} className="result" tabIndex={-1} onClick={() => open(r)} onMouseEnter={() => setSel(i)}>
            <span className="chip">{t(r.type === 'task' ? 'search.task' : r.item.calId === slotCal ? 'kind.slot' : 'search.event')}</span>
            <span className="grow ellipsis">{r.title || t('event.untitled')}</span>
            <span className="muted small">{when(r)}</span>
          </button>
        ))}
        {q.trim() && !results.length && <p className="empty">{t('search.none')}</p>}
      </div>
    </Dialog>
  );
}

function HelpDialog({ onClose }) {
  const t = useT();
  return (
    <Dialog title={t('shortcuts.title')} onClose={onClose} labelledBy="help-title">
      <h2 id="help-title">{t('shortcuts.title')}</h2>
      <dl className="shortcut-list">
        {SHORTCUTS.map(([keys, action]) => (
          <div key={action} className="row">
            <dt>
              <kbd>{keys}</kbd>
            </dt>
            <dd className="grow">{t(`shortcuts.${action}`)}</dd>
          </div>
        ))}
      </dl>
      <div className="acts">
        <button type="button" className="btn primary" onClick={onClose}>
          {t('common.close')}
        </button>
      </div>
    </Dialog>
  );
}
