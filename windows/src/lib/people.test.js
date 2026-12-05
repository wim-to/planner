import test from 'node:test';
import assert from 'node:assert/strict';
import { PERSON_PREFIX, knownPeople, pagePeople, peopleOptions, peopleText, personFacetText, personName, usersMap } from './people.js';

const props = {
  Wie: { type: 'people', people: [{ id: 'u1', name: 'Wim' }, { id: 'u2' }] },
  Ook: { type: 'people', people: [{ id: 'u3', name: 'An' }] },
  Naam: { type: 'title', title: [] },
};

test('the names a page carries, and a users list as a map', () => {
  assert.deepEqual(pagePeople(props), { u1: 'Wim', u3: 'An' });
  assert.deepEqual(pagePeople(null), {});
  assert.deepEqual(usersMap([{ id: 'u2', name: 'Bo' }, { id: 'u4', name: '' }, null]), { u2: 'Bo' });
  assert.deepEqual(knownPeople({ u1: 'Wim V', u2: 'Bo' }, [{ u1: 'Wim' }]), { u1: 'Wim', u2: 'Bo' });
});

test('a person never shows as an id: own name, known name, else unknown', () => {
  assert.equal(personName('u1', {}, 'Onbekend', 'Wim'), 'Wim');
  assert.equal(personName('u2', { u2: 'Bo' }, 'Onbekend'), 'Bo');
  assert.equal(personName('u9', { u2: 'Bo' }, 'Onbekend'), 'Onbekend');
  assert.equal(peopleText(props.Wie, {}, 'Onbekend'), 'Wim, Onbekend');
  assert.equal(peopleText(props.Wie, { u2: 'Bo' }, 'Onbekend'), 'Wim, Bo');
  assert.equal(peopleText({ type: 'people', people: [] }, {}, 'Onbekend'), '');
});

test('the picker offers the users, the people known only from pages and the current value', () => {
  const users = [{ id: 'u1', name: 'Wim' }, { id: 'u2', name: '' }];
  assert.deepEqual(peopleOptions(users, { u2: 'Bo', u5: 'Zoë', u3: 'An' }, 'u9', 'Onbekend'), [
    { id: 'u1', name: 'Wim' },
    { id: 'u2', name: 'Bo' },
    { id: 'u3', name: 'An' },
    { id: 'u5', name: 'Zoë' },
    { id: 'u9', name: 'Onbekend' },
  ]);
  assert.deepEqual(peopleOptions([], {}, 'u1', 'Onbekend'), [{ id: 'u1', name: 'Onbekend' }]);
  assert.deepEqual(peopleOptions([{ id: 'u1', name: 'Wim' }], {}, 'u1', 'Onbekend'), [{ id: 'u1', name: 'Wim' }]);
});

test('a people filter value shows its name', () => {
  assert.equal(personFacetText('Wim', {}, 'Onbekend'), 'Wim');
  assert.equal(personFacetText(`${PERSON_PREFIX}u2`, { u2: 'Bo' }, 'Onbekend'), 'Bo');
  assert.equal(personFacetText(`${PERSON_PREFIX}u9`, {}, 'Onbekend'), 'Onbekend');
});
