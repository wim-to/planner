// Time for Claude (mcptools.js lists the tools): the time entries of a period with each project's
// total and weekly goal, and Toggl Track timers next to the Notion ones (docs/planner-spec.md,
// section 3 "Toggl Track" and section 5; Windows lib/toggl.js, lib/weekGoal.js). Toggl's API key
// is the one the person connected in Planner (tokens.js); Toggl allows few calls an hour, so each
// tool makes as few as it can.

const MIN = 60000;
const DAY = 86400000;
const MAX_PAGES = 3;

/** Toggl's Basic auth for an API token. */
export function togglAuth(token) {
  return `Basic ${btoa(`${token}:api_token`)}`;
}

const isoZ = (ms) => new Date(ms).toISOString().replace(/\.\d{3}Z$/, 'Z');

/** The POST body that starts a Toggl timer now (lib/toggl.js togglStartBody). */
export function togglStartBody({ workspaceId, description, projectId = null, billable, startMs }) {
  return {
    created_with: 'Planner',
    workspace_id: workspaceId,
    description: String(description || '').trim(),
    project_id: Number.isInteger(projectId) && projectId > 0 ? projectId : null,
    ...(typeof billable === 'boolean' ? { billable } : {}),
    start: isoZ(Math.floor(startMs / 1000) * 1000),
    duration: -1,
  };
}

/** The Toggl project a new timer of a Planner project gets (lib/toggl.js startProjectId). */
export function startProjectId(cfg, workspaceProjects = []) {
  if (!cfg) return null;
  if (cfg.scope === 'project') return cfg.id;
  if (cfg.scope === 'client') {
    const mine = workspaceProjects.filter((p) => p.client_id === cfg.id && p.active !== false).sort((a, b) => String(a.name).localeCompare(String(b.name)));
    return mine.length ? mine[0].id : null;
  }
  return null;
}

/** Billable for a new timer: the Toggl project's own "billable by default" (lib/toggl.js startBillable). */
export function startBillable(projectId, workspaceProjects = []) {
  const proj = projectId ? workspaceProjects.find((p) => p && p.id === projectId) : null;
  return proj && typeof proj.billable === 'boolean' ? proj.billable : undefined;
}

/** The Planner project a Toggl entry belongs to: the first whose scope matches (lib/toggl.js projectFor). */
export function projectFor(entry, projects, clientOf) {
  for (const p of projects) {
    const c = p.toggl;
    if (!c || entry.workspace_id !== c.workspaceId) continue;
    if (c.scope === 'workspace') return p;
    if (c.scope === 'project' && entry.project_id === c.id) return p;
    if (c.scope === 'client' && entry.project_id != null && clientOf(c.workspaceId, entry.project_id) === c.id) return p;
  }
  return null;
}

/** A Toggl entry's end (ms): its stop, else its start plus its duration; null while it runs. */
export function togglEnd(raw) {
  if (typeof raw.duration === 'number' && raw.duration < 0) return null;
  const stop = raw.stop ? Date.parse(raw.stop) : NaN;
  if (Number.isFinite(stop)) return stop;
  const start = Date.parse(raw.start);
  return Number.isFinite(start) && typeof raw.duration === 'number' ? start + raw.duration * 1000 : null;
}

/** Each project's total of the entries, with its weekly goal when it has one: [{project, minutes, hours, week_goal_hours?}]. */
export function totalsOf(entries, projects) {
  const by = new Map();
  for (const e of entries) by.set(e.project_id, (by.get(e.project_id) || 0) + e.minutes);
  return projects
    .filter((p) => by.has(p.id) || p.weekGoal > 0)
    .map((p) => ({
      project_id: p.id,
      project: p.name || '',
      minutes: by.get(p.id) || 0,
      hours: Math.round(((by.get(p.id) || 0) / 60) * 100) / 100,
      ...(typeof p.weekGoal === 'number' && p.weekGoal > 0 ? { week_goal_hours: p.weekGoal } : {}),
    }));
}

