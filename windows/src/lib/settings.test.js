import { test } from 'node:test';
import assert from 'node:assert/strict';
import { accountConnected, acctOf, defaultSettings, defaultView, exportSettings, googleAcctOf, guessDateProps, importSettings, newProject, nextProjectColor, normalizeSettings, normalizeWeekStart, PROJECT_COLORS, sourceConnected, sourceFields } from './settings.js';

test('garbage becomes the default document', () => {
  assert.deepEqual(normalizeSettings(null), defaultSettings());
  assert.deepEqual(normalizeSettings([1, 2]), defaultSettings());
});

test('invalid values fall back; unknown keys (like calsync) stay', () => {
  const s = normalizeSettings({ theme: 'pink', lang: 'en', hours: { from: 20, to: 7 }, view: 'year', calsync: { frequency: 15, jobs: [] }, future: 1 });
  assert.equal(s.theme, 'system');
  assert.equal(s.lang, 'en');
  assert.deepEqual(s.hours, { from: 7, to: 20 });
  assert.equal(s.view, 'week');
  assert.deepEqual(s.calsync, { frequency: 15, jobs: [] });
  assert.equal(s.future, 1);
});

test('projects: bad sources dropped, duplicates dropped, time config cleaned', () => {
  const s = normalizeSettings({
    projects: [
      { id: 'a', name: ' Werk ', color: 'red', sources: [{ type: 'notion', db: 'd1' }, { type: 'clickup', level: 'list', id: 5 }, { type: 'jira' }, { type: 'gtasks', id: 'L1', title: 'Werk' }, { type: 'gtasks' }], time: { db: 't', roundingMinutes: 7 } },
      { id: 'a', name: 'dup' },
      { name: 'no id' },
    ],
  });
  assert.equal(s.projects.length, 1);
  const p = s.projects[0];
  assert.equal(p.name, 'Werk');
  assert.equal(p.color, '#039BE5');
  assert.deepEqual(p.sources[0], { type: 'notion', db: 'd1', title: '', planning: null, deadline: null, manual: false, mine: false, assignee: null, openOnly: true, doneStatus: null });
  assert.deepEqual(p.sources[1], { type: 'clickup', level: 'list', id: '5', title: '', mine: true, dateIs: 'deadline', openOnly: true });
  assert.deepEqual(p.sources[2], { type: 'gtasks', id: 'L1', title: 'Werk', dateIs: 'planning', openOnly: true });
  assert.equal(p.sources.length, 3, 'a Google Tasks source without a list id is dropped');
  assert.equal(p.time.roundingMinutes, 15);
  assert.equal(p.time.descriptionRequired, false);
  assert.equal('taskRequired' in p.time, false, 'an older document stays as it was');
  assert.equal('invoiced' in p.time, false, 'an older document stays as it was');
  assert.equal('invoiceOnStop' in p.time, false, 'an older document stays as it was');
});

test('the invoiced status of a time database is kept once set', () => {
  const s = normalizeSettings({ projects: [{ id: 'p', name: 'P', time: { db: 'd', invoiced: 'Gefactureerd', invoiceOnStop: 'yes' } }] });
  assert.equal(s.projects[0].time.invoiced, 'Gefactureerd');
  assert.equal(s.projects[0].time.invoiceOnStop, false);
});

test('planning and deadline properties are guessed from their names', () => {
  assert.deepEqual(guessDateProps(['Aangemaakt', 'Gepland', 'Deadline']), { planning: 'Gepland', deadline: 'Deadline' });
  assert.deepEqual(guessDateProps(['Do Date', 'Due']), { planning: 'Do Date', deadline: 'Due' });
  assert.deepEqual(guessDateProps(['Datum']), { planning: 'Datum', deadline: null });
  assert.deepEqual(sourceFields({ planning: 'Datum', deadline: 'Datum' }, ['Datum', 'Einddatum']), { planning: 'Datum', deadline: null });
  assert.deepEqual(sourceFields({ planning: 'Weg' }, ['Planning', 'Vervaldatum']), { planning: 'Planning', deadline: 'Vervaldatum' });
});

