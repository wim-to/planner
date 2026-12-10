import test from 'node:test';
import assert from 'node:assert/strict';
import {
  canLinkNote,
  detectNotesConfig,
  noteBody,
  noteDate,
  noteFields,
  noteGuests,
  noteOf,
  noteProperties,
  notesOfProject,
  notesQuery,
  noteUrl,
  normalizeNotes,
  peopleForGuests,
  rankNotes,
} from './meetingNotes.js';
import { offsetISO } from './dates.js';

const schema = {
  titleProp: 'Naam',
  props: [
    { name: 'Naam', type: 'title' },
    { name: 'Aangemaakt', type: 'created_time' },
    { name: 'Deadline', type: 'date' },
    { name: 'Datum', type: 'date' },
    { name: 'Eigenaar', type: 'people' },
    { name: 'Deelnemers', type: 'people' },
  ],
};

test('noteOf reads the linked note from the event; an empty id is none', () => {
  assert.deepEqual(noteOf({ extendedProperties: { private: { plannerNote: 'abc', plannerNoteTitle: 'Overleg' } } }), { noteId: 'abc', noteTitle: 'Overleg' });
  assert.deepEqual(noteOf({ extendedProperties: { private: { plannerNote: '', plannerNoteTitle: 'x' } } }), { noteId: null, noteTitle: null });
  assert.deepEqual(noteOf({}), { noteId: null, noteTitle: null });
});

test('noteFields links and unlinks on your own copy only', () => {
  assert.deepEqual(noteFields({ id: 'p1', title: 'Overleg' }), { extendedProperties: { private: { plannerNote: 'p1', plannerNoteTitle: 'Overleg' } } });
  assert.deepEqual(noteFields(null), { extendedProperties: { private: { plannerNote: '', plannerNoteTitle: '' } } });
});

test('detectNotesConfig takes the date named like one and a people field named attendees', () => {
  assert.deepEqual(detectNotesConfig(schema), { title: 'Naam', date: 'Datum', people: 'Deelnemers' });
  assert.deepEqual(detectNotesConfig({ titleProp: 'Name', props: [{ name: 'Wanneer?', type: 'date' }, { name: 'Owner', type: 'people' }] }), { title: 'Name', date: 'Wanneer?', people: null });
  assert.deepEqual(detectNotesConfig({ titleProp: 'Name', props: [] }), { title: 'Name', date: null, people: null });
});

test('normalizeNotes keeps a valid database and drops the rest', () => {
  assert.equal(normalizeNotes(null), null);
  assert.equal(normalizeNotes({ db: '' }), null);
  assert.deepEqual(normalizeNotes({ db: 'd', dbTitle: 'Verslagen', title: 'Naam', date: '', people: 'Deelnemers', acct: '1' }), { db: 'd', dbTitle: 'Verslagen', title: 'Naam', date: null, people: 'Deelnemers', acct: '1' });
});

test('only an event of a project with a notes database in a writable calendar links a note', () => {
  const notes = { db: 'd' };
  assert.equal(canLinkNote({ writable: true, isSlot: false, status: null, notes }), true);
  assert.equal(canLinkNote({ writable: false, isSlot: false, status: null, notes }), false);
  assert.equal(canLinkNote({ writable: true, isSlot: true, status: null, notes }), false);
  assert.equal(canLinkNote({ writable: true, isSlot: false, status: 'away', notes }), false);
  assert.equal(canLinkNote({ writable: true, isSlot: false, status: null, notes: null }), false);
  assert.deepEqual(notesOfProject([{ id: 'a', notes }, { id: 'b' }], 'a'), notes);
  assert.equal(notesOfProject([{ id: 'b' }], 'b'), null);
  assert.equal(notesOfProject([{ id: 'a', notes }], null), null);
});

const ev = {
  title: 'Weekoverleg',
  start: new Date(2026, 11, 10, 9, 30),
  end: new Date(2026, 11, 10, 10, 30),
  allDay: false,
  htmlLink: 'https://www.google.com/calendar/event?eid=x',
  attendees: [
    { email: 'Me@Example.com', self: true },
    { email: 'ann@example.com', displayName: 'Ann' },
    { email: 'room@resource.calendar.google.com', resource: true },
    { email: 'ANN@example.com' },
  ],
};

