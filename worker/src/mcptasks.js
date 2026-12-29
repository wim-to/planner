// The task tools that change something (mcptools.js lists them): ticking a task off and planning
// it, with the apps' rules (docs/planner-spec.md, "Ticking a task off" and section 4; Windows
// `lib/taskCompletion.js` and the store's `setPlanning`, Android `TaskCompletion` and
// `PlannerRepository.planTask`). A plan Planner keeps itself goes into the synced planning document,
// saved through the account's writer as the apps save it (sync.js).

import { sourceDateModel } from '../../windows/src/lib/taskDates.js';
import { isDay } from './days.js';
import { MAX_BYTES, readDoc, saveDoc, saveThroughWriter, storageKey } from './sync.js';

const isTime = (v) => typeof v === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(v);

/** The key a task has in the planning document's links and the slots (lib/planning.js taskKey). */
export function taskKey(src, id) {
  return `${src}:${src === 'notion' ? String(id || '').replace(/-/g, '').toLowerCase() : String(id)}`;
}

/** Notion's value of a date property for a planning (lib/notion.js dateValue). */
export function dateValue(ps, pe) {
  if (!ps) return { date: null };
  return { date: pe ? { start: ps, end: pe } : { start: ps } };
}

/** ClickUp's date `field` for a planning: a day at 04:00 in the zone without a time, else the moment (lib/clickup.js dateToClickUp). */
export function dateToClickUp(field, value, tz, zonedEpoch) {
  const body = (ms, time) => ({ [field]: ms, [`${field}_time`]: time });
  if (!value) return body(null, false);
  if (isDay(value)) {
    const [y, m, d] = value.split('-').map(Number);
    return body(zonedEpoch(y, m, d, 4, 0, tz), false);
  }
  return body(Date.parse(value), true);
}

/** ClickUp: the list's first done status, else its closed one (lib/taskCompletion.js clickUpDone). */
export function clickUpDone(statuses) {
  const list = statuses || [];
  return list.find((s) => s.type === 'done') || list.find((s) => s.type === 'closed') || null;
}

/**
 * Notion: the status a ticked-off task gets (lib/taskCompletion.js notionDone): the one asked for,
 * else the one chosen for its database while the Complete group still has it, else the group's only
 * status. {name} or {ask: [choices]} when the group holds more and none is chosen: Planner never
 * guesses (Wim, 2026-12-11). {none: true} when the database has no Complete status.
 */
export function notionDoneChoice(choices, chosen, asked) {
  if (!choices.length) return { none: true };
  if (asked) {
    const hit = choices.find((c) => c.toLowerCase() === String(asked).trim().toLowerCase());
    return hit ? { name: hit, asked: true } : { ask: choices, wrong: true };
  }
  if (chosen && choices.includes(chosen)) return { name: chosen };
  return choices.length === 1 ? { name: choices[0] } : { ask: choices };
}

/**
 * A planning from Claude's fields as the apps store it ({ps, pe}; lib/planFields.js planOf and
 * planning.js planRange): a day alone is the whole day (to `last_day`), a start is a moment with
 * the zone's offset, an end of 00:00 is the end of the day. Null fields with `remove`.
 */
export function planFromArgs(args, tz, { zonedEpoch, offsetIso, ToolError }) {
  if (args.remove === true) return { ps: null, pe: null };
  const day = typeof args.date === 'string' ? args.date.trim() : '';
  if (!isDay(day)) throw new ToolError('date must be a day (YYYY-MM-DD), or use remove to take the task off the calendar.');
  const start = typeof args.start === 'string' ? args.start.trim() : '';
  const end = typeof args.end === 'string' ? args.end.trim() : '';
  if (!start) {
    if (end) throw new ToolError('end needs a start.');
    const last = typeof args.last_day === 'string' ? args.last_day.trim() : '';
    if (last && !isDay(last)) throw new ToolError('last_day must be a day (YYYY-MM-DD).');
    if (last && last < day) throw new ToolError('last_day is before date.');
    return { ps: day, pe: last && last > day ? last : null };
  }
  if (!isTime(start) || (end && !isTime(end))) throw new ToolError('start and end are times (HH:MM).');
  const [y, m, d] = day.split('-').map(Number);
  const at = (hm, plusDay = 0) => {
    const [h, mi] = hm.split(':').map(Number);
    return zonedEpoch(y, m, d + plusDay, h, mi, tz);
  };
  const s = at(start);
  if (!end) return { ps: offsetIso(s, tz), pe: null };
  const e = end === '00:00' ? at(end, 1) : at(end);
  if (e <= s) throw new ToolError('end must be after start.');
  return { ps: offsetIso(s, tz), pe: offsetIso(e, tz) };
}