test('export and import round-trip; other files are refused', () => {
  const s = normalizeSettings({ theme: 'dark', projects: [newProject(defaultSettings(), 'A')] });
  assert.deepEqual(importSettings(exportSettings(s)), s);
  assert.equal(importSettings(JSON.stringify({ theme: 'light' })).theme, 'light');
  assert.throws(() => importSettings('{"hello": 1}'));
  assert.throws(() => importSettings('{"v": 2, "theme": "dark"}'));
  assert.throws(() => importSettings('not json'));
});

test('a phone opens in 3 days instead of a week', () => {
  assert.equal(defaultView('week', 390), '3day');
  assert.equal(defaultView('week', 1200), 'week');
  assert.equal(defaultView('month', 390), 'month');
});

test('the time config keeps up to five extra fields in Time Tracker shape', () => {
  const s = normalizeSettings({ projects: [{ id: 'a', time: { db: 'd', extraProps: ['Notitie', { propName: 'Soort', type: 'select', required: true, defaultValue: 'Klant' }] } }] });
  assert.deepEqual(s.projects[0].time.extraProps, [
    { propName: 'Notitie', type: null, required: false, defaultValue: null },
    { propName: 'Soort', type: 'select', required: true, defaultValue: 'Klant' },
  ]);
  assert.deepEqual(normalizeSettings({ projects: [{ id: 'a', time: { db: 'd' } }] }).projects[0].time.extraProps, []);
});

test('date and time format and the Notion link / delete switches: Time Tracker options, defaults on', () => {
  const d = normalizeSettings({});
  assert.equal(d.dateFormat, 'DD/MM/YYYY');
  assert.equal(d.timeFormat, '24h');
  assert.equal(d.showNotionLink, true);
  assert.equal(d.showArchiveAction, true);
  const s = normalizeSettings({ dateFormat: 'YYYY-MM-DD', timeFormat: '12h', showNotionLink: false, showArchiveAction: false });
  // "Openen in Notion" and delete are always on (2026-12-16): an old false reads as on.
  assert.deepEqual([s.dateFormat, s.timeFormat, s.showNotionLink, s.showArchiveAction], ['YYYY-MM-DD', '12h', true, true]);
  const bad = normalizeSettings({ dateFormat: 'D-M-Y', timeFormat: 12, showNotionLink: 'no' });
  assert.deepEqual([bad.dateFormat, bad.timeFormat, bad.showNotionLink], ['DD/MM/YYYY', '24h', true]);
});

test('every language and System are kept, other tags map by language', () => {
  for (const lang of ['system', 'nl', 'en', 'fr', 'de', 'es', 'it']) assert.equal(normalizeSettings({ lang }).lang, lang);
  assert.equal(normalizeSettings({ lang: 'de-AT' }).lang, 'de');
  assert.equal(normalizeSettings({ lang: 'pl' }).lang, 'nl');
});

test('a project keeps Toggl Track (read only) unless it has a Notion time database', () => {
  const toggl = { workspaceId: 3, workspaceName: 'Werk', scope: 'client', id: 8, name: 'Klant' };
  const s = normalizeSettings({ projects: [{ id: 'a', name: 'A', toggl }, { id: 'b', name: 'B', toggl, time: { db: 'd' } }, { id: 'c', name: 'C', toggl: { scope: 'project' } }] });
  assert.deepEqual(s.projects[0].toggl, toggl);
  assert.equal(s.projects[1].toggl, null, 'never both: Notion wins');
  assert.ok(s.projects[1].time);
  assert.equal(s.projects[2].toggl, null);
  assert.equal(newProject(defaultSettings(), 'X').toggl, null);
});

