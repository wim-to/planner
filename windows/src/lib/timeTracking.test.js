import { test } from 'node:test';
import assert from 'node:assert/strict';
import { deleteConfirmKeys, startAt, stopAt, detectTimeConfig, editProperties, timeFieldOptions, withStatus, withInvoicing, withTaskLink, invoicingChoices, entryFromPage, pickOpdracht, resumeProperties, roundEntry, startProperties, stopBlocker, stopProperties, stoppedStatus, invoicingUsed, withoutInvoiced, taskMissing, sameTimer, handoverEnd, totalsByDay, linkedTasks, entriesOfTask, startedPanel, panelAfterStart, editedTimes, shownRunning, startedBy, pickedStart, ownTimer, losesTimer, createEntryEdits, overOld, RECENT_MS, barsOfDay } from './timeTracking.js';

process.env.TZ = 'Europe/Brussels';
const at = (h, m) => new Date(2026, 10, 28, h, m);
const hm = (d) => `${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`;

test('rounding: start and end to the nearest step, at least one step', () => {
  let r = roundEntry(at(9, 7), at(10, 38), 15);
  assert.deepEqual([hm(r.start), hm(r.end)], ['9:00', '10:45']);
  r = roundEntry(at(9, 0), at(9, 3), 15);
  assert.deepEqual([hm(r.start), hm(r.end)], ['9:00', '9:15']);
  r = roundEntry(at(9, 7), at(9, 41), 0);
  assert.deepEqual([hm(r.start), hm(r.end)], ['9:07', '9:41']);
});

const schema = {
  title: 'Tijdregistratie',
  props: [
    { name: 'Naam', type: 'title' },
    { name: 'Aangemaakt', type: 'created_time' },
    { name: 'Datum', type: 'date' },
    { name: 'Status', type: 'status', options: [{ name: 'Lopend' }, { name: 'Gestopt' }] },
    { name: 'Taak', type: 'relation' },
    { name: 'Opdracht', type: 'relation' },
  ],
};

test('the time-tracking fields are detected from the schema', () => {
  assert.deepEqual(detectTimeConfig(schema), { title: 'Naam', date: 'Datum', status: 'Status', running: 'Lopend', done: 'Gestopt', invoiced: '', taskRelation: 'Taak', opdracht: 'Opdracht' });
  assert.equal(detectTimeConfig({ title: 'x', props: [{ name: 'x', type: 'title' }] }), null);
});

test('the time-tracking fields are detected in every app language', () => {
  // title, date, status, running, done, task, opdracht
  const cases = [
    ['Name', 'Zeit', 'Zustand', 'Läuft', 'Erledigt', 'Aufgabe', 'Kunde'],
    ['Nom', 'Date', 'État', 'En cours', 'Terminé', 'Tâche', 'Client'],
    ['Nombre', 'Fecha', 'Estado', 'En curso', 'Terminado', 'Tarea', 'Encargo'],
    ['Nome', 'Data', 'Stato', 'In corso', 'Completato', 'Attività', 'Incarico'],
  ];
  for (const [title, date, status, running, done, task, job] of cases) {
    const props = [
      { name: title, type: 'title' },
      { name: 'Created', type: 'date' },
      { name: date, type: 'date' },
      { name: status, type: 'status', options: [{ name: 'x' }, { name: running }, { name: done }] },
      { name: 'Link', type: 'relation' },
      { name: task, type: 'relation' },
      { name: job, type: 'relation' },
    ];
    assert.deepEqual(detectTimeConfig({ props }), { title, date, status, running, done, invoiced: '', taskRelation: task, opdracht: job });
  }
});

const cfg = { ...detectTimeConfig(schema), roundingMinutes: 15, descriptionRequired: true };

test('start and stop write the same properties as Time Tracker', () => {
  const start = startProperties(cfg, 'status', { description: 'Offerte', start: at(9, 7), taskPageId: 't1' });
  assert.deepEqual(start.Datum, { date: { start: '2026-11-28T09:07:00+01:00' } });
  assert.deepEqual(start.Status, { status: { name: 'Lopend' } });
  assert.deepEqual(start.Taak, { relation: [{ id: 't1' }] });
  assert.equal(start.Opdracht, undefined);
  const stop = stopProperties(cfg, 'select', { start: at(9, 7), end: at(9, 50), opdrachtId: 'o1' });
  assert.deepEqual(stop.Datum, { date: { start: '2026-11-28T09:00:00+01:00', end: '2026-11-28T09:45:00+01:00' } });
  assert.deepEqual(stop.Status, { select: { name: 'Gestopt' } });
  assert.deepEqual(stop.Opdracht, { relation: [{ id: 'o1' }] });
});

test('stop needs a description and an opdracht when the project asks for them', () => {
  assert.equal(stopBlocker(cfg, { description: ' ', opdrachtId: 'o' }), 'description');
  assert.equal(stopBlocker(cfg, { description: 'x' }), 'opdracht');
  assert.equal(stopBlocker(cfg, { description: 'x', opdrachtId: 'o' }), null);
});

test('a running page made by any app is read as running', () => {
  const page = { id: 'p', url: 'u', properties: { Naam: { title: [{ plain_text: 'Mail' }] }, Datum: { date: { start: '2026-11-28T08:00:00+01:00' } }, Status: { status: { name: 'Lopend' } }, Taak: { relation: [{ id: 't' }] } } };
  const e = entryFromPage(page, cfg, 'proj');
  assert.equal(e.running, true);
  assert.equal(e.description, 'Mail');
  assert.deepEqual(e.taskIds, ['t']);
  // Its own status is kept apart (Tijd's "Status" filter), not among the property facets.
  assert.equal(e.facets.some(([id]) => id === 'status'), false);
  assert.equal(e.status, 'Lopend');
});