export function timeTools(h) {
  const { ToolError, TOGGL_API, NOTION_API, projectsOf, findProject, toMoment, isDay, nextDay, dayLater, timeSetup, notionEntryOut } = h;
  const enc = encodeURIComponent;
  const acctOf = (cfg) => (cfg && cfg.acct) || '0';
  const togglProjects = (settings) => projectsOf(settings).filter((p) => p.toggl && Number.isInteger(p.toggl.workspaceId));

  /** A workspace's Toggl projects (for the client scope, names and billable), once per call. */
  async function workspaceProjects(ctx, acct, wid) {
    ctx.togglWs = ctx.togglWs || new Map();
    const key = `${acct}:${wid}`;
    if (!ctx.togglWs.has(key)) {
      ctx.togglWs.set(
        key,
        (async () => {
          const token = await ctx.serviceToken('toggl', acct);
          const out = [];
          for (let page = 1; page <= MAX_PAGES; page += 1) {
            const list = (await ctx.call('toggl', `${TOGGL_API}workspaces/${wid}/projects?per_page=200&page=${page}`, { token })) || [];
            out.push(...list);
            if (list.length < 200) break;
          }
          return out;
        })(),
      );
    }
    return ctx.togglWs.get(key);
  }

  /** The Planner projects of `list` (one Toggl account) an entry belongs to, with the Toggl project's name. */
  async function mapRaw(ctx, acct, raw, list) {
    let failed = null;
    if (!raw || raw.server_deleted_at) return null;
    const needsWs = list.some((p) => p.toggl.scope === 'client' && p.toggl.workspaceId === raw.workspace_id) || raw.project_id != null;
    const ws = needsWs ? await workspaceProjects(ctx, acct, raw.workspace_id).catch((error) => {
      failed = error;
      return [];
    }) : [];
    const info = (pid) => ws.find((x) => x.id === pid) || null;
    const project = projectFor(raw, list, (wid, pid) => info(pid)?.client_id ?? null);
    // Whether it is one of a client's can't be told: never left out without saying so.
    if (!project && failed && raw.project_id != null && list.some((p) => p.toggl.scope === 'client' && p.toggl.workspaceId === raw.workspace_id)) throw failed;
    return project ? { raw, acct, project, togglProject: info(raw.project_id)?.name || null } : null;
  }

  /** A Toggl entry as Claude sees it (as get_running_timers and list_time_entries give a Notion one). */
  function togglOut({ raw, project, togglProject }, now) {
    const start = Date.parse(raw.start);
    const end = togglEnd(raw);
    return {
      entry_id: `toggl:${raw.id}`,
      project_id: project.id,
      project: project.name || '',
      source: 'toggl',
      description: raw.description || '',
      start: raw.start || null,
      end: end ? new Date(end).toISOString() : null,
      running: end === null,
      minutes: Math.max(0, Math.round(((end ?? now) - start) / MIN)),
      ...(togglProject ? { toggl_project: togglProject } : {}),
      ...(typeof raw.billable === 'boolean' ? { billable: raw.billable } : {}),
      link: 'https://track.toggl.com/timer',
    };
  }

  /** The running Toggl timers of the projects (or of one project): [{kind: 'toggl', raw, acct, project}]. */
  async function togglRunning(ctx, settings, project = null, unread = []) {
    const all = togglProjects(settings);
    const scope = project ? all.filter((p) => p.id === project.id) : all;
    const out = [];
    for (const acct of [...new Set(scope.map((p) => acctOf(p.toggl)))]) {
      const list = all.filter((p) => acctOf(p.toggl) === acct);
      let item;
      try {
        const raw = await ctx.call('toggl', `${TOGGL_API}me/time_entries/current`, { token: await ctx.serviceToken('toggl', acct) });
        if (!raw || !raw.id) continue;
        item = await mapRaw(ctx, acct, raw, list);
      } catch (error) {
        if (project || !(error instanceof ToolError)) throw error;
        unread.push(...list.map((p) => p.name));
        continue;
      }
      if (item && (!project || item.project.id === project.id)) out.push({ kind: 'toggl', ...item });
    }
    return out;
  }

  /** Starts a Toggl timer for a Planner project with Toggl (Toggl stops that account's running one itself). */
  async function togglStart(project, description, ctx) {
    const cfg = project.toggl;
    const acct = acctOf(cfg);
    const ws = await workspaceProjects(ctx, acct, cfg.workspaceId).catch(() => []);
    const pid = startProjectId(cfg, ws);
    const raw = await ctx.call('toggl', `${TOGGL_API}workspaces/${cfg.workspaceId}/time_entries`, {
      method: 'POST',
      token: await ctx.serviceToken('toggl', acct),
      body: togglStartBody({ workspaceId: cfg.workspaceId, description, projectId: pid, billable: startBillable(pid, ws), startMs: ctx.now }),
    });
    return togglOut({ raw, acct, project, togglProject: ws.find((x) => x.id === pid)?.name || null }, ctx.now);
  }

  /** Stops a running Toggl timer: now, or (with an end or a description) as an edit of the entry. */
  async function togglStop(item, ctx, { description, endMs, endGiven }) {
    const { raw, acct } = item;
    const token = await ctx.serviceToken('toggl', acct);
    let saved;
    if (!endGiven && description === undefined) {
      saved = await ctx.call('toggl', `${TOGGL_API}workspaces/${raw.workspace_id}/time_entries/${raw.id}/stop`, { method: 'PATCH', token });
    } else {
      const start = Date.parse(raw.start);
      const end = Math.floor(endMs / 1000) * 1000;
      if (end <= start) throw new ToolError('end must be after the timer started.');
      saved = await ctx.call('toggl', `${TOGGL_API}workspaces/${raw.workspace_id}/time_entries/${raw.id}`, {
        method: 'PUT',
        token,
        body: {
          description: description !== undefined ? String(description).trim() : raw.description || '',
          project_id: raw.project_id ?? null,
          task_id: raw.task_id ?? null,
          ...(typeof raw.billable === 'boolean' ? { billable: raw.billable } : {}),
          start: isoZ(start),
          stop: isoZ(end),
          duration: Math.round((end - start) / 1000),
        },
      });
    }
    return togglOut({ ...item, raw: { ...raw, ...(saved || {}) } }, ctx.now);
  }

  /** A project's Notion entries that start in [from, to). */
  async function notionEntries(project, from, to, ctx, tz, problems) {
    const setup = await timeSetup(project, ctx);
    const { cfg, token } = setup;
    const out = [];
    let cursor;
    for (let page = 0; page < MAX_PAGES; page += 1) {
      const body = {
        page_size: 100,
        filter: { and: [{ property: cfg.date, date: { on_or_after: h.offsetIso(from, tz) } }, { property: cfg.date, date: { before: h.offsetIso(to, tz) } }] },
        sorts: [{ property: cfg.date, direction: 'ascending' }],
        ...(cursor ? { start_cursor: cursor } : {}),
      };
      const data = await ctx.call('notion', `${NOTION_API}databases/${enc(cfg.db)}/query`, { method: 'POST', token, body });
      for (const pg of data.results || []) {
        if (pg.archived || pg.in_trash) continue;
        const e = notionEntryOut(pg, cfg, project, tz);
        if (!e.start) continue;
        // A colleague's running timer in a shared database isn't this person's time (as in the apps).
        if (e.running && !h.ownTimer(pg, cfg)) continue;
        const s = Date.parse(e.start);
        const end = e.running ? ctx.now : Date.parse(e.end || e.start);
        const status = pg.properties?.[cfg.status]?.status?.name ?? pg.properties?.[cfg.status]?.select?.name ?? '';
        out.push({ ...e, source: 'notion', minutes: Number.isFinite(s) && Number.isFinite(end) ? Math.max(0, Math.round((end - s) / MIN)) : 0, ...(cfg.invoiced ? { invoiced: status === cfg.invoiced } : {}) });
      }
      cursor = data.has_more ? data.next_cursor : null;
      if (!cursor) break;
    }
    // Never a total that is too low without saying so.
    if (cursor) problems.push(`${project.name}: only the first ${MAX_PAGES * 100} entries of this period could be read, so its total is too low. Ask for a shorter period.`);
    return out;
  }

  async function listTimeEntries(args, ctx) {
    const settings = await ctx.settings();
    const tz = await ctx.timeZone();
    const from = toMoment(args.start, tz, 'start');
    const to = args.end ? toMoment(isDay(args.end) ? nextDay(args.end) : args.end, tz, 'end') : dayLater(from, tz);
    if (to <= from) throw new ToolError('end must be after start.');
    if (to - from > 62 * DAY) throw new ToolError('Ask for at most two months at once.');
    const chosen = args.project ? [findProject(settings, args.project)] : projectsOf(settings).filter((p) => (p.time && p.time.db) || p.toggl);
    if (args.project && !(chosen[0].time && chosen[0].time.db) && !chosen[0].toggl) throw new ToolError(`"${chosen[0].name}" has no time tracking in Planner.`);
    const entries = [];
    const problems = [];
    // Projects can share one time database, and nothing in an entry says whose it is: it is read once
    // and its entries count for the first project (as a running timer does, mcptools.js allRunning).
    const read = new Map();
    for (const project of chosen.filter((p) => p.time && p.time.db)) {
      const database = `${acctOf(project.time)}:${String(project.time.db).replace(/-/g, '').toLowerCase()}`;
      if (read.has(database)) {
        problems.push(`${project.name}: shares its time database with ${read.get(database)}, so its entries are listed under ${read.get(database)}.`);
        continue;
      }
      try {
        entries.push(...(await notionEntries(project, from, to, ctx, tz, problems)));
        read.set(database, project.name);
      } catch (error) {
        if (args.project || !(error instanceof ToolError)) throw error;
        problems.push(`${project.name}: ${error.message}`);
      }
    }
    const toggl = togglProjects(settings);
    const wanted = new Set(chosen.filter((p) => p.toggl).map((p) => p.id));
    for (const acct of [...new Set(toggl.filter((p) => wanted.has(p.id)).map((p) => acctOf(p.toggl)))]) {
      const list = toggl.filter((p) => acctOf(p.toggl) === acct);
      try {
        const token = await ctx.serviceToken('toggl', acct);
        const raws = (await ctx.call('toggl', `${TOGGL_API}me/time_entries?start_date=${enc(isoZ(from))}&end_date=${enc(isoZ(to))}`, { token })) || [];
        let unnamed = null;
        for (const raw of raws) {
          const item = await mapRaw(ctx, acct, raw, list).catch((error) => {
            unnamed ||= error;
            return null;
          });
          if (item && wanted.has(item.project.id)) entries.push(togglOut(item, ctx.now));
        }
        if (unnamed) throw unnamed;
      } catch (error) {
        if (!(error instanceof ToolError)) throw error;
        problems.push(`Toggl: ${error.message}`);
      }
    }
    entries.sort((a, b) => Date.parse(a.start) - Date.parse(b.start));
    return {
      time_zone: tz,
      totals: totalsOf(entries, chosen),
      entries: entries.slice(0, 300),
      ...(entries.length > 300 ? { more: entries.length - 300 } : {}),
      ...(problems.length ? { problems } : {}),
    };
  }

  return {
    togglRunning,
    togglStart,
    togglStop,
    togglOut,
    tools: [
      {
        name: 'list_time_entries',
        title: 'List time entries',
        description:
          "The time tracked between start and end (Notion time databases and Toggl Track), oldest first, with each project's total and its weekly goal in hours (week_goal_hours) when it has one. Notion entries say whether they are invoiced when the project keeps that.",
        inputSchema: {
          type: 'object',
          properties: {
            start: { type: 'string', description: 'Start of the period. A day (YYYY-MM-DD) or a date and time.' },
            end: { type: 'string', description: 'End of the period; a day counts in full. Default: one day after start. At most two months.' },
            project: { type: 'string', description: 'Only this project (a project_id or name from list_projects).' },
          },
          required: ['start'],
          additionalProperties: false,
        },
        annotations: { readOnlyHint: true },
        run: listTimeEntries,
      },
    ],
  };
}
