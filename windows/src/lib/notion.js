// Notion client (2022-06-28): database picker, schema, paged queries, tasks, page writes.

import { call } from './google.js';
import { sentProps } from './notionText.js';
import { taskKey } from './planning.js';
import { sourceFields } from './settings.js';

const COMPLETE_RE = /^(complete|completed|done|voltooid|klaar|afgerond)$/i;
const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');

/** {id, title, url, titleProp, props: [{id, name, type, options, groups, relationDb}]} */
export function parseSchema(db) {
  const props = Object.entries(db.properties || {}).map(([name, p]) => {
    const conf = p[p.type] || {};
    return {
      id: p.id,
      name,
      type: p.type,
      options: (conf.options || []).map((o) => ({ id: o.id, name: o.name, color: o.color || 'default' })),
      groups: (conf.groups || []).map((gr) => ({ name: gr.name, optionIds: gr.option_ids || [] })),
      relationDb: p.type === 'relation' ? conf.database_id || null : null,
    };
  });
  return { id: db.id, title: plain(db.title) || 'Untitled', url: db.url || '', titleProp: (props.find((p) => p.type === 'title') || {}).name || 'Name', props };
}

/** The column names of a Notion view object, in order (hidden ones included); null without any. */
export function viewColumns(view) {
  const names = (view?.configuration?.properties || []).map((p) => p?.property_name).filter((n) => typeof n === 'string');
  return names.length ? names : null;
}

/** `schema` with its properties in the order of `names`: those first, then the ones not named, in their old order. */
export function orderByView(schema, names) {
  const rank = new Map(names.map((n, i) => [n, i]));
  const at = (p) => (rank.has(p.name) ? rank.get(p.name) : Infinity);
  return { ...schema, props: [...schema.props].sort((a, b) => (at(a) === at(b) ? 0 : at(a) < at(b) ? -1 : 1)) };
}

/** The Notion-Version that can make a database with a Status column (electron/apiRequest.cjs allows it for that call only). */
export const NOTION_STATUS_VERSION = '2026-03-11';

/** How long a database's view order is used before it is read again. */
export const VIEW_TTL_MS = 30 * 60 * 1000;
// Per database: {at, names}; shared by every account's client, as on Android.
const viewCache = new Map();

/**
 * The groups that mean "done": by name, else the last of Notion's three (To-do, In progress,
 * Complete), so a renamed group or another language still counts. Android: NotionClient.completeGroups.
 */
export function completeGroups(groups) {
  const all = groups || [];
  const named = all.filter((g) => COMPLETE_RE.test(String(g.name || '').trim()));
  return named.length || all.length < 3 ? named : all.slice(-1);
}

/** The status property (type status) and the names of its options in the "Complete" group. */
export function statusInfo(schema) {
  const status = schema.props.find((p) => p.type === 'status');
  if (!status) return null;
  const doneIds = new Set(completeGroups(status.groups).flatMap((gr) => gr.optionIds));
  return { name: status.name, options: status.options, done: status.options.filter((o) => doneIds.has(o.id)).map((o) => o.name) };
}

/** Notion refused a database with several data sources, which its API version here can't read. */
export const isMultiSource = (e) => !!e && e.service === 'notion' && (e.data?.additional_data?.error_type === 'multiple_data_sources_for_database' || /multiple data sources/i.test(e.message || ''));

export const dateProps = (schema) => schema.props.filter((p) => p.type === 'date').map((p) => p.name);

/** A Notion date property value for a planning or deadline. */
export function dateValue(ps, pe) {
  if (!ps) return { date: null };
  return { date: pe ? { start: ps, end: pe } : { start: ps } };
}

const DAY = 86400000;
const dayMs = (iso) => Date.parse(`${iso.slice(0, 10)}T00:00:00Z`);

/**
 * The date value `next` ({start}) written over the property's date `was`: the end moves along with
 * the start, as the forms show and change the start only. One that says its own end stays as it is.
 * Android: TaskProps.keepEnd.
 */
export function keepDateEnd(was, next) {
  if (!next || !next.start || 'end' in next || !was || !was.start || !was.end) return next;
  const timed = (iso) => iso.length > 10;
  if (timed(was.start) && timed(was.end) && timed(next.start)) return { ...next, end: new Date(Date.parse(next.start) + Date.parse(was.end) - Date.parse(was.start)).toISOString() };
  const end = new Date(dayMs(was.end) + Math.round((dayMs(next.start) - dayMs(was.start)) / DAY) * DAY).toISOString().slice(0, 10);
  // Notion takes a start and an end that both have a time, or neither.
  return end > next.start.slice(0, 10) ? { ...next, end: end + next.start.slice(10) } : next;
}