test('a time entry carries its page properties as filter values', () => {
  const page = { id: 'p', url: 'u', properties: { Naam: { type: 'title', title: [] }, Status: { type: 'status', status: { name: 'Gestopt' } }, Soort: { type: 'select', select: { name: 'Overleg' } }, Tags: { type: 'multi_select', multi_select: [{ name: 'A' }, { name: 'B' }] } } };
  assert.deepEqual(entryFromPage(page, cfg, 'proj').facets, [['prop:Soort', 'Overleg'], ['prop:Tags', 'A'], ['prop:Tags', 'B']]);
});

test('a time entry keeps the names its page carries for its people', () => {
  const page = { id: 'p', url: 'u', properties: { Naam: { type: 'title', title: [] }, Wie: { type: 'people', people: [{ id: 'u1', name: 'Wim' }, { id: 'u2' }] } } };
  assert.deepEqual(entryFromPage(page, cfg, 'proj').people, { u1: 'Wim' });
});

test('opdracht: the only option, else the remembered one, else ask', () => {
  assert.equal(pickOpdracht([{ id: 'a' }], null), 'a');
  assert.equal(pickOpdracht([{ id: 'a' }, { id: 'b' }], 'b'), 'b');
  assert.equal(pickOpdracht([{ id: 'a' }, { id: 'b' }], 'gone'), null);
});

test('day totals count running entries until now', () => {
  const totals = totalsByDay([{ start: at(9, 0), end: at(10, 0) }, { start: at(11, 0), running: true }], at(11, 30), (d) => d.getDate());
  assert.deepEqual(totals, { 28: 90 });
});

test('day totals: an entry over midnight counts on each day for its part', () => {
  const key = (d) => `${d.getMonth() + 1}-${d.getDate()}`;
  const totals = totalsByDay([{ start: at(22, 0), end: new Date(2026, 10, 29, 1, 30) }, { start: at(9, 0), end: at(9, 30) }], at(12, 0), key);
  assert.deepEqual(totals, { '11-28': 150, '11-29': 90 });
  // Over two midnights, and a running timer that started yesterday.
  assert.deepEqual(totalsByDay([{ start: at(23, 0), end: new Date(2026, 10, 30, 0, 30) }], at(12, 0), key), { '11-28': 60, '11-29': 1440, '11-30': 30 });
  assert.deepEqual(totalsByDay([{ start: new Date(2026, 10, 27, 23, 15), running: true }], at(0, 45), key), { '11-27': 45, '11-28': 45 });
  assert.deepEqual(totalsByDay([{ start: at(10, 0), end: at(9, 0) }, { start: at(10, 0) }], at(12, 0), key), {});
});

test('editing an entry: a running one keeps its open range, a stopped one gets both ends', () => {
  const running = editProperties(cfg, { description: 'Offerte', start: at(9, 7), opdrachtId: 'o1' });
  assert.deepEqual(running.Datum, { date: { start: '2026-11-28T09:07:00+01:00' } });
  assert.deepEqual(running.Opdracht, { relation: [{ id: 'o1' }] });
  assert.equal(running.Status, undefined);
  const stopped = editProperties(cfg, { description: 'Offerte', start: at(9, 7), end: at(10, 38) });
  assert.deepEqual(stopped.Datum, { date: { start: '2026-11-28T09:07:00+01:00', end: '2026-11-28T10:38:00+01:00' } });
  assert.equal(stopped.Opdracht, undefined);
  assert.deepEqual(editProperties(cfg, { description: '', start: at(9, 0), opdrachtId: null }).Opdracht, { relation: [] });
});

test('time-tracking fields can be changed in the settings: the options come from the schema', () => {
  const o = timeFieldOptions(schema);
  assert.deepEqual(o.date, ['Datum']);
  assert.deepEqual(o.status, ['Status']);
  assert.deepEqual(o.statusOptions.Status, ['Lopend', 'Gestopt']);
  assert.deepEqual(o.relation, ['Taak', 'Opdracht']);
  const two = { ...schema, props: [...schema.props, { name: 'Fase', type: 'select', options: [{ name: 'Bezig' }, { name: 'Klaar' }] }] };
  const next = withStatus(cfg, two, 'Fase');
  assert.deepEqual([next.status, next.running, next.done], ['Fase', 'Bezig', 'Klaar']);
  assert.equal(next.date, 'Datum');
});

