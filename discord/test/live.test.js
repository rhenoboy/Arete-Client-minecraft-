import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';
import { BOT_PERMISSIONS } from '../src/layout.js';
import { changeWaves } from '../src/hello.js';
import { Live } from '../src/live.js';
import { BOT, GUILD, HELPER, OWNER, PLAYER, fakeDiscord } from './fake-discord.js';

// The live connection with a stand-in for Discord's gateway
async function start(t) {
  const discord = await fakeDiscord({ botPermissions: BOT_PERMISSIONS });
  const { world } = discord;
  const db = new DatabaseSync(':memory:');
  const sockets = [];
  const env = {
    OUT: true, DISCORD_TOKEN: 'good', DISCORD_API: discord.url,
    openSocket: (url) => {
      const socket = Object.assign(new EventTarget(), {
        url, sent: [], send: (data) => socket.sent.push(JSON.parse(data)), close: () => { socket.closed = true; },
        say: (message) => socket.dispatchEvent(new MessageEvent('message', { data: JSON.stringify(message) })),
        event: (type, d) => socket.say({ op: 0, s: sockets.length * 100 + socket.sent.length, t: type, d }),
        end: (code) => socket.dispatchEvent(Object.assign(new Event('close'), { code, reason: '' })),
      });
      sockets.push(socket);
      return socket;
    },
  };
  const sql = { exec: (query, ...values) => {
    const statement = db.prepare(query);
    return { toArray: () => statement.all(...values), ...(query.startsWith('SELECT') ? {} : statement.run(...values)) };
  } };
  const live = new Live({ storage: { sql } }, env);
  t.after(() => {
    clearInterval(live.heart);
    discord.close();
  });
  world.channels.push(
    { id: '1', name: '💬・general', type: 0, permission_overwrites: [] }, { id: '2', name: '🚫・dont-type-here', type: 0, permission_overwrites: [] },
    { id: '3', name: '🧹・bot-log', type: 0, permission_overwrites: [] },
  );
  world.guild.system_channel_id = '1';
  const place = { guildId: GUILD, ownerId: OWNER, trapId: '2', logId: '3', teamId: '77' };
  const look = async () => {
    const { lostFor, ...now } = await (await live.fetch(new Request('https://live/look', { method: 'POST', body: JSON.stringify(place) }))).json();
    if (now.connected) assert.ok(lostFor < 1000);
    return now;
  };
  const stats = async (user = '') => (await live.fetch(new Request(`https://live/stats${user && `?user=${user}`}`))).json();
  const hello = (socket) => socket.say({ op: 10, d: { heartbeat_interval: 40_000 } });
  const join = () => {
    hello(sockets.at(-1));
    sockets.at(-1).event('READY', { session_id: 's1', resume_gateway_url: 'wss://again' });
    sockets.at(-1).event('GUILD_CREATE', {
      id: GUILD, owner_id: OWNER, afk_channel_id: '9', member_count: 12,
      presences: [{ user: { id: OWNER }, status: 'dnd' }, { user: { id: PLAYER }, status: 'online' }, { user: { id: BOT }, status: 'online' }],
      voice_states: [{ user_id: OWNER, channel_id: '5' }, { user_id: PLAYER, channel_id: '9' }],
    });
  };
  let n = 0;
  const message = (who, content, more = {}) => ({
    id: String((BigInt(Date.now() - 1420070400000) << 22n) + BigInt(n++)), guild_id: GUILD, channel_id: '1', type: 0, content,
    author: { id: who }, member: { roles: who === HELPER ? ['77'] : [] }, timestamp: new Date().toISOString(), ...more,
  });
  const say = (...args) => {
    const m = message(...args);
    world.messages.push(m);
    sockets.at(-1).event('MESSAGE_CREATE', m);
    return m;
  };
  return { discord, world, live, sockets, look, stats, join, hello, say, db, place };
}
const until = async (check) => {
  for (let i = 0; i < 100 && !check(); i++) await sleep(20);
  assert.ok(check());
};

