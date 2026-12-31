// The test versions of the new apps, for everyone in the server. The files are in the live connection's database, like
// early access, so they are never readable on GitHub: they come from one commit where every part is encrypted.
// Only who has the key of /ideas can make those, and put them here.
import { APPS, GREY, REPO, button, link, message, row, text } from './layout.js';
import { streamOf } from './builds.js';

const hex = (buffer) => [...new Uint8Array(buffer)].map((b) => b.toString(16).padStart(2, '0')).join('');
const appOf = (key) => APPS.find((one) => one.key === key);
const megabytes = (size) => `${(size / 1_048_576).toFixed(size < 10_485_760 ? 1 : 0)} MB`;

export class Shared {
  constructor(sql, raw) {
    this.sql = sql;
    this.from = `${raw ?? 'https://raw.githubusercontent.com'}/${REPO}`;
    sql.exec('CREATE TABLE IF NOT EXISTS shared (id INTEGER PRIMARY KEY, app TEXT, file TEXT, name TEXT, version TEXT, size INTEGER, parts INTEGER)');
    sql.exec('CREATE TABLE IF NOT EXISTS shared_parts (id INTEGER, n INTEGER, bytes BLOB, PRIMARY KEY (id, n))');
  }

  rows(query, ...values) { return this.sql.exec(query, ...values).toArray(); }

  newest(app, file) { return this.rows('SELECT * FROM shared WHERE app = ? AND file = ? ORDER BY id DESC LIMIT 1', app, file)[0]; }

  async fetch(request, { pathname }) {
    const body = await request.json();
    if (pathname === '/shared/put') {
      return Response.json(await this.put(body).catch((error) => ({ error: error.message })));
    }
    if (pathname === '/shared/file') {
      const one = this.newest(body.app, body.file);
      if (!one) return new Response('Not there', { status: 404 });
      return streamOf((n) => new Uint8Array(this.rows('SELECT bytes FROM shared_parts WHERE id = ? AND n = ?', one.id, n)[0].bytes), one);
    }
    const [app, source] = ['app', 'source'].map((file) => this.newest(body.app, file));
    return Response.json({ app, source });
  }

  /** Gets every part, and only keeps them when the whole file is exactly what it should be. */
  async put({ commit, secret }) {
    const get = async (name) => {
      const answer = await fetch(`${this.from}/${commit}/share/${name}`);
      if (!answer.ok) throw new Error(`I can't get ${name}`);
      return answer.arrayBuffer();
    };
    const plan = JSON.parse(new TextDecoder().decode(await get('share.json')));
    if (!appOf(plan.app) || !plan.version || !plan.files?.app || !plan.files?.source) throw new Error('Give an app, a version, the program and its source');
    const hash = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(`share ${secret}`));
    const key = await crypto.subtle.importKey('raw', hash, 'AES-GCM', false, ['decrypt']);
    const ready = [];
    for (const [file, { name, parts, sha256 }] of Object.entries(plan.files)) {
      if (!/^[\w.-]+$/.test(name)) throw new Error('That name is not possible');
      const bytes = [];
      for (let n = 0; n < parts; n++) {
        const part = new Uint8Array(await get(`${file}.${n}`));
        bytes.push(new Uint8Array(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: part.subarray(0, 12) }, key, part.subarray(12))));
      }
      const size = bytes.reduce((all, one) => all + one.length, 0);
      if (hex(await crypto.subtle.digest('SHA-256', await new Blob(bytes).arrayBuffer())) !== sha256) throw new Error(`${name} is not complete`);
      ready.push({ file, name, size, bytes });
    }
    for (const { file, name, size, bytes } of ready) {
      const before = this.newest(plan.app, file);
      const id = (this.rows('SELECT MAX(id) AS id FROM shared')[0].id ?? 0) + 1;
      bytes.forEach((one, n) => this.sql.exec('INSERT INTO shared_parts VALUES (?, ?, ?)', id, n, one));
      this.sql.exec('INSERT INTO shared VALUES (?, ?, ?, ?, ?, ?, ?)', id, plan.app, file, name, plan.version, size, bytes.length);
      // The one before stays, for who is downloading it right now
      const old = this.rows('SELECT id FROM shared WHERE app = ? AND file = ? AND id < ?', plan.app, file, before?.id ?? 0);
      for (const one of old) {
        this.sql.exec('DELETE FROM shared_parts WHERE id = ?', one.id);
        this.sql.exec('DELETE FROM shared WHERE id = ?', one.id);
      }
    }
    return { plan };
  }
}

/** Puts the version of this commit in, and tells it once in the channel of that app. */
export async function share(discord, { commit, secret, places, guild, live }) {
  if (!/^[0-9a-f]{40}$/.test(commit ?? '')) return 'Give a commit';
  const { plan, error } = await live('/shared/put', { commit, secret }) ?? { error: 'The live connection does not answer' };
  if (error) return error;
  const { app: key, version, words } = plan;
  const { name, color, owner } = appOf(key);
  const place = places[`releases-${key}`];
  if (!place) return 'The channel is not there yet';
  const once = `share ${key} ${version}`;
  const known = await live('/made', { name: once });
  if (!known) return 'The live connection does not answer';
  if (known.made) return 'The file is new, and the message was there already';
  const role = guild.roles.find((r) => r.name === `${key.toUpperCase()} pings`)?.id;
  await discord.send(place.id, message(
    color, text(`## ${name} ${version}\n${words}`), row(button(`share:${key}`, 'Download')),
    text(`-# Not made or approved by ${owner}.${role ? ` <@&${role}>` : ''}`),
  ), role ? { roles: [role] } : {});
  await live('/made', { name: once, done: true });
  return 'Posted';
}

/** The answer to the Download button: a link of their own. */
export async function shareAnswer({ key, guildId, userId, live, origin }) {
  const app = appOf(key);
  const found = app && await live('/shared', { app: key });
  if (!found?.app) return message(app?.color, text('**That did not work**\nI can\'t reach the file now. Try again in a few minutes.'));
  const { key: own } = await live('/early', { link: key, user: userId, guild: guildId });
  return message(
    app.color, text(`**${app.name} ${found.app.version}**\nTest version for Windows, ${megabytes(found.app.size)}`),
    row(link('Download for Windows', `${origin}/early/${own}`), link('Source code', `${origin}/early/${own}/source`), button(`share:${key}`, 'New link', null, GREY)),
    text('-# These links are only for you and work for 1 hour. Windows can show a warning, because the program is not signed.'),
  );
}

/** The file behind such a link. `ask` gives the whole answer of the live connection, or null. */
export async function shareFile(request, { kind, part, ask, headers: more }) {
  const file = await ask('/shared/file', { app: kind, file: part ?? 'app' });
  if (!file?.ok) return null;
  const headers = { ...more, 'content-type': 'application/octet-stream', 'content-length': file.headers.get('content-length'), 'content-disposition': file.headers.get('content-disposition') };
  if (request.method === 'HEAD') await file.body?.cancel();
  return new Response(request.method === 'HEAD' ? null : file.body, { headers });
}