test('the account of a source, time database and Toggl setting is kept; an invalid one is dropped', () => {
  const s = normalizeSettings({
    projects: [
      {
        id: 'a',
        sources: [
          { type: 'notion', db: 'd1', acct: 'a0123456789' },
          { type: 'clickup', level: 'list', id: '5', acct: '0' },
          { type: 'gtasks', id: 'L1', acct: 'main' },
          { type: 'notion', db: 'd2', acct: 'main' },
          { type: 'gtasks', id: 'L2', acct: 'evil/../x' },
        ],
        time: { db: 't', acct: 'abcdefghijk' },
      },
      { id: 'b', toggl: { workspaceId: 3, scope: 'workspace', acct: 'a9999999999' } },
      { id: 'c', toggl: { workspaceId: 3, scope: 'workspace', acct: 7 } },
    ],
  });
  const [a, b, c] = s.projects;
  assert.deepEqual(
    a.sources.map((x) => x.acct),
    ['a0123456789', '0', 'main', undefined, undefined],
  );
  assert.ok(!('acct' in a.sources[3]), 'main is only for Google Tasks');
  assert.equal(a.time.acct, 'abcdefghijk');
  assert.equal(b.toggl.acct, 'a9999999999');
  assert.ok(!('acct' in c.toggl));
  assert.equal(acctOf(a.sources[3]), '0', 'missing = account 0');
  assert.equal(googleAcctOf(a.sources[4]), 'main', 'missing = the main Google account');
});

test('whether the account a thing uses is connected', () => {
  const accounts = {
    google: { connected: true },
    notion: { connected: true },
    list: { google: [{ acct: 'main', main: true }, { acct: '0' }], notion: [{ acct: '0' }, { acct: 'a0123456789', expired: true }], clickup: [] },
  };
  assert.equal(accountConnected(accounts, 'notion', '0'), true);
  assert.equal(accountConnected(accounts, 'notion', 'a0123456789'), false, 'expired');
  assert.equal(accountConnected(accounts, 'notion', 'a1111111111'), false, 'gone');
  assert.equal(sourceConnected(accounts, { type: 'gtasks', id: 'L' }), true);
  assert.equal(sourceConnected(accounts, { type: 'gtasks', id: 'L', acct: '0' }), true);
  assert.equal(sourceConnected(accounts, { type: 'gtasks', id: 'L', acct: 'a2222222222' }), false);
  assert.equal(sourceConnected(accounts, { type: 'clickup', id: '1', level: 'list' }), false);
  assert.equal(sourceConnected({ ...accounts, google: { connected: false } }, { type: 'gtasks', id: 'L' }), false);
  assert.equal(accountConnected({ notion: { connected: true } }, 'notion', '0'), true, 'an answer without lists');
});

test('an old opdracht becomes a required extra field of type relation, first in the list', () => {
  const s = normalizeSettings({ projects: [{ id: 'p', time: { db: 'd', opdracht: 'Opdracht', extraProps: [{ propName: 'Uren', type: 'number' }] } }] });
  const t = s.projects[0].time;
  assert.equal(t.opdracht, null);
  assert.deepEqual(t.extraProps.map((ep) => [ep.propName, ep.type, ep.required]), [['Opdracht', 'relation', true], ['Uren', 'number', false]]);
  // Already an extra field: not added twice, and saving again changes nothing.
  const again = normalizeSettings(s);
  assert.deepEqual(again.projects[0].time.extraProps, t.extraProps);
  const both = normalizeSettings({ projects: [{ id: 'p', time: { db: 'd', opdracht: 'Opdracht', extraProps: [{ propName: 'Opdracht', type: 'relation' }] } }] });
  assert.equal(both.projects[0].time.extraProps.length, 1);
});

test('a manual source uses exactly the chosen dates; an old one still guesses', () => {
  const props = ['Gepland', 'Deadline'];
  assert.deepEqual(sourceFields({ manual: true, planning: null, deadline: 'Deadline' }, props), { planning: null, deadline: 'Deadline' });
  assert.deepEqual(sourceFields({ manual: true, planning: 'Weg', deadline: null }, props), { planning: null, deadline: null });
  assert.deepEqual(sourceFields({ planning: null, deadline: null }, props), { planning: 'Gepland', deadline: 'Deadline' });
  const s = normalizeSettings({ projects: [{ id: 'p', sources: [{ type: 'gtasks', id: 'L', dateIs: 'planning' }, { type: 'clickup', level: 'list', id: '1', dateIs: 'x' }] }] });
  assert.deepEqual(s.projects[0].sources.map((x) => x.dateIs), ['planning', 'deadline']);
});

