// The live connection with Discord, in a Durable Object. It knows who is online and in voice,
// catches spam bots at once, and counts what the statistics in the admin panel show.
// The Worker calls it every minute, which also brings it back when the connection was lost.
import { Discord, allowIntents, ownerOf } from './discord.js';
import { Helper } from './ask.js';
import { Builds } from './builds.js';
import { welcomeEarly } from './early.js';
import { filesFrom } from './files.js';
import { RAID, guard, punish } from './guard.js';
import { helloCard } from './hello.js';
import { OUT, VIDEO, iconName, videoMessage } from './layout.js';
import { closeTicket } from './tickets.js';
import { Tags } from './writer.js';

const DAY = 86_400_000;
const KEEP = 30; // days
const MOST_LOGINS = 150; // a day. Discord takes the token away after 1000
const INTENTS = (1 << 0) | (1 << 1) | (1 << 7) | (1 << 8) | (1 << 9) | (1 << 15); // server, who gets a role, voice, who is online, messages, what they say
const NO_USE = [4004, 4010, 4011, 4012, 4013, 4014]; // trying again gives the same answer
const FLOOD = { messages: 8, within: 8000 };
const REPEAT = { messages: 4, within: 30_000 };
const EMOJI = new RegExp('<a?:\\w+:\\d+>|\\p{RGI_Emoji}', 'gv');

const today = () => Math.floor(Date.now() / DAY);

export class Live {
  constructor(ctx, env) {
    this.env = env;
    this.sql = ctx.storage.sql;
    this.sql.exec('CREATE TABLE IF NOT EXISTS stats (day INTEGER, user TEXT, kind TEXT, item TEXT, amount INTEGER, PRIMARY KEY (day, user, kind, item)) WITHOUT ROWID');
    this.sql.exec('CREATE TABLE IF NOT EXISTS facts (name TEXT PRIMARY KEY, value INTEGER)');
    this.builds = new Builds(this.sql);
    this.sql.exec('CREATE TABLE IF NOT EXISTS votes (idea TEXT, user TEXT, PRIMARY KEY (idea, user)) WITHOUT ROWID');
    this.status = new Map();
    this.playing = new Map();
    this.voice = new Map();
    this.said = new Map();
    this.joins = [];
    this.tags = new Tags(this);
    this.helper = new Helper(this);
    this.ready = false;
  }

