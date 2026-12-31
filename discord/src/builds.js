// The early access versions, and the links that open them. In the database of the live connection, which the free plan includes.
import { MOST, PART } from './early.js';

const HOUR = 3_600_000;
const EXE = [0x4d, 0x5a];
const ZIP = [0x50, 0x4b];
const no = (words, status = 400) => new Response(words, { status });

/** A whole file as an answer, from its parts. */
export function streamOf(part, { size, parts, name }) {
  let n = 0;
  // One part at a time, because the whole file does not fit in the memory of many downloads
  const stream = new ReadableStream({
    pull: (to) => {
      try {
        to.enqueue(part(n++));
        if (n === parts) to.close();
      } catch (error) {
        to.error(error);
      }
    },
  }, { highWaterMark: 0 });
  // Cloudflare only tells a browser how big a file is when the stream knows it
  const sized = globalThis.FixedLengthStream && new FixedLengthStream(size);
  if (sized) stream.pipeTo(sized.writable).catch(() => {});
  return new Response(sized ? sized.readable : stream, {
    headers: { 'content-length': String(size), 'content-disposition': `attachment; filename="${name}"` },
  });
}

export class Builds {
  constructor(sql) {
    this.sql = sql;
    sql.exec('CREATE TABLE IF NOT EXISTS builds (id INTEGER PRIMARY KEY, name TEXT, size INTEGER, parts INTEGER, made INTEGER)');
    sql.exec('CREATE TABLE IF NOT EXISTS parts (build INTEGER, n INTEGER, bytes BLOB, PRIMARY KEY (build, n))');
    sql.exec('CREATE TABLE IF NOT EXISTS links (key TEXT PRIMARY KEY, kind TEXT, user TEXT, guild TEXT, build INTEGER, until INTEGER)');
  }

  rows(query, ...values) { return this.sql.exec(query, ...values).toArray(); }

  /** The newest version that is complete. */
  newest() { return this.rows('SELECT id, name, size, parts, made FROM builds WHERE made > 0 ORDER BY id DESC LIMIT 1')[0] ?? null; }

  find(key) { return this.rows('SELECT kind, user, guild, build FROM links WHERE key = ? AND until > ?', key, Date.now())[0]; }

  link({ link: kind, user, guild, version }) {
    this.sql.exec('DELETE FROM links WHERE until <= ?', Date.now());
    let build = null;
    if (kind === 'put') {
      // What was never finished goes away, with the link that belongs to it
      this.sql.exec('DELETE FROM parts WHERE build IN (SELECT id FROM builds WHERE made = 0)');
      this.sql.exec('DELETE FROM builds WHERE made = 0');
      this.sql.exec('DELETE FROM links WHERE kind = ?', 'put');
      build = (this.rows('SELECT MAX(id) AS id FROM builds')[0].id ?? 0) + 1;
      this.sql.exec('INSERT INTO builds VALUES (?, ?, 0, 0, 0)', build, version);
    }
    const key = [...crypto.getRandomValues(new Uint8Array(32))].map((byte) => byte.toString(16).padStart(2, '0')).join('');
    this.sql.exec('INSERT INTO links VALUES (?, ?, ?, ?, ?, ?)', key, kind, user, guild, build, Date.now() + HOUR);
    return key;
  }

  async fetch(request, { pathname, searchParams }) {
    if (pathname === '/early/part') {
      const { build, kind } = this.find(searchParams.get('key')) ?? {};
      if (kind !== 'put') return no('This page is too old. Make a new one in the admin panel.', 404);
      const bytes = new Uint8Array(await request.arrayBuffer());
      const n = Number(searchParams.get('n'));
      if (!bytes.length || bytes.length > PART || n * PART >= MOST) return no('This file is too big.', 413);
      if (n === 0 && ![EXE, ZIP].some((start) => start.every((byte, i) => bytes[i] === byte))) return no('This is not an installer or a zip.');
      this.sql.exec('INSERT OR REPLACE INTO parts VALUES (?, ?, ?)', build, n, bytes);
      return Response.json({});
    }
    const body = await request.json();
    if (pathname === '/early/done') {
      const { build, kind } = this.find(body.key) ?? {};
      if (kind !== 'put') return no('This page is too old. Make a new one in the admin panel.', 404);
      // Of a bigger file that was tried first, more can be there
      this.sql.exec('DELETE FROM parts WHERE build = ? AND n >= ?', build, Number(body.parts) || 0);
      const { size, parts } = this.rows('SELECT SUM(LENGTH(bytes)) AS size, COUNT(*) AS parts FROM parts WHERE build = ?', build)[0];
      if (!parts || size !== body.size || parts !== body.parts) return no('A part of the file is missing.');
      this.sql.exec('UPDATE builds SET size = ?, parts = ?, made = ? WHERE id = ?', size, parts, Date.now(), build);
      this.sql.exec('DELETE FROM links WHERE key = ?', body.key);
      // The one before stays, for who is downloading it right now
      this.sql.exec('DELETE FROM parts WHERE build < ?', build - 1);
      this.sql.exec('DELETE FROM builds WHERE id < ?', build - 1);
      return Response.json({ build: this.newest() });
    }
    if (pathname === '/early/file') return this.file();
    if (body.check) return Response.json(this.find(body.check) ?? {});
    return Response.json({ build: this.newest(), ...(body.link ? { key: this.link(body) } : {}) });
  }

  file() {
    const build = this.newest();
    if (!build) return no('There is no version yet', 404);
    const part = (n) => new Uint8Array(this.rows('SELECT bytes FROM parts WHERE build = ? AND n = ?', build.id, n)[0].bytes);
    const isZip = ZIP.every((byte, i) => part(0)[i] === byte);
    return streamOf(part, { size: build.size, parts: build.parts, name: `Arete-Early-Access${isZip ? '.zip' : '-Setup.exe'}` });
  }
}