/** A page's title (the value of its title property). */
export function pageTitle(page) {
  const prop = Object.values((page && page.properties) || {}).find((p) => p && p.type === 'title');
  return (prop && plain(prop.title)) || '';
}

/** A simple property's display value (for the task panel). */
export function propText(prop) {
  if (!prop) return '';
  switch (prop.type) {
    case 'title':
      return plain(prop.title);
    case 'rich_text':
      return plain(prop.rich_text);
    case 'number':
      return prop.number == null ? '' : String(prop.number);
    case 'select':
      return prop.select?.name || '';
    case 'status':
      return prop.status?.name || '';
    case 'multi_select':
      return (prop.multi_select || []).map((o) => o.name).join(', ');
    case 'checkbox':
      return prop.checkbox ? '✓' : '';
    case 'url':
      return prop.url || '';
    case 'email':
      return prop.email || '';
    case 'phone_number':
      return prop.phone_number || '';
    case 'people':
      return (prop.people || []).map((u) => u.name || '').filter(Boolean).join(', ');
    case 'date':
      return prop.date?.start || '';
    default:
      return '';
  }
}

export function taskFromPage(page, { schema, fields, projectId, status }) {
  const p = page.properties || {};
  const plan = fields.planning ? p[fields.planning]?.date : null;
  const dl = fields.deadline ? p[fields.deadline]?.date : null;
  const statusProp = status ? p[status.name]?.status : null;
  return {
    key: taskKey('notion', page.id),
    src: 'notion',
    id: page.id,
    db: schema.id,
    title: plain(p[schema.titleProp]?.title) || '',
    url: page.url,
    projectId,
    ps: plan?.start || null,
    pe: plan?.end || null,
    deadline: dl?.start || null,
    // When it was last changed: when a done Notion task without a deadline counts (lib/stats.js).
    edited: page.last_edited_time || null,
    status: statusProp ? { name: statusProp.name, color: statusProp.color || 'default' } : null,
    done: !!(statusProp && status.done.includes(statusProp.name)),
    statusProp: (status && status.name) || null,
    planningProp: fields.planning,
    deadlineProp: fields.deadline,
    properties: p,
  };
}

/** The people property "Alleen taken die aan mij toegewezen zijn" looks at: the chosen one, else the first. */
export function assigneeProp(source, schema) {
  const people = schema.props.filter((p) => p.type === 'people').map((p) => p.name);
  return source.assignee && people.includes(source.assignee) ? source.assignee : people[0] || null;
}

/**
 * A new task's properties with the signed-in person [meId] in the source's assignee property (the
 * chosen people property, else the first): every new task is the maker's own (Wim, 2026-12-12).
 * Left as they are without a people property, without a known person (an internal integration,
 * offline) or when the properties already set that property.
 */
export function withMeAssigned(properties, source, schema, meId) {
  const prop = meId ? assigneeProp(source, schema) : null;
  return prop && !(prop in properties) ? { ...properties, [prop]: { people: [{ id: meId }] } } : properties;
}

/** The query filter for a source's tasks: not complete and, with `mine`, assigned to the signed-in person. */
export function taskFilter(source, schema, status, meId, now = new Date()) {
  const open = status && status.done.length ? status.done.map((name) => ({ property: status.name, status: { does_not_equal: name } })) : [];
  const who = source.mine && meId ? assigneeProp(source, schema) : null;
  const mine = who ? [{ property: who, people: { contains: meId } }] : [];
  // Complete tasks too (`openOnly` false): only the ones changed in the last 90 days, so years of done
  // work don't load. Notion nests compound filters two levels deep at most, so the person filter
  // goes into each branch of the "or" (open, or recently changed) instead of around it.
  if (open.length && source.openOnly === false) {
    const recent = { timestamp: 'last_edited_time', last_edited_time: { on_or_after: new Date(now.getTime() - 90 * 86400000).toISOString() } };
    const branch = (xs) => (xs.length === 1 ? xs[0] : { and: xs });
    return { or: [branch([...open, ...mine]), branch([recent, ...mine])] };
  }
  const and = [...open, ...mine];
  return and.length ? { and } : undefined;
}

/** Pages (of 100) read for the choices of a relation field; the filter below leaves out what is done. */
const OPTION_PAGES = 10;
/** The filter for pages with none of the done statuses, or null without such a status. */
const notDone = (status) => (status && status.done.length ? { and: status.done.map((name) => ({ property: status.name, status: { does_not_equal: name } })) } : null);