test('task sources load only open tasks unless "Alleen onvoltooide taken" is switched off', () => {
  const s = normalizeSettings({ projects: [{ id: 'p', name: 'P', sources: [{ type: 'notion', db: 'd' }, { type: 'clickup', level: 'list', id: '1', openOnly: false }, { type: 'gtasks', id: 'g', openOnly: true }] }] });
  assert.deepEqual(s.projects[0].sources.map((x) => x.openOnly), [true, false, true]);
});

test('week start: 0 = Sunday … 6 = Saturday; 7 reads as Sunday, anything else as Monday', () => {
  assert.deepEqual([0, 1, 2, 3, 4, 5, 6].map(normalizeWeekStart), [0, 1, 2, 3, 4, 5, 6]);
  assert.equal(normalizeWeekStart(7), 0, 'Android wrote Sunday as 7');
  for (const bad of [8, -1, 1.5, '0', '7', null, undefined, NaN, {}]) assert.equal(normalizeWeekStart(bad), 1);
  assert.equal(normalizeSettings({ weekStart: 7 }).weekStart, 0);
  assert.equal(normalizeSettings({ weekStart: 6 }).weekStart, 6);
  assert.equal(normalizeSettings({ weekStart: 3 }).weekStart, 3);
  assert.equal(normalizeSettings({}).weekStart, 1);
});

test('each project keeps its own time slot calendar; projects from before take the one calendar of then', () => {
  const s = normalizeSettings({
    slotCal: 'planner',
    projects: [
      { id: 'a', name: 'Oud' },
      { id: 'b', name: 'Eigen', slotCal: 'werk', slotFree: true },
      { id: 'c', name: 'Geen', slotCal: null },
    ],
  });
  assert.deepEqual(s.projects.map((p) => [p.slotCal, p.slotFree]), [['planner', false], ['werk', true], [null, false]]);
  // The top-level value is no longer kept once every project has its own (2026-12-15).
  assert.equal('slotCal' in s, false);
  // The old `hidden` flag on a project goes too.
  assert.equal('hidden' in normalizeSettings({ projects: [{ id: 'a', name: 'A', hidden: true }] }).projects[0], false);
  // Without the old setting nothing is filled in, and a new project has no calendar.
  assert.equal(normalizeSettings({ projects: [{ id: 'a', name: 'A' }] }).projects[0].slotCal, null);
  assert.equal(newProject(defaultSettings(), 'Nieuw').slotCal, null);
});

test('the Compact list order keeps its keys and drops anything else', () => {
  assert.deepEqual(normalizeSettings({ compactOrder: ['a', 3, 'b::away'] }).compactOrder, ['a', 'b::away']);
  assert.equal('compactOrder' in normalizeSettings({}), false);
});

test('the calendar order keeps its ids and drops anything else', () => {
  assert.deepEqual(normalizeSettings({ calOrder: ['a', null, 'b'] }).calOrder, ['a', 'b']);
  assert.equal('calOrder' in normalizeSettings({}), false);
});

test('the routine and category order keep their ids and names and drop anything else', () => {
  assert.deepEqual(normalizeSettings({ routineOrder: ['a', 1, 'b'] }).routineOrder, ['a', 'b']);
  assert.deepEqual(normalizeSettings({ routineCatOrder: ['Huis', '', null, 'Medicatie'] }).routineCatOrder, ['Huis', 'Medicatie']);
  assert.equal('routineOrder' in normalizeSettings({}), false);
  assert.equal('routineCatOrder' in normalizeSettings({}), false);
});

test('a new project gets a colour no project has yet', () => {
  assert.equal(nextProjectColor([]), '#039BE5');
  assert.equal(nextProjectColor([{ color: '#039be5' }]), '#0B8043');
  assert.equal(nextProjectColor([{ color: '#8E24AA' }]), '#039BE5');
  assert.equal(nextProjectColor(PROJECT_COLORS.map((color) => ({ color }))), '#039BE5');
});