test('"Gefactureerd": guessed from the status options in every app language, never a billable or not-invoiced value', () => {
  const opts = (...names) => ({ props: [{ name: 'Naam', type: 'title' }, { name: 'Datum', type: 'date' }, { name: 'Status', type: 'status', options: names.map((name) => ({ name })) }] });
  let c = detectTimeConfig(opts('Lopende tijdsregistratie', 'Voltooide tijdsregistratie', 'Gefactureerde tijdsregistratie'));
  assert.deepEqual([c.running, c.done, c.invoiced], ['Lopende tijdsregistratie', 'Voltooide tijdsregistratie', 'Gefactureerde tijdsregistratie']);
  // Without a done word the last other value is done, never the invoiced one.
  c = detectTimeConfig(opts('Running', 'Invoiced', 'Stopped'));
  assert.deepEqual([c.done, c.invoiced], ['Stopped', 'Invoiced']);
  c = detectTimeConfig(opts('Running', 'Logged', 'Invoiced'));
  assert.deepEqual([c.done, c.invoiced], ['Logged', 'Invoiced']);
  for (const name of ['Abgerechnet', 'Facturé', 'Facturado', 'Fatturato', 'Billed']) assert.equal(detectTimeConfig(opts('Running', 'Done', name)).invoiced, name);
  for (const name of ['Factureerbaar', 'Niet gefactureerd', 'Not invoiced', 'Unbilled']) assert.equal(detectTimeConfig(opts('Running', 'Done', name)).invoiced, '');
  const three = { ...schema, props: [...schema.props, { name: 'Fase', type: 'select', options: [{ name: 'Bezig' }, { name: 'Klaar' }, { name: 'Gefactureerd' }] }] };
  const next = withStatus({ ...cfg, invoiced: 'Oud', invoiceOnStop: true }, three, 'Fase');
  assert.deepEqual([next.done, next.invoiced, next.invoiceOnStop], ['Klaar', 'Gefactureerd', true]);
  assert.equal(withStatus({ ...cfg, invoiceOnStop: true }, schema, 'Status').invoiceOnStop, false);
});

test('a stopped entry is invoiced at once only when the project says so', () => {
  const base = { ...cfg, invoiced: 'Gefactureerd' };
  assert.equal(stoppedStatus(base), 'Gestopt');
  assert.equal(stoppedStatus({ ...base, invoiceOnStop: true }), 'Gefactureerd');
  assert.equal(stoppedStatus({ ...cfg, invoiced: '', invoiceOnStop: true }), 'Gestopt');
  const props = stopProperties({ ...base, invoiceOnStop: true }, 'status', { start: at(9, 0), end: at(10, 0) });
  assert.deepEqual(props.Status, { status: { name: 'Gefactureerd' } });
  assert.deepEqual(stopProperties(base, 'select', { start: at(9, 0), end: at(10, 0) }).Status, { select: { name: 'Gestopt' } });
});

test('an entry knows it is invoiced; Tijd can leave those out', () => {
  const page = (status, end = '2026-11-28T10:00:00+01:00') => ({ id: status, properties: { Naam: { title: [] }, Datum: { date: { start: '2026-11-28T09:00:00+01:00', end } }, Status: { status: { name: status } } } });
  const c = { ...cfg, invoiced: 'Gefactureerd' };
  const a = entryFromPage(page('Gefactureerd'), c, 'p');
  const b = entryFromPage(page('Gestopt'), c, 'p');
  assert.deepEqual([a.invoiced, b.invoiced], [true, false]);
  assert.equal(entryFromPage(page('Gefactureerd'), cfg, 'p').invoiced, false);
  assert.deepEqual(withoutInvoiced([a, b], false).map((e) => e.id), ['Gestopt']);
  assert.deepEqual(withoutInvoiced([a, b], true).map((e) => e.id), ['Gefactureerd', 'Gestopt']);
  assert.equal(invoicingUsed([{ time: c }]), true);
  assert.equal(invoicingUsed([{ time: cfg }, { toggl: {} }]), false);
});

test('deleting a running timer asks to discard it; a past entry to delete it', () => {
  assert.equal(deleteConfirmKeys({ running: true }).action, 'timer.discard');
  assert.equal(deleteConfirmKeys({ running: false }).title, 'time.deleteTitle');
});

test('a typed start time is the latest such moment not after now', () => {
  const now = new Date(2026, 10, 28, 10, 30);
  assert.equal(startAt('', now), now);
  assert.deepEqual(startAt('09:15', now), new Date(2026, 10, 28, 9, 15));
  assert.deepEqual(startAt('23:00', now), new Date(2026, 10, 27, 23, 0));
});

test('a picked start day is that day at the time, never later than now', () => {
  const now = new Date(2026, 10, 28, 10, 30);
  assert.deepEqual(startAt('14:00', now, '2026-11-26'), new Date(2026, 10, 26, 14, 0));
  assert.deepEqual(startAt('', now, '2026-11-26'), new Date(2026, 10, 26, 10, 30));
  assert.equal(startAt('', now, '2026-11-30'), now);
  assert.deepEqual(startAt('23:00', now, '2026-11-28'), new Date(2026, 10, 27, 23, 0));
});

test('a chosen stop time is the first such moment after the start', () => {
  const start = new Date(2026, 10, 28, 22, 0);
  const now = new Date(2026, 10, 29, 9, 0);
  assert.equal(stopAt(start, '', now), now);
  assert.deepEqual(stopAt(start, '23:30', now), new Date(2026, 10, 28, 23, 30));
  assert.deepEqual(stopAt(start, '01:00', now), new Date(2026, 10, 29, 1, 0));
});

