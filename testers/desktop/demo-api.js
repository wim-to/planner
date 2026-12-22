// Demo mode for the AI testers on PC (docs/testing.md, "AI testers"): a made-up window.plannerAPI
// that answers like Google Calendar, Notion, ClickUp and the Planner server, with the same demo
// data as the Android app's demo mode (android/app/src/debug/.../demo/DemoSeed.kt): three
// projects, meetings on every working day, a running timer, a busy all-day week two weeks from
// today. Never part of the app: the test harness (desktop.mjs) adds this script to the page before
// the app starts. Writes are kept in localStorage, so they survive a reload like a real account.
//
// Options come from window.__plannerDemo (set by the harness before this runs):
//   {theme, lang, view, empty}
(() => {
  if (window.plannerAPI) return;
  const opts = Object.assign({ theme: 'light', lang: 'nl', view: 'week', empty: false }, window.__plannerDemo || {});
  const KEY = 'planner.demoDb';
  const ME = 'wim@example.com';
  const TEAM = 'team@group.calendar.google.com';
  const HOLIDAYS = 'nl.be#holiday@group.v.calendar.google.com';
  const SLOTS = 'slots@group.calendar.google.com';
  const TIME_URL = 'https://www.notion.so/tijd';
  const taskId = (n) => 'a'.repeat(32 - String(n).length) + n;
  const p2 = (n) => String(n).padStart(2, '0');
  const ymd = (d) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
  const addDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);
  const at = (d, h, m = 0) => new Date(d.getFullYear(), d.getMonth(), d.getDate(), h, m);
  const offsetIso = (date) => {
    const off = -date.getTimezoneOffset();
    const sign = off >= 0 ? '+' : '-';
    return `${ymd(date)}T${p2(date.getHours())}:${p2(date.getMinutes())}:00${sign}${p2(Math.floor(Math.abs(off) / 60))}:${p2(Math.abs(off) % 60)}`;
  };
  const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  const clone = (x) => JSON.parse(JSON.stringify(x));
  let counter = Date.now() % 100000;
  const newId = (prefix) => `${prefix}${(counter += 1).toString(36)}${Math.random().toString(36).slice(2, 8)}`;

  // ---- Notion values in the API's read format ----
  const rich = (text) => (text ? [{ type: 'text', text: { content: text }, plain_text: text }] : []);
  const v = {
    title: (t) => ({ type: 'title', title: rich(t) }),
    text: (t) => ({ type: 'rich_text', rich_text: rich(t) }),
    date: (start, end = null) => ({ type: 'date', date: start ? { start, end, time_zone: null } : null }),
    status: (name, color) => ({ type: 'status', status: name ? { id: name, name, color } : null }),
    select: (name, color = 'default') => ({ type: 'select', select: name ? { id: name, name, color } : null }),
    check: (b) => ({ type: 'checkbox', checkbox: !!b }),
    rel: (ids) => ({ type: 'relation', relation: ids.map((id) => ({ id })), has_more: false }),
    people: (list) => ({ type: 'people', people: list }),
  };
  const WIM = { object: 'user', id: 'u-wim', name: 'Wim', type: 'person', person: { email: ME } };

  function taskSchema(id, title) {
    return {
      object: 'database', id, url: `https://www.notion.so/${id}`, title: rich(title),
      properties: {
        Naam: { id: 'title', type: 'title', title: {} },
        Status: { id: 'st', type: 'status', status: { options: [{ id: 'Te doen', name: 'Te doen', color: 'gray' }, { id: 'Bezig', name: 'Bezig', color: 'blue' }, { id: 'Klaar', name: 'Klaar', color: 'green' }], groups: [{ name: 'To-do', option_ids: ['Te doen'] }, { name: 'In progress', option_ids: ['Bezig'] }, { name: 'Complete', option_ids: ['Klaar'] }] } },
        Planning: { id: 'pl', type: 'date', date: {} },
        Deadline: { id: 'dl', type: 'date', date: {} },
        Toegewezen: { id: 'pp', type: 'people', people: {} },
      },
    };
  }
  function timeSchema() {
    return {
      object: 'database', id: 'tdb0000000000000000000000000000a', url: 'https://www.notion.so/tdb', title: rich('Tijd Delta'),
      properties: {
        Omschrijving: { id: 'title', type: 'title', title: {} },
        Datum: { id: 'da', type: 'date', date: {} },
        Status: { id: 'st', type: 'status', status: { options: [{ id: 'Loopt', name: 'Loopt', color: 'blue' }, { id: 'Klaar', name: 'Klaar', color: 'green' }], groups: [{ name: 'In progress', option_ids: ['Loopt'] }, { name: 'Complete', option_ids: ['Klaar'] }] } },
        Taak: { id: 'tk', type: 'relation', relation: { database_id: DB1 } },
        Fase: { id: 'fa', type: 'select', select: { options: [{ id: 'Ontwerp', name: 'Ontwerp', color: 'purple' }, { id: 'Bouw', name: 'Bouw', color: 'blue' }, { id: 'Oplevering', name: 'Oplevering', color: 'green' }] } },
        Factureerbaar: { id: 'fc', type: 'checkbox', checkbox: {} },
        Notitie: { id: 'no', type: 'rich_text', rich_text: {} },
      },
    };
  }
  // Routines (Instellingen › Routines): the routines database and its log, as lib/routines.js makes them.
  const opts3 = (names) => ({ options: names.map((name) => ({ id: name, name, color: 'default' })) });
  function routinesSchema() {
    return {
      object: 'database', id: RDB, url: 'https://www.notion.so/rdb', title: rich('Routines'),
      properties: {
        Naam: { id: 'title', type: 'title', title: {} }, Icoon: { id: 'ic', type: 'rich_text', rich_text: {} }, Tijden: { id: 'ti', type: 'rich_text', rich_text: {} },
        Herhalen: { id: 'he', type: 'select', select: opts3(['Elke dag', 'Bepaalde dagen', 'Om de X dagen', 'X keer per periode']) },
        Dagen: { id: 'da', type: 'multi_select', multi_select: opts3(['Ma', 'Di', 'Wo', 'Do', 'Vr', 'Za', 'Zo']) },
        'Om de': { id: 'od', type: 'number', number: {} }, Vanaf: { id: 'va', type: 'date', date: {} }, Aantal: { id: 'aa', type: 'number', number: {} },
        Periode: { id: 'pe', type: 'select', select: opts3(['Dag', 'Week', 'Maand']) },
        'Altijd inplannen': { id: 'al', type: 'checkbox', checkbox: {} }, Herinneren: { id: 'hr', type: 'checkbox', checkbox: {} }, 'Blijven herinneren': { id: 'bh', type: 'checkbox', checkbox: {} }, Gepauzeerd: { id: 'gp', type: 'checkbox', checkbox: {} }, Categorie: { id: 'ca', type: 'select', select: { options: [{ id: 'Gezondheid', name: 'Gezondheid', color: 'default' }, { id: 'Huis', name: 'Huis', color: 'default' }] } },
        // Voorraad (supply), as lib/routines.js supplyDbProps makes it.
        Voorraad: { id: 'vr', type: 'number', number: {} }, Eenheid: { id: 'ee', type: 'rich_text', rich_text: {} }, 'Per keer': { id: 'pk', type: 'number', number: {} },
        Verpakking: { id: 'vp', type: 'number', number: {} }, 'Waarschuwen bij': { id: 'wb', type: 'number', number: {} }, 'Waarschuwen dagen': { id: 'wd', type: 'number', number: {} },
      },
    };
  }
  function logSchema() {
    return {
      object: 'database', id: LDB, url: 'https://www.notion.so/ldb', title: rich('Routines-logboek'),
      properties: {
        Naam: { id: 'title', type: 'title', title: {} }, Routine: { id: 'ro', type: 'relation', relation: { database_id: RDB } }, Moment: { id: 'mo', type: 'date', date: {} },
        Status: { id: 'st', type: 'select', select: opts3(['Gedaan', 'Ingepland', 'Overgeslagen']) }, Aantal: { id: 'aa', type: 'number', number: {} },
      },
    };
  }
  const RDB = 'rdb00000000000000000000000000001';
  const LDB = 'ldb00000000000000000000000000001';
  const DB1 = 'db100000000000000000000000000001';
  const DB3 = 'db300000000000000000000000000003';
  const TDB = 'tdb0000000000000000000000000000a';

  function seed() {
    const t = new Date();
    t.setHours(0, 0, 0, 0);
    const cal = (id, summary, bg, role, primary = false) => ({ kind: 'calendar#calendarListEntry', id, summary, backgroundColor: bg, foregroundColor: '#000000', accessRole: role, primary, selected: true, defaultReminders: primary ? [{ method: 'popup', minutes: 10 }] : [] });
    const db = {
      calendars: [cal(ME, 'Wim', '#9fc6e7', 'owner', true), cal(TEAM, 'Team kalender', '#42d692', 'writer'), cal(HOLIDAYS, 'Feestdagen in België', '#ac725e', 'reader'), cal(SLOTS, 'Planner tijdsloten', '#c2c2c2', 'owner')],
      events: {},
      dbs: { [DB1]: taskSchema(DB1, 'Taken Delta'), [DB3]: taskSchema(DB3, 'Admin'), [TDB]: timeSchema(), [RDB]: routinesSchema(), [LDB]: logSchema() },
      pages: {},
      cuTasks: {},
      docs: {},
    };
    for (const c of db.calendars) db.events[c.id] = [];
    const add = (calId, e) => db.events[calId].push({ kind: 'calendar#event', etag: '"1"', status: 'confirmed', htmlLink: 'https://calendar.google.com/', created: new Date().toISOString(), updated: new Date().toISOString(), creator: { email: ME, self: true }, organizer: { email: calId, self: calId === ME }, eventType: 'default', ...e });
    const guests = [{ email: ME, displayName: 'Wim', self: true, organizer: true, responseStatus: 'accepted' }, { email: 'an@example.com', displayName: 'An Peeters', responseStatus: 'needsAction' }, { email: 'bert@example.com', displayName: 'Bert', responseStatus: 'accepted' }];
    const ev = (id, title, d, h, m, h2, m2, calId = ME, extra = {}) => add(calId, { id, summary: title, start: { dateTime: offsetIso(at(d, h, m)), timeZone: zone }, end: { dateTime: offsetIso(at(d, h2, m2)), timeZone: zone }, ...extra });
    const allDay = (calId, id, title, first, days = 1) => add(calId, { id, summary: title, start: { date: ymd(first) }, end: { date: ymd(addDays(first, days)) }, transparency: 'transparent' });
    const meet = { attendees: guests, hangoutLink: 'https://meet.google.com/abc-defg-hij' };
    // The settings document (synced): the same three projects as Android's demo.
    db.docs.settings = {
      updatedAt: Date.now(),
      data: {
        v: 1, theme: opts.theme, lang: opts.lang, weekStart: 1, hours: { from: 7, to: 20 }, view: opts.view,
        cal: { [ME]: { on: true, color: '#2D7FF9' }, [TEAM]: { on: true, color: '#00796B' }, [HOLIDAYS]: { on: true, color: '#C2185B' }, [SLOTS]: { on: true, color: '#455A64' } },
        slotCal: null,
        projects: [
          { id: 'p1', name: 'Klant Delta', color: '#2D7FF9', slotCal: SLOTS, weekGoal: 20, sources: [{ type: 'notion', db: DB1, title: 'Taken Delta', planning: 'Planning', deadline: 'Deadline', manual: true }], time: { db: TDB, title: 'Omschrijving', date: 'Datum', status: 'Status', running: 'Loopt', done: 'Klaar', taskRelation: 'Taak', dbTitle: 'Tijd Delta', roundingMinutes: 15, extraProps: [{ propName: 'Fase', type: 'select', required: true, defaultValue: null }, { propName: 'Factureerbaar', type: 'checkbox', required: false, defaultValue: null }, { propName: 'Notitie', type: 'rich_text', required: false, defaultValue: null }] } },
          { id: 'p2', name: 'Website herwerken', color: '#B5531C', slotCal: SLOTS, weekGoal: 6, sources: [{ type: 'clickup', level: 'list', id: 'l1', title: 'Sprint', team: 't1', mine: false }] },
          { id: 'p3', name: 'Administratie met een heel lange projectnaam', color: '#7B1FA2', sources: [{ type: 'notion', db: DB3, title: 'Admin', planning: 'Planning', deadline: 'Deadline', manual: true }] },
        ],
        groupByProject: false,
        routines: { acct: '0', db: RDB, log: LDB, dbTitle: 'Routines', logTitle: 'Routines-logboek' },
      },
    };
    db.docs.planning = { updatedAt: Date.now(), data: { v: 1, cu: { 'cu:abc8': { ps: ymd(addDays(t, 1)) } } } };
    if (opts.empty) return db;

    // Today and the next days (Android: todayEvents).
    const slotDesc = `Klant Delta\n- Offerte uitwerken: https://www.notion.so/${taskId(1)}\n- Mail beantwoorden: https://www.notion.so/${taskId(2)}`;
    ev('e1', 'Stand-up', t, 9, 0, 9, 15, TEAM, meet);
    ev('e2', 'Klant Delta', t, 10, 0, 12, 0, SLOTS, { description: slotDesc });
    ev('e3', 'Lunch met Sarah en de rest van het team', t, 12, 30, 13, 30, ME, { location: 'Brasserie De Markt' });
    ev('e4', 'Overleg roadmap Q1', addDays(t, 1), 14, 0, 15, 30, ME, meet);
    ev('e5', 'Tandarts', addDays(t, 1), 8, 30, 9, 0);
    ev('e6', 'Overlap A', addDays(t, 2), 11, 0, 12, 0, ME, { transparency: 'transparent' });
    ev('e7', 'Overlap B', addDays(t, 2), 11, 30, 12, 30, TEAM);
    ev('e8', 'Overlap C', addDays(t, 2), 11, 45, 13, 0);
    allDay(ME, 'e9', 'Verjaardag Lies', t);
    allDay(TEAM, 'e10', 'Teamdag in Gent', addDays(t, 1), 2);
    ev('e11', 'Kort', t, 15, 0, 15, 10);
    ev('e12', 'Avondoverleg', addDays(t, 3), 18, 0, 19, 0);
    ev('e13', 'Workshop', addDays(t, -2), 13, 0, 16, 0);
    // Meetings on every working day (Android: workdays).
    for (let i = -60; i < 120; i += 1) {
      const d = addDays(t, i);
      if (i === 0 || d.getDay() === 0 || d.getDay() === 6) continue;
      const k = ymd(d).replace(/-/g, '');
      ev(`w${k}a`, `Overleg ${d.getDate()}/${d.getMonth() + 1}`, d, 9, 30, 10, 30);
      ev(`w${k}b`, 'Werkblok', d, 13, 0, 15, 0, TEAM);
      if (d.getDate() % 3 === 0) ev(`w${k}c`, 'Klantgesprek', d, 16, 0, 17, 0, ME, meet);
    }
    // A busy all-day week two weeks from today (Android: busyWeek).
    const mon = addDays(t, 14 - ((t.getDay() + 6) % 7));
    allDay(TEAM, 'b1', 'Opleiding', mon, 4);
    allDay(ME, 'b2', 'Beurs Kortrijk', addDays(mon, 1), 2);
    allDay(HOLIDAYS, 'b3', 'Vrije dag', addDays(mon, 4));
    for (let i = 0; i < 5; i += 1) allDay(ME, `b${i}x`, `Deadline sprint ${i + 1}`, addDays(mon, i));
    // Belgian holidays around the end of the year.
    const y = t.getMonth() >= 6 ? t.getFullYear() : t.getFullYear() - 1;
    allDay(HOLIDAYS, 'h3', 'Kerstmis', new Date(y, 11, 25));
    allDay(HOLIDAYS, 'h4', 'Tweede kerstdag', new Date(y, 11, 26));
    allDay(HOLIDAYS, 'h6', 'Nieuwjaar', new Date(y + 1, 0, 1));
    allDay(ME, 'h1', 'Kerstvakantie', new Date(y, 11, 19), 16);

    // Notion tasks (Android: tasks).
    const iso = (d, h) => offsetIso(at(d, h));
    const task = (n, title, db, { ps = null, pe = null, dl = null, status = 'Te doen', color = 'gray' } = {}) => {
      const id = taskId(n);
      return { object: 'page', id, url: `https://www.notion.so/${id}`, parent: { type: 'database_id', database_id: db }, created_time: new Date().toISOString(), last_edited_time: new Date().toISOString(), archived: false, properties: { Naam: v.title(title), Status: v.status(status, color), Planning: v.date(ps, pe), Deadline: v.date(dl), Toegewezen: v.people(n % 2 === 0 ? [WIM] : []) } };
    };
    const pages = [
      // In the time slot e2: a task in a slot has the slot's times (else Planner corrects them at start).
      task(1, 'Offerte uitwerken', DB1, { ps: iso(t, 10), pe: iso(t, 12), dl: ymd(addDays(t, 2)) }),
      task(2, 'Mail beantwoorden', DB1, { ps: iso(t, 10), pe: iso(t, 12) }),
      task(3, 'Presentatie voorbereiden voor de stuurgroep van volgende week', DB1, { dl: ymd(addDays(t, -1)) }),
      task(4, 'Facturen nakijken', DB3, { dl: ymd(t) }),
      task(5, 'Belastingaangifte', DB3, { dl: ymd(addDays(t, 5)), status: 'Bezig', color: 'blue' }),
      task(9, 'Archief opruimen', DB3),
      task(10, 'Backup controleren', DB3, { ps: iso(addDays(t, 2), 15), pe: iso(addDays(t, 2), 16) }),
      // Done ones, for the summary on top of Taken ("Overzicht bovenaan").
      task(11, 'Offerte Vandenberghe versturen', DB1, { dl: ymd(t), status: 'Klaar', color: 'green' }),
      task(12, 'Btw-aangifte', DB3, { dl: ymd(addDays(t, -9)), status: 'Klaar', color: 'green' }),
      task(13, 'Kast opruimen', DB3, { status: 'Klaar', color: 'green' }),
    ];
    for (const p of pages) db.pages[p.id] = p;
    // Time entries (Android: entries + recent).
    const entry = (id, title, start, end, { task: tk = null, fase = null, bill = false, note = '', running = false } = {}) => ({
      object: 'page', id, url: TIME_URL, parent: { type: 'database_id', database_id: TDB }, created_time: start.toISOString(), last_edited_time: new Date().toISOString(), archived: false,
      properties: { Omschrijving: v.title(title), Datum: v.date(offsetIso(start), end ? offsetIso(end) : null), Status: v.status(running ? 'Loopt' : 'Klaar', running ? 'blue' : 'green'), Taak: v.rel(tk ? [tk] : []), Fase: v.select(fase), Factureerbaar: v.check(bill), Notitie: v.text(note) },
    });
    const now = new Date();
    const running = new Date(now.getTime() - 42 * 60000);
    for (const e of [
      entry('te100000000000000000000000000001', 'Offerte uitwerken', at(t, 8), at(t, 9), { task: taskId(1), fase: 'Ontwerp', bill: true }),
      entry('te200000000000000000000000000002', 'Mails', at(addDays(t, -1), 9), at(addDays(t, -1), 11, 30), { fase: 'Bouw' }),
      entry('te300000000000000000000000000003', 'Offerte uitwerken', running, null, { task: taskId(1), bill: true, running: true }),
      entry('te400000000000000000000000000004', 'Klantgesprek Vandenberghe', at(addDays(t, -1), 14), at(addDays(t, -1), 15, 30), { fase: 'Oplevering', bill: true, note: 'Onderhoudscontract besproken' }),
      entry('te500000000000000000000000000005', 'Teamoverleg sprint 14', at(addDays(t, -2), 9), at(addDays(t, -2), 10), { fase: 'Bouw' }),
      entry('te600000000000000000000000000006', 'Facturen controleren', at(addDays(t, -5), 10), at(addDays(t, -5), 11, 15), { fase: 'Oplevering' }),
    ]) db.pages[e.id] = e;
    // ClickUp tasks.
    const cu = (n, name, due = null, status = 'to do', type = 'open', color = '#87909e') => ({ id: `abc${n}`, name, url: `https://app.clickup.com/t/abc${n}`, status: { status, color, type }, due_date: due ? String(at(due, 4).getTime()) : null, list: { id: 'l1', name: 'Sprint' }, assignees: [{ id: 1, username: 'Wim' }], tags: [], priority: null, date_updated: String(Date.now()) });
    const closed = { ...cu(14, 'Logo aanleveren', addDays(t, -1), 'complete', 'closed', '#6bc950'), date_done: String(at(t, 9).getTime()) };
    for (const c of [cu(6, 'Homepage ontwerp', addDays(t, 1)), cu(7, 'Contactformulier testen'), cu(8, 'SEO-check'), closed]) db.cuTasks[c.id] = c;
    // Routines and the last days of their log.
    const routine = (n, name, icon, props) => {
      const id = `rt${n}`.padEnd(32, '0');
      db.pages[id] = { object: 'page', id, url: `https://www.notion.so/${id}`, parent: { type: 'database_id', database_id: RDB }, created_time: new Date().toISOString(), last_edited_time: new Date().toISOString(), archived: false, properties: { Naam: v.title(name), Icoon: v.text(icon), Tijden: v.text(props.times || ''), Herhalen: v.select(props.repeat || 'Elke dag'), Dagen: { type: 'multi_select', multi_select: (props.days || []).map((d) => ({ id: d, name: d, color: 'default' })) }, 'Om de': { type: 'number', number: null }, Vanaf: v.date(null), Aantal: { type: 'number', number: props.count ?? null }, Periode: v.select(props.period || null), 'Altijd inplannen': v.check(false), Herinneren: v.check(true), 'Blijven herinneren': v.check(!!props.keep), Gepauzeerd: v.check(!!props.paused), Categorie: v.select(props.category || null), Voorraad: { type: 'number', number: props.stock ?? null }, Eenheid: v.text(props.unit || ''), 'Per keer': { type: 'number', number: props.per ?? null }, Verpakking: { type: 'number', number: props.pack ?? null }, 'Waarschuwen bij': { type: 'number', number: null }, 'Waarschuwen dagen': { type: 'number', number: props.warnDays ?? null } } };
      return id;
    };
    const med = routine(1, 'Medicatie', 'pill', { times: '08:00, 20:00', keep: true, category: 'Gezondheid', stock: 10, unit: 'pil(len)', per: 1, pack: 28, warnDays: 7 });
    const vit = routine(2, 'Vitamine D', 'drop', { times: '08:00', category: 'Gezondheid' });
    const plant = routine(3, 'Planten water geven', 'plant', { times: '18:00', repeat: 'Bepaalde dagen', days: ['Wo', 'Za'], category: 'Huis' });
    const water = routine(4, 'Glas water', 'food', { repeat: 'X keer per periode', count: 6, period: 'Dag' });
    const sport = routine(5, 'Sporten', 'fitness', { repeat: 'X keer per periode', count: 3, period: 'Week' });
    routine(6, 'Back-up controleren', 'save', { times: '09:00', paused: true });
    let logN = 0;
    const log = (r, day, time, state = 'Gedaan', count = 1) => {
      const id = `lg${String(++logN).padStart(4, '0')}`.padEnd(32, '0');
      // Ticked off a little before or after its time (the history shows "Gedaan om 07:32").
      const ticked = time ? new Date(at(day, Number(time.slice(0, 2)), Number(time.slice(3))).getTime() + (((logN * 17) % 50) - 30) * 60000) : new Date();
      db.pages[id] = { object: 'page', id, url: `https://www.notion.so/${id}`, parent: { type: 'database_id', database_id: LDB }, created_time: ticked.toISOString(), last_edited_time: new Date().toISOString(), archived: false, properties: { Naam: v.title(''), Routine: v.rel([r]), Moment: v.date(time ? offsetIso(at(day, Number(time.slice(0, 2)), Number(time.slice(3)))) : ymd(day)), Status: v.select(state), Aantal: { type: 'number', number: count } } };
    };
    for (let i = 1; i <= 20; i++) {
      const d = addDays(t, -i);
      log(med, d, '08:00');
      if (i !== 4) log(med, d, '20:00');
      if (i % 6 !== 0) log(vit, d, '08:00');
      log(water, d, null, 'Gedaan', 4 + (i % 3));
      if (i % 2 === 0) log(sport, d, null);
    }
    log(med, t, '08:00');
    log(water, t, null, 'Gedaan', 2);
    // Planned on the calendar (Ingepland): today at a time, tomorrow at a time and a whole day.
    log(sport, t, '18:30', 'Ingepland');
    log(sport, addDays(t, 1), '07:00', 'Ingepland');
    log(plant, addDays(t, 2), null, 'Ingepland');
    return db;
  }

  let db;
  try {
    db = JSON.parse(localStorage.getItem(KEY) || 'null');
  } catch {
    db = null;
  }
  if (!db) {
    db = seed();
    localStorage.setItem('planner.onboarding', JSON.stringify({ done: true }));
  }
  const save = () => localStorage.setItem(KEY, JSON.stringify(db));
  save();

  const ok = (data) => ({ status: 200, data: clone(data) });
  const notFound = (message = 'Not found') => ({ status: 404, data: { error: { code: 404, message }, message } });
  const decode = (s) => decodeURIComponent(s);

  // ---- Google Calendar ----
  function google(req) {
    const method = (req.method || 'GET').toUpperCase();
    const path = req.path.replace(/^\/+/, '');
    const q = req.query || {};
    if (path === 'users/me/calendarList' && method === 'GET') return ok({ kind: 'calendar#calendarList', items: db.calendars });
    let m = path.match(/^users\/me\/calendarList\/([^/]+)$/);
    if (m) {
      const c = db.calendars.find((x) => x.id === decode(m[1]));
      if (!c) return notFound();
      if (method === 'PATCH') Object.assign(c, req.body || {});
      save();
      return ok(c);
    }
    if (path === 'users/me/settings' || path.startsWith('users/me/settings/')) return ok({ items: [{ id: 'timezone', value: zone }], value: zone });
    if (path === 'colors') return ok({ calendar: {}, event: {} });
    m = path.match(/^calendars\/([^/]+)\/events(?:\/([^/]+))?(?:\/(move|instances))?$/);
    if (!m) return notFound();
    const calId = decode(m[1]);
    const list = db.events[calId];
    if (!list) return notFound('Calendar not found');
    const id = m[2] ? decode(m[2]) : null;
    if (!id) {
      if (method === 'POST') {
        const body = req.body || {};
        const item = { kind: 'calendar#event', etag: '"1"', status: 'confirmed', htmlLink: 'https://calendar.google.com/', eventType: 'default', created: new Date().toISOString(), updated: new Date().toISOString(), creator: { email: ME, self: true }, organizer: { email: calId, self: calId === ME }, ...clone(body), id: newId('ev') };
        if (body.conferenceData) item.hangoutLink = 'https://meet.google.com/new-demo-call';
        list.push(item);
        save();
        return ok(item);
      }
      const min = q.timeMin ? Date.parse(q.timeMin) : -Infinity;
      const max = q.timeMax ? Date.parse(q.timeMax) : Infinity;
      const text = (q.q || '').toLowerCase();
      const start = (e) => (e.start.date ? new Date(`${e.start.date}T00:00`) : new Date(e.start.dateTime)).getTime();
      const end = (e) => (e.end.date ? new Date(`${e.end.date}T00:00`) : new Date(e.end.dateTime)).getTime();
      const types = q.eventTypes ? [].concat(q.eventTypes) : null;
      const items = list.filter((e) => e.status !== 'cancelled' && end(e) > min && start(e) < max && (!types || types.includes(e.eventType || 'default')) && (!text || `${e.summary || ''} ${e.description || ''}`.toLowerCase().includes(text)));
      items.sort((a, b) => start(a) - start(b));
      return ok({ kind: 'calendar#events', timeZone: zone, items });
    }
    const i = list.findIndex((e) => e.id === id);
    if (m[3] === 'instances') return ok({ items: [] });
    if (i < 0) return notFound();
    if (m[3] === 'move') {
      const dest = db.events[q.destination];
      if (!dest) return notFound('Calendar not found');
      const [item] = list.splice(i, 1);
      item.organizer = { email: q.destination, self: q.destination === ME };
      dest.push(item);
      save();
      return ok(item);
    }
    if (method === 'DELETE') {
      list.splice(i, 1);
      save();
      return { status: 204, data: null };
    }
    if (method === 'PATCH' || method === 'PUT') {
      const item = method === 'PUT' ? { ...clone(req.body || {}), id } : Object.assign(list[i], clone(req.body || {}));
      item.updated = new Date().toISOString();
      item.etag = `"${Date.now()}"`;
      list[i] = { ...list[i], ...item };
      save();
      return ok(list[i]);
    }
    return ok(list[i]);
  }

  // ---- Notion ----
  const plain = (r) => (r || []).map((x) => x.plain_text ?? x.text?.content ?? '').join('');
  function readValue(schemaProp, value) {
    if (!schemaProp) return value;
    const type = schemaProp.type;
    const optionColor = (name) => ((schemaProp[type]?.options || []).find((o) => o.name === name) || {}).color || 'default';
    switch (type) {
      case 'title': return v.title(plain(value.title));
      case 'rich_text': return v.text(plain(value.rich_text));
      case 'date': return v.date(value.date?.start || null, value.date?.end || null);
      case 'status': return v.status(value.status?.name || null, optionColor(value.status?.name));
      case 'select': return v.select(value.select?.name || null, optionColor(value.select?.name));
      case 'checkbox': return v.check(value.checkbox);
      case 'relation': return v.rel((value.relation || []).map((r) => r.id));
      case 'people': return v.people((value.people || []).map((p) => (p.id === WIM.id ? WIM : { object: 'user', id: p.id })));
      case 'number': return { type: 'number', number: value.number ?? null };
      case 'url': return { type: 'url', url: value.url ?? null };
      case 'multi_select': return { type: 'multi_select', multi_select: (value.multi_select || []).map((o) => ({ id: o.name, name: o.name, color: optionColor(o.name) })) };
      default: return { type, ...value };
    }
  }
  function writeProps(page, props) {
    const schema = db.dbs[page.parent.database_id];
    for (const [name, value] of Object.entries(props || {})) {
      const sp = schema?.properties[name];
      page.properties[name] = readValue(sp, value);
    }
    page.last_edited_time = new Date().toISOString();
  }
  function matches(page, f) {
    if (!f) return true;
    if (f.and) return f.and.every((x) => matches(page, x));
    if (f.or) return f.or.some((x) => matches(page, x));
    if (f.timestamp) {
      const c = f[f.timestamp] || {};
      const t = Date.parse(page[f.timestamp]);
      if (c.on_or_after) return t >= Date.parse(c.on_or_after);
      if (c.on_or_before) return t <= Date.parse(c.on_or_before);
      return true;
    }
    const prop = page.properties[f.property];
    if (!prop) return true;
    if (f.status || f.select) {
      const c = f.status || f.select;
      const name = (prop.status || prop.select || {}).name || null;
      if ('equals' in c) return name === c.equals;
      if ('does_not_equal' in c) return name !== c.does_not_equal;
      if (c.is_empty) return !name;
      if (c.is_not_empty) return !!name;
      return true;
    }
    if (f.date) {
      const s = prop.date?.start ? Date.parse(prop.date.start) : null;
      const c = f.date;
      if (c.is_empty) return s == null;
      if (c.is_not_empty) return s != null;
      if (s == null) return false;
      if (c.on_or_after) return s >= Date.parse(c.on_or_after) || (prop.date.end && Date.parse(prop.date.end) >= Date.parse(c.on_or_after));
      if (c.after) return s > Date.parse(c.after);
      if (c.on_or_before) return s <= Date.parse(c.on_or_before) + 86400000;
      if (c.before) return s < Date.parse(c.before);
      return true;
    }
    if (f.people) return !f.people.contains || (prop.people || []).some((p) => p.id === f.people.contains);
    if (f.relation) return !f.relation.contains || (prop.relation || []).some((r) => r.id.replace(/-/g, '') === String(f.relation.contains).replace(/-/g, ''));
    if (f.checkbox) return 'equals' in f.checkbox ? prop.checkbox === f.checkbox.equals : true;
    return true;
  }
  const norm = (id) => String(id).replace(/-/g, '');
  function notion(req) {
    const method = (req.method || 'GET').toUpperCase();
    const path = req.path.replace(/^\/+/, '');
    const body = req.body || {};
    if (path === 'users/me') return ok({ object: 'user', id: 'bot', type: 'bot', name: 'Planner', bot: { owner: { type: 'user', user: WIM }, workspace_name: 'Demo' } });
    if (path === 'users') return ok({ object: 'list', results: [WIM], has_more: false, next_cursor: null });
    if (path === 'search') {
      const text = (body.query || '').toLowerCase();
      // Pages to hold new databases: one page "Thuis" (Instellingen › Routines).
      if (body.filter && body.filter.value === 'page') return ok({ object: 'list', results: [{ object: 'page', id: 'home0000000000000000000000000001', parent: { type: 'workspace' }, archived: false, properties: { title: v.title('Thuis') } }].filter((pg) => 'thuis'.includes(text)), has_more: false, next_cursor: null });
      const results = Object.values(db.dbs).filter((d) => plain(d.title).toLowerCase().includes(text));
      return ok({ object: 'list', results, has_more: false, next_cursor: null });
    }
    if (path === 'views') return ok({ object: 'list', results: [], has_more: false });
    let m = path.match(/^databases\/([^/]+)(\/query)?$/);
    if (m) {
      const schema = Object.values(db.dbs).find((d) => norm(d.id) === norm(m[1]));
      if (!schema) return notFound('Could not find database');
      if (!m[2] && method === 'PATCH') {
        // A new column (the routines' optional "Health Connect").
        for (const [name, conf] of Object.entries(body.properties || {})) {
          const type = Object.keys(conf)[0];
          schema.properties[name] = { id: name, type, [type]: conf[type] };
        }
        save();
      }
      if (!m[2]) return ok(schema);
      const results = Object.values(db.pages).filter((p) => !p.archived && norm(p.parent.database_id) === norm(schema.id) && matches(p, body.filter));
      const sorts = body.sorts || [];
      if (sorts.length) {
        const s = sorts[0];
        const key = (p) => (s.timestamp ? p[s.timestamp] : p.properties[s.property]?.date?.start || '');
        results.sort((a, b) => (key(a) < key(b) ? -1 : key(a) > key(b) ? 1 : 0) * (s.direction === 'descending' ? -1 : 1));
      }
      const size = body.page_size || 100;
      return ok({ object: 'list', results: results.slice(0, size), has_more: false, next_cursor: null });
    }
    if (path === 'databases' && method === 'POST') {
      const id = newId('db').padEnd(32, '0').slice(0, 32);
      const properties = {};
      for (const [name, conf] of Object.entries(body.properties || {})) {
        const type = Object.keys(conf)[0];
        properties[name] = { id: name, type, [type]: conf[type] };
      }
      db.dbs[id] = { object: 'database', id, url: `https://www.notion.so/${id}`, title: body.title || [], properties };
      save();
      return ok(db.dbs[id]);
    }
    if (path === 'pages' && method === 'POST') {
      const dbId = Object.keys(db.dbs).find((k) => norm(k) === norm(body.parent?.database_id || '')) || body.parent?.database_id;
      if (!db.dbs[dbId]) return notFound('Could not find database');
      const id = newId('pg').padEnd(32, '0').slice(0, 32);
      const page = { object: 'page', id, url: `https://www.notion.so/${id}`, parent: { type: 'database_id', database_id: dbId }, created_time: new Date().toISOString(), last_edited_time: new Date().toISOString(), archived: false, properties: {} };
      for (const [name, sp] of Object.entries(db.dbs[dbId].properties)) page.properties[name] = readValue(sp, { [sp.type]: sp.type === 'checkbox' ? false : sp.type === 'title' || sp.type === 'rich_text' || sp.type === 'relation' || sp.type === 'people' ? [] : null });
      writeProps(page, body.properties);
      db.pages[id] = page;
      save();
      return ok(page);
    }
    m = path.match(/^pages\/([^/]+)(?:\/properties\/([^/]+))?$/);
    if (m) {
      const page = Object.values(db.pages).find((p) => norm(p.id) === norm(m[1]));
      if (!page) return notFound('Could not find page');
      if (method === 'PATCH') {
        writeProps(page, body.properties);
        if ('archived' in body) page.archived = !!body.archived;
        if ('in_trash' in body) page.archived = !!body.in_trash;
        save();
      }
      return ok(page);
    }
    if (path.startsWith('blocks/')) return ok({ object: 'list', results: [], has_more: false, next_cursor: null });
    return notFound();
  }

  // ---- ClickUp ----
  function clickup(req) {
    const method = (req.method || 'GET').toUpperCase();
    const path = req.path.replace(/^\/+/, '');
    if (path === 'user') return ok({ user: { id: 1, username: 'Wim', email: ME, timezone: zone } });
    if (path === 'team') return ok({ teams: [{ id: 't1', name: 'Demo team', members: [{ user: { id: 1, username: 'Wim' } }] }] });
    if (/^team\/[^/]+\/space$/.test(path)) return ok({ spaces: [{ id: 's1', name: 'Website' }] });
    if (/^space\/[^/]+\/folder$/.test(path)) return ok({ folders: [] });
    if (/^(space|folder)\/[^/]+\/list$/.test(path)) return ok({ lists: [{ id: 'l1', name: 'Sprint' }] });
    if (path === 'list/l1') return ok({ id: 'l1', name: 'Sprint', statuses: [{ status: 'to do', color: '#87909e', type: 'open' }, { status: 'in progress', color: '#5f55ee', type: 'custom' }, { status: 'complete', color: '#008844', type: 'closed' }] });
    if (/^(list|team)\/[^/]+\/task$/.test(path)) {
      const q = req.query || {};
      if (Number(q.page || 0) > 0) return ok({ tasks: [], last_page: true });
      const closed = q.include_closed === true || q.include_closed === 'true';
      if (method === 'POST') {
        const b = req.body || {};
        const t = { id: newId('cu'), name: b.name || '', url: 'https://app.clickup.com/', status: { status: 'to do', color: '#87909e', type: 'open' }, due_date: b.due_date ? String(b.due_date) : null, list: { id: 'l1', name: 'Sprint' }, assignees: [], tags: [], priority: null };
        db.cuTasks[t.id] = t;
        save();
        return ok(t);
      }
      return ok({ tasks: Object.values(db.cuTasks).filter((t) => closed || t.status.type !== 'closed'), last_page: true });
    }
    const m = path.match(/^task\/([^/]+)$/);
    if (m) {
      const t = db.cuTasks[m[1]];
      if (!t) return notFound();
      if (method === 'PUT') {
        const b = req.body || {};
        if (b.name) t.name = b.name;
        if ('due_date' in b) t.due_date = b.due_date == null ? null : String(b.due_date);
        if (b.status) {
          const s = { 'to do': ['#87909e', 'open'], 'in progress': ['#5f55ee', 'custom'], complete: ['#008844', 'closed'] }[b.status] || ['#87909e', 'open'];
          t.status = { status: b.status, color: s[0], type: s[1] };
        }
        save();
      }
      if (method === 'DELETE') {
        delete db.cuTasks[m[1]];
        save();
        return { status: 204, data: null };
      }
      return ok(t);
    }
    return notFound();
  }

  // ---- The Planner server (synced documents) and the rest ----
  function sync(req) {
    const name = req.path.replace(/^\/+/, '');
    const method = (req.method || 'GET').toUpperCase();
    if (method === 'GET') return db.docs[name] ? ok(db.docs[name]) : notFound();
    const at = Math.max(Date.now(), (db.docs[name]?.updatedAt || 0) + 1);
    db.docs[name] = { updatedAt: at, data: clone(req.body?.data ?? {}) };
    save();
    return ok({ updatedAt: at });
  }
  function other(service, req) {
    const path = (req.path || '').replace(/^\/+/, '');
    if (service === 'gtasks') return ok({ items: [] });
    if (service === 'contacts') return ok({ connections: [], otherContacts: [], people: [], responses: [], totalItems: 0 });
    if (service === 'places') return ok({ suggestions: [] });
    if (service === 'push') return ok({});
    if (service === 'calsync') return path === 'settings' || !path ? ok({ connected: false, links: [] }) : ok({});
    if (service === 'gtasktimes') return ok({ connected: false, tasks: {} });
    if (service === 'toggl') return ok([]);
    return notFound();
  }

  const delay = (ms) => new Promise((done) => setTimeout(done, ms));
  async function request(service, req) {
    await delay(120 + Math.random() * 200);
    try {
      if (service === 'google') return google(req);
      if (service === 'notion') return notion(req);
      if (service === 'clickup') return clickup(req);
      if (service === 'sync') return sync(req);
      return other(service, req);
    } catch (e) {
      return { status: 500, data: { error: String(e && e.message) } };
    }
  }

  const listeners = new Set();
  const account = (name) => ({ connected: true, workspaceName: name });
  const accounts = async () => ({
    google: { connected: true, email: ME, name: 'Wim' },
    notion: account('Demo'),
    clickup: account('Demo team'),
    toggl: { connected: false },
    list: { google: [{ acct: 'main', name: ME, main: true }], notion: [{ acct: '0', name: 'Demo' }], clickup: [{ acct: '0', name: 'Demo team' }], toggl: [] },
  });
  const noop = () => () => {};
  let mini = false;
  let onTop = false;
  const miniListeners = new Set();
  window.plannerAPI = {
    accounts,
    syncAccounts: accounts,
    signIn: async () => ({ acct: '0', name: 'Demo' }),
    pickDriveFiles: async () => [{ fileUrl: 'https://drive.google.com/file/d/demo-file-0001/view', title: 'Project plan.pdf', mimeType: 'application/pdf' }],
    connectKey: async () => {
      throw new Error('KEY_REFUSED');
    },
    cancelSignIn: async () => {},
    signOut: async () => {
      listeners.forEach((cb) => cb({ reason: 'signOut' }));
    },
    request,
    openExternal: async (url) => console.log(`[demo] open ${url}`),
    setTheme: () => {},
    setLocale: () => {},
    onAuthChanged: (cb) => (listeners.add(cb), () => listeners.delete(cb)),
    onFocus: noop,
    onAway: noop,
    onAccentColorChanged: noop,
    setTimerState: () => {},
    notify: (n) => console.log(`[demo] notification: ${n.title} ${n.body || ''}`),
    onNotificationClick: noop,
    onTrayAction: noop,
    launchAction: async () => null,
    getAutostart: async () => false,
    setAutostart: () => {},
    updateReady: async () => null,
    onUpdateReady: noop,
    installUpdate: async () => false,
    getMini: async () => mini,
    setMini: async (value) => {
      mini = !!value;
      miniListeners.forEach((cb) => cb(mini));
      return mini;
    },
    onMiniChanged: (cb) => (miniListeners.add(cb), () => miniListeners.delete(cb)),
    takeCalendarOpen: async () => [],
    onCalendarPending: noop,
    getAlwaysOnTop: async () => onTop,
    setAlwaysOnTop: async (value) => (onTop = !!value),
  };
})();