/**
 * The query filter for a source's done tasks since [since] (the summary strip, lib/stats.js): done,
 * with the deadline from that day on, or without a deadline and changed since then. Notion has no
 * done date of its own, so a done task counts at its deadline (Wim, 2026-12-14). One branch per done
 * status keeps the filter two levels deep, as Notion allows. Null when the database has no done status.
 */
export function doneFilter(source, schema, status, meId, since, deadlineProp = null) {
  if (!status || !status.done.length) return null;
  const who = source.mine && meId ? assigneeProp(source, schema) : null;
  const mine = who ? [{ property: who, people: { contains: meId } }] : [];
  const day = since.toISOString().slice(0, 10);
  const edited = { timestamp: 'last_edited_time', last_edited_time: { on_or_after: since.toISOString() } };
  const branches = [];
  for (const name of status.done) {
    const isDone = { property: status.name, status: { equals: name } };
    if (deadlineProp) {
      branches.push({ and: [isDone, { property: deadlineProp, date: { on_or_after: day } }, ...mine] });
      branches.push({ and: [isDone, { property: deadlineProp, date: { is_empty: true } }, edited, ...mine] });
    } else branches.push({ and: [isDone, edited, ...mine] });
  }
  return branches.length === 1 ? branches[0] : { or: branches };
}