test('an empty description is an empty title; a Time Tracker date title reads back as empty', async () => {
  const { fallbackTitle, isFallbackTitle } = await import('./timeTracking.js');
  const cfg = { title: 'Naam', date: 'Datum', status: 'Status', running: 'Lopend', done: 'Gestopt', roundingMinutes: 15, extraProps: [{ propName: 'Notitie' }] };
  const start = at(9, 5);
  assert.equal(fallbackTitle(start), '28/11/2026');
  assert.equal(startProperties(cfg, 'status', { description: ' ', start }).Naam.title[0].text.content, '');
  assert.equal(stopProperties(cfg, 'status', { start, end: at(10, 0), description: '' }).Naam.title[0].text.content, '');
  assert.ok(isFallbackTitle('2026-11-28', start));
  assert.ok(isFallbackTitle('11/28/2026', start));
  assert.ok(!isFallbackTitle('29/11/2026', start));
  const page = { id: 'p', properties: { Naam: { title: [{ plain_text: '28/11/2026' }] }, Datum: { date: { start: start.toISOString() } }, Status: { status: { name: 'Lopend' } }, Notitie: { type: 'rich_text', rich_text: [{ plain_text: 'x' }] } } };
  const e = entryFromPage(page, cfg, 'pr');
  assert.equal(e.description, '');
  assert.deepEqual(e.extraValues, { Notitie: 'x' });
});

test('start and edit write the extra values; an edit writes only what is given', () => {
  const cfg = { title: 'Naam', date: 'Datum', status: 'Status', running: 'Lopend', done: 'Gestopt', opdracht: 'Opdracht' };
  const extra = { Notitie: { rich_text: [] } };
  assert.deepEqual(startProperties(cfg, 'status', { description: 'a', start: at(9, 0), extra }).Notitie, { rich_text: [] });
  assert.deepEqual(Object.keys(editProperties(cfg, { extra })), ['Notitie']);
  assert.deepEqual(Object.keys(editProperties(cfg, { description: '' })), ['Naam']);
  assert.equal(editProperties(cfg, { description: '' }).Naam.title[0].text.content, '');
});

test('a required linked task blocks a start without one', () => {
  const cfg = { taskRelation: 'Taak', taskRequired: true };
  assert.equal(taskMissing(cfg, null), true);
  assert.equal(taskMissing(cfg, ' '), true);
  assert.equal(taskMissing(cfg, 'page1'), false);
  assert.equal(taskMissing({ ...cfg, taskRequired: false }, null), false);
  assert.equal(taskMissing({ ...cfg, taskRelation: null }, null), false);
  assert.equal(taskMissing(null, null), false);
});

test('a required extra field blocks the stop after description and opdracht', () => {
  const cfg = { descriptionRequired: true, opdracht: 'Opdracht' };
  assert.equal(stopBlocker(cfg, { description: '', opdrachtId: null, missingExtra: ['A'] }), 'description');
  assert.equal(stopBlocker(cfg, { description: 'x', opdrachtId: null, missingExtra: ['A'] }), 'opdracht');
  assert.equal(stopBlocker(cfg, { description: 'x', opdrachtId: 'o', missingExtra: ['A'] }), 'extra');
  assert.equal(stopBlocker(cfg, { description: 'x', opdrachtId: 'o' }), null);
});

test('the newest running entry is the timer, and Notion lag after a start or stop is covered for a minute', async () => {
  const { currentRunning, reconcileEntries } = await import('./timeTracking.js');
  const a = { id: 'a', projectId: 'p', running: true, start: at(8, 0) };
  const b = { id: 'b', projectId: 'p', running: true, start: at(9, 0) };
  assert.equal(currentRunning([a, b, { id: 'c', running: false, start: at(10, 0) }]).id, 'b');
  const now = at(12, 0).getTime();
  // Just stopped here, Notion still says running: the stopped version stays.
  const stoppedB = { ...b, running: false, end: at(11, 0) };
  let r = reconcileEntries({ loaded: [a, b], previous: [a, stoppedB], recentlyStopped: new Map([['b', { at: now - 5000, entry: stoppedB }]]), now });
  assert.equal(r.entries.find((e) => e.id === 'b').running, false);
  assert.equal(r.stoppedElsewhere, null);
  // Just started here, not in the query yet: kept, not "stopped elsewhere".
  r = reconcileEntries({ loaded: [], previous: [b], recentlyStarted: new Map([['b', now - 5000]]), now });
  assert.deepEqual(r.entries.map((e) => e.id), ['b']);
  assert.equal(r.stoppedElsewhere, null);
  // After a minute the guard is gone: the timer was stopped on another device.
  r = reconcileEntries({ loaded: [{ ...b, running: false }], previous: [b], recentlyStarted: new Map([['b', now - 61000]]), now });
  assert.equal(r.stoppedElsewhere.id, 'b');
  r = reconcileEntries({ loaded: [], previous: [b], now });
  assert.equal(r.stoppedElsewhere.id, 'b');
  // A failed query keeps the project's entries and never says "stopped elsewhere".
  r = reconcileEntries({ loaded: [], previous: [b], failed: ['p'], now });
  assert.deepEqual(r.entries.map((e) => e.id), ['b']);
  assert.equal(r.stoppedElsewhere, null);
});

test('a 404 or object_not_found means the page is gone', async () => {
  const { isPageGone } = await import('./timeTracking.js');
  assert.ok(isPageGone({ status: 404 }));
  assert.ok(isPageGone({ status: 400, message: 'object_not_found' }));
  assert.ok(isPageGone(new Error('Could not find page with ID: x')));
  assert.ok(!isPageGone({ status: 500, message: 'boom' }));
});

test('an end before the start time asks whether the next day is meant', async () => {
  const { stopAtNextDay } = await import('./timeTracking.js');
  assert.equal(stopAtNextDay(at(9, 0), '08:30'), true);
  assert.equal(stopAtNextDay(at(9, 0), '10:00'), false);
  assert.equal(stopAtNextDay(at(9, 0), ''), false);
});

