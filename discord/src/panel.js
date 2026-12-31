// The panel for the team in a window of its own: Arete Panel, a small app for Windows. It has the same rules as the admin panel in
// Discord, because it presses the same buttons. The page for on a phone and /panel in Discord ask the same here. Only banning is new, and that is for the owner.
// Who someone is comes from Discord itself, and their Team role is looked up again at every action.
import { admin } from './admin.js';
import { ownerOf } from './discord.js';
import { APPS, GOLD, ROLES, message, text } from './layout.js';
import { bornAt, findChannels, sameName } from './setup.js';
import { openTickets } from './tickets.js';

// The application "Arete DC", that the panel signs in with. Access that was given to another application does not count
export const APP = '1588235357701542061';
const ADMIN = 1n << 3n;
const DAY = 86_400_000;
const KEEP = 30 * DAY;
const TRIES = { amount: 60, within: 600_000 };
export const PLACES = [['all', 'Everyone'], ...APPS.map(({ key }) => [key, key.toUpperCase()])];
const isId = (one) => typeof one === 'string' && /^\d{1,20}$/.test(one);
const words = (one, most) => (typeof one === 'string' ? one.trim().slice(0, most) : '');
const hashOf = async (key) => [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(key)))].map((b) => b.toString(16).padStart(2, '0')).join('');
const say = (body, status = 200) => Response.json(body, { status, headers: { 'cache-control': 'no-store' } });

function ago(time) {
  const minutes = Math.max(0, Math.floor((Date.now() - time) / 60_000));
  const [amount, name] = minutes < 60 ? [minutes, 'minute'] : minutes < 2880 ? [Math.floor(minutes / 60), 'hour'] : [Math.floor(minutes / 1440), 'day'];
  return `${amount} ${name}${amount === 1 ? '' : 's'}`;
}

/** Who has the panel open. In the database of the live connection, and only as a fingerprint of the key. */
export class Panel {
  constructor(sql) {
    this.sql = sql;
    this.tries = [];
    sql.exec('CREATE TABLE IF NOT EXISTS panel (key TEXT PRIMARY KEY, user TEXT, until INTEGER)');
  }

  async fetch(request) {
    const { may, make, user, find, leave } = await request.json();
    if (may) {
      // Wrong tries reach Discord too, so there is an end to them
      this.tries = this.tries.filter((time) => Date.now() - time < TRIES.within);
      if (this.tries.length >= TRIES.amount) return Response.json({ may: false });
      this.tries.push(Date.now());
      return Response.json({ may: true });
    }
    this.sql.exec('DELETE FROM panel WHERE until <= ?', Date.now());
    if (make) {
      this.sql.exec('INSERT INTO panel VALUES (?, ?, ?)', make, user, Date.now() + KEEP);
      return Response.json({ made: true });
    }
    if (leave) {
      this.sql.exec('DELETE FROM panel WHERE key = ?', leave);
      return Response.json({ left: true });
    }
    return Response.json({ user: this.sql.exec('SELECT user FROM panel WHERE key = ?', find).toArray()[0]?.user ?? null });
  }
}

/** Asks Discord whose access this is, and whether it was given to our app. */
async function whose(discord, token) {
  discord.spend();
  const answer = await fetch(`${discord.base}/oauth2/@me`, { headers: { authorization: `Bearer ${token}` } });
  if (!answer.ok) return null;
  const { application, user } = await answer.json();
  return application?.id === APP && isId(user?.id) ? user.id : null;
}

const partsOf = (card) => (card?.components ?? []).flatMap((part) => [part, ...partsOf(part), ...(part.accessory ? [part.accessory] : [])]);

