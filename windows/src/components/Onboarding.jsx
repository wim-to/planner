// First run: a short guided setup. Every step can be skipped; "Overslaan" ends it for good.
import { useState } from 'react';
import { useStore } from '../store/useStore.js';
import { STEPS, advance, skip } from '../lib/onboarding.js';
import { HOMES } from '../lib/settings.js';
import { BrandMark, Confirm, PlaceIcon, Segmented, Toasts, useT } from './ui.jsx';
import { CalendarList, ProjectEditor } from './Settings.jsx';

export function Onboarding({ step, onChange }) {
  const t = useT();
  const name = STEPS[step];
  const next = () => onChange(advance(step));
  return (
    <div className="welcome">
      <main className="card-s" aria-labelledby="ob-title">
        <div className="steps" aria-hidden="true">
          {STEPS.map((s, i) => (
            <span key={s} className={i <= step ? 'on' : ''} />
          ))}
        </div>
        <p className="muted small" style={{ margin: 0 }}>{t('onboarding.progress', { n: step + 1, total: STEPS.length })}</p>
        {name === 'google' && <GoogleStep />}
        {name === 'calendars' && <CalendarsStep />}
        {name === 'tasks' && <TasksStep />}
        {name === 'project' && <ProjectStep />}
        {name === 'home' && <HomeStep />}
        <div className="row ob-actions">
          <button type="button" className="btn subtle" onClick={() => onChange(skip())}>
            {t('onboarding.skip')}
          </button>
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
      <div className="row">
        <BrandMark size={40} />
        <h1 id="ob-title">{t('onboarding.welcome')}</h1>
      </div>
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
    </>
  );
}

/** Koppelingen: Notion and ClickUp (the routines databases are optional, later under Koppelingen › Notion). */
function TasksStep() {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const signingIn = useStore((s) => s.signingIn);
  const signIn = useStore((s) => s.signIn);
  return (
    <>
      <h1 id="ob-title">{t('settings.connections')}</h1>
      <p className="muted" style={{ margin: 0 }}>{t('onboarding.tasksBody')}</p>
      <p className="muted small" style={{ margin: 0 }}>{t('onboarding.routinesLater')}</p>
      <div className="list">
        {['notion', 'clickup'].map((svc) => (
          <div key={svc} className="list-row">
            <PlaceIcon place={svc} />
            <span className="grow">{t(`service.${svc}`)}</span>
            {accounts[svc].connected ? (
              <span className="muted small">{accounts[svc].workspaceName || t('account.connected')}</span>
            ) : (
              <button type="button" className="btn small" disabled={!!signingIn} onClick={() => signIn(svc)}>
                {signingIn === svc ? t('settings.signingIn') : t('account.connect')}
              </button>
            )}
          </div>
        ))}
      </div>
    </>
  );
}

/** Startscherm (Weergave › Startscherm): the place Planner opens on, and comes back to after 10 minutes away. */
function HomeStep() {
  const t = useT();
  const home = useStore((s) => s.settings.home);
  const updateSettings = useStore((s) => s.updateSettings);
  return (
    <>
      <h1 id="ob-title">{t('settings.home')}</h1>
      <p className="muted" style={{ margin: 0 }}>{t('onboarding.homeBody')}</p>
      <Segmented label={t('settings.home')} value={home} onChange={(v) => updateSettings((s) => ({ ...s, home: v }))} options={HOMES.map((h) => [h, t(`home.${h}`)])} />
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