test('the description of a running timer is auto-saved only when it really changed and is not empty', async () => {
  const { shouldAutoSaveDescription } = await import('./timeTracking.js');
  assert.equal(shouldAutoSaveDescription('Mail ', 'Mail'), false);
  assert.equal(shouldAutoSaveDescription('', 'Mail'), false);
  assert.equal(shouldAutoSaveDescription('Mails', 'Mail'), true);
});

test('a new entry without description takes the title of the linked task, else stays empty', async () => {
  const { newEntryTitle } = await import('./timeTracking.js');
  assert.equal(newEntryTitle(' Overleg ', 'Taak A'), 'Overleg');
  assert.equal(newEntryTitle('', 'Taak A'), 'Taak A');
  assert.equal(newEntryTitle(undefined, ' Taak A '), 'Taak A');
  assert.equal(newEntryTitle('  ', null), '');
});

test('"Hier verdergaan": the chosen running timer wins while it runs; all running timers, newest first', async () => {
  const { currentRunning, runningTimers } = await import('./timeTracking.js');
  const a = { id: 'a', running: true, start: at(8, 0) };
  const b = { id: 'b', running: true, start: at(9, 0) };
  const c = { id: 'c', running: false, start: at(10, 0) };
  assert.equal(currentRunning([a, b, c], 'a').id, 'a');
  assert.equal(currentRunning([a, b, c], 'c').id, 'b');
  assert.equal(currentRunning([a, b, c], 'gone').id, 'b');
  assert.deepEqual(runningTimers([a, c, b]).map((e) => e.id), ['b', 'a']);
});

test('recent entries: the done ones of every project, newest first, at most 15; ▶ copies the details', async () => {
  const { mergeRecent, recentQuery, restartDetails } = await import('./timeTracking.js');
  const cfg = { status: 'Status', done: 'Gestopt', date: 'Datum' };
  assert.deepEqual(recentQuery(cfg, 'select'), { filter: { property: 'Status', select: { equals: 'Gestopt' } }, sorts: [{ property: 'Datum', direction: 'descending' }], page_size: 15 });
  assert.deepEqual(recentQuery(cfg).filter, { property: 'Status', status: { equals: 'Gestopt' } });
  // Invoiced entries are recent too (a timer may be marked invoiced at once).
  assert.deepEqual(recentQuery({ ...cfg, invoiced: 'Gefactureerd' }).filter, { or: [{ property: 'Status', status: { equals: 'Gestopt' } }, { property: 'Status', status: { equals: 'Gefactureerd' } }] });
  const e = (id, h, running = false) => ({ id, start: at(h, 0), running });
  const merged = mergeRecent([[e('a', 8), e('b', 12)], [e('c', 10), e('a', 8), e('r', 13, true)]]);
  assert.deepEqual(merged.map((x) => x.id), ['b', 'c', 'a']);
  assert.equal(mergeRecent([Array.from({ length: 20 }, (_, i) => e(`x${i}`, i))]).length, 15);
  // Toggl Track's stopped entries join the list; the Tijd filter's hidden projects are left out before the limit.
  const { recentList } = await import('./timeTracking.js');
  const n = (id, h, projectId) => ({ ...e(id, h), projectId });
  const tg = (id, h, projectId, running = false) => ({ ...e(id, h, running), projectId, source: 'toggl' });
  const mixed = recentList([n('a', 8, 'p'), n('b', 12, 'q')], [tg('toggl:1', 10, 'p'), tg('toggl:2', 14, 'p', true)]);
  assert.deepEqual(mixed.map((x) => x.id), ['b', 'toggl:1', 'a']);
  assert.deepEqual(recentList([n('a', 8, 'p'), n('b', 12, 'q')], [tg('toggl:1', 10, 'p')], ['p']).map((x) => x.id), ['b']);
  const many = Array.from({ length: 20 }, (_, i) => n(`h${i}`, i, 'hidden'));
  assert.deepEqual(recentList([...many, n('kept', 1, 'p')], [], ['hidden']).map((x) => x.id), ['kept']);
  const entry = { projectId: 'p', description: 'Mail', taskIds: ['t1'], opdrachtIds: ['o1'], extraValues: { Klant: 'Acme' } };
  assert.deepEqual(restartDetails(entry), { projectId: 'p', description: 'Mail', taskPageId: 't1', opdrachtId: 'o1', extraValues: { Klant: 'Acme' } });
  assert.deepEqual(restartDetails({ projectId: 'p', description: '', taskIds: [], opdrachtIds: [], extraValues: {} }), { projectId: 'p', description: '', taskPageId: null, opdrachtId: null, extraValues: {} });
});

test('entryFromPage reads a date without a time as that day here, as the phone does', () => {
  process.env.TZ = 'America/New_York';
  const cfg = { title: 'Name', date: 'Date', status: 'Status', running: 'Running' };
  const page = { id: 'p', properties: { Name: { title: [] }, Date: { date: { start: '2026-12-04', end: '2026-12-05' } }, Status: { status: { name: 'Done' } } } };
  const e = entryFromPage(page, cfg, 'proj');
  assert.deepEqual([e.start.getDate(), e.start.getHours(), e.end.getDate(), e.end.getHours()], [4, 0, 5, 0]);
});