test('a new note gets the title, the date with times and the guests that are Notion people', () => {
  const guests = noteGuests(ev);
  assert.deepEqual(guests, [{ name: 'Me@Example.com', email: 'me@example.com' }, { name: 'Ann', email: 'ann@example.com' }]);
  const ids = peopleForGuests(guests, [{ id: 'u1', email: 'ANN@example.com' }, { id: 'u2', email: 'bob@example.com' }, { id: 'u3' }]);
  assert.deepEqual(ids, ['u1']);
  const props = noteProperties({ title: 'Naam', date: 'Datum', people: 'Deelnemers' }, ev, ids);
  assert.deepEqual(props, {
    Naam: { title: [{ text: { content: 'Weekoverleg' } }] },
    Datum: { date: { start: offsetISO(ev.start), end: offsetISO(ev.end) } },
    Deelnemers: { people: [{ id: 'u1' }] },
  });
  // Without a date or attendees field (or nobody to fill in), only the title.
  assert.deepEqual(Object.keys(noteProperties({ title: 'Name', date: null, people: 'P' }, { ...ev, title: '' }, [], 'Zonder titel')), ['Name']);
  assert.equal(noteProperties({ title: 'Name' }, { ...ev, title: '' }, [], 'Zonder titel').Name.title[0].text.content, 'Zonder titel');
});

test('an all-day note has dates only, an end only when it spans days', () => {
  assert.deepEqual(noteDate({ allDay: true, start: new Date(2026, 11, 10), end: new Date(2026, 11, 11) }), { start: '2026-12-10' });
  assert.deepEqual(noteDate({ allDay: true, start: new Date(2026, 11, 10), end: new Date(2026, 11, 13) }), { start: '2026-12-10', end: '2026-12-12' });
});

test('the body links the event and lists the guests', () => {
  const body = noteBody(ev, { event: 'Afspraak in Google Agenda', guests: 'Deelnemers' });
  assert.equal(body.length, 4);
  assert.equal(body[0].paragraph.rich_text[0].text.link.url, ev.htmlLink);
  assert.equal(body[1].heading_3.rich_text[0].text.content, 'Deelnemers');
  assert.equal(body[3].bulleted_list_item.rich_text[0].text.content, 'Ann');
  assert.deepEqual(noteBody({ ...ev, htmlLink: 'javascript:x', attendees: [] }, { event: 'e', guests: 'g' }), []);
});

test('the notes to link: that day first, then the nearest days, undated last', () => {
  const cfg = { title: 'Naam', date: 'Datum' };
  const page = (id, title, date, extra = {}) => ({ id, properties: { Naam: { type: 'title', title: [{ plain_text: title }] }, Datum: { type: 'date', date: date ? { start: date } : null } }, ...extra });
  const list = rankNotes(
    [page('a', 'Vorige week', '2026-12-03'), page('b', 'Geen datum', null), page('c', 'Vandaag B', '2026-12-10T14:00:00+01:00'), page('d', 'Vandaag A', '2026-12-10'), page('e', 'Morgen', '2026-12-11'), page('f', 'Weg', '2026-12-10', { archived: true })],
    cfg,
    new Date(2026, 11, 10, 9),
  );
  assert.deepEqual(list.map((n) => n.id), ['d', 'c', 'e', 'a', 'b']);
  assert.equal(list[0].title, 'Vandaag A');
});

test('the notes query sorts by the date field, else by when the note was made', () => {
  assert.deepEqual(notesQuery({ date: 'Datum' }).sorts, [{ property: 'Datum', direction: 'descending' }]);
  assert.deepEqual(notesQuery({ date: null }).sorts, [{ timestamp: 'created_time', direction: 'descending' }]);
  assert.equal(noteUrl('12-34'), 'https://www.notion.so/1234');
});