test('the profile shows only real numbers', async (t) => {
  const { look, join, sockets, place, live } = await start(t);
  await look();
  join();
  const texts = () => sockets[0].sent.filter(({ op }) => op === 2 || op === 3).map(({ op, d }) => (op === 2 ? d.presence : d).activities[0].state);
  await look();
  assert.deepEqual(texts(), ['Become your best.']);
  place.downloads = 12;
  await look();
  delete place.downloads;
  await look();
  assert.deepEqual(texts().slice(1), ['12 downloads'], 'said once, and remembered when GitHub is silent');
  place.playing = 1;
  await look();
  place.playing = 134;
  await look();
  place.playing = 0;
  await look();
  assert.deepEqual(texts().slice(2), ['1 player online!', '134 players online!', '12 downloads']);
  live.env.OUT = false;
  await look();
  assert.equal(texts().at(-1), 'Coming soon');
});

test('the video is posted once, and again only when Discord refused it', async (t) => {
  const { live, world } = await start(t);
  live.env.ASSETS = { fetch: async (url) => new Response(readFileSync(new URL(`../public${new URL(url).pathname}`, import.meta.url))) };
  const ask = async () => (await live.fetch(new Request('https://live/video', { method: 'POST', body: '{"channelId":"1"}' }))).json();
  live.env.DISCORD_TOKEN = 'bad';
  assert.match((await ask()).error, /401/);
  live.env.DISCORD_TOKEN = 'good';
  assert.ok((await ask()).id);
  assert.deepEqual(await ask(), {});
  assert.equal(world.messages.length, 1);
  assert.ok(world.uploads[0].bytes.length < 10 * 1024 * 1024, 'Discord takes 10 MB');
  assert.deepEqual(world.messages[0].allowed_mentions, { parse: ['everyone'] });
  assert.match(JSON.stringify(world.messages[0].components), /attachment:.*coming-soon\.mp4.*See the website/);
  assert.deepEqual(world.refused, []);
});

test('everyone has one vote for an idea', async (t) => {
  const { live } = await start(t);
  const vote = async (idea, user) => (await (await live.fetch(new Request('https://live/vote', { method: 'POST', body: JSON.stringify({ idea, user }) }))).json()).amount;
  assert.deepEqual([await vote('1', 'a'), await vote('1', 'b'), await vote('2', 'a'), await vote('1', 'a')], [1, 2, 1, 1]);
});

test('a channel gets a new name at once, but never three times in 10 minutes', async (t) => {
  const { live } = await start(t);
  const may = async () => (await (await live.fetch(new Request('https://live/name', { method: 'POST', body: '{"channel":"7"}' }))).json()).may;
  const later = (minutes) => live.sql.exec("UPDATE facts SET value = value - ? WHERE name LIKE 'named%'", minutes * 60_000);
  assert.deepEqual([await may(), await may()], [true, false]);
  later(3);
  assert.deepEqual([await may(), await may()], [true, false]);
  later(4);
  assert.equal(await may(), false);
  later(4);
  assert.equal(await may(), true);
});

test('it remembers what was made once', async (t) => {
  const { live } = await start(t);
  const made = async (body) => (await (await live.fetch(new Request('https://live/made', { method: 'POST', body: JSON.stringify(body) }))).json()).made;
  assert.equal(await made({ name: 'a' }), false);
  assert.equal(await made({ name: 'a', done: true }), true);
  assert.equal(await made({ name: 'a' }), true);
  assert.equal(await made({ name: 'b' }), false);
});