test('linkedTasks: the loaded task, else the title as read, else not known yet', () => {
  const a = '1234abcd1234abcd1234abcd1234abcd';
  const b = '9999abcd1234abcd1234abcd1234abcd';
  const c = 'ffffabcd1234abcd1234abcd1234abcd';
  const loaded = { key: `notion:${a}`, title: 'Offerte' };
  const find = (k) => (k === loaded.key ? loaded : null);
  const dashed = `${b.slice(0, 8)}-${b.slice(8, 12)}-${b.slice(12, 16)}-${b.slice(16, 20)}-${b.slice(20)}`;
  const out = linkedTasks({ taskIds: [a, dashed, c, a] }, find, { [b]: 'Factuur' });
  assert.deepEqual(out.map((x) => [x.id, x.title, !!x.task]), [[a, 'Offerte', true], [b, 'Factuur', false], [c, null, false]]);
  assert.deepEqual(linkedTasks({}, find), []);
});

test('entriesOfTask: linked by relation or started for the task, newest first', () => {
  const task = { id: '1234abcd1234abcd1234abcd1234abcd', key: 'notion:1234abcd1234abcd1234abcd1234abcd' };
  const e1 = { id: '1', taskIds: [task.id], start: at(9, 0) };
  const e2 = { id: '2', taskIds: [], taskKey: task.key, start: at(11, 0) };
  const e3 = { id: '3', taskIds: ['other'], start: at(12, 0) };
  assert.deepEqual(entriesOfTask([e1, e2, e3], task).map((e) => e.id), ['2', '1']);
});

test('what this device started or stopped is forgotten after the lag window', async () => {
  const { dropStale, RECENT_MS } = await import('./timeTracking.js');
  const now = at(12, 0).getTime();
  const started = dropStale(new Map([['old', now - RECENT_MS], ['new', now - 5000]]), now);
  assert.deepEqual([...started.keys()], ['new']);
  const stopped = dropStale(new Map([['old', { at: now - RECENT_MS - 1, entry: {} }], ['new', { at: now - 1, entry: {} }], ['bad', null]]), now);
  assert.deepEqual([...stopped.keys()], ['new']);
});

test('a timer of the same task is not switched for itself', () => {
  const run = { projectId: 'p', taskIds: ['t1'], running: true };
  assert.equal(sameTimer(run, 'p', 't1'), true);
  assert.equal(sameTimer(run, 'p', 't2'), false);
  assert.equal(sameTimer(run, 'q', 't1'), false);
  // Without a task, from another start time or with nothing running, it is a new timer.
  assert.equal(sameTimer(run, 'p', null), false);
  assert.equal(sameTimer(run, 'p', 't1', new Date()), false);
  assert.equal(sameTimer(null, 'p', 't1'), false);
});

test('a started timer opens its own panel, also a Toggl timer; nothing started opens nothing', () => {
  assert.deepEqual(startedPanel({ id: 'page-1' }), { type: 'time', id: 'page-1' });
  assert.deepEqual(startedPanel({ id: 'toggl:0:42' }), { type: 'time', id: 'toggl:0:42' });
  assert.equal(startedPanel(null), null);
  assert.equal(startedPanel(undefined), null);
});

test('a started timer does not replace another panel with unsaved changes (B1)', () => {
  const form = { type: 'event', id: 'e1' };
  const timerForm = { type: 'new', kind: 'timer' };
  assert.deepEqual(panelAfterStart({ id: 'p' }, form, false), { type: 'time', id: 'p' });
  assert.equal(panelAfterStart({ id: 'p' }, form, true), form);
  // The new-timer form closes; the timer's details stay shut (Wim, 2026-12-16).
  assert.equal(panelAfterStart({ id: 'p' }, timerForm, true, true), null);
  assert.equal(panelAfterStart({ id: 'p' }, timerForm, false), null);
  assert.equal(panelAfterStart({ id: 'p' }, { type: 'new', kind: 'event', shown: 'timer' }, false), null);
  assert.deepEqual(panelAfterStart({ id: 'p' }, { type: 'new', kind: 'timer', shown: 'task' }, false), { type: 'time', id: 'p' });
  assert.deepEqual(panelAfterStart({ id: 'p' }, { type: 'time', id: 'old' }, false), { type: 'time', id: 'p' });
  assert.equal(panelAfterStart(null, form, false), form);
});

test('▶ somewhere else keeps a time entry or new timer with unsaved changes open (audit 2026-12-22, round 20)', () => {
  const old = { type: 'time', id: 'old' };
  const timerForm = { type: 'new', kind: 'timer' };
  assert.equal(panelAfterStart({ id: 'p' }, old, true), old);
  assert.equal(panelAfterStart({ id: 'p' }, timerForm, true), timerForm);
});

test('Facturatie bijhouden: on picks the invoiced value, off clears it and invoice on stop', () => {
  const cfg = { running: 'Loopt', done: 'Klaar', invoiced: '', invoiceOnStop: false };
  assert.equal(withInvoicing(cfg, ['Loopt', 'Klaar', 'Gefactureerd'], true).invoiced, 'Gefactureerd');
  assert.equal(withInvoicing(cfg, ['Loopt', 'Klaar', 'Verstuurd'], true).invoiced, 'Verstuurd');
  assert.deepEqual(invoicingChoices(cfg, ['Loopt', 'Klaar']), []);
  assert.equal(withInvoicing(cfg, ['Loopt', 'Klaar'], true).invoiced, '');
  const off = withInvoicing({ ...cfg, invoiced: 'Gefactureerd', invoiceOnStop: true }, ['Gefactureerd'], false);
  assert.deepEqual([off.invoiced, off.invoiceOnStop], ['', false]);
});