/**
 * Changes one synced document (settings or planning) the way a device saves it: read, change, save
 * against the version read; another device's save in between makes it read and change again.
 */
export async function changeDoc(ctx, doc, mutate, ToolError) {
  const { env, sub } = ctx;
  if (!env.SYNC) throw new ToolError("Planner's server can't save this now.");
  const key = storageKey(sub, doc);
  // A refused save brings the newest document along: that one is the next start.
  let newest = null;
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const read = newest ? null : await readDoc(env, sub, doc);
    const stored = newest || read || { updatedAt: 0, data: {} };
    const data = structuredClone(stored.data || {});
    if (mutate(data) === false) return data;
    if (JSON.stringify(data).length > MAX_BYTES) throw new ToolError(`Planner's ${doc} are full; tidy up in the app first.`);
    const base = Number(stored.updatedAt) || 0;
    const result = env.WRITER ? await saveThroughWriter(env, sub, key, data, base, Math.max(ctx.now, Date.now())) : await saveDoc(env, key, data, base, Math.max(ctx.now, Date.now()));
    if (!result) throw new ToolError("Planner's server couldn't save this just now. Try again in a moment.");
    if (result.status === 200) {
      ctx.forget(doc);
      return data;
    }
    newest = result.body && result.body.data ? result.body : null;
  }
  throw new ToolError('Another device kept saving at the same moment. Try again.');
}