  async fetch(request) {
    const url = new URL(request.url);
    const { pathname, searchParams } = url;
    if (pathname.startsWith('/early')) return this.builds.fetch(request, url);
    if (pathname === '/stats') return Response.json(this.stats(searchParams.get('user')));
    if (pathname === '/close') {
      const { interaction, userId } = await request.json();
      try {
        const discord = new Discord(this.env);
        await closeTicket(discord, { interaction, userId, app: await discord.get('/applications/@me'), files: filesFrom(this.env) });
        return Response.json({ done: true });
      } catch (error) {
        return Response.json({ error: error.message });
      }
    }
    // Here and not in the Worker, which has too little time for a file this big
    if (pathname === '/video') {
      const { channelId } = await request.json();
      const name = `made ${VIDEO}`;
      if (this.fact(name)) return Response.json({});
      this.setFact(name, 1); // first, so that it is never there twice
      try {
        const bytes = await filesFrom(this.env).video(VIDEO);
        const { id } = await new Discord(this.env, { requests: 2, seconds: 50 }).send(channelId, videoMessage(), { parse: ['everyone'] }, [{ name: VIDEO, bytes, type: 'video/mp4' }]);
        return Response.json({ id });
      } catch (error) {
        // Discord said no, so it is not there. Without an answer nobody knows
        if (error.status) this.forget(name);
        return Response.json({ error: error.message });
      }
    }
    // Everyone has one vote for an idea. Pressing again takes it back
    if (pathname === '/vote') {
      const { idea, user } = await request.json();
      const had = this.sql.exec('SELECT 1 FROM votes WHERE idea = ? AND user = ?', idea, user).toArray().length;
      this.sql.exec(had ? 'DELETE FROM votes WHERE idea = ? AND user = ?' : 'INSERT INTO votes VALUES (?, ?)', idea, user);
      return Response.json({ amount: this.sql.exec('SELECT COUNT(*) AS amount FROM votes WHERE idea = ?', idea).toArray()[0].amount });
    }
    // Up to which moment the ideas were read
    if (pathname === '/ideas') {
      const { seen } = await request.json();
      if (seen) this.setFact('ideas seen', seen);
      return Response.json({ seen: this.fact('ideas seen') ?? 0 });
    }
    // May this channel get a new name now? Discord allows two in 10 minutes: a change shows at once, and the next one a bit later
    if (pathname === '/name') {
      const { channel } = await request.json();
      const [last, before] = [this.fact(`named ${channel}`) ?? 0, this.fact(`named before ${channel}`) ?? 0];
      const may = Date.now() - last > 170_000 && Date.now() - before > 610_000;
      if (may) {
        this.setFact(`named before ${channel}`, last);
        this.setFact(`named ${channel}`, Date.now());
      }
      return Response.json({ may });
    }
    // Which channels have the first message of this look
    if (pathname === '/panels') {
      const { look, since, ready } = await request.json();
      const start = `panel ${look} `;
      this.sql.exec("DELETE FROM facts WHERE name LIKE 'panel %' AND name NOT LIKE ?", `${start}%`);
      for (const id of ready ?? []) this.setFact(start + id, Date.now());
      return Response.json({ ready: this.sql.exec('SELECT name FROM facts WHERE name LIKE ? AND value > ?', `${start}%`, since).toArray().map(({ name }) => name.slice(start.length)) });
    }
    if (pathname === '/made') {
      const { name, done } = await request.json();
      if (done) this.setFact(`made ${name}`, 1);
      return Response.json({ made: Boolean(this.fact(`made ${name}`)) });
    }
    // Who wears the tag of the server, and who applied for the role that goes with it
    if (pathname === '/tags') return Response.json(this.tags.count());
    if (pathname === '/writer') return this.place ? Response.json(this.tags.answer(await request.json())) : new Response('Not ready', { status: 503 });
    if (pathname !== '/look') return new Response('Not found', { status: 404 });
    this.place = await request.json();
    if (this.place.downloads !== undefined) this.setFact('downloads', this.place.downloads);
    this.countVoice();
    if (this.fact('cleaned') !== today()) {
      this.sql.exec('DELETE FROM stats WHERE day <= ?', today() - KEEP);
      this.setFact('cleaned', today());
    }
    if (!this.socket) await this.connect().catch((error) => console.error(`Live: ${error.message}`));
    if (this.ready) {
      this.setFact('connected', Date.now());
      if (Date.now() - (this.readTags ?? 0) > 3_600_000) {
        this.readTags = Date.now();
        this.tags.readAll().catch((error) => console.error(`Tags: ${error.message}`));
      }
      if (this.shown !== this.line()) this.send(3, this.presence());
    }
    return Response.json({ ...this.now(), lostFor: Date.now() - (this.fact('connected') ?? 0) });
  }

  /** What is true right now, or only { connected: false }. */
  now() {
    if (!this.ready) return { connected: false };
    const count = { online: 0, idle: 0, dnd: 0 };
    for (const status of this.status.values()) if (status in count) count[status]++;
    return { connected: true, ...count, voice: this.voice.size };
  }

  /** The text on the bot's profile. Only real numbers, and none as long as there is none. */
  line() {
    if (!(this.env.OUT ?? OUT)) return 'Coming soon';
    const { playing } = this.place;
    const downloads = this.fact('downloads');
    if (playing) return `${playing} ${playing === 1 ? 'player' : 'players'} online!`;
    if (downloads) return `${downloads} ${downloads === 1 ? 'download' : 'downloads'}`;
    return 'Become your best.';
  }

  presence() {
    this.shown = this.line();
    return { since: null, activities: [{ name: 'Custom Status', type: 4, state: this.shown }], status: 'online', afk: false };
  }

  fact(name) { return this.sql.exec('SELECT value FROM facts WHERE name = ?', name).toArray()[0]?.value; }
  setFact(name, value) { this.sql.exec('INSERT OR REPLACE INTO facts VALUES (?, ?)', name, value); }