test('Timer aan taak koppelen: on picks the task relation, off clears it and Verplicht', () => {
  assert.equal(withTaskLink({ taskRelation: null }, ['Klant', 'Taak'], true).taskRelation, 'Taak');
  assert.equal(withTaskLink({ taskRelation: null }, ['Klant'], true).taskRelation, 'Klant');
  const off = withTaskLink({ taskRelation: 'Taak', taskRequired: true }, ['Taak'], false);
  assert.deepEqual([off.taskRelation, off.taskRequired], [null, false]);
});

test('undoing a stop writes the old start, no end and the running status', () => {
  const cfg = { date: 'Datum', status: 'Status', running: 'Bezig', done: 'Klaar' };
  const props = resumeProperties(cfg, 'status', new Date(2026, 10, 28, 9, 3));
  assert.deepEqual(Object.keys(props).sort(), ['Datum', 'Status']);
  assert.equal(props.Datum.date.end, undefined);
  assert.match(props.Datum.date.start, /^2026-11-28T09:03:00/);
  assert.deepEqual(props.Status, { status: { name: 'Bezig' } });
});

test("the start of a running timer is changed without an end", () => {
  assert.deepEqual(editedTimes({ start: 1, end: 2 }, true), { start: 1 });
  assert.deepEqual(editedTimes({ start: 1, end: 2 }, false), { start: 1, end: 2 });
});

test('a running Toggl timer is shown when none of Planner runs', () => {
  const start = new Date(2026, 11, 22, 9);
  const toggl = { id: 'toggl:1', source: 'toggl', running: true, start };
  const own = { id: 'n', running: true, start };
  assert.equal(shownRunning({ entries: [], activeTimerId: null, togglEntries: [{ ...toggl, running: false }, toggl] }), toggl);
  assert.equal(shownRunning({ entries: [own], activeTimerId: null, togglEntries: [toggl] }), own);
  assert.equal(shownRunning({ entries: [], activeTimerId: null, togglEntries: [] }), null);
});

test('a running timer never starts later than now (audit 2026-12-23, round 1)', () => {
  const now = new Date(2026, 10, 28, 10, 7);
  const early = new Date(2026, 10, 28, 9, 0);
  assert.equal(startedBy(early, now), early);
  assert.equal(startedBy(null, now), null);
  assert.deepEqual(startedBy(new Date(2026, 10, 28, 23, 0), now), new Date(2026, 10, 27, 23, 0));
  // Corrected: the time is of the day that was picked, not of the day before.
  const picked = { current: null };
  const late = editedTimes({ start: new Date(2026, 10, 28, 23, 0), end: null }, true, early, picked, now);
  assert.deepEqual(late, { start: new Date(2026, 10, 27, 23, 0) });
  assert.deepEqual(editedTimes({ start: new Date(2026, 10, 27, 8, 30) }, true, late.start, picked, now), { start: new Date(2026, 10, 28, 8, 30) });
  // A day picked by hand stays, and so does a start changed elsewhere meanwhile.
  assert.deepEqual(editedTimes({ start: new Date(2026, 10, 26, 8, 30) }, true, new Date(2026, 10, 28, 8, 30), picked, now), { start: new Date(2026, 10, 26, 8, 30) });
  assert.deepEqual(editedTimes({ start: new Date(2026, 10, 25, 7, 0) }, true, new Date(2026, 10, 25, 9, 0), picked, now), { start: new Date(2026, 10, 25, 7, 0) });
  // Picked for tomorrow and so shown as now: a time typed is today's.
  const next = new Date(2026, 10, 28, 9, 0);
  assert.equal(+pickedStart(next, now, new Date(2026, 10, 29, 18, 0), now), +next);
});

test("another person's running timer in a shared database is not an entry here (audit 2026-12-23)", () => {
  const cfg = { title: 'Naam', date: 'Datum', status: 'Status', running: 'Loopt', done: 'Klaar', extraProps: [{ propName: 'Wie', type: 'people', defaultValue: 'aaaa-1' }] };
  const page = (status, people) => ({ id: 'p', properties: { Naam: { title: [] }, Datum: { date: { start: '2026-12-23T09:00:00Z' } }, Status: { status: { name: status } }, Wie: { people } } });
  assert.equal(ownTimer(page('Loopt', [{ id: 'bbbb2' }]), cfg), false);
  assert.equal(ownTimer(page('Loopt', [{ id: 'aaaa1' }]), cfg), true);
  assert.equal(ownTimer(page('Loopt', [{ id: 'bbbb2' }, { id: 'aaaa1' }]), cfg), true);
  assert.equal(ownTimer(page('Loopt', []), cfg), true, 'nobody filled in');
  assert.equal(ownTimer(page('Klaar', [{ id: 'bbbb2' }]), cfg), true, 'a stopped entry stays in the lists');
  assert.equal(ownTimer(page('Loopt', [{ id: 'bbbb2' }]), { ...cfg, extraProps: [{ propName: 'Wie', type: 'people', defaultValue: null }] }), true, 'no default: nobody is known as the one here');
  // The timer this device started stays, whoever is filled in; with more person fields one that names me is enough.
  assert.equal(ownTimer({ ...page('Loopt', [{ id: 'bbbb2' }]), id: 'mine' }, cfg, 'mine'), true);
  const two = { ...cfg, extraProps: [...cfg.extraProps, { propName: 'Nalezer', type: 'people', defaultValue: 'aaaa1' }] };
  const both = page('Loopt', [{ id: 'aaaa1' }]);
  assert.equal(ownTimer({ ...both, properties: { ...both.properties, Nalezer: { people: [{ id: 'bbbb2' }] } } }, two), true);
});