export function createNotion(request, { now = Date.now, cache = viewCache } = {}) {
  const n = (req) => call(request, 'notion', req);
  /**
   * The column names of the database's first view (its first tab in Notion), kept for VIEW_TTL_MS;
   * null when Notion doesn't give them (no access, a temporary id). Offline is not remembered.
   */
  async function viewOrder(dbId) {
    const db = String(dbId).replace(/-/g, '');
    if (!/^[0-9a-f]{32}$/i.test(db)) return null;
    const t = now();
    const hit = cache.get(db);
    if (hit && t - hit.at < VIEW_TTL_MS) return hit.names;
    let names = null;
    try {
      const list = await n({ path: 'views', query: { database_id: db, page_size: 1 } });
      const first = (list?.results || []).find((v) => v && v.id)?.id;
      if (first) names = viewColumns(await n({ path: `views/${first}` }));
    } catch (e) {
      if (!e || !e.status) return null;
    }
    cache.set(db, { at: t, names });
    return names;
  }
  async function queryAll(dbId, body = {}, maxPages = 10) {
    const out = [];
    let cursor;
    let pages = 0;
    do {
      const data = await n({ method: 'POST', path: `databases/${dbId}/query`, body: { ...body, page_size: 100, ...(cursor ? { start_cursor: cursor } : {}) } });
      out.push(...(data.results || []));
      cursor = data.has_more ? data.next_cursor : null;
      pages += 1;
    } while (cursor && pages < maxPages);
    return out;
  }
  return {
    queryAll,
    /** One page of a query, with the body's own page_size and sorts (the recent entries). */
    async query(dbId, body = {}) {
      const data = await n({ method: 'POST', path: `databases/${dbId}/query`, body });
      return data.results || [];
    },
    async searchDatabases(query = '') {
      const data = await n({ method: 'POST', path: 'search', body: { query, filter: { property: 'object', value: 'database' }, page_size: 50 } });
      return (data.results || []).map((db) => ({ id: db.id, title: plain(db.title) || 'Untitled' }));
    },
    /** Pages the connection can reach, to hold new databases ("Databases aanmaken in Notion"). */
    async searchPages(query = '') {
      const data = await n({ method: 'POST', path: 'search', body: { query, filter: { property: 'object', value: 'page' }, page_size: 50 } });
      return (data.results || []).filter((pg) => !pg.archived && pg.parent?.type !== 'database_id').map((pg) => ({ id: pg.id, title: pageTitle(pg) || 'Untitled' }));
    },
    /** A new database under the page [parentId]: {id, title}. */
    async createDatabase(parentId, title, properties) {
      const db = await n({ method: 'POST', path: 'databases', body: { parent: { type: 'page_id', page_id: parentId }, title: [{ type: 'text', text: { content: title } }], properties } });
      return { id: db.id, title: plain(db.title) || title };
    },
    /**
     * A new database under the page [parentId] whose columns include a Status: Notion's usual
     * version can't make one, so this call uses the newer one, where the columns sit on the
     * database's first data source (Android: NotionClient.createStatusDatabase). {id, title}.
     */
    async createStatusDatabase(parentId, title, properties) {
      const db = await n({ method: 'POST', path: 'databases', notionVersion: NOTION_STATUS_VERSION, body: { parent: { type: 'page_id', page_id: parentId }, title: [{ type: 'text', text: { content: title } }], initial_data_source: { properties } } });
      return { id: db.id, title: plain(db.title) || title };
    },
    /** The column names of database [dbId] (one read, without the view order). */
    columns: async (dbId) => Object.keys((await n({ path: `databases/${dbId}` }))?.properties || {}),
    /** Adds [properties] (name → definition) to database [dbId]; columns already there stay as they are. */
    addProps: (dbId, properties) => n({ method: 'PATCH', path: `databases/${dbId}`, body: { properties } }),
    /** The schema, its properties in the order of the database's first view (as in Notion) when Notion gives it. */
    async schema(dbId) {
      const schema = parseSchema(await n({ path: `databases/${dbId}` }));
      const names = await viewOrder(dbId);
      return names ? orderByView(schema, names) : schema;
    },
    /** The signed-in Notion person: the owner of this connection, or null (an internal integration). */
    async me() {
      const data = await n({ path: 'users/me' });
      return data?.bot?.owner?.user?.id || null;
    },
    async tasks(source, schema, projectId, meId = null) {
      const fields = sourceFields(source, dateProps(schema));
      const status = statusInfo(schema);
      const filter = taskFilter(source, schema, status, meId);
      const pages = await queryAll(schema.id, filter ? { filter } : {});
      return pages.filter((pg) => !pg.archived).map((pg) => taskFromPage(pg, { schema, fields, projectId, status }));
    },
    /** The source's done tasks since [since] (Date), for the summary strip. */
    async doneTasks(source, schema, projectId, meId, since) {
      const fields = sourceFields(source, dateProps(schema));
      const status = statusInfo(schema);
      const filter = doneFilter(source, schema, status, meId, since, fields.deadline);
      if (!filter) return [];
      const pages = await queryAll(schema.id, { filter }, 10);
      return pages.filter((pg) => !pg.archived).map((pg) => taskFromPage(pg, { schema, fields, projectId, status }));
    },
    /** Pages of a related database that are not complete (for the opdracht picker). */
    async activeOptions(dbId) {
      const schema = parseSchema(await n({ path: `databases/${dbId}` }));
      const status = statusInfo(schema);
      const filter = notDone(status);
      const pages = await queryAll(dbId, filter ? { filter } : {}, OPTION_PAGES);
      return pages
        .filter((pg) => !pg.archived)
        .filter((pg) => !status || !status.done.includes(pg.properties?.[status.name]?.status?.name))
        .map((pg) => ({ id: pg.id, title: plain(pg.properties?.[schema.titleProp]?.title) || 'Untitled' }));
    },
    /** The pages of a related database that are not complete, for an extra field of type relation. */
    async relationPages(dbId) {
      const schema = parseSchema(await n({ path: `databases/${dbId}` }));
      const status = statusInfo(schema);
      const filter = notDone(status);
      const pages = await queryAll(dbId, filter ? { filter } : {}, OPTION_PAGES);
      return pages
        .filter((pg) => !pg.archived)
        .filter((pg) => !status || !status.done.includes(pg.properties?.[status.name]?.status?.name))
        .map((pg) => ({ id: pg.id, name: plain(pg.properties?.[schema.titleProp]?.title) || 'Untitled' }));
    },
    /** The workspace's people (not bots), for an extra field of type people. */
    async users() {
      const out = [];
      let cursor;
      let pages = 0;
      do {
        const data = await n({ path: 'users', query: { page_size: 100, ...(cursor ? { start_cursor: cursor } : {}) } });
        for (const u of data.results || []) if (u.type === 'person') out.push({ id: u.id, name: u.name || u.person?.email || '', email: u.person?.email || '' });
        cursor = data.has_more ? data.next_cursor : null;
        pages += 1;
      } while (cursor && pages < 5);
      return out;
    },
    page: (id) => n({ path: `pages/${id}` }),
    /** The first blocks of a page (its text), for the read-only description in the task form. */
    blocks: (id) => n({ path: `blocks/${id}/children`, query: { page_size: 50 } }),
    update: (id, properties) => n({ method: 'PATCH', path: `pages/${id}`, body: { properties: sentProps(properties) } }),
    archive: (id) => n({ method: 'PATCH', path: `pages/${id}`, body: { archived: true } }),
    /** An archived page comes back as it was, with its created_time. */
    restore: (id) => n({ method: 'PATCH', path: `pages/${id}`, body: { archived: false } }),
    create: (dbId, properties, children = null) => n({ method: 'POST', path: 'pages', body: { parent: { database_id: dbId }, properties: sentProps(properties), ...(children && children.length ? { children } : {}) } }),
  };
}