  forget(name) { this.sql.exec('DELETE FROM facts WHERE name = ?', name); }

  add(user, kind, item, amount) {
    this.sql.exec(
      'INSERT INTO stats VALUES (?, ?, ?, ?, ?) ON CONFLICT DO UPDATE SET amount = amount + excluded.amount', today(), user, kind, item, amount,
    );
  }

  /** The last 30 days, of one member or of everyone. */
  stats(user) {
    const from = today() - KEEP;
    const where = user ? 'AND user = ?' : '';
    const more = user ? [user] : [];
    const top = (kind, column) => this.sql.exec(
      `SELECT ${column} AS name, SUM(amount) AS amount FROM stats WHERE day > ? AND kind = ? ${where} GROUP BY ${column} ORDER BY amount DESC, name LIMIT 3`, from, kind, ...more,
    ).toArray();
    const total = (kind) => this.sql.exec(`SELECT SUM(amount) AS amount FROM stats WHERE day > ? AND kind = ? ${where}`, from, kind, ...more).toArray()[0].amount ?? 0;
    this.countVoice();
    return {
      since: Math.max(this.fact('since') ?? Date.now(), Date.now() - KEEP * DAY),
      messages: total('message'), voice: total('voice'),
      channels: top('message', 'item'), voiceChannels: top('voice', 'item'), emoji: top('emoji', 'item'),
      ...(user ? { status: this.ready ? this.status.get(user) ?? 'offline' : null, inVoice: this.voice.get(user)?.channel ?? null, playing: this.ready ? this.playing.get(user) ?? null : null }
        : { writers: top('message', 'user'), talkers: top('voice', 'user') }),
    };
  }

  // Writes down the seconds since the last time
  countVoice(only) {
    for (const [user, spot] of only ? [[only, this.voice.get(only)]] : this.voice) {
      if (!spot) continue;
      const seconds = Math.floor((Date.now() - spot.since) / 1000);
      if (seconds <= 0) continue;
      spot.since += seconds * 1000;
      if (this.ready) this.add(user, 'voice', spot.channel, seconds);
    }
  }

  async connect() {
    if (this.connecting) return;
    this.connecting = true;
    try {
      if ((this.fact('blocked') ?? 0) > Date.now()) return;
      if (!this.session) {
        const count = this.fact('day') === today() ? this.fact('logins') : 0;
        if (count >= MOST_LOGINS) return;
        this.setFact('day', today());
        this.setFact('logins', count + 1);
        const discord = new Discord(this.env, { requests: 4, seconds: 10 });
        this.app = await discord.get('/applications/@me');
        await allowIntents(discord, this.app);
      }
      const address = this.session?.url ?? this.env.DISCORD_GATEWAY ?? 'wss://gateway.discord.gg';
      const socket = (this.env.openSocket ?? ((url) => new WebSocket(url)))(`${address}/?v=10&encoding=json`);
      this.socket = socket;
      socket.addEventListener('message', ({ data }) => {
        if (this.socket !== socket) return;
        try {
          this.hear(JSON.parse(data));
        } catch (error) {
          console.error(`Live event: ${error.message}`);
        }
      });
      socket.addEventListener('close', ({ code, reason }) => this.lost(socket, code, reason));
      socket.addEventListener('error', () => this.lost(socket, 0, 'error'));
    } finally {
      this.connecting = false;
    }
  }

  lost(socket, code, reason) {
    if (this.socket !== socket) return;
    console.log(`Live: the connection closed (${code} ${reason})`);
    this.countVoice();
    clearInterval(this.heart);
    this.socket = undefined;
    this.ready = false;
    if (NO_USE.includes(code)) {
      console.error(`Live: Discord said no (${code} ${reason}). I try again in an hour.`);
      this.session = undefined;
      this.setFact('blocked', Date.now() + 3_600_000);
    } else if (this.session && !this.session.retried) {
      // Going on where it stopped costs no login. When that fails, the next minute starts anew.
      this.session.retried = true;
      setTimeout(() => this.connect().catch((error) => console.error(`Live: ${error.message}`)), 1000);
    } else this.session = undefined;
  }