/** The tools; `h` brings mcptools.js's helpers (passed in, as the routine tools get theirs). */
export function taskTools(h) {
  const { ToolError, NOTION_API, CLICKUP_API, TASKS_API, projectsOf, notionStatus, notionFields, notionPageId, zonedEpoch, offsetIso } = h;
  const enc = encodeURIComponent;
  const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');
  const titleOf = (properties) => plain(Object.values(properties || {}).find((p) => p && p.type === 'title')?.title);
  const bareId = (id) => String(id || '').replace(/-/g, '').toLowerCase();

  /** Every source of a type, with its project: [{project, source}]. */
  const sourcesOf = (settings, type) => projectsOf(settings).flatMap((project) => (Array.isArray(project.sources) ? project.sources : []).filter((s) => s && s.type === type).map((source) => ({ project, source })));
  const accounts = (list) => [...new Set(list.map(({ source }) => source.acct || '0'))];

  /**
   * A task by its task_id from list_tasks, with the project and source it comes from:
   * {src, id, title, project, source, token, page | task | item}. A ToolError when Planner doesn't
   * have it in a task source.
   */
  async function findTask(taskId, ctx) {
    const text = String(taskId ?? '').trim();
    const settings = await ctx.settings();
    const notFound = () => new ToolError(`Planner has no task "${text}" in its task sources. list_tasks shows the task_id of each.`);
    // A source that doesn't have the task is no error; one that couldn't be asked is, when no other has it.
    let failed = null;
    const elsewhere = (error) => {
      if (!(error instanceof ToolError)) return false;
      if (![400, 404].includes(error.status)) failed ||= error;
      return true;
    };
    if (text.startsWith('notion:')) {
      const id = notionPageId(text);
      if (!id) throw notFound();
      const list = sourcesOf(settings, 'notion').filter(({ source }) => source.db);
      for (const acct of accounts(list)) {
        let page;
        let token;
        try {
          token = await ctx.serviceToken('notion', acct);
          page = await ctx.call('notion', `${NOTION_API}pages/${enc(id)}`, { token });
        } catch (error) {
          if (elsewhere(error)) continue;
          throw error;
        }
        const db = bareId(page.parent?.database_id);
        const hit = list.find(({ source }) => (source.acct || '0') === acct && bareId(source.db) === db);
        if (hit && !page.archived && !page.in_trash) return { src: 'notion', id: page.id, title: titleOf(page.properties), ...hit, token, page };
      }
      throw failed || notFound();
    }
    if (text.startsWith('clickup:')) {
      const id = text.slice('clickup:'.length);
      if (!/^[A-Za-z0-9_-]{1,64}$/.test(id)) throw notFound();
      const list = sourcesOf(settings, 'clickup').filter(({ source }) => source.id);
      for (const acct of accounts(list)) {
        let task;
        let token;
        try {
          token = await ctx.serviceToken('clickup', acct);
          task = await ctx.call('clickup', `${CLICKUP_API}task/${enc(id)}`, { token });
        } catch (error) {
          if (elsewhere(error)) continue;
          throw error;
        }
        const where = { list: task.list?.id, space: task.space?.id, folder: task.folder?.id, workspace: task.team_id };
        const hit = list.find(({ source }) => (source.acct || '0') === acct && String(where[source.level || 'list'] ?? '') === String(source.id)) || list.find(({ source }) => (source.acct || '0') === acct && Object.values(where).some((v) => String(v ?? '') === String(source.id)));
        if (hit) return { src: 'clickup', id: task.id, title: task.name || '', ...hit, token, task };
      }
      throw failed || notFound();
    }
    if (text.startsWith('gtasks:')) {
      const id = text.slice('gtasks:'.length);
      if (!/^[A-Za-z0-9_-]{1,128}$/.test(id)) throw notFound();
      for (const hit of sourcesOf(settings, 'gtasks').filter(({ source }) => source.id)) {
        const { source } = hit;
        let item;
        let token;
        try {
          token = !source.acct || source.acct === 'main' ? ctx.googleToken : await ctx.serviceToken('google', source.acct);
          item = await ctx.call('google', `${TASKS_API}lists/${enc(source.id)}/tasks/${enc(id)}`, { token });
        } catch (error) {
          if (elsewhere(error)) continue;
          throw error;
        }
        if (!item.deleted) return { src: 'gtasks', id: item.id, title: item.title || '', ...hit, token, item };
      }
      throw failed || notFound();
    }
    throw new ToolError(`task_id must be one from list_tasks (it starts with notion:, clickup: or gtasks:), not "${text}".`);
  }

  const outId = (t) => `${t.src}:${t.id}`;

  async function completeTask(args, ctx) {
    const t = await findTask(args.task_id, ctx);
    if (t.src === 'gtasks') {
      if (t.item.status === 'completed') throw new ToolError(`"${t.title}" is already done.`);
      await ctx.call('google', `${TASKS_API}lists/${enc(t.source.id)}/tasks/${enc(t.id)}`, { method: 'PATCH', token: t.token, body: { status: 'completed' } });
      return { completed: { task_id: outId(t), title: t.title, project: t.project.name || '' } };
    }
    if (t.src === 'clickup') {
      const type = t.task.status?.type;
      if (type === 'done' || type === 'closed') throw new ToolError(`"${t.title}" is already done.`);
      const listInfo = await ctx.call('clickup', `${CLICKUP_API}list/${enc(t.task.list?.id)}`, { token: t.token });
      const st = clickUpDone(listInfo.statuses);
      if (!st) throw new ToolError(`The ClickUp list of "${t.title}" has no done or closed status, so Planner can't tick it off.`);
      await ctx.call('clickup', `${CLICKUP_API}task/${enc(t.id)}`, { method: 'PUT', token: t.token, body: { status: st.status } });
      return { completed: { task_id: outId(t), title: t.title, project: t.project.name || '', status: st.status } };
    }
    const db = await ctx.call('notion', `${NOTION_API}databases/${enc(t.source.db)}`, { token: t.token });
    const status = notionStatus(db);
    const choices = status ? status.done : [];
    const now = status ? t.page.properties?.[status.name]?.status?.name : null;
    if (now && choices.includes(now)) throw new ToolError(`"${t.title}" is already done (${now}).`);
    const pick = notionDoneChoice(choices, t.source.doneStatus, args.status);
    if (pick.none) throw new ToolError(`The Notion database of "${t.title}" has no status in its Complete group, so Planner can't tick it off.`);
    if (pick.ask) {
      throw new ToolError(
        pick.wrong
          ? `"${args.status}" isn't a done status of this database. Pick one of: ${pick.ask.join(', ')}.`
          : `This database has several done statuses (${pick.ask.join(', ')}) and none is chosen in Planner. Ask which one and give it as status; Planner keeps it for next time.`,
      );
    }
    await ctx.call('notion', `${NOTION_API}pages/${enc(t.id)}`, { method: 'PATCH', token: t.token, body: { properties: { [status.name]: { status: { name: pick.name } } } } });
    // An answer to the question is kept as the source's "Status bij voltooien", as in the apps.
    if (pick.asked && t.source.doneStatus !== pick.name && !(t.source.doneStatus && choices.includes(t.source.doneStatus))) {
      await changeDoc(
        ctx,
        'settings',
        (data) => {
          const project = (data.projects || []).find((p) => p && p.id === t.project.id);
          const source = project && (project.sources || []).find((s) => s && s.type === 'notion' && bareId(s.db) === bareId(t.source.db) && (s.acct || '0') === (t.source.acct || '0'));
          if (!source || source.doneStatus === pick.name) return false;
          source.doneStatus = pick.name;
          return true;
        },
        ToolError,
      ).catch(() => null);
    }
    return { completed: { task_id: outId(t), title: t.title, project: t.project.name || '', status: pick.name } };
  }

  async function planTask(args, ctx) {
    const t = await findTask(args.task_id, ctx);
    const tz = await ctx.timeZone();
    let { ps, pe } = planFromArgs(args, tz, { zonedEpoch, offsetIso, ToolError });
    const note = [];
    const fields = t.src === 'notion' ? notionFields(t.source, await ctx.call('notion', `${NOTION_API}databases/${enc(t.source.db)}`, { token: t.token })) : {};
    // Where the source's settings keep the planning (lib/taskDates.js).
    const { planWhere, planField: field } = sourceDateModel(t.source, fields);
    if (planWhere === 'none') throw new ToolError(`The tasks of ${t.source.title || t.project.name || 'this source'} have no planning: it is set to None in Planner's settings, so "${t.title}" can't be planned.`);
    const keepPlan = planWhere === 'planner';
    if (keepPlan) {
      // Only in Planner's own planning document, below.
    } else if (t.src === 'notion') {
      await ctx.call('notion', `${NOTION_API}pages/${enc(t.id)}`, { method: 'PATCH', token: t.token, body: { properties: { [field]: dateValue(ps, pe) } } });
    } else if (t.src === 'clickup') {
      // ClickUp's start or due date is the planning: a day, or the start moment.
      if (pe) note.push('ClickUp keeps only the start of this planning.');
      pe = null;
      const user = (await ctx.call('clickup', `${CLICKUP_API}user`, { token: t.token })).user || {};
      await ctx.call('clickup', `${CLICKUP_API}task/${enc(t.id)}`, { method: 'PUT', token: t.token, body: dateToClickUp(field, ps, user.timezone || tz, zonedEpoch) });
    } else if (field === 'deadline') {
      throw new ToolError(`The planning of "${t.title}" is Google's own deadline, which Google only lets people change in Google Tasks or, with Google Tasks (advanced), in Planner.`);
    } else {
      // Google's API keeps only the day of a task's date.
      if (ps && !isDay(ps)) note.push('Google Tasks keeps only the day, so the task is planned for that day without a time.');
      ps = ps ? (isDay(ps) ? ps : String(args.date).trim()) : null;
      pe = null;
      await ctx.call('google', `${TASKS_API}lists/${enc(t.source.id)}/tasks/${enc(t.id)}`, { method: 'PATCH', token: t.token, body: { due: ps ? `${ps}T00:00:00.000Z` : null } });
    }
    // Planner's own plan, and a meeting the task was linked to (a task planned on its own leaves it, as a drop on the calendar does).
    const key = taskKey(t.src, t.id);
    const planning = await ctx.planning();
    const hasLink = !!(planning.meetings && planning.meetings[key]);
    const hasPlan = !!(planning.plans && planning.plans[t.id]);
    if (keepPlan || hasLink || (t.src === 'gtasks' && hasPlan)) {
      const saved = changeDoc(
        ctx,
        'planning',
        (data) => {
          data.plans = data.plans && typeof data.plans === 'object' ? data.plans : {};
          if (keepPlan) {
            if (ps) data.plans[t.id] = { ps, pe: pe || null };
            else delete data.plans[t.id];
          } else if (t.src === 'gtasks') delete data.plans[t.id];
          if (data.meetings && data.meetings[key]) delete data.meetings[key];
        },
        ToolError,
      );
      // The task's own date is written by now: only a plan that Planner keeps itself has failed with this.
      if (keepPlan) await saved;
      else {
        await saved.catch(() => {
          note.push(`The date is set in ${{ notion: 'Notion', clickup: 'ClickUp', gtasks: 'Google Tasks' }[t.src]}, but Planner could not save its own note of it just now, so Planner may still show the task at its old time or meeting. Call plan_task again with the same date to finish it.`);
        });
      }
    }
    return {
      [ps ? 'planned' : 'unplanned']: { task_id: outId(t), title: t.title, project: t.project.name || '', planning: ps ? { start: ps, end: pe || null } : null },
      ...(note.length ? { note: note.join(' ') } : {}),
    };
  }

  const TASK = { type: 'string', description: 'task_id from list_tasks.' };
  return [
    {
      name: 'complete_task',
      title: 'Complete task',
      description:
        "Ticks a task off as Voltooien in Planner does: Google Tasks completed, ClickUp the list's done (else closed) status, Notion the status chosen for its database in Planner (or the only one of its Complete group). Confirm with the person first.",
      inputSchema: {
        type: 'object',
        properties: {
          task_id: TASK,
          status: { type: 'string', description: "Notion only: the done status to use when its database has several and Planner hasn't got one chosen (the error lists them). Planner keeps it for that database." },
        },
        required: ['task_id'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: false, destructiveHint: true, idempotentHint: true },
      run: completeTask,
    },
    {
      name: 'plan_task',
      title: 'Plan task',
      description:
        "Plans a task on a day (whole day) or at a time, as dragging it onto the calendar in Planner does, or takes it off the calendar with remove. It is written where the task keeps its planning: the Notion planning field, ClickUp's due date or Google Tasks' date when that is the planning, else Planner's own planning. Google Tasks keeps only the day. A task in a time slot stays in it while its new time lies inside the slot's window.",
      inputSchema: {
        type: 'object',
        properties: {
          task_id: TASK,
          date: { type: 'string', description: 'The day (YYYY-MM-DD).' },
          start: { type: 'string', description: "HH:MM in the person's time zone; none: the whole day." },
          end: { type: 'string', description: 'HH:MM; none: only a start.' },
          last_day: { type: 'string', description: 'For a whole-day planning over several days: its last day (YYYY-MM-DD).' },
          remove: { type: 'boolean', description: 'Take the task off the calendar instead.' },
        },
        required: ['task_id'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: false, destructiveHint: true, idempotentHint: true },
      run: planTask,
    },
  ];
}
