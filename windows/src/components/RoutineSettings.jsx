// The routines in the settings (docs/planner-spec.md, "Routines", Wim 2026-12-16): a project's routine
// databases on Project › Routines, with the order of its categories and routines under them, and
// Instellingen › Routines from the Routines tab (every project, then the categories' settings).
// Android: ui/routines/RoutinesSettings.kt and RoutinesOrder in SettingsScreen.kt.
import { useEffect, useRef, useState } from 'react';
import { Add16Regular, ChevronRight16Regular, Delete16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { ColorPicker, Field, IconButton, PlaceIcon, SidePanel, useBusy, useT } from './ui.jsx';
import { BlockMenu } from './BlockMenu.jsx';
import { SourceCard, Toggle } from './Settings.jsx';
import { MultiSelect } from './ExtraFields.jsx';
import { MoveArrows } from './MoveArrows.jsx';
import { RoutineIcon, useRoutineOrder } from './Routines.jsx';
import { DEFAULT_ROUTINE_MIN } from '../lib/routineEvents.js';
import { vocabFor } from '../lib/routineNames.js';
import { resolveLang } from '../lib/language.js';
import { missingProps, moveInGroups, orderGroups, routineCategories, withCategoryOrder, withRoutineOrder } from '../lib/routines.js';
import { routineSourcesOf, sourceKey, sourceReady } from '../lib/routineSources.js';
import { normalizeNotify } from '../lib/notify.js';
import { move, within } from '../lib/listReorder.js';

/** One fallback object for store reads: a new `{}` per read loops React until the screen goes blank. */
const NO_CATS = {};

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
 * Project › Routines (Wim, 2026-12-16), built like the project's task sources: the heading with Add
 * (make new databases in Notion, or link an existing pair), then a card per pair with its arrows,
 * Remove and the categories it takes (all by default). Under them a card per category (colour and
 * default length) and the order of the project's routines.
 */
export function ProjectRoutines({ project: p, head = null, NotionPicker }) {
  const t = useT();
  const notion = useRoutinesLoaded();
  const settings = useStore((s) => s.settings);
  const list = useStore((s) => s.routines.list);
  // Which picker is open: "page" (where to make the databases), "routines" or "log" (to link).
  const [picker, setPicker] = useState(null);
  // The routines database picked to link, waiting for its log.
  const [linking, setLinking] = useState(null);
  const [menu, setMenu] = useState(null);
  const addBtn = useRef(null);
  const [busy, run] = useBusy();
  if (!notion)
    return (
      <>
        {head}
        <NeedNotion />
      </>
    );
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
  // Removing asks first, as a task source does.
  const remove = async (i, name) => {
    const ok = await useStore.getState().ask({ title: t('settings.removeSourceTitle', { name }), body: t('routines.removeSourceBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (ok) removeRoutineSourceAt(p.id, i);
  };
  const items = [
    { id: 'create', label: t('routines.create'), run: () => setPicker('page') },
    { id: 'link', label: t('routines.linkExisting'), run: () => setPicker('routines') },
  ];
  const openMenu = () => {
    const r = addBtn.current.getBoundingClientRect();
    setMenu({ x: r.left, y: r.bottom + 4 });
  };
  return (
    <>
      <div className="row source-head">
        {head || <span className="grow" />}
        <button type="button" ref={addBtn} className="btn small" disabled={busy} aria-busy={busy || undefined} aria-haspopup="menu" aria-expanded={!!menu} onClick={openMenu}>
          <Add16Regular /> {t('settings.addSource')}
        </button>
      </div>
      {!own.length && (
        <p className="muted small" style={{ margin: 0 }}>
          {t('routines.sourcesNone')}
        </p>
      )}
      {own.map((src, i) => {
        const key = sourceReady(src) ? sourceKey(src) : null;
        const found = key ? list.filter((r) => r.source === key).map((r) => r.category || '') : [];
        const chosen = Array.isArray(src.cats) ? src.cats : [];
        const options = [...new Set([...found, ...chosen])].sort((a, b) => (a === '') - (b === '') || a.toLowerCase().localeCompare(b.toLowerCase()));
        const title = src.dbTitle || t('routines.dbLabel');
        const id = `rs-${p.id}-${i}`;
        return (
          <SourceCard
            key={`${src.db}|${src.log}|${i}`}
            place="notion"
            title={title}
            details={src.logTitle ? <span className="muted small ellipsis">{src.logTitle}</span> : null}
            actions={
              <>
                <MoveArrows index={i} count={own.length} name={title} onMove={(from, to) => moveRoutineSourceAt(p.id, from, to)} />
                <IconButton label={t('settings.removeSource', { name: title })} onClick={() => remove(i, title)}>
                  <Delete16Regular />
                </IconButton>
              </>
            }
          >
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
          </SourceCard>
        );
      })}
      {menu && (
        <BlockMenu
          at={menu}
          items={items}
          label={t('settings.addSource')}
          onClose={(focus) => {
            setMenu(null);
            if (focus) addBtn.current?.focus();
          }}
        />
      )}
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
      <ProjectRoutineCats project={p} />
      <ProjectRoutinesOrder project={p} />
    </>
  );
}

/**
 * The categories of a project's routines, a card each (Wim, 2026-12-16): the arrows set their order
 * (kept among every project's in `routineCatOrder`), the colour (`routines.cats.<name>.color`, else
 * the project's) and the default length of a planned moment.
 */
function ProjectRoutineCats({ project: p }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const cats = useStore((s) => (s.settings.routines && s.settings.routines.cats) || NO_CATS);
  const order = useRoutineOrder();
  const own = list.filter((r) => r.projectId === p.id);
  const names = routineCategories(own, order);
  const muted = normalizeNotify(useStore((s) => s.settings.notify)).routinesMuted;
  if (!names.length) return null;
  const allNames = routineCategories(list, order);
  const { setRoutineCat, updateSettings } = useStore.getState();
  const fallback = DEFAULT_ROUTINE_MIN;
  const setMuted = (name, on) => {
    updateSettings((s) => {
      const n = normalizeNotify(s.notify);
      return { ...s, notify: { ...n, routinesMuted: on ? n.routinesMuted.filter((x) => x !== name) : [...n.routinesMuted, name] } };
    });
    useStore.getState().scheduleNotifications();
  };
  return (
    <>
      <h3 className="section-title">{t('routines.categories')}</h3>
      {names.map((name, i) => {
        const c = cats[name] || {};
        const color = c.color || p.color;
        return (
          <SourceCard
            key={name}
            title={name}
            lead={<span className="sq" style={{ '--c': color }} aria-hidden="true" />}
            actions={<MoveArrows index={i} count={names.length} name={name} onMove={(from, to) => updateSettings((s) => withCategoryOrder(s, within(allNames, move(names, from, to))))} />}
          >
            <div className="grid2">
              <Field label={t('settings.projectColor')}>
                <ColorPicker value={c.color || ''} fallback={{ color: p.color, label: t('color.project') }} label={t('routines.catColorOf', { name })} onChange={(v) => setRoutineCat(name, { color: v || null })} />
              </Field>
              <Field label={t('routines.defaultDuration')}>
                <input key={`${name}:${c.minutes || ''}`} className="input" type="number" min="1" max="1440" inputMode="numeric" placeholder={String((cats[''] && cats[''].minutes) || fallback)} defaultValue={c.minutes || ''} onBlur={(e) => setRoutineCat(name, { minutes: Number(e.target.value) > 0 ? Math.min(1440, Math.round(Number(e.target.value))) : null })} />
              </Field>
            </div>
            {/* This category's notifications (Wim, 2026-12-16): the synced `notify.routinesMuted`. */}
            <Toggle label={t('notifySet.title')} checked={!muted.includes(name)} onChange={(v) => setMuted(name, v)} />
          </SourceCard>
        );
      })}
    </>
  );
}

/** The synced keys of [routines] in that order (lib/routines.js withRoutineOrder). */
const orderKeys = (routines) => withRoutineOrder({}, routines).routineOrder;

/**
 * The order of a project's routines (Wim, 2026-12-16): arrows on each row, no order page; a click
 * opens the routine. Grouped per category when the Routines tab is, so a routine moves within its category.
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
  const groups = orderGroups(own, order, group);
  const allKeys = orderKeys(orderGroups(list, order).flatMap((g) => g.routines));
  return (
    <>
      {groups.map((g, gi) => (
        <div key={g.category ?? '\u0000all'} className="stack" style={{ gap: 6 }}>
          <h3 className="section-title">{g.category === null ? t('main.routines') : g.category || t('routines.noCategory')}</h3>
          <div className="list">
            {g.routines.map((r, i) => (
              <div key={r.id} className="list-row">
                <span className="routine-icon">
                  <RoutineIcon name={r.icon} routine={r} />
                </span>
                {/* A click opens the routine (Wim, 2026-12-16), as on the Routines tab. */}
                <button type="button" className="link-plain grow setting-row-text" onClick={() => useStore.getState().openPanel({ type: 'routine', id: r.id })}>
                  <span className="ellipsis">{r.name}</span>
                  {g.category === null && r.category && <span className="setting-row-hint ellipsis">{r.category}</span>}
                </button>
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
 * the project's Routines). Without Notion it asks to connect it. A category's colour and default
 * length are on its project's Routines page (2026-12-16).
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
    </div>
  );
}