  drop(code) {
    const { socket } = this;
    try { socket.close(code); } catch { /* it was closed already */ }
    this.lost(socket, code, 'closed by me');
  }

  send(op, d) { this.socket.send(JSON.stringify({ op, d })); }

  hear({ op, d, s, t }) {
    if (s) this.last = s;
    if (op === 10) {
      this.answered = true;
      const beat = () => {
        if (!this.answered) return this.drop(4000);
        this.answered = false;
        return this.send(1, this.last ?? null);
      };
      clearInterval(this.heart);
      this.heart = setInterval(beat, d.heartbeat_interval);
      const token = this.env.DISCORD_TOKEN.trim();
      if (this.session) this.send(6, { token, session_id: this.session.id, seq: this.last ?? null });
      else {
        this.last = undefined;
        this.send(2, { token, intents: INTENTS, large_threshold: 250, properties: { os: 'linux', browser: 'arete', device: 'arete' }, presence: this.presence() });
      }
    } else if (op === 11) this.answered = true;
    else if (op === 1) this.send(1, this.last ?? null);
    else if (op === 7) this.drop(4000);
    else if (op === 9) {
      if (!d) this.session = undefined;
      this.drop(4000);
    } else if (op === 0) this.event(t, d);
  }

  event(type, d) {
    if (type === 'READY') this.session = { id: d.session_id, url: d.resume_gateway_url };
    else if (type === 'RESUMED') {
      this.ready = true;
      this.session.retried = false;
    } else if (type === 'GUILD_CREATE' && d.id === this.place.guildId && d.owner_id === ownerOf(this.app)) {
      this.afk = d.afk_channel_id;
      this.members = d.member_count;
      this.status = new Map((d.presences ?? []).filter((p) => p.user.id !== this.app.id).map((p) => [p.user.id, p.status]));
      this.playing = new Map();
      for (const p of d.presences ?? []) this.play(p);
      this.voice = new Map((d.voice_states ?? []).filter((v) => v.channel_id && v.channel_id !== this.afk).map((v) => [v.user_id, { channel: v.channel_id, since: Date.now() }]));
      this.ready = true;
      if (!this.fact('since')) this.setFact('since', Date.now());
      // What happened while nobody was looking
      this.check();
    } else if (d?.guild_id !== this.place.guildId) return;
    else if (type === 'PRESENCE_UPDATE') {
      if (d.user.id === this.app.id) return;
      this.play(d);
      if (d.status === 'offline') this.status.delete(d.user.id);
      else this.status.set(d.user.id, d.status);
    } else if (type === 'VOICE_STATE_UPDATE') {
      if (this.voice.get(d.user_id)?.channel === d.channel_id) return;
      this.countVoice(d.user_id);
      if (d.channel_id && d.channel_id !== this.afk) this.voice.set(d.user_id, { channel: d.channel_id, since: Date.now() });
      else this.voice.delete(d.user_id);
    } else if (type === 'MESSAGE_CREATE') this.message(d);
    else if (type === 'GUILD_MEMBER_ADD') this.joined(d);
    else if (type === 'GUILD_MEMBER_UPDATE') {
      this.early(d);
      this.tags.see(d.user, d.roles);
    } else if (type === 'GUILD_MEMBER_REMOVE') {
      this.members--;
      this.forget(`early ${d.user.id}`);
      this.tags.left(d.user.id);
    }
  }

  /** Someone came in. In a raid nobody gets a welcome. */
  joined({ user }) {
    this.members++;
    this.joins = [...this.recent(), Date.now()];
    if (this.joins.length >= RAID.joins) {
      this.check();
      return;
    }
    // Who leaves and comes back gets no second one, for 30 days
    if (user.bot || !this.place.rooms?.hello || this.sql.exec('SELECT 1 FROM stats WHERE user = ? AND kind = ?', user.id, 'hello').toArray().length) return;
    this.add(user.id, 'hello', '', 1);
    this.hello(user, this.members).catch((error) => console.error(`Welcome: ${error.message}`));
  }

