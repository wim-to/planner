// The routines in the settings (docs/planner-spec.md, "Routines", Wim 2026-12-16): a project's routine
// databases on Project › Routines, with the order of its categories and routines under them, and
// Instellingen › Routines from the Routines tab (every project, then the categories' settings).
// Android: ui/routines/RoutinesSettings.kt and RoutinesOrder in SettingsScreen.kt.
import { useEffect, useState } from 'react';
import { Add16Regular, ChevronRight16Regular, Link16Regular, LinkDismiss16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { Field, PlaceIcon, Segmented, SidePanel, useBusy, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { MultiSelect } from './ExtraFields.jsx';
import { MoveArrows } from './MoveArrows.jsx';
import { RoutineIcon, useRoutineOrder } from './Routines.jsx';
import { calendarsByAccount } from '../lib/calendars.js';
import { DEFAULT_ROUTINE_MIN } from '../lib/routineEvents.js';
import { vocabFor } from '../lib/routineNames.js';
import { resolveLang } from '../lib/language.js';
import { missingProps, moveInGroups, orderGroups, routineCategories, withCategoryOrder, withRoutineOrder } from '../lib/routines.js';
import { anyRoutines, routineSourcesOf, sourceKey, sourceReady } from '../lib/routineSources.js';
import { move, within } from '../lib/listReorder.js';

/** Routines need Notion: a line and a button to connect it. */
function NeedNotion() {
  const t = useT();
  return (
    <div className="stack">
      <p className="muted" style={{ margin: 0 }}>
        {t('routines.needNotion')}
      </p>
      <div className="row">
        <button type="button" className="btn" onClick={() => useStore.getState().signIn('notion')}>
          <PlaceIcon place="notion" />
          {t('routines.connectNotion')}
        </button>
      </div>
    </div>
  );
}

/** Loads the routines when they were not loaded yet (the categories and the order need them). */
function useRoutinesLoaded() {
  const notion = useStore((s) => s.accounts.notion.connected);
  const ready = useStore((s) => s.routinesReady());
  const loaded = useStore((s) => s.routines.loaded || s.routines.loading);
  useEffect(() => {
    if (notion && ready && !loaded) useStore.getState().loadRoutines();
  }, [notion, ready, loaded]);
  return notion;
}

/** Pages of a Notion account to make the two databases in. */
function PagePicker({ onClose, onPick }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const accts = ((accounts.list && accounts.list.notion) || []).filter((a) => !a.expired);
  const key = accts.map((a) => a.acct).join(',');
  const [q, setQ] = useState('');
  const [groups, setGroups] = useState(null);
  useEffect(() => {
    let live = true;
    const list = key ? key.split(',') : [];
    const timer = setTimeout(() => {
      Promise.all(list.map((acct) => useStore.getState().notionPages(q, acct).then((items) => ({ acct, items }), (e) => ({ acct, items: [], error: e.message || String(e) })))).then((r) => live && setGroups(r));
    }, 250);
    return () => {
      live = false;
      clearTimeout(timer);
    };
  }, [q, key]);
  const all = (groups || []).flatMap((g) => g.items.map((p) => ({ ...p, acct: g.acct, account: (accts.find((a) => a.acct === g.acct) || {}).name })));
  const error = (groups || []).find((g) => g.error);
  return (
    <SidePanel title={t('routines.createIn')} onClose={onClose} className="over" autoFocus>
      <Field label={t('routines.searchPages')}>
        <input className="input" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
      </Field>
      {error && !all.length && <p className="error-line">{error.error}</p>}
      <div className="list">
        {all.map((p) => (
          <button key={`${p.acct}:${p.id}`} type="button" className="result" onClick={() => onPick(p)}>
            <PlaceIcon place="notion" />
            <span className="grow ellipsis">{p.title}</span>
            {accts.length > 1 && <span className="muted small">{p.account}</span>}
          </button>
        ))}
      </div>
      {groups && !all.length && !error && <p className="empty">{t('routines.pagesNone')}</p>}
      {!groups && <p className="empty">{t('common.loading')}</p>}
    </SidePanel>
  );
}

export { PagePicker };

/**
 * Project › Routines: the project's pairs of routine databases, as its task sources: several, each
 * with the categories it takes (all by default), the arrows and Disconnect. New ones are made in
 * Notion by Planner; linking an existing pair comes second. Under them the order of the project's
 * categories and routines.
 */
export function ProjectRoutines({ project: p, NotionPicker }) {
  const t = useT();
  const notion = useRoutinesLoaded();
  const settings = useStore((s) => s.settings);
  const list = useStore((s) => s.routines.list);
  // Which picker is open: "page" (where to make the databases), "routines" or "log" (to link).
  const [picker, setPicker] = useState(null);
  // The routines database picked to link, waiting for its log.
  const [linking, setLinking] = useState(null);
  const [busy, run] = useBusy();
  if (!notion) return <NeedNotion />;
  const own = routineSourcesOf(settings)
    .filter((x) => x.project.id === p.id)
    .map((x) => x.source);
  const noCategory = t('routines.noCategory');
  const label = (c) => c || noCategory;
  const { moveRoutineSourceAt, removeRoutineSourceAt, setRoutineSourceCats } = useStore.getState();
  const create = async (page) => {
    setPicker(null);
    const { ask, createRoutineDbs, toast } = useStore.getState();
    const ok = await ask({ title: t('routines.createQ', { page: page.title }), options: [{ value: true, label: t('routines.createOk'), primary: true }], cancel: true });
    if (!ok) return;
    run(async () => {
      if (await createRoutineDbs(page.acct, page.id, p.id)) toast(t('routines.createdDbs'));
    });
  };
  // Planner makes its own databases; an existing pair is linked only when its columns are recognised in any language.
  const pick = async (kind, db) => {
    setPicker(null);
    const { notionSchema, toast, linkRoutineDbs } = useStore.getState();
    try {
      const schema = await notionSchema(db.id, db.acct);
      const missing = missingProps(kind, schema, vocabFor(resolveLang(useStore.getState().settings.lang)));
      if (missing.length) {
        setLinking(null);
        toast(t('routines.missing', { name: db.title, props: missing.join(', ') }), 'error');
        return;
      }
      if (kind === 'routines') {
        setLinking(db);
        setPicker('log');
        return;
      }
      const first = linking;
      setLinking(null);
      if (first) await linkRoutineDbs(p.id, first.acct || '0', first, db);
    } catch (e) {
      setLinking(null);
      toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    }
  };
  return (
    <div className="stack">
      {own.map((src, i) => {
        const key = sourceReady(src) ? sourceKey(src) : null;
        const found = key ? list.filter((r) => r.source === key).map((r) => r.category || '') : [];
        const chosen = Array.isArray(src.cats) ? src.cats : [];
        const options = [...new Set([...found, ...chosen])].sort((a, b) => (a === '') - (b === '') || a.toLowerCase().localeCompare(b.toLowerCase()));
        const title = src.dbTitle || t('routines.dbLabel');
        const id = `rs-${p.id}-${i}`;
        return (
          <div key={`${src.db}|${src.log}|${i}`} className="card-s stack" style={{ padding: 10, gap: 8 }}>
            <div className="row">
              <PlaceIcon place="notion" />
              <span className="grow setting-row-text">
                <strong className="ellipsis">{title}</strong>
                {src.logTitle && <span className="setting-row-hint ellipsis">{src.logTitle}</span>}
              </span>
              <MoveArrows index={i} count={own.length} name={title} onMove={(from, to) => moveRoutineSourceAt(p.id, from, to)} />
            </div>
            {key && (options.length > 1 || Array.isArray(src.cats)) && (
              <div className="field">
                <span id={`${id}-l`}>{t('routines.categories')}</span>
                <MultiSelect
                  id={id}
                  labelId={`${id}-l`}
                  empty={t('routines.sourceAll')}
                  options={options.map((c) => ({ name: label(c) }))}
                  value={chosen.map(label)}
                  onChange={(picked) => setRoutineSourceCats(p.id, i, options.filter((c) => picked.includes(label(c))))}
                />
              </div>
            )}
            <div>
              <button type="button" className="btn small" onClick={() => removeRoutineSourceAt(p.id, i)}>
                <LinkDismiss16Regular /> {t('account.disconnect')}
              </button>
            </div>
          </div>
        );
      })}
      <div className="row wrap">
        <button type="button" className="btn small primary" disabled={busy} aria-busy={busy || undefined} onClick={() => setPicker('page')}>
          <Add16Regular /> {t('routines.create')}
        </button>
        <button type="button" className="btn small" onClick={() => setPicker('routines')}>
          <Link16Regular /> {t('routines.linkExisting')}
        </button>
      </div>
      {(picker === 'routines' || picker === 'log') && (
        <NotionPicker
          title={t(picker === 'log' ? 'routines.chooseLog' : 'routines.chooseDb')}
          onClose={() => {
            setPicker(null);
            setLinking(null);
          }}
          onPick={(db) => pick(picker, db)}
        />
      )}
      {picker === 'page' && <PagePicker onClose={() => setPicker(null)} onPick={create} />}
      <ProjectRoutinesOrder project={p} />
    </div>
  );
}

/** The synced keys of [routines] in that order (lib/routines.js withRoutineOrder). */
const orderKeys = (routines) => withRoutineOrder({}, routines).routineOrder;

/**
 * The order of a project's routine categories and routines (Wim, 2026-12-16): arrows on each row, no
 * order page. Grouped per category when the Routines tab is, so a routine moves within its category.
 * The project's rows keep their places among every project's in `routineCatOrder` / `routineOrder`.
 */
function ProjectRoutinesOrder({ project: p }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const group = useStore((s) => s.device.routinesGroup);
  const order = useRoutineOrder();
  const own = list.filter((r) => r.projectId === p.id);
  if (own.length < 2) return null;
  const { updateSettings } = useStore.getState();
  const allCats = routineCategories(list, order);
  const cats = routineCategories(own, order);
  const groups = orderGroups(own, order, group);
  const allKeys = orderKeys(orderGroups(list, order).flatMap((g) => g.routines));
  return (
    <>
      {cats.length > 1 && (
        <>
          <h3 className="section-title">{t('routines.categories')}</h3>
          <div className="list">
            {cats.map((c, i) => (
              <div key={c} className="list-row">
                <span className="grow ellipsis">{c}</span>
                <MoveArrows index={i} count={cats.length} name={c} onMove={(from, to) => updateSettings((s) => withCategoryOrder(s, within(allCats, move(cats, from, to))))} />
              </div>
            ))}
          </div>
        </>
      )}
      {groups.map((g, gi) => (
        <div key={g.category ?? '\u0000all'} className="stack" style={{ gap: 6 }}>
          <h3 className="section-title">{g.category === null ? t('main.routines') : g.category || t('routines.noCategory')}</h3>
          <div className="list">
            {g.routines.map((r, i) => (
              <div key={r.id} className="list-row">
                <span className="routine-icon">
                  <RoutineIcon name={r.icon} routine={r} />
                </span>
                <span className="grow setting-row-text">
                  <span className="ellipsis">{r.name}</span>
                  {g.category === null && r.category && <span className="setting-row-hint ellipsis">{r.category}</span>}
                </span>
                <MoveArrows index={i} count={g.routines.length} name={r.name} onMove={(from, to) => updateSettings((s) => ({ ...s, routineOrder: within(allKeys, orderKeys(moveInGroups(groups, gi, from, to))) }))} />
              </div>
            ))}
          </div>
        </div>
      ))}
    </>
  );
}

/**
 * Instellingen › Routines (from the Routines tab): every project with its routine databases (opens
 * the project's Routines), then the categories' settings. Without Notion it asks to connect it.
 */
export function RoutinesSetupPage({ onOpenProject }) {
  const t = useT();
  const notion = useRoutinesLoaded();
  const settings = useStore((s) => s.settings);
  if (!notion) return <NeedNotion />;
  const all = routineSourcesOf(settings);
  return (
    <div className="stack">
      {settings.projects.length ? (
        <div className="list">
          {settings.projects.map((p) => {
            const names = all.filter((x) => x.project.id === p.id && sourceReady(x.source)).map((x) => x.source.dbTitle || t('service.notion'));
            return (
              <button key={p.id} type="button" id={`rsp-${p.id}`} className="list-row list-link" onClick={(e) => onOpenProject(p, e.currentTarget.id)}>
                <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
                <span className="grow project-name">
                  <span className="ellipsis">{p.name}</span>
                  <span className="muted small ellipsis">{names.length ? names.join(', ') : t('routines.off')}</span>
                </span>
                <ChevronRight16Regular aria-hidden="true" />
              </button>
            );
          })}
        </div>
      ) : (
        <p className="muted small">{t('settings.noProjects')}</p>
      )}
      {anyRoutines(settings) && <RoutineCats />}
    </div>
  );
}

/**
 * The categories' settings (Wim, 2026-12-14): the calendar a category's planned routines go in when
 * their project has no Projecttijd calendar, busy or free, and how long a moment lasts. "Geen
 * categorie" holds the default. The colour is the project's (2026-12-16).
 */
function RoutineCats() {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const order = useRoutineOrder();
  const cats = useStore((s) => (s.settings.routines && s.settings.routines.cats) || {});
  const calendars = useStore((s) => s.calendars);
  const googleAccounts = useStore((s) => s.accounts.list?.google);
  const calOrder = useStore((s) => s.settings.calOrder);
  const writable = calendars.filter((c) => c.writable && !c.birthdays);
  const groups = calendarsByAccount(writable, googleAccounts || [], calOrder || []);
  const options = (l) => l.map((c) => [c.id, c.name]);
  const choices = groups.length < 2 ? options(groups[0]?.calendars || []) : groups.map((g) => ({ group: g.name || g.acct, options: options(g.calendars) }));
  const names = [...routineCategories(list, order), ''];
  const set = (name, patch) => {
    useStore.getState().setRoutineCat(name, patch);
    if ('cal' in patch) useStore.getState().loadEvents({ quiet: true, fresh: true });
  };
  return (
    <>
      <h3 className="section-title">{t('routines.categories')}</h3>
      {names.map((name) => {
        const c = cats[name] || {};
        return (
          <div key={name || '-'} className="card-s stack" style={{ padding: 10, gap: 8 }}>
            <strong className="ellipsis">{name || t('routines.noCategory')}</strong>
            <div className="grid2">
              <Field label={t('routines.catCal')}>
                <Select value={c.cal || ''} onChange={(v) => set(name, { cal: v || null })} options={[['', name ? t('routines.catCalDefault') : t('settings.slotCalNone')], ...choices]} />
              </Field>
              <Field label={t('settings.slotShowAs')}>
                <Segmented
                  label={t('settings.slotShowAs')}
                  value={c.free ? 'free' : 'busy'}
                  onChange={(v) => set(name, { free: v === 'free' })}
                  options={[
                    ['busy', t('event.busy')],
                    ['free', t('event.free')],
                  ]}
                />
              </Field>
              <Field label={t('routines.duration')}>
                <input className="input" type="number" min="1" max="1440" inputMode="numeric" placeholder={String(name ? (cats[''] && cats[''].minutes) || DEFAULT_ROUTINE_MIN : DEFAULT_ROUTINE_MIN)} defaultValue={c.minutes || ''} onBlur={(e) => set(name, { minutes: Number(e.target.value) > 0 ? Math.min(1440, Math.round(Number(e.target.value))) : null })} />
              </Field>
            </div>
          </div>
        );
      })}
    </>
  );
}