test('it knows who is online and in voice, and counts for the last 30 days', async (t) => {
  const { look, stats, join, sockets, say, live, db, world } = await start(t);
  assert.deepEqual(await look(), { connected: false });
  assert.match(sockets[0].url, /^wss:\/\/gateway\.discord\.gg\/\?v=10/);
  join();
  assert.equal(sockets[0].sent[0].op, 2);
  assert.ok(world.app.flags & (1 << 19) && world.app.flags & (1 << 13));
  assert.deepEqual(await look(), { connected: true, online: 1, idle: 0, dnd: 1, voice: 1 });
  assert.equal(sockets.length, 1);
  sockets[0].event('PRESENCE_UPDATE', { guild_id: GUILD, user: { id: PLAYER }, status: 'idle', activities: [{ type: 4, name: 'Custom Status' }, { type: 0, name: 'Minecraft' }] });
  sockets[0].event('PRESENCE_UPDATE', { guild_id: GUILD, user: { id: OWNER }, status: 'offline' });
  sockets[0].event('PRESENCE_UPDATE', { guild_id: 'other', user: { id: '8' }, status: 'online' });
  assert.deepEqual(await look(), { connected: true, online: 0, idle: 1, dnd: 0, voice: 1 });

  live.voice.get(OWNER).since -= 90_000;
  sockets[0].event('VOICE_STATE_UPDATE', { guild_id: GUILD, user_id: OWNER, channel_id: null });
  assert.equal((await look()).voice, 0);
  say(PLAYER, 'hi 🔥🔥 <:arete:123>');
  say(PLAYER, 'more', { channel_id: '4' });
  say(PLAYER, 'again');
  say(HELPER, 'yes');
  say(BOT, 'not me');
  const all = await stats();
  assert.equal(all.messages, 4);
  assert.equal(all.voice, 90);
  assert.deepEqual(all.writers.map((w) => [w.name, w.amount]), [[PLAYER, 3], [HELPER, 1]]);
  assert.deepEqual(all.emoji[0], { name: '🔥', amount: 2 });
  const one = await stats(PLAYER);
  assert.deepEqual([one.messages, one.voice, one.status, one.playing, one.channels[0].name], [3, 0, 'idle', 'Minecraft', '1']);

  db.exec('UPDATE stats SET day = day - 31');
  live.setFact('cleaned', 0);
  assert.equal((await stats()).messages, 0);
  await look();
  assert.equal(db.prepare('SELECT COUNT(*) AS n FROM stats').get().n, 0);
});

test('the trap and floods are stopped at once, but never the team', async (t) => {
  const { look, join, say, world, sockets } = await start(t);
  await look();
  join();
  say(PLAYER, 'buy', { channel_id: '2' });
  await until(() => world.timeouts[PLAYER]);
  await until(() => !world.messages.some((m) => m.content === 'buy'));
  world.timeouts = {};

  for (let i = 0; i < 10; i++) {
    say(HELPER, 'same text');
    say(OWNER, 'same text');
  }
  for (let i = 0; i < 3; i++) say(PLAYER, 'same text');
  await sleep(100);
  assert.deepEqual(world.timeouts, {});
  say(PLAYER, 'same text');
  await until(() => world.messages.filter((m) => m.author.id === PLAYER).length === 0);
  assert.ok(Date.parse(world.timeouts[PLAYER]) < Date.now() + 601_000);
  assert.match(JSON.stringify(world.messages.at(-1).components), /Stopped for spam/);

  for (let i = 0; i < 10; i++) sockets[0].event('GUILD_MEMBER_ADD', { guild_id: GUILD, user: { id: String(3000 + i) }, roles: [] });
  await until(() => world.incidents.invites_disabled_until);
  assert.deepEqual(world.refused, []);
});