  recent() { return this.joins.filter((time) => Date.now() - time < RAID.within); }

  async hello(user, number) {
    const discord = new Discord(this.env, { requests: 4, seconds: 25 });
    // Without its icon the button works too
    this.wave ??= (await discord.get(`/applications/${this.app.id}/emojis`).catch(() => ({ items: [] }))).items.find((e) => e.name === iconName('wave'))?.id;
    const { interactions_endpoint_url: address } = this.app;
    await discord.send(this.place.rooms.hello, helloCard({
      user, number, channels: this.place.rooms, origin: address && new URL(address).origin, icon: this.wave,
    }), { users: [user.id] });
  }

  // Once for everyone who gets the role, whoever gave it
  early({ user, roles }) {
    const name = `early ${user.id}`;
    const { earlyIds = [] } = this.place;
    if (!earlyIds.length || user.bot) return;
    if (!roles.some((id) => earlyIds.includes(id))) this.forget(name);
    else if (!this.fact(name)) {
      this.setFact(name, 1);
      welcomeEarly(new Discord(this.env, { requests: 6, seconds: 25 }), { guildId: this.place.guildId, userId: user.id, build: this.builds.newest() })
        .catch((error) => console.error(`Early access: ${error.message}`));
    }
  }

  // Only kept while it is so. Type 0 is a game, type 4 is a text that someone wrote themselves
  play({ user, activities }) {
    const game = activities?.find((a) => a.type === 0);
    if (game) this.playing.set(user.id, game.name);
    else this.playing.delete(user.id);
  }

  message(m) {
    if (m.author.id === this.app.id) return;
    if (m.channel_id === this.place.trapId) {
      this.check();
      return;
    }
    if (m.author.bot || m.webhook_id || ![0, 19, 20, 23].includes(m.type)) return;
    const { id } = m.author;
    this.add(id, 'message', m.channel_id, 1);
    const emoji = {};
    for (const sign of m.content.match(EMOJI) ?? []) emoji[sign] = (emoji[sign] ?? 0) + 1;
    for (const [sign, amount] of Object.entries(emoji).slice(0, 10)) this.add(id, 'emoji', sign, amount);

    if (m.channel_id === this.place.askId) {
      const asked = this.sql.exec('SELECT amount FROM stats WHERE day = ? AND user = ? AND kind = ?', today(), id, 'ask').toArray()[0]?.amount ?? 0;
      this.helper.hear(m, asked).catch((error) => console.error(`AI helper: ${error.message}`));
    }

    if (id === this.place.ownerId || m.member?.roles.includes(this.place.teamId)) return;
    const now = Date.now();
    const recent = [...(this.said.get(id) ?? []).filter((one) => now - one.time < REPEAT.within), { time: now, id: m.id, channel: m.channel_id, content: m.content }];
    this.said.set(id, recent);
    if (this.said.size > 500) this.said.delete(this.said.keys().next().value);
    const flood = recent.filter((one) => now - one.time < FLOOD.within).length >= FLOOD.messages;
    const same = m.content.length > 3 ? recent.filter((one) => one.content === m.content) : [];
    if (!flood && same.length < REPEAT.messages) return;
    this.said.delete(id);
    punish(new Discord(this.env, { requests: 15, seconds: 25 }), { guildId: this.place.guildId, logId: this.place.logId, userId: id, messages: flood ? recent : same })
      .catch((error) => console.error(`Spam: ${error.message}`));
  }

  // The trap and raids, one at a time
  async check() {
    if (this.checking) {
      this.again = true;
      return;
    }
    this.checking = true;
    try {
      do {
        this.again = false;
        const discord = new Discord(this.env, { requests: 30, seconds: 25 });
        const base = `/guilds/${this.place.guildId}`;
        const [guild, channels] = await Promise.all([discord.get(base), discord.get(`${base}/channels`)]);
        await guard(discord, { guild, channels, app: this.app, joined: this.recent().length });
      } while (this.again);
    } catch (error) {
      console.error(`Live check: ${error.message}`);
    } finally {
      this.checking = false;
    }
  }
}