test('routines settings keep the account and the two databases; anything else is dropped', async () => {
  const { normalizeSettings } = await import('./settings.js');
  assert.deepEqual(normalizeSettings({ routines: { acct: '1', db: 'a', log: 'b', dbTitle: 'R', extra: 1 } }).routines, { acct: '1', db: 'a', log: 'b', dbTitle: 'R', logTitle: '', cats: {} });
  // Per category its calendar, busy/free, colour and length (lib/routineEvents.js).
  const cats = normalizeSettings({ routines: { db: 'a', log: 'b', cats: { Medicatie: { cal: 'c@x', free: true, color: '#AABBCC', minutes: 5, x: 1 }, '': { minutes: 'nope' } } } }).routines.cats;
  assert.deepEqual(cats, { Medicatie: { cal: 'c@x', free: true, color: '#aabbcc', minutes: 5 }, '': { cal: null, free: false, color: null, minutes: null } });
  assert.equal(normalizeSettings({ routines: { acct: '1' } }).routines, null);
  assert.equal('routines' in normalizeSettings({}), false);
});

test('the summary on top (showStats) is on unless switched off', () => {
  assert.equal(defaultSettings().showStats, true);
  assert.equal(normalizeSettings({}).showStats, true);
  assert.equal(normalizeSettings({ showStats: false }).showStats, false);
});

// A settings document that 3.0.0 wrote (version 2, a start place, projects made from routine
// categories) is read and what this version doesn't use stays, so nothing is lost.
test('a settings document from 3.0.0 is read and its newer keys stay', () => {
  const newer = {
    v: 2, theme: 'dark', view: 'week', home: 'today',
    cal: { me: { on: true, color: '#039BE5', icon: 'pill' } },
    routines: { acct: '1', db: 'r1', log: 'l1' }, routineOrder: ['x'],
    projects: [
      { id: 'p1', name: 'Werk', color: '#039BE5', slotCal: 'slots', weekGoal: 10, routineMinutes: 15, sources: [{ type: 'notion', db: 'd1' }] },
      { id: 'r-medicatie', name: 'Medicatie', color: '#0B8043', routineMinutes: 5 },
    ],
  };
  const s = normalizeSettings(newer);
  assert.equal(s.view, 'week');
  assert.deepEqual(s.projects.map((p) => p.id), ['p1', 'r-medicatie']);
  assert.equal(s.projects[0].slotCal, 'slots');
  assert.equal(s.projects[0].weekGoal, 10);
  assert.equal(s.home, 'today');
  assert.equal(s.routines.db, 'r1');
  assert.equal(s.routines.log, 'l1');
  assert.deepEqual(s.routineOrder, ['x']);
});

test('a project keeps its routine categories, trimmed and each once, only once set (2026-12-15)', () => {
  const s = normalizeSettings({ projects: [{ id: 'p1', name: 'Gezondheid', routineCats: [' Medicatie', '', 'Medicatie', 3] }, { id: 'p2', name: 'Werk' }] });
  assert.deepEqual(s.projects[0].routineCats, ['Medicatie', '']);
  assert.equal('routineCats' in s.projects[1], false);
});

test('listDefaults: kept as the phone writes it, only once one was saved', () => {
  assert.equal('listDefaults' in normalizeSettings({}), false);
  const s = normalizeSettings({ listDefaults: { tasks: { group: 'project', unplanned: '1', bad: 3 }, drawer: { hidden: 'p:a' }, x: 'no' } });
  assert.deepEqual(s.listDefaults, { tasks: { group: 'project', unplanned: '1' }, drawer: { hidden: 'p:a' } });
  assert.deepEqual(normalizeSettings(JSON.parse(JSON.stringify(s))).listDefaults, s.listDefaults);
});

test('a project keeps its routine sources once set; the routines keep their category settings without databases', () => {
  const s = normalizeSettings({ projects: [{ id: 'a', routineSources: [{ db: 'D', log: 'L', cats: ['x'], extra: 1 }, 'bad'] }, { id: 'b' }], routines: { cats: { x: { minutes: 20 } } } });
  assert.deepEqual(s.projects[0].routineSources, [{ db: 'D', log: 'L', acct: '0', dbTitle: '', logTitle: '', cats: ['x'], extra: 1 }]);
  assert.equal('routineSources' in s.projects[1], false);
  assert.equal(s.routines.db, null);
  assert.equal(s.routines.cats.x.minutes, 20);
  assert.equal(normalizeSettings({ routines: { acct: '1' } }).routines, null);
});
