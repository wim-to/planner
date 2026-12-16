import { test } from 'node:test';
import assert from 'node:assert/strict';
import { NOTION_STATUS_VERSION, createNotion } from './notion.js';

test('a database with a Status column is made with the newer version, its columns on its first data source', async () => {
  const seen = [];
  const request = async (service, req) => {
    seen.push({ service, ...req });
    return { status: 200, data: { id: 'db1', title: [{ plain_text: 'Taken' }] } };
  };
  const props = { Naam: { title: {} }, Status: { status: {} } };
  const db = await createNotion(request, { cache: new Map() }).createStatusDatabase('page1', 'Taken', props);
  assert.deepEqual(db, { id: 'db1', title: 'Taken' });
  assert.equal(seen[0].notionVersion, NOTION_STATUS_VERSION);
  assert.equal(seen[0].path, 'databases');
  assert.deepEqual(seen[0].body.initial_data_source, { properties: props });
  assert.equal('properties' in seen[0].body, false);
});
