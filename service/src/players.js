import { DurableObject } from "cloudflare:workers";
import { read, Refused } from "./message.js";

const STAYS = 25 * 60 * 1000;
const MAX_SIZE = 32 * 1024;
const COUNT_STAYS = 30 * 1000;

/** Who plays with Arete right now. Only a player's id and a time, and both go away by themselves. */
export class Players extends DurableObject {
  constructor(state, env) {
    super(state, env);
    this.sql = state.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS here (player TEXT PRIMARY KEY, until INTEGER NOT NULL) WITHOUT ROWID");
  }

  async hello({ player, here, ask }) {
    const now = Date.now();
    if (here) {
      this.sql.exec("INSERT OR REPLACE INTO here VALUES (?, ?)", player, now + STAYS);
      if ((await this.ctx.storage.getAlarm()) === null) {
        await this.ctx.storage.setAlarm(now + STAYS);
      }
    } else {
      this.sql.exec("DELETE FROM here WHERE player = ?", player);
    }
    return ask.filter((id) =>
      this.sql.exec("SELECT 1 FROM here WHERE player = ? AND until > ?", id, now).toArray().length > 0);
  }

  async alarm() {
    const now = Date.now();
    this.sql.exec("DELETE FROM here WHERE until <= ?", now);
    if (this.sql.exec("SELECT 1 FROM here LIMIT 1").toArray().length > 0) {
      await this.ctx.storage.setAlarm(now + STAYS);
    }
  }
}

/** The whole service: a player says "I play with Arete" and asks which of the others do too. Friends are in social.js. */
export function serve(mojangKeys, countStays = COUNT_STAYS) {
  // Kept for a moment, so that strangers who ask a lot don't keep the friends busy
  let count = { playing: 0, until: 0 };
  return {
    async fetch(request, env) {
      const { pathname } = new URL(request.url);
      if (request.method === "GET" && pathname === "/count") {
        if (Date.now() >= count.until) {
          count = { playing: await env.SOCIAL.getByName("all").playing(), until: Date.now() + countStays };
        }
        return Response.json({ playing: count.playing });
      }
      if (pathname === "/social") {
        return request.headers.get("upgrade")?.toLowerCase() === "websocket"
          ? env.SOCIAL.getByName("all").fetch(request)
          : new Response(null, { status: 426 });
      }
      if (request.method !== "POST" || pathname !== "/hello") {
        return new Response(null, { status: 404 });
      }
      if (!(Number(request.headers.get("content-length")) <= MAX_SIZE)) {
        return Response.json({ error: "too big" }, { status: 413 });
      }
      try {
        const text = await request.text();
        const message = await read(text, request.headers.get("x-signature"), mojangKeys);
        return Response.json({ here: await env.PLAYERS.getByName("all").hello(message) });
      } catch (e) {
        if (e instanceof Refused) {
          return Response.json({ error: e.message, time: Date.now() }, { status: e.status });
        }
        throw e;
      }
    },
  };
}