test('running and stopped with one status: an entry with an end has stopped (audit 2026-12-23)', () => {
  const cfg = { title: 'Naam', date: 'Datum', status: 'Status', running: 'Bezig', done: 'Bezig' };
  const page = (end) => ({ id: 'p', properties: { Datum: { date: { start: '2026-12-23T09:00:00Z', end } }, Status: { select: { name: 'Bezig' } } } });
  assert.equal(entryFromPage(page(null), cfg, 'P').running, true);
  assert.equal(entryFromPage(page('2026-12-23T10:00:00Z'), cfg, 'P').running, false);
  assert.equal(entryFromPage(page('2026-12-23T10:00:00Z'), { ...cfg, done: 'Klaar' }, 'P').running, true);
});

test('a project with a running timer keeps the place it is tracked in (audit 2026-12-23)', () => {
  const P = { id: 'P', time: { db: 'a' } };
  const G = { id: 'G', toggl: { id: 1 } };
  const on = [{ projectId: 'P', running: true }];
  assert.equal(losesTimer([P, G], [G], on), true, 'deleted');
  assert.equal(losesTimer([P, G], [{ ...P, time: null }, G], on), true, 'time tracking off');
  assert.equal(losesTimer([P, G], [{ ...P, time: { db: 'b' } }, G], on), true, 'another database');
  assert.equal(losesTimer([P, G], [{ ...P, name: 'x' }], on), false);
  assert.equal(losesTimer([P, G], [G], [{ projectId: 'P', running: false }]), false);
  const toggl = [{ projectId: 'G', running: true, source: 'toggl' }];
  assert.equal(losesTimer([P, G], [P], toggl), true);
  assert.equal(losesTimer([P, G], [P, { ...G, name: 'x', toggl: { ...G.toggl, name: 'y' } }], toggl), false);
  assert.equal(losesTimer([P, G], [P, { ...G, toggl: { id: 1, workspaceId: 2 } }], toggl), true, 'another workspace');
  assert.equal(losesTimer([P, G], [P, { ...G, toggl: { id: 1, acct: 'a0123456789' } }], toggl), true, 'another account');
});

test('a load just after a save lays it over the old value, not over a newer one (audit 2026-12-23, round 3)', () => {
  const edits = createEntryEdits();
  const was = { id: 'e', description: 'old', extraValues: { Klant: 'A' }, invoiced: false };
  const now = { ...was, description: 'new', extraValues: { Klant: 'B' } };
  edits.saved(was, now, 1000);
  assert.deepEqual(edits.apply([was], 1500)[0], { ...now, seen: undefined });
  const other = { ...was, description: 'phone' };
  assert.equal(edits.apply([other], 1500)[0].description, 'phone');
  assert.equal(edits.apply([other], 1500)[0].extraValues.Klant, 'B');
  assert.equal(edits.apply([was], 1000 + RECENT_MS + 1)[0], was);
});

test('a timer resumed here and stopped elsewhere shows as stopped (audit 2026-12-23, round 3)', () => {
  const at = (m) => new Date(2026, 11, 23, 14, m);
  const stopped = { id: 'e', description: 'x', start: at(0), end: at(30), running: false, status: 'Klaar', invoiced: false };
  const resumed = { ...stopped, end: null, running: true, status: 'Loopt' };
  assert.equal(overOld(stopped, stopped, resumed).running, true, 'Notion lags');
  const elsewhere = { ...stopped, end: at(45) };
  assert.deepEqual(overOld(elsewhere, stopped, resumed), elsewhere);
});

test('a timer another one takes over from ends at that one\'s earlier start, only between its own start and now', () => {
  const run = { start: at(9, 0) };
  assert.deepEqual(handoverEnd(run, at(9, 30), at(10, 0)), at(9, 30));
  for (const start of [null, undefined, at(8, 0), at(9, 0), at(10, 0), at(11, 0)]) assert.equal(handoverEnd(run, start, at(10, 0)), null);
  assert.equal(handoverEnd(null, at(9, 30), at(10, 0)), null);
});

test('barsOfDay: an entry over midnight has its part on each day, a running one lasts until now', () => {
  const at = (d, h, m = 0) => new Date(2026, 11, d, h, m);
  const night = { id: 'n', start: at(8, 22, 30), end: at(9, 2) };
  const list = [night, { id: 'r', start: at(9, 9), running: true }, { id: 'zero', start: at(9, 12), end: at(9, 12) }, { id: 'other', start: at(7, 9), end: at(7, 10) }];
  const bars = (d) => barsOfDay(list, at(d, 0), at(9, 10)).map((b) => [b.entry.id, b.from, b.to]);
  assert.deepEqual(bars(8), [['n', 1350, 1440]]);
  assert.deepEqual(bars(9), [['n', 0, 120], ['r', 540, 600], ['zero', 720, 720]]);
  assert.deepEqual(barsOfDay([{ id: 'm', start: at(8, 22), end: at(9, 0) }], at(9, 0), at(9, 10)), []);
});
