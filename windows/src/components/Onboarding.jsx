// First run: a short guided setup. Every step can be skipped; "Overslaan" ends it for good.
import { useEffect, useState } from 'react';
import { CalendarLtr20Regular, Checkmark20Regular, ArrowRepeatAll20Regular, Settings20Regular, TaskListLtr20Regular, Timer20Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { STEPS, advance, loadPart, setupFinished, setupProgress, setupRows, skip } from '../lib/onboarding.js';
import { BrandMark, Confirm, PlaceIcon, Spinner, Toasts, useT } from './ui.jsx';
import { CalendarList, ProjectEditor, TogglKeyPanel } from './Settings.jsx';

export function Onboarding({ step, onChange }) {
  const t = useT();
  const name = STEPS[step];
  const next = () => onChange(advance(step));
  return (
    <div className="welcome">
      <main className={`card-s${name === 'google' ? ' welcome-signin' : ''}`} aria-labelledby="ob-title">
        {/* The welcome is just the sign-in (Wim, 2026-12-18): the steps and their count start after it, as on the phone. */}
        {name !== 'google' && (
          <>
            <div className="steps" aria-hidden="true">
              {STEPS.slice(1).map((s, i) => (
                <span key={s} className={i < step ? 'on' : ''} />
              ))}
            </div>
            <p className="muted small" style={{ margin: 0 }}>{t('onboarding.progress', { n: step, total: STEPS.length - 1 })}</p>
          </>
        )}
        {name === 'google' && <GoogleStep />}
        {name === 'calendars' && <CalendarsStep />}
        {name === 'tasks' && <TasksStep />}
        {name === 'project' && <ProjectStep />}
        <div className="row ob-actions">
          {/* No skip before Google: Planner needs the main Google account (as on the phone, Wim 2026-12-18). */}
          {name !== 'google' && (
            <button type="button" className="btn subtle" onClick={() => onChange(skip())}>
              {t('onboarding.skip')}
            </button>
          )}
          <span className="grow" />
          {name === 'google' ? (
            <GoogleAction next={next} />
          ) : (
            <button type="button" className="btn primary" onClick={next}>
              {step === STEPS.length - 1 ? t('onboarding.finish') : t('onboarding.next')}
            </button>
          )}
        </div>
      </main>
      <Confirm />
      <Toasts />
    </div>
  );
}

function GoogleStep() {
  const t = useT();
  return (
    <>
      <BrandMark size={56} />
      <h1 id="ob-title">{t('onboarding.welcome')}</h1>
      <p style={{ margin: 0 }}>{t('onboarding.intro')}</p>
      <p className="muted small" style={{ margin: 0 }}>{t('onboarding.returning')}</p>
    </>
  );
}

function GoogleAction({ next }) {
  const t = useT();
  const connected = useStore((s) => s.accounts.google.connected);
  const signingIn = useStore((s) => s.signingIn);
  const signIn = useStore((s) => s.signIn);
  if (connected) {
    return (
      <button type="button" className="btn primary" onClick={next}>
        {t('onboarding.next')}
      </button>
    );
  }
  return (
    <button type="button" className="btn primary" disabled={signingIn === 'google'} onClick={() => signIn('google')}>
      {signingIn === 'google' ? t('settings.signingIn') : t('signin.google')}
    </button>
  );
}

function CalendarsStep() {
  const t = useT();
  return (
    <>
      <h1 id="ob-title">{t('onboarding.calendarsTitle')}</h1>
      <p className="muted" style={{ margin: 0 }}>{t('onboarding.calendarsBody')}</p>
      <div style={{ maxHeight: 320, overflow: 'auto' }}>
        <CalendarList />
      </div>
      <AddGoogle />
    </>
  );
}

/** Another Google account: its calendars join the list above. */
function AddGoogle() {
  const t = useT();
  const signingIn = useStore((s) => s.signingIn);
  const signIn = useStore((s) => s.signIn);
  return (
    <div>
      <button type="button" className="btn" disabled={!!signingIn} onClick={() => signIn('google', { add: true })}>
        {signingIn === 'google' ? t('settings.signingIn') : t('onboarding.addGoogle')}
      </button>
    </div>
  );
}

function TasksStep() {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const signingIn = useStore((s) => s.signingIn);
  const signIn = useStore((s) => s.signIn);
  const [togglKey, setTogglKey] = useState(false);
  return (
    <>
      <h1 id="ob-title">{t('onboarding.tasksTitle')}</h1>
      <p className="muted" style={{ margin: 0 }}>{t('onboarding.tasksBody')}</p>
      <div className="list">
        <div className="list-row">
          <PlaceIcon place="gtasks" />
          <span className="grow">{t('service.gtasks')}</span>
          <span className="muted small">{t('account.connected')}</span>
        </div>
        {['notion', 'clickup', 'toggl'].map((svc) => (
          <div key={svc} className="list-row">
            <PlaceIcon place={svc} />
            <span className="grow">{t(`service.${svc}`)}</span>
            {accounts[svc].connected ? (
              <span className="muted small">{accounts[svc].workspaceName || t('account.connected')}</span>
            ) : (
              <button type="button" className="btn small" disabled={!!signingIn} onClick={() => (svc === 'toggl' ? setTogglKey(true) : signIn(svc))}>
                {signingIn === svc ? t('settings.signingIn') : t('account.connect')}
              </button>
            )}
          </div>
        ))}
      </div>
      {togglKey && <TogglKeyPanel onClose={() => setTogglKey(false)} />}
    </>
  );
}

function ProjectStep() {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const addProject = useStore((s) => s.addProject);
  const [name, setName] = useState('');
  const project = projects[0];
  return (
    <>
      <h1 id="ob-title">{t('onboarding.projectTitle')}</h1>
      <p className="muted" style={{ margin: 0 }}>{t('onboarding.projectBody')}</p>
      {project ? (
        <ProjectEditor project={project} compact />
      ) : (
        <form
          className="row add-row"
          onSubmit={(e) => {
            e.preventDefault();
            if (name.trim()) addProject(name.trim());
          }}
        >
          <label className="field grow">
            <span>{t('settings.projectName')}</span>
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <button type="submit" className="btn" disabled={!name.trim()}>
            {t('settings.addProject')}
          </button>
        </form>
      )}
    </>
  );
}

const SETUP_ICONS = {
  settings: <Settings20Regular aria-hidden="true" />,
  calendar: <CalendarLtr20Regular aria-hidden="true" />,
  tasks: <TaskListLtr20Regular aria-hidden="true" />,
  routines: <ArrowRepeatAll20Regular aria-hidden="true" />,
  time: <Timer20Regular aria-hidden="true" />,
};
const SETUP_TITLES = { settings: 'settings.title', google: 'service.google', notion: 'service.notion', clickup: 'service.clickup', toggl: 'service.toggl', calendar: 'main.calendar', tasks: 'main.tasks', routines: 'main.routines', time: 'main.time' };

/**
 * The first load on this device for an account that used Planner before (Wim, 2026-12-18, the
 * phone's setup screen): what is restored and loaded, row by row. It makes way for the app once
 * nothing is loading, unless a sign-in expired (its row offers it); "Doorgaan" always opens the app.
 */
export function SetupCard({ onDone }) {
  const t = useT();
  const settings = useStore((s) => s.settings);
  const list = useStore((s) => s.accounts.list);
  const me = useStore((s) => s.me);
  const loadParts = useStore((s) => s.loadParts);
  const calError = useStore((s) => s.calError);
  const tasks = useStore((s) => s.tasks);
  const timeErrors = useStore((s) => s.timeErrors);
  const routines = useStore((s) => s.routines);
  const signingIn = useStore((s) => s.signingIn);
  const signIn = useStore((s) => s.signIn);
  const projects = settings.projects || [];
  const rows = setupRows({
    projects: projects.length,
    accounts: list || {},
    parts: {
      calendar: loadPart(true, !!loadParts.calendar, !!calError),
      tasks: loadPart(projects.some((p) => (p.sources || []).length), !!loadParts.tasks, Object.values(tasks || {}).some((x) => x && x.error)),
      routines: loadPart(routines.loading || routines.list.length > 0 || !!routines.error, !!loadParts.routines && !routines.loading, !!routines.error),
      time: loadPart(projects.some((p) => p.time || p.toggl), !!loadParts.time, Object.keys(timeErrors || {}).length > 0),
    },
  });
  const finished = setupFinished(rows);
  const expired = rows.some((r) => r.state === 'expired');
  useEffect(() => {
    if (!finished || expired) return undefined;
    const id = setTimeout(onDone, 600);
    return () => clearTimeout(id);
  }, [finished, expired, onDone]);
  const first = ((me && me.name) || '').trim().split(/\s+/)[0];
  return (
    <div className="welcome">
      <main className="card-s" aria-labelledby="setup-title" aria-busy={!finished}>
        <h1 id="setup-title">{first ? t('setup.welcomeBackName', { name: first }) : t('setup.welcomeBack')}</h1>
        <progress className="setup-progress" max={1} value={setupProgress(rows)} aria-label={t('common.loading')} />
        <div className="list">
          {rows.map((r) => (
            <div key={r.item} className="list-row">
              <span className="setup-icon">{SETUP_ICONS[r.item] || <PlaceIcon place={r.item} />}</span>
              <span className="grow">
                {t(SETUP_TITLES[r.item])}
                {r.count != null && <span className="muted small"> · {r.item === 'settings' ? t(r.count === 1 ? 'setup.project' : 'setup.projects', { n: r.count }) : t('setup.accounts', { n: r.count })}</span>}
              </span>
              {r.state === 'done' && <Checkmark20Regular className="setup-done" aria-label={t('common.done')} />}
              {r.state === 'busy' && <Spinner />}
              {r.state === 'failed' && <span className="error-line small">{t('setup.notLoaded')}</span>}
              {r.state === 'expired' && (
                <button type="button" className="btn small" disabled={!!signingIn} onClick={() => signIn(r.item)}>
                  {t('setup.signIn')}
                </button>
              )}
            </div>
          ))}
        </div>
        <div className="row ob-actions">
          <span className="grow" />
          <button type="button" className="btn primary" onClick={onDone}>{t('setup.continue')}</button>
        </div>
      </main>
      <Toasts />
    </div>
  );
}
