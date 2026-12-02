// The shell: top bar, calendar, the Taken / Tijd sidebar (wide) or dock (narrow), panels,
// keyboard shortcuts, settings and the first-run setup. Forms open in the side panel (Panels.jsx).
import { useEffect, useRef, useState } from 'react';
import { Add20Regular, ArrowClockwise20Regular, CalendarToday20Regular, CloudArrowUp20Regular, CloudOff20Regular, ChevronDown16Regular, ChevronLeft20Regular, ChevronRight20Regular, ChevronUp16Regular, Filter20Filled, Filter20Regular, PictureInPicture20Regular, Search20Regular, Settings20Regular } from '@fluentui/react-icons';
import { useStore } from './store/useStore.js';
import { parseYMD, periodTitle, shiftAnchor, viewRange } from './lib/dates.js';
import { SHORTCUTS, shortcutFor } from './lib/commands.js';
import { ONBOARDING_KEY, currentStep } from './lib/onboarding.js';
import { intlLocale, resolveLang } from './i18n.js';
import { BrandMark, Confirm, Dialog, IconButton, Segmented, Toasts, useLocale, useMedia, useT } from './components/ui.jsx';
import { Calendar } from './components/Calendar.jsx';
import { Board, TabActions, TaskList } from './components/Tasks.jsx';
import { MiniTimer, TimePane, TimerChip } from './components/Time.jsx';
import { Panel } from './components/Panels.jsx';
import { Onboarding } from './components/Onboarding.jsx';
import { defaultView } from './lib/settings.js';
import { formatDate, formatTime } from './lib/format.js';
import { ymd } from './lib/dates.js';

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
  const board = useStore((s) => s.device.board);
  const mini = useStore((s) => s.mini);
  const [onboarding, setOnboarding] = useState(null);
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

  useShortcuts({ blocked: step !== null || help, openHelp: () => setHelp(true) });

  if (!ready) return <p className="empty">{t('common.loading')}</p>;
  if (step !== null) return <Onboarding step={step} onChange={saveOnboarding} />;
  if (mini) {
    return (
      <div className="app mini-app">
        <MiniTimer />
        <Panel />
        <Confirm />
        <Toasts />
      </div>
    );
  }
  return (
    <div className="app">
      <TopBar />
      <Main />
      {board && <Board />}
      <Panel />
      {help && <HelpDialog onClose={() => setHelp(false)} />}
      <Confirm />
      <Toasts />
    </div>
  );
}