/** Answers one question. `who` is only for someone that Discord itself named, in a signed interaction. */
export async function panel(request, { discord, app, live, files, origin }, who) {
  const raw = await request.text();
  let body;
  try {
    body = JSON.parse(raw.slice(0, 20_000));
  } catch { /* not JSON */ }
  if (!body || typeof body !== 'object') return say({ error: 'That is not a question I know.' }, 400);

  const unreachable = () => say({ error: 'The Arete bot does not answer now. Try again in a few minutes.' }, 503);
  let me;
  if (who) me = who;
  else if (body.do === 'enter') {
    if (typeof body.token !== 'string' || !/^[\w.-]{10,200}$/.test(body.token)) return say({ error: 'Sign in again.' }, 401);
    const { may } = await live('/panel', { may: true }) ?? {};
    if (may === undefined) return unreachable();
    if (!may) return say({ error: 'Too many people try this now. Wait ten minutes.' }, 429);
    me = await whose(discord, body.token);
  } else {
    if (typeof body.key !== 'string' || !/^[0-9a-f]{64}$/.test(body.key)) return say({ error: 'Sign in again.' }, 401);
    const key = await hashOf(body.key);
    if (body.do === 'leave') return (await live('/panel', { leave: key }))?.left ? say({ left: true }) : unreachable();
    const found = await live('/panel', { find: key });
    if (found?.user === undefined) return unreachable();
    me = found.user;
  }
  if (!me) return say({ error: 'Sign in again.' }, 401);

  // Everything about this person is new each time, so a role that is gone counts at once
  let guild;
  for (const { id } of await discord.get('/users/@me/guilds')) {
    const one = await discord.get(`/guilds/${id}?with_counts=true`);
    if (one.owner_id === ownerOf(app)) guild = one;
  }
  if (!guild) return unreachable();
  const base = `/guilds/${guild.id}`;
  const missing = (error) => {
    if (error.status !== 404) throw error;
    return null;
  };
  const member = await discord.get(`${base}/members/${me}`).catch(missing);
  const owner = me === guild.owner_id;
  const roles = guild.roles.filter((r) => r.id === guild.id || member?.roles.includes(r.id));
  if (!member || !(owner || roles.some((r) => sameName(r.name, ROLES.team.name)))) return say({ team: false }, body.do === 'enter' ? 200 : 403);
  const permissions = owner ? ADMIN : roles.reduce((all, r) => all | BigInt(r.permissions), 0n);

  /** Presses a button of the admin panel for this person, and gives the card that Discord would show. */
  async function press(id, more = {}) {
    let card;
    let failed = false;
    const waits = [];
    // The answer would go to Discord. Here it goes to the app
    const quiet = Object.create(discord);
    quiet.call = async (method, path, ...rest) => {
      if (path.startsWith('/webhooks/')) {
        [card] = rest;
        return null;
      }
      try {
        return await discord.call(method, path, ...rest);
      } catch (error) {
        failed = true;
        throw error;
      }
    };
    const answer = admin(
      { member: { ...member, permissions: String(permissions) }, guild_id: guild.id, token: 'panel', data: { custom_id: `admin:${id}`, ...more.data }, message: more.message },
      { discord: quiet, app, live, files, origin, ctx: { waitUntil: (work) => waits.push(work) } },
    );
    await Promise.all(waits);
    card ??= (await answer.json()).data;
    return { card, failed, parts: partsOf(card) };
  }

  const nameOf = (one) => one.nick ?? one.user.global_name ?? one.user.username;
  const buttons = ({ parts }) => new Set(parts.map((part) => part.custom_id).filter(Boolean));
  /** What a card says, without Discord's signs. */
  async function told({ parts, card, failed }) {
    const said = (parts.find((part) => part.type === 10)?.content ?? card?.content ?? '').replace(/^#+ /, '').replaceAll('**', '');
    const channels = said.includes('<#') ? await discord.get(`${base}/channels`) : [];
    const note = said.replace(/<#(\d+)>/g, (_, id) => `#${channels.find((c) => c.id === id)?.name ?? 'channel'}`)
      .replace(/<@&(\d+)>/g, (_, id) => guild.roles.find((r) => r.id === id)?.name ?? 'the role').replace(/<@(\d+)>/g, 'this member');
    return { note, ...(failed ? { bad: true } : {}) };
  }

  const isTeam = (one) => one.user.id === guild.owner_id || guild.roles.some((r) => one.roles.includes(r.id) && sameName(r.name, ROLES.team.name));
  const short = (one) => {
    const until = Date.parse(one.communication_disabled_until ?? 0);
    const more = one.user.id === guild.owner_id ? 'Owner of the server' : one.user.bot ? 'A bot' : isTeam(one) ? 'In the team' : `Joined ${ago(Date.parse(one.joined_at))} ago`;
    return {
      id: one.user.id, name: nameOf(one), user: one.user.username, note: until > Date.now() ? `Muted, ${ago(2 * Date.now() - until)} left` : more,
    };
  };

  async function look() {
    const [channels, lock] = [await discord.get(`${base}/channels`), await press('lock')];
    const there = buttons(lock);
    const waiting = openTickets(channels).sort((a, b) => (BigInt(a.id) < BigInt(b.id) ? -1 : 1)).slice(0, 20);
    return {
      team: true, owner, me: short(member), server: guild.id, online: guild.approximate_presence_count, members: guild.approximate_member_count,
      locked: there.has('admin:lock-now:off'), paused: there.has('admin:invites:open'), places: PLACES.map(([, name]) => name),
      tickets: waiting.map((c) => ({ id: c.id, name: c.name.replace(/^\W+/u, ''), note: `Waiting for ${ago(bornAt(c.id))}` })),
    };
  }

  async function person(id) {
    const one = await discord.get(`${base}/members/${id}`).catch(missing);
    if (!one) return { error: 'This member is not in the server any more.' };
    const [about, theirs] = [buttons(await press('member', { data: { values: [id] } })), await press('roles-of', { data: { values: [id] } })];
    const pick = (way) => theirs.parts.find((part) => part.custom_id === `admin:role:${id}:${way}`)?.options ?? [];
    return {
      person: {
        ...short(one), quiet: about.has(`admin:timeout:${id}:0`), mute: about.has(`admin:timeout:${id}:600`),
        ban: owner && id !== me && !one.user.bot,
        roles: [...pick('off').map((r) => ({ id: r.value, name: r.label, has: true })), ...pick('on').map((r) => ({ id: r.value, name: r.label, has: false }))]
          .sort((a, b) => a.name.localeCompare(b.name)),
      },
    };
  }

  switch (body.do) {
    case 'enter': {
      const key = [...crypto.getRandomValues(new Uint8Array(32))].map((b) => b.toString(16).padStart(2, '0')).join('');
      if (!(await live('/panel', { make: await hashOf(key), user: me }))?.made) return unreachable();
      return say({ key, ...await look() });
    }
    case 'look': return say(await look());
    case 'find': {
      const name = words(body.name, 32);
      // Without a name: who came last
      if (!name) {
        const all = (await discord.get(`${base}/members?limit=1000`)).filter((one) => !one.user.bot);
        return say({ people: all.sort((a, b) => Date.parse(b.joined_at) - Date.parse(a.joined_at)).slice(0, 50).map(short) });
      }
      return say({ people: (await discord.get(`${base}/members/search?limit=20&query=${encodeURIComponent(name)}`)).map(short) });
    }
    case 'person': return isId(body.id) ? say(await person(body.id)) : say({ error: 'Choose a member.' }, 400);
    case 'mute': {
      if (!isId(body.id) || ![0, 600, 3600, 86400].includes(body.seconds)) return say({ error: 'Choose a member and a time.' }, 400);
      const answer = await told(await press(`timeout:${body.id}:${body.seconds}`));
      return say({ ...answer, ...await person(body.id) });
    }
    case 'role': {
      if (!isId(body.id) || !isId(body.role)) return say({ error: 'Choose a member and a role.' }, 400);
      const answer = await told(await press(`role:${body.id}:${body.on ? 'on' : 'off'}`, { data: { values: [body.role] } }));
      return say({ ...answer, ...await person(body.id) });
    }
    case 'ban': {
      if (!owner) return say({ note: 'Only the owner can ban someone.', bad: true }, 403);
      if (!isId(body.id) || body.id === me || body.id === app.id) return say({ error: 'Choose a member.' }, 400);
      try {
        await discord.put(`${base}/bans/${body.id}`, { delete_message_seconds: 0 }, `Arete Panel, by ${me}`);
      } catch (error) {
        if (error.status !== 403) throw error;
        return say({
          bad: true, note: 'I may not ban this member yet. In Discord, go to Server Settings > Roles, open the role of the Arete bot and turn on Ban Members. Its role also has to be above theirs.',
        });
      }
      const { log } = findChannels(await discord.get(`${base}/channels`));
      if (log) await discord.send(log.id, message(GOLD, text(`<@${me}> banned <@${body.id}>`))).catch((error) => console.error(`Log: ${error.message}`));
      return say({ note: 'Banned.', gone: true });
    }
    case 'news': {
      const [title, story, address] = [words(body.title, 200), words(body.text, 3000), words(body.link, 500)];
      const [place] = PLACES[body.place] ?? [];
      if (!title || !story || !place) return say({ note: 'Give it a title and a text.', bad: true }, 400);
      if (address && !/^https:\/\/[^\s/]+\.\S+$/.test(address)) return say({ note: 'The link has to start with https://', bad: true }, 400);
      const fields = Object.entries({ place, title, text: story, link: address }).map(([custom_id, value]) => ({ component: { custom_id, value } }));
      const { card } = await press('news-preview', { data: { components: fields } });
      return say(await told(await press(`news-post:${body.ping === true ? 'ping' : 'quiet'}:${place}`, { message: card })));
    }
    case 'lock': {
      const answer = await told(await press(`lock-now:${body.on === true ? 'on' : 'off'}`));
      return say({ ...answer, ...await look() });
    }
    case 'pause': {
      const answer = await told(await press(`invites:${body.on === true ? 'pause' : 'open'}`));
      guild = await discord.get(`${base}?with_counts=true`);
      return say({ ...answer, ...await look() });
    }
    default: return say({ error: 'That is not a question I know.' }, 400);
  }
}