test('everyone who joins gets one welcome, with their own face', async (t) => {
  const { look, join, world, sockets, place } = await start(t);
  world.channels.push({ id: '4', name: '🌱・new-members', type: 0, permission_overwrites: [] });
  place.rooms = { hello: '4', rules: '5', roles: '6', general: '1' };
  world.app.interactions_endpoint_url = 'https://bot.test/interactions';
  await look();
  join();
  const cards = () => world.messages.filter((m) => m.channel_id === '4');
  const come = (user) => sockets[0].event('GUILD_MEMBER_ADD', { guild_id: GUILD, user, roles: [] });
  come({ id: '3001', avatar: 'abc' });
  await until(() => cards().length === 1);
  const words = JSON.stringify(cards()[0].components);
  assert.match(words, /bot\.test\/hello-2\.jpg.*<@3001>.*member \*\*13\*\*.*<#5>.*<#6>.*<#1>.*avatars\/3001\/abc\.png.*"wave"/);
  sockets[0].event('GUILD_MEMBER_REMOVE', { guild_id: GUILD, user: { id: '3001' } });
  come({ id: '3001', avatar: 'abc' });
  come({ id: '3002', bot: true });
  await sleep(100);
  assert.equal(cards().length, 1, 'not twice, and not for bots');
  come({ id: '3003', avatar: null });
  await until(() => cards().length === 2);
  assert.match(JSON.stringify(cards()[1].components), /member \*\*15\*\*.*embed\/avatars\/0\.png/);
  const { components, flags } = cards()[1];
  assert.match(JSON.stringify(changeWaves({ message: { components, flags } }, 3).components), /Wave {2}3/);
  assert.deepEqual(world.refused, []);
});

test('a lost connection goes on where it was, and never logs in too often', async (t) => {
  const { look, join, hello, sockets, live } = await start(t);
  await look();
  join();
  sockets[0].say({ op: 7 });
  assert.ok(sockets[0].closed);
  assert.deepEqual(live.now(), { connected: false });
  await until(() => sockets.length === 2);
  assert.match(sockets[1].url, /^wss:\/\/again/);
  hello(sockets[1]);
  assert.deepEqual([sockets[1].sent[0].op, sockets[1].sent[0].d.session_id], [6, 's1']);
  sockets[1].event('RESUMED', {});
  assert.equal(live.now().connected, true);
  assert.equal(live.fact('logins'), 1);

  // Discord does not know the session any more
  sockets[1].say({ op: 9, d: false });
  await look();
  hello(sockets[2]);
  assert.equal(sockets[2].sent[0].op, 2);
  assert.equal(live.fact('logins'), 2);

  live.setFact('logins', 150);
  sockets[2].end(1006);
  await look();
  assert.equal(sockets.length, 3);
  live.setFact('logins', 5);
  await look();
  sockets[3].end(4014);
  await look();
  assert.equal(sockets.length, 4, 'waits an hour when Discord says no');
});
test('who gets early access or falls in the trap hears it in a DM', async (t) => {
  const { look, join, say, world, sockets, place } = await start(t);
  place.earlyIds = ['88', '89'];
  await look();
  join();
  const dms = (who) => world.messages.filter((m) => m.channel_id === `dm-${who}`).map((m) => JSON.stringify(m.components));
  const roles = (who, list) => sockets.at(-1).event('GUILD_MEMBER_UPDATE', { guild_id: GUILD, user: { id: who }, roles: list });
  roles(PLAYER, []);
  roles(PLAYER, ['88']);
  roles(PLAYER, ['88', '5']);
  await until(() => dms(PLAYER).length);
  await sleep(100);
  assert.equal(dms(PLAYER).length, 1);
  assert.match(dms(PLAYER)[0], new RegExp(`Welcome to early access.*early:${GUILD}`));
  roles(PLAYER, []);
  roles(PLAYER, ['88']);
  await until(() => dms(PLAYER).length === 2);

  const log = () => JSON.stringify(world.messages.filter((m) => m.channel_id === '3').map((m) => m.components));
  world.closedDms.add(HELPER);
  roles(HELPER, ['88']);
  await until(() => /<@1002> got the role, but their DMs are closed/.test(log()));

  say(PLAYER, 'buy', { channel_id: '2' });
  await until(() => dms(PLAYER).length === 3 && /Caught in the trap/.test(log()));
  assert.match(dms(PLAYER)[2], new RegExp(`muted for 28 days.*mistake:${GUILD}`));
  assert.ok(world.app.flags & (1 << 15), 'Discord tells the bot about roles');
  assert.deepEqual(world.refused, []);
});

test('the AI helper answers in its own channel, and knows its limits', async (t) => {
  const { look, join, say, world, place, live } = await start(t);
  place.askId = '4';
  await look();
  join();
  const asked = [];
  let answer = 'Press Play. @everyone';
  live.env.AI = { run: async (model, { messages }) => {
    asked.push(messages);
    if (answer instanceof Error) throw answer;
    return { choices: [{ message: { content: answer } }] };
  } };
  const answers = () => world.messages.filter((m) => m.message_reference);
  const ask = async (words, more) => {
    const before = answers().length;
    for (const talk of live.helper.talks.values()) talk.last = 0;
    say(PLAYER, words, { channel_id: '4', ...more });
    await until(() => answers().length > before);
    await sleep(20);
    return JSON.stringify(answers().at(-1).components);
  };
  say(PLAYER, 'How do I start?');
  assert.match(await ask('How do I start?'), /Press Play\.".*AI answer.*Open a ticket/);
  assert.deepEqual(answers()[0].allowed_mentions, { parse: [], replied_user: false });
  await ask('And then?');
  assert.deepEqual(asked[1].map((m) => m.role), ['system', 'user', 'assistant', 'user'], 'it remembers what it just said');
  // Too fast, and people who talk to each other
  say(PLAYER, 'Hello?', { channel_id: '4' });
  await until(() => world.reactions?.length);
  say(HELPER, 'I know that', { channel_id: '4', referenced_message: { author: { id: PLAYER } } });
  answer = new Error('4006: you have used up your daily free allocation');
  assert.match(await ask('One more'), /out of answers for today/);
  answer = new Error('no capacity');
  assert.match(await ask('One more, please'), /can't answer right now/);
  assert.equal(asked.length, 4);
  live.add(PLAYER, 'ask', '', 11);
  assert.match(await ask('Again'), /a lot of questions/);
  for (const talk of live.helper.talks.values()) talk.last = 0;
  say(PLAYER, 'And again', { channel_id: '4' });
  await sleep(50);
  assert.equal(asked.length, 4);
  assert.deepEqual(world.refused, []);
});

test('the role Shakespeare needs a day with the tag, and goes away with it', async (t) => {
  const { look, join, world, sockets, place, live } = await start(t);
  Object.assign(place, { writerId: '90', tags: true });
  const tag = (guild, on = true) => ({ identity_guild_id: guild, identity_enabled: on, tag: 'ART' });
  world.tags = { [PLAYER]: tag(GUILD), [HELPER]: tag('other') };
  await look();
  join();
  await look();
  const write = async (action, id = PLAYER) => (await live.fetch(new Request('https://live/writer', { method: 'POST', body: JSON.stringify({ user: { id }, action }) }))).json();
  const change = (primary_guild, roles = ['90'], id = PLAYER) => sockets.at(-1).event('GUILD_MEMBER_UPDATE', { guild_id: GUILD, user: { id, primary_guild }, roles });
  await until(() => live.fact(`tag ${PLAYER}`));
  assert.equal(live.fact(`tag ${HELPER}`), undefined);
  assert.equal((await write('ask')).ready, false);
  live.setFact(`tag ${PLAYER}`, Date.now() - 25 * 3_600_000);
  change(tag(GUILD), []);
  assert.equal((await write('apply')).ready, true);
  assert.equal((await write('apply')).ready, false, 'one application at a time');
  assert.equal((await write('take')).asked, true);
  assert.equal((await write('take')).asked, false, 'one decision');
  await write('yes');
  world.members[PLAYER] = ['90'];
  // Discord says nothing, or took the tags of the whole server away
  change(undefined);
  change(tag(null, null));
  live.place.tags = false;
  change(null);
  assert.equal((await write('ask')).has, true);
  live.place.tags = true;
  change(tag(GUILD, false));
  await until(() => world.messages.some((m) => m.channel_id === '3'));
  assert.deepEqual(world.members[PLAYER], []);
  assert.match(JSON.stringify(world.messages.find((m) => m.channel_id === `dm-${PLAYER}`).components), /took the tag ART off/);
  // The five days count, also with the tag on again
  change(tag(GUILD), []);
  live.setFact(`tag ${PLAYER}`, Date.now() - 25 * 3_600_000);
  const state = await write('ask');
  assert.equal(state.ready, false);
  assert.ok(state.from - Date.now() > 4.9 * 86_400_000);
  live.setFact(`wait ${PLAYER}`, Date.now() - 1);
  assert.equal((await write('ask')).ready, true);
  assert.deepEqual(world.refused, []);
});