function useShortcuts({ blocked, openHelp }) {
  const ref = useRef({});
  useEffect(() => {
    ref.current = { blocked, openHelp };
  });
  useEffect(() => {
    const onKey = (e) => {
      const action = shortcutFor(e);
      if (!action) return;
      const s = useStore.getState();
      const { blocked: isBlocked, openHelp: helpOpen } = ref.current;
      if (action === 'escape') {
        if (s.confirm || isBlocked) return;
        if (s.panel) s.closePanel();
        else if (s.device.board) s.setDevice({ board: false });
        return;
      }
      if (isBlocked || s.confirm) return;
      if (action === 'search') {
        e.preventDefault();
        s.openPanel({ type: 'search' });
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

function TopBar() {
  const t = useT();
  const locale = useLocale();
  const view = useStore((s) => s.device.view || defaultView(s.settings.view, window.innerWidth));
  const anchor = useStore((s) => s.device.anchor);
  const weekStart = useStore((s) => s.settings.weekStart);
  const { setView, setAnchor, openPanel, refreshNow, platform } = useStore.getState();
  const google = useStore((s) => s.accounts.google.connected);
  const [refreshing, setRefreshing] = useState(false);
  const phone = useMedia('(max-width: 599px)');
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
  const a = parseYMD(anchor);
  const title = periodTitle(view, a, viewRange(view, a, weekStart).days, locale);
  const monthOpen = useStore((s) => s.monthOpen);
  const toggleMonth = useStore((s) => s.toggleMonth);
  const views = [
    ['day', t('view.day')],
    ['3day', t('view.3day')],
    ['week', t('view.week')],
    ['month', t('view.month')],
    ['schedule', t('view.schedule')],
  ];
  return (
    <header className="topbar">
      <div className="brand">
        <BrandMark />
        <span>Planner</span>
      </div>
      {phone ? (
        // On a phone the top bar has room for two rows only: Vandaag is an icon there, as in Google Calendar.
        <IconButton label={t('view.today')} onClick={() => setAnchor(new Date())}>
          <CalendarToday20Regular />
        </IconButton>
      ) : (
        <button type="button" className="btn" onClick={() => setAnchor(new Date())}>
          {t('view.today')}
        </button>
      )}
      <IconButton label={t('view.prev')} onClick={() => setAnchor(shiftAnchor(view, a, -1))}>
        <ChevronLeft20Regular />
      </IconButton>
      <IconButton label={t('view.next')} onClick={() => setAnchor(shiftAnchor(view, a, 1))}>
        <ChevronRight20Regular />
      </IconButton>
      <h1 className="period grow ellipsis" aria-live="polite">
        {/* Tapping the period folds a month out below it, as in Google Calendar. */}
        <button type="button" className="period-btn" aria-expanded={monthOpen} aria-label={`${title}, ${t('view.chooseDate')}`} onClick={toggleMonth}>
          <span className="ellipsis">{title}</span>
          {monthOpen ? <ChevronUp16Regular /> : <ChevronDown16Regular />}
        </button>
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
      <IconButton label={t('search.open')} className="icon-btn topbar-top" onClick={() => openPanel({ type: 'search' })}>
        <Search20Regular />
      </IconButton>
      {google && (
        <IconButton label={filtered ? t('filter.titleActive') : t('filter.title')} className={`icon-btn${filtered ? ' has-dot' : ''}`} onClick={() => openPanel({ type: 'filter' })}>
          {filtered ? <Filter20Filled /> : <Filter20Regular />}
        </IconButton>
      )}
      {google && (
        <IconButton label={t('new.title')} onClick={() => openPanel({ type: 'new' })}>
          <Add20Regular />
        </IconButton>
      )}
      {google && <RefreshButton refresh={refresh} refreshing={refreshing} />}
      {platform && platform.kind === 'windows' && (
        <IconButton label={t('mini.open')} onClick={() => platform.setMini(true)}>
          <PictureInPicture20Regular />
        </IconButton>
      )}
      <IconButton label={t('settings.title')} className="icon-btn topbar-top" onClick={() => openPanel({ type: 'settings' })}>
        <Settings20Regular />
      </IconButton>
    </header>
  );
}

/**
 * Refresh; offline, or while changes wait to be sent, the same button shows that (cloud icon, the
 * number of waiting changes) and tries again. One button for one action.
 */
function RefreshButton({ refresh, refreshing }) {
  const t = useT();
  const online = useStore((s) => s.online);
  const pending = useStore((s) => s.pending);
  const lastOnline = useStore((s) => s.lastOnline);
  const fmt = { date: useStore((s) => s.settings.dateFormat), time: useStore((s) => s.settings.timeFormat) };
  if (online && !pending) {
    return (
      <IconButton label={t('common.refresh')} onClick={refresh} disabled={refreshing}>
        <ArrowClockwise20Regular />
      </IconButton>
    );
  }
  let label;
  if (!online) {
    const at = lastOnline ? new Date(lastOnline) : null;
    const when = at && (ymd(at) === ymd(new Date()) ? t('offline.at', { time: formatTime(at, fmt.time) }) : t('offline.atDay', { date: formatDate(at, fmt.date), time: formatTime(at, fmt.time) }));
    label = [when ? t('offline.title', { when }) : t('offline.titleNever'), pending === 1 ? t('offline.waiting1') : pending ? t('offline.waiting', { n: pending }) : '', t('offline.retry')].filter(Boolean).join(' ');
  } else label = pending === 1 ? t('offline.sending1') : t('offline.sending', { n: pending });
  return (
    <button type="button" className={`btn net-chip${online ? '' : ' off'}`} onClick={refresh} disabled={refreshing} aria-label={label} title={label}>
      {online ? <CloudArrowUp20Regular /> : <CloudOff20Regular />}
      {!online && <span className="hide-phone">{t('offline.label')}</span>}
      {pending > 0 && <span className="net-count">{pending}</span>}
    </button>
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

function SideTabs({ children, onTab }) {
  const t = useT();
  const tab = useStore((s) => s.device.tab);
  const setDevice = useStore((s) => s.setDevice);
  const pick = onTab || setDevice;
  return (
    <div className="tabs">
      <div role="tablist" className="row grow" style={{ gap: 4 }}>
        {['tasks', 'time'].map((x) => (
          <button key={x} type="button" role="tab" id={`tab-${x}`} aria-selected={tab === x} aria-controls="side-pane" onClick={() => pick({ tab: x, dockOpen: true })}>
            {t(`tabs.${x}`)}
          </button>
        ))}
      </div>
      {/* The active tab's actions (add, filter, board) sit on the tab row, so the list gets the room below. */}
      <TabActions tab={tab} />
      {children}
    </div>
  );
}

function SidePane() {
  const tab = useStore((s) => s.device.tab);
  return (
    <>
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
  const dockOpen = useStore((s) => s.device.dockOpen);
  const monthOpen = useStore((s) => s.monthOpen);
  const toggleMonth = useStore((s) => s.toggleMonth);
  const setDevice = useStore((s) => s.setDevice);
  // While the month is folded out under the title, the dock folds down to its tab row so the whole
  // month fits above it (on a phone there is no room for both). Opening the dock folds the month back.
  const open = dockOpen && !monthOpen;
  const show = (patch) => {
    if (monthOpen && patch.dockOpen) toggleMonth();
    setDevice(patch);
  };
  return (
    <section className={`dock ${open ? '' : 'closed'}`} aria-label={t('tabs.label')}>
      <SideTabs onTab={show}>
        <IconButton label={open ? t('dock.close') : t('dock.open')} aria-expanded={open} onClick={() => show({ dockOpen: !open })}>
          {open ? <ChevronDown16Regular /> : <ChevronUp16Regular />}
        </IconButton>
      </SideTabs>
      {open && <SidePane />}
    </section>
  );
}

/** "?": the keyboard shortcuts. Information with OK only, so a pop-up. */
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
