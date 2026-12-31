import assert from 'node:assert/strict';
import { createCipheriv, createHash, randomBytes } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { afterEach, test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';
import { DatabaseSync } from 'node:sqlite';
import { Builds } from '../src/builds.js';
import { PART } from '../src/early.js';
import { BOT_PERMISSIONS, CATEGORIES, LAUNCH, LOOK, OUT, P, PANELS, WEBSITE } from '../src/layout.js';
import { Panel } from '../src/panel.js';
import { Shared } from '../src/shared.js';
import { downloads, releaseMessage } from '../src/releases.js';
import worker, { forgetApp } from '../src/worker.js';
import { BOT, GUILD, HELPER, OWNER, PLAYER, fakeDiscord } from './fake-discord.js';

// Every button in a message, wherever it is
const buttons = (part) => [part, ...(part.components ?? []).flatMap(buttons), ...(part.accessory ? [part.accessory] : [])].filter((c) => c.type === 2);
const plain = (name) => name.replace(/[^\w-]/g, '');

const NAMES = CATEGORIES.flatMap((c) => [...(c.name ? [c.name] : []), ...c.channels.map((x) => x.name)]);
const NUMBERS = ['👥 Members: 12', '🟢 –  ⛔ –  🌙 –', '🔊 In voice: –'];

const snowflake = (ageMs, n = 0) => String((BigInt(Date.now() - ageMs - 1420070400000) << 22n) + BigInt(n));

let open = [];
afterEach(() => {
  for (const stop of open) stop();
  open = [];
});

// What the live connection remembers of the first messages in the channels
function panels(env, { ready = {} }) {
  env.ready ??= new Map();
  for (const [id, print] of Object.entries(ready)) env.ready.set(id, { print, at: Date.now() });
  return Response.json({ known: Object.fromEntries(env.ready) });
}

// The memory of the live connection: what the bot made before
function remember(env) {
  const made = {};
  env.LIVE = { idFromName: () => 'x', get: () => ({ fetch: async (url, { body } = {}) => {
    if (url.endsWith('/panels')) return panels(env, JSON.parse(body));
    if (!url.endsWith('/made')) return Response.json({ connected: false, lostFor: 0 });
    const { name, done } = JSON.parse(body);
    if (done) made[name] = true;
    return Response.json({ made: Boolean(made[name]) });
  } }) };
  return made;
}

// Runs the Worker behind a normal web server, connected to the fake Discord
async function start({ permissions = BOT_PERMISSIONS, token = 'good', out = true } = {}) {
  forgetApp();
  const discord = await fakeDiscord({ botPermissions: permissions });
  const { world } = discord;
  const pending = [];
  const env = {
    OUT: out, DISCORD_TOKEN: token, DISCORD_API: discord.url, GITHUB_API: discord.url, GITHUB_WEB: discord.url,
    ASSETS: { fetch: async (url) => new Response(readFileSync(new URL(`../public${new URL(url).pathname}`, import.meta.url))) },
    LIVE: { idFromName: () => 'x', get: () => ({ fetch: async (url, { body } = {}) => (url.endsWith('/panels') ? panels(env, JSON.parse(body)) : new Response('')) }) },
  };
  const server = createServer(async (request, response) => {
    const chunks = [];
    for await (const chunk of request) chunks.push(chunk);
    const answer = await worker.fetch(new Request(`http://${request.headers.host}${request.url}`, {
      method: request.method, headers: request.headers, body: chunks.length ? Buffer.concat(chunks) : undefined,
    }), env, { waitUntil: (promise) => pending.push(promise) });
    response.writeHead(answer.status, Object.fromEntries(answer.headers));
    response.end(Buffer.from(await answer.arrayBuffer()));
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  open.push(discord.close, () => {
    server.closeAllConnections();
    server.close();
  });
  const settle = async () => {
    while (pending.length) await pending.pop();
    return world.replies.at(-1)?.content ?? '';
  };
  const address = `http://127.0.0.1:${server.address().port}`;
  const home = await fetch(`${address}/`);
  return {
    discord, world, env, address, home, settle,
    tick: (minute = 0) => worker.scheduled({ scheduledTime: minute * 60_000 }, env),
    // A whole server takes a few runs, and the last one puts the numbers in
    build: async () => {
      for (let run = 0; run < 14; run++) await worker.scheduled({}, env);
    },
    press: async (...args) => {
      const first = await discord.press(...args);
      return first.data?.content ?? settle();
    },
    command: async (...args) => {
      const first = await discord.command(...args);
      return first.data?.content ?? settle();
    },
    channel: (name) => world.channels.find((c) => c.type !== 4 && plain(c.name) === name),
    // The first message of a channel
    panel: (key) => world.messages.find((m) => JSON.stringify(m.components).includes(`banner-${key}.gif`)),
    role: (name) => world.roles.find((r) => r.name === name),
  };
}

test('opening the page connects the bot, and Discord accepts the address', async () => {
  const { world, home, address, discord } = await start();
  assert.equal(home.status, 200);
  assert.match(await home.text(), new RegExp(`permissions=${BOT_PERMISSIONS}`));
  assert.equal(world.app.interactions_endpoint_url, `${address}/interactions`);
  assert.deepEqual(world.commands.map((c) => c.name), ['setup', 'download', 'early-access', 'panel']);
  assert.equal((await discord.deliver({ type: 1 }, true)).status, 401);
  assert.equal((await fetch(`${address}/interactions`, { method: 'POST', body: '{"type":1}' })).status, 401);
});

test('a wrong or missing token is explained', async () => {
  const wrong = await start({ token: 'bad' });
  assert.match(await wrong.home.text(), /token klopt niet/);
  const none = await start({ token: '' });
  assert.match(await none.home.text(), /DISCORD_TOKEN/);
  await none.tick();
});

test('an empty server is built by itself, and no run costs more than the free plan allows', async () => {
  const { world, tick, channel, role, address, panel } = await start();
  for (let run = 0; run < 8; run++) {
    world.requests.length = 0;
    await tick();
    assert.ok(world.requests.length <= 48, `${world.requests.length} requests`);
  }
  assert.deepEqual(world.refused, []);
  assert.deepEqual(world.channels.map((c) => c.name), [NAMES[0], ...NUMBERS, ...NAMES.slice(4)]);
  assert.equal(world.rules.length, 5);
  assert.equal(world.guild.verification_level, 2);
  assert.ok(world.app.flags & (1 << 19) && world.app.flags & (1 << 13) && world.app.flags & (1 << 23));
  assert.match(world.guild.banner, /^data:image\/jpeg;base64,\/9j/);
  assert.equal(world.guild.system_channel_id, channel('new-members').id);
  assert.equal(world.guild.system_channel_flags & 1, 1);
  assert.equal(BigInt(role('@everyone').permissions) & P.MentionEveryone, 0n);
  assert.deepEqual(world.members[OWNER], [role('Founder').id]);
  assert.ok(world.members[BOT].includes(role('Official bot').id));
  assert.ok(world.profile.banner);
  assert.match(world.app.description, /clean and fast/);

  const denied = (name) => BigInt(channel(name).permission_overwrites.find((o) => o.id === GUILD)?.deny ?? 0);
  assert.ok(denied('welcome') & P.SendMessages);
  assert.ok(denied('help') & P.SendMessages);
  assert.ok(denied('team-chat') & P.ViewChannel);
  assert.ok(denied('bot-log') & P.ViewChannel);
  assert.equal(denied('mc-chat'), 0n);
  assert.equal(world.messages.length, Object.keys(PANELS).length);
  for (const key of Object.keys(PANELS)) {
    const url = panel(key).components[0].components[0].items[0].media.url;
    assert.match(url, new RegExp(`^${address}/banner-${key}\\.gif\\?look=\\d+$`));
    assert.ok(existsSync(new URL(`../public/banner-${key}.gif`, import.meta.url)));
  }
  assert.ok(role('Founder').colors.secondary_color);
  assert.doesNotMatch(JSON.stringify(world.messages), /undefined/);
});

test('a finished server is left alone, and /setup adds nothing twice', async () => {
  const { world, tick, build, command, channel } = await start();
  await build();
  channel('mc-chat').name = 'mc-chat🔥';
  channel('mc-mods').name = 'MC mods';
  const count = () => [world.channels.length, world.roles.length, world.messages.length, world.rules.length];
  const before = count();
  world.requests.length = 0;
  await tick();
  assert.ok(world.requests.every((r) => r.startsWith('GET')), world.requests.join());
  assert.match(await command('setup', OWNER), /already in place[\s\S]*ready/);
  assert.deepEqual(count(), before);
  assert.ok(!world.requests.some((r) => r.startsWith('DELETE')));
  assert.ok(world.channels.some((c) => c.name === 'mc-chat🔥'), 'a name that rheno chose stays');
});

test('a server with the first look gets the new one, and keeps its channels', async () => {
  const { world, env, tick, build, channel, role, panel } = await start();
  await build();
  // Back to how the first version left it
  const added = ['rules', 'pings', 'is-it-safe'];
  world.channels = world.channels.filter((c) => !added.includes(plain(c.name)) && !NUMBERS.includes(c.name) && !/soon/i.test(c.name));
  for (const c of world.channels) c.name = c.name.replace(/^[^\w]+/, '').replace(/^welcome$/, 'start-here');
  channel('bot-log').topic = 'What the spam filter stopped.';
  role('Founder').colors = { primary_color: 0xf4b942 };
  const before = { channels: world.channels.map((c) => c.id), start: channel('start-here').id };
  const old = (id, channelId, custom_id) => ({ id, channel_id: channelId, author: { id: BOT }, embeds: [{ title: 'Old' }], components: [{ type: 1, components: [{ type: 2, custom_id }] }] });
  world.messages = [old('70', before.start, 'ping:1'), old('71', channel('help').id, 'ticket-open:1')];
  world.channels.unshift({ id: '9', name: 'jk', type: 0 });
  world.emojis = [];
  env.ready.clear();

  for (let run = 0; run < 14; run++) {
    world.requests.length = 0;
    await tick();
    assert.ok(world.requests.length <= 48, `${world.requests.length} requests`);
  }
  assert.ok(world.requests.every((r) => r.startsWith('GET')), 'finished');
  assert.deepEqual(world.refused, []);
  assert.equal(channel('welcome').id, before.start);
  for (const id of before.channels) assert.ok(world.channels.some((c) => c.id === id));
  const names = [NAMES[0], ...NUMBERS, ...NAMES.slice(4)];
  assert.deepEqual(world.channels.filter((c) => c.id !== '9').sort((a, b) => a.position - b.position).map((c) => c.name), names);
  assert.equal(world.channels.find((c) => c.id === '9').name, 'jk');
  assert.equal(panel('welcome').id, '70');
  assert.deepEqual(panel('welcome').embeds, []);
  assert.equal(panel('help').id, '71');
  assert.equal(world.messages.length, Object.keys(PANELS).length);
  assert.ok(role('Founder').colors.secondary_color);
  assert.doesNotMatch(JSON.stringify(world.messages), /undefined/);
});

test('the apps get their own categories, the old one becomes info, and the plans are told once', async () => {
  const { world, env, build, tick, channel, role } = await start();
  const made = remember(env);
  const isNew = (c) => /\b(mc|rblx|sp)\b|Arete Client/.test(c.name);
  await build();
  const info = world.channels.find((c) => c.type === 4 && c.name.endsWith('Info'));
  world.channels = world.channels.filter((c) => !isNew(c));
  info.name = '✨ Arete';
  channel('bot-log').topic = 'Look 14.';
  role('Early access MC').name = 'Early access';
  const early = role('Early access').id;
  await build();
  assert.equal(role('Early access MC').id, early);
  assert.equal(role('Early access'), undefined);
  assert.equal(info.name, '📚 Info');
  assert.deepEqual(world.channels.filter((c) => c.type === 4).sort((a, b) => a.position - b.position).map((c) => c.name), CATEGORIES.flatMap((c) => c.name ?? []));
  assert.equal(channel('welcome').parent_id, info.id);
  // The coming channels first had no sign of their own. They get it, and stay the same channels
  const soon = world.channels.filter((c) => c.type !== 4 && c.name.startsWith('👀soon👀'));
  for (const c of soon) c.name = c.name.replace(/👀soon👀[^・]*/u, '👀soon👀');
  channel('bot-log').topic = 'Look 15.';
  await build();
  assert.equal(soon.find((c) => c.name.endsWith('sp-releases')).name, '👀soon👀🚀・sp-releases');
  assert.ok(soon.every((c) => world.channels.includes(c) && !c.name.startsWith('👀soon👀・')));
  assert.equal(world.channels.filter(isNew).length, 3 + 8 + 7 + 6);
  assert.ok(world.channels.filter((c) => /sp\b/i.test(c.name)).every((c) => /👀.?soon.?👀/i.test(c.name)));
  // An app that comes out loses SOON, and keeps its channels
  const out = world.channels.find((c) => c.name === '🚀・rblx-releases');
  const group = world.channels.find((c) => c.id === out.parent_id);
  [out.name, group.name] = ['👀soon👀🚀・rblx-releases', '🧱 Arete Client RBLX 👀 SOON 👀'];
  const howMany = world.channels.length;
  channel('bot-log').topic = 'Look 21.';
  await build();
  assert.deepEqual([out.name, group.name, world.channels.length], ['🚀・rblx-releases', '🧱 Arete Client RBLX', howMany]);
  const plans = () => world.messages.filter((m) => JSON.stringify(m.components).includes('getting bigger'));
  await tick(4);
  await tick(9);
  assert.equal(plans().length, 1);
  assert.equal(plans()[0].channel_id, channel('announcements').id);
  assert.ok(made['plans of the new apps']);
  assert.doesNotMatch(JSON.stringify(plans()), /undefined|null\//);
  assert.deepEqual(world.refused, []);
});

test('the app for Discord goes away, but not where people wrote something', async () => {
  const { world, build, channel, role } = await start();
  await build();
  const parent = { id: '600', name: '👾 Arete Client DC 👀 SOON 👀', type: 4, position: 90 };
  const add = (id, name) => world.channels.push({ id, name, type: 0, parent_id: '600' });
  world.channels.push(parent);
  add('601', '👀soon👀📌・about-dc');
  add('602', '👀soon👀💬・dc-chat');
  world.roles.push({ id: '610', name: 'DC pings', position: 1, permissions: '0' }, { id: '611', name: 'My DC friends', position: 1, permissions: '0' });
  world.messages.push(
    { id: '700', channel_id: '601', author: { id: BOT, bot: true }, type: 0 }, { id: '701', channel_id: '602', author: { id: PLAYER }, type: 0 },
    { id: '702', channel_id: channel('announcements').id, author: { id: BOT, bot: true }, type: 0, components: [{ type: 10, content: 'Arete is getting bigger: Arete Client DC' }] },
  );
  const has = (id) => world.channels.some((c) => c.id === id);
  channel('bot-log').topic = 'Look 22.';
  await build();
  assert.deepEqual(['600', '601', '602'].map(has), [true, false, true]);
  assert.equal(role('DC pings'), undefined);
  assert.ok(role('My DC friends'));
  const news = JSON.stringify(world.messages.find((m) => m.id === '702'));
  assert.match(news, /getting bigger.*Arete Client SP/);
  assert.doesNotMatch(news, /Client DC/);
  world.messages = world.messages.filter((m) => m.id !== '701');
  channel('bot-log').topic = 'Look 22.';
  await build();
  assert.deepEqual(['600', '602'].map(has), [false, false]);
  assert.deepEqual(world.refused, []);
});

test('the roles get their icons and their order, and what a person made stays', async () => {
  const { world, env, build, tick, role, channel } = await start();
  const made = remember(env);
  const order = () => [...world.roles].sort((a, b) => b.position - a.position || (BigInt(a.id) < BigInt(b.id) ? -1 : 1)).map((r) => r.name);
  await build();
  const bot = role('Arete Client');
  bot.tags = { bot_id: BOT };
  const ours = ['Founder', 'Artist', 'Team', 'Official bot', 'Creator', 'Shakespeare', 'Bug hunter', 'All early access', 'Early access MC', 'Early access RBLX', 'Early access SP', 'Release pings', 'News pings', 'MC pings', 'RBLX pings', 'SP pings'];
  // As long as one of them is above the bot, it does not try
  const top = bot.position;
  const before = order();
  role('Founder').position = top + 1;
  await tick(1);
  assert.equal(order()[0], 'Founder');
  assert.deepEqual(made, {});
  role('Founder').position = before.length - 1 - before.indexOf('Founder');
  await tick(1);
  assert.deepEqual(order(), ['Arete Client', ...ours, '@everyone']);
  assert.ok(world.roles.every((r) => !r.icon), 'not enough boosts');
  for (const name of ['Artist', 'Creator', 'Bug hunter', 'Early access MC']) assert.equal(role(name).permissions, '0');

  // The next look, in a server with more boosts and with roles of its own
  world.guild.features.push('ROLE_ICONS');
  world.roles = world.roles.filter((r) => !['Early access MC', 'All early access'].includes(r.name));
  role('Artist').colors = { primary_color: 1 };
  world.roles.push({ id: '90', name: 'Friends', position: 4.5, permissions: '0' }, { id: '91', name: 'Server Booster', position: 0.7, permissions: '0', managed: true, tags: { bot_id: undefined, premium_subscriber: null }, colors: { primary_color: 0xf47fff } });
  bot.position += 2;
  const above = order().slice(0, order().indexOf('Friends')).length;
  channel('bot-log').topic = 'An older look';
  for (const name of Object.keys(made)) delete made[name];
  for (let run = 0; run < 10; run++) await tick();
  await tick(1);
  assert.deepEqual(world.refused, []);
  assert.deepEqual(order().filter((name) => ours.includes(name)), ours);
  assert.equal(order().indexOf('Friends'), above);
  // It does that once: what a person changes later stays
  [role('Artist').position, role('Creator').position] = [role('Creator').position, role('Artist').position];
  const chosen = order();
  await tick(6);
  assert.deepEqual(order(), chosen);
  for (const name of ['Founder', 'Team', 'Official bot', 'Early access MC', 'All early access', 'Server Booster']) assert.ok(role(name).icon, name);
  assert.equal(role('Artist').colors.primary_color, 1);
  assert.equal(role('Artist').icon, undefined);
  assert.equal(role('Server Booster').colors.primary_color, 0xaebbd0);
});

test('a bug report comes from a form, gets its own thread, and the team says how far it is', async () => {
  const { world, build, press, channel, panel, discord, settle, role } = await start();
  await build();
  const { id } = channel('bug-reports');
  assert.equal(buttons(panel('bugs')).length, 3);
  const form = await discord.press('bug-new:game', PLAYER, id);
  assert.equal(form.data.components.length, 5);
  assert.ok(form.data.components.every((c) => c.label.length <= 45 && (c.description ?? '').length <= 100));
  world.files['/files/a'] = Buffer.from('picture');
  const files = { 7: { filename: 'my shot.png', content_type: 'image/png', size: 7, url: `${discord.url}/files/a` }, 8: { filename: 'x.zip', size: 9e9, url: `${discord.url}/files/b` } };
  const send = async (more = {}) => {
    await discord.submit('bug-send:game', PLAYER, { title: 'It closes', version: ['26.3'], did: 'I pressed Play', happened: 'It closed', files: ['7', '8'], ...more }, id, files);
    await settle();
    return world.replies.at(-1).content;
  };
  assert.match(await send({ did: 'join discord.gg/abc' }), /invite/);
  assert.match(await send(), /It is in/);
  assert.match(await send(), /Wait a minute/);
  const report = world.messages.filter((m) => m.channel_id === id).at(-1);
  const [thread] = world.threads;
  assert.equal(thread.id, report.id);
  assert.deepEqual(world.uploads.map((u) => [u.to, u.name]), [[thread.id, '1-my_shot.png']]);
  assert.match(JSON.stringify(world.messages.at(-1)), /1 of the files did not fit/);

  assert.match(await press('bug-state:fixed', PLAYER, id, { message: report }), /Only the team/);
  world.members[HELPER].push(role('Team').id);
  const changed = await discord.press('bug-state:fixed', HELPER, id, { message: { ...report, id: report.id } });
  await settle();
  assert.equal(changed.type, 7);
  assert.match(JSON.stringify(changed.data.components), /Status\*\*  Fixed/);
  assert.match(JSON.stringify(world.messages.at(-1).components), /<@1001> this is fixed/);
  assert.ok(thread.archived);
  assert.match(JSON.stringify((await discord.press('quick', PLAYER, id)).data), /Quick answers/);
  assert.deepEqual(world.refused, []);
});

test('an idea comes from a form, gets votes, and the team says how far it is', async () => {
  const { world, env, build, press, channel, panel, discord, settle, role } = await start();
  await build();
  const { id } = channel('ideas');
  assert.equal(buttons(panel('ideas')).length, 5);
  const form = await discord.press('idea-new:game', PLAYER, id);
  assert.ok(form.data.components.length <= 5 && form.data.components.every((c) => c.label.length <= 45 && (c.description ?? '').length <= 100));
  await discord.submit('idea-send:game', PLAYER, { title: 'More colors', what: 'Pick your own', how: 'Press one', why: 'It is mine', files: [] }, id);
  await settle();
  const idea = world.messages.filter((m) => m.channel_id === id).at(-1);
  assert.match(JSON.stringify(idea.components), /More colors.*For in the game.*Pick your own.*Open for votes.*Idea of <@1001>/);
  assert.equal(world.threads.length, 1);
  assert.match(await press('idea-vote', HELPER, id, { message: idea }), /can't count your vote now/);
  env.LIVE = { idFromName: () => 'x', get: () => ({ fetch: async () => Response.json({ amount: 7 }) }) };
  const voted = await discord.press('idea-vote', HELPER, id, { message: idea });
  assert.equal(voted.type, 7);
  assert.match(JSON.stringify(voted.data.components), /I want this {2}7/);
  assert.match(await press('idea-state:planned', PLAYER, id, { message: idea }), /Only the team/);
  world.members[HELPER].push(role('Team').id);
  const changed = await discord.press('idea-state:planned', HELPER, id, { message: { ...idea, components: voted.data.components } });
  await settle();
  assert.match(JSON.stringify(changed.data.components), /Status\*\*  Planned.*I want this {2}7/);
  assert.match(JSON.stringify(world.messages.at(-1).components), /<@1001> your idea is planned/);
  assert.ok(!world.threads[0].archived);
  assert.deepEqual(world.refused, []);
});

test('an open bug channel becomes one for reports, without losing what is in it', async () => {
  const { world, build, tick, channel } = await start();
  await build();
  const bugs = channel('bug-reports');
  bugs.permission_overwrites = [];
  channel('bot-log').topic = 'Look 3.';
  world.messages.push({ id: '9999', channel_id: bugs.id, content: 'an old report', author: { id: PLAYER } });
  for (let i = 0; i < 3; i++) await tick();
  assert.ok(BigInt(bugs.permission_overwrites.find((o) => o.id === GUILD).deny) & P.SendMessages);
  assert.ok(BigInt(bugs.permission_overwrites.find((o) => o.id === BOT).allow) & P.CreatePublicThreads);
  assert.ok(world.messages.some((m) => m.id === '9999'));
  assert.deepEqual(world.refused, []);
});

test('once the owner turns Community on, the bot fills in the rest, once', async () => {
  const { world, build, tick, channel } = await start();
  await build();
  assert.deepEqual([world.guild.explicit_content_filter, world.guild.default_message_notifications], [2, 1]);
  assert.equal(world.guild.rules_channel_id, undefined);
  world.guild.features.push('COMMUNITY');
  const count = [world.channels.length, world.messages.length, world.rules.length];
  world.requests.length = 0;
  await tick();
  assert.ok(world.requests.length <= 48);
  assert.equal(world.guild.rules_channel_id, channel('rules').id);
  assert.equal(world.guild.public_updates_channel_id, channel('team-chat').id);
  assert.equal(world['welcome-screen'].welcome_channels.length, 5);
  assert.ok(world['welcome-screen'].welcome_channels.every((c) => c.channel_id && c.description.length <= 42));
  assert.equal(world['member-verification'].form_fields[0].values.length, 5);
  assert.deepEqual([world.channels.length, world.messages.length, world.rules.length], count);
  assert.deepEqual(world.refused, []);
  world.requests.length = 0;
  await tick();
  assert.ok(world.requests.every((r) => r.startsWith('GET')), world.requests.join());
});

test('a server that rheno filled is only changed by /setup', async () => {
  const { world, tick, command } = await start();
  world.channels.push({ id: '9', name: 'my-own', type: 0 });
  await tick();
  assert.equal(world.channels.length, 1);
  assert.match(await command('setup', PLAYER), /Only the owner/);
  assert.equal(world.channels.length, 1);
  assert.match(await command('setup', OWNER), /go on by myself/);
  for (let run = 0; run < 8; run++) await tick();
  assert.match(await command('setup', OWNER), /already in place[\s\S]*ready/);
  assert.equal(world.channels[0].name, 'my-own');
});

test('a build that is cut off goes on in the next run', async () => {
  const { world, tick, role } = await start();
  world.slowDown = 30;
  await tick();
  assert.equal(role('Founder'), undefined);
  for (let run = 0; run < 8; run++) await tick();
  assert.ok(role('Founder'));
  const names = world.channels.map((c) => c.name);
  assert.equal(new Set(names).size, names.length);
  assert.equal(world.messages.length, Object.keys(PANELS).length);
});

test('/setup says which permission is missing', async () => {
  const { world, command } = await start({ permissions: BOT_PERMISSIONS & ~P.ManageRoles });
  assert.match(await command('setup', OWNER), /ManageRoles/);
  assert.equal(world.channels.length, 0);
});

test('a new look only changes the messages that are different', async () => {
  const { world, env, build, channel, panel } = await start();
  await build();
  const [id] = [channel('rules').id];
  env.ready.set(id, { print: 1, at: 0 });
  panel('rules').components = [{ type: 17, components: [{ type: 10, content: 'old banner-rules.gif /banner-rules.gif' }] }];
  channel('bot-log').topic = 'Look 1.';
  world.requests.length = 0;
  await build();
  const about = (method) => world.requests.filter((one) => one.startsWith(method) && /\/messages/.test(one));
  assert.equal(about('PATCH').length, 1);
  assert.equal(about('POST').length, 0);
  assert.match(JSON.stringify(panel('rules')), /1\. /);
  assert.match(channel('bot-log').topic, new RegExp(`Look ${LOOK}\\.`));
});

test('a build that is not possible does not stop the rest of the bot', async () => {
  const { world, build, tick, channel } = await start();
  await build();
  channel('bot-log').topic = 'Look 1.';
  world.roles.find((r) => r.name === 'Arete Client').permissions = String(BOT_PERMISSIONS & ~P.ManageRoles);
  world.messages.push({ id: snowflake(1000), type: 0, channel_id: channel('dont-type-here').id, content: 'spam', author: { id: PLAYER }, timestamp: new Date().toISOString() });
  await tick(1);
  assert.ok(world.timeouts[PLAYER]);
});

test('ping buttons turn a role on and off', async () => {
  const { world, build, press, role, panel } = await start();
  await build();
  const [button] = buttons(panel('roles'));
  assert.match(await press(button.custom_id, PLAYER, '1'), /are on/);
  assert.deepEqual(world.members[PLAYER], [role('Release pings').id]);
  assert.match(await press(button.custom_id, PLAYER, '1'), /are off/);
  assert.deepEqual(world.members[PLAYER], []);
});

const openAs = async (discord, settle, form, channelId, fields = {}, files = {}) => {
  await discord.submit(form, PLAYER, { question: 'It closes', version: ['26.3'], files: Object.keys(files), ...fields }, channelId, files);
  await settle();
};

test('a ticket is a private channel, opens once, and only the right people can close it', async () => {
  const { world, build, press, channel, role, panel, discord, settle } = await start();
  await build();
  const help = channel('help');
  const { custom_id: button } = buttons(panel('help'))[0];
  const form = await discord.press(button, PLAYER, help.id);
  assert.equal(form.type, 9);
  await openAs(discord, settle, form.data.custom_id, help.id);
  assert.match(world.replies.at(-1).content, /is open/);
  const ticket = channel('ticket-player');
  assert.match(ticket.topic, /^Crash or won't start/);
  assert.equal(ticket.parent_id, help.parent_id);
  const of = (id) => ticket.permission_overwrites.find((o) => o.id === id);
  assert.ok(BigInt(of(GUILD).deny) & P.ViewChannel);
  for (const id of [PLAYER, role('Team').id, BOT]) assert.ok(BigInt(of(id).allow) & P.ViewChannel);
  const hello = world.messages.at(-1);
  assert.deepEqual(hello.allowed_mentions, { parse: [], users: [PLAYER], roles: [role('Team').id] });
  assert.match(await press(button, PLAYER, help.id), /already have/);

  assert.match(await press('ticket-take', PLAYER, ticket.id), /Only the team/);
  const { custom_id: close } = buttons(hello)[1];
  assert.match(await press(close, HELPER, ticket.id), /Only the team/);
  assert.match(await press(close.replace('close', 'close-now'), HELPER, ticket.id), /Only the team/);
  const ask = await discord.press(close, PLAYER, ticket.id);
  assert.equal(ask.data.flags, 32768 | 64);
  assert.ok(world.channels.includes(ticket), 'nothing is deleted before the second button');
});

// A ticket with a conversation in it
async function startTicket(says = () => {}) {
  const all = await start();
  await all.build();
  const { world, channel, discord, settle } = all;
  await openAs(discord, settle, 'ticket-send:signin', channel('help').id, { question: 'My first question' });
  const ticket = channel('ticket-player');
  const say = (who, content, extra) => world.messages.push({
    id: snowflake(1000, world.messages.length), channel_id: ticket.id, type: 0, content, attachments: [], embeds: [],
    author: { id: who, username: who === PLAYER ? 'player' : 'helper', global_name: who === PLAYER ? 'Steve' : 'Alex' }, ...extra,
  });
  says(say, all);
  const close = async () => {
    await discord.press(`ticket-close-now:${PLAYER}`, PLAYER, ticket.id);
    await settle();
  };
  return { ...all, ticket, say, close };
}

test('closing a ticket sends the whole conversation as a PDF, and then deletes the channel', async () => {
  const jpeg = Buffer.from('ffd8ffc0000b080010002001011100ffd9', 'hex');
  const { world, ticket, close, channel, discord } = await startTicket((say, { world: w, discord: d }) => {
    w.files['/files/shot'] = jpeg;
    w.files['/files/log'] = Buffer.from('the log');
    for (let i = 0; i < 130; i++) say(PLAYER, `line ${i}`);
    say(HELPER, `Hi <@${PLAYER}> 😀 Привет 日本`, { mentions: [{ id: PLAYER, username: 'player', global_name: 'Steve' }] });
    say(PLAYER, '', { attachments: [
      { filename: 'shot.png', content_type: 'image/png', width: 32, height: 16, size: 9, url: `${d.url}/files/none`, proxy_url: `${d.url}/files/shot?ex=1` },
      { filename: 'latest log.txt', content_type: 'text/plain', size: 7, url: `${d.url}/files/log`, proxy_url: `${d.url}/files/none` },
    ] });
  });
  await close();
  assert.deepEqual(world.refused, []);
  assert.ok(!world.channels.includes(ticket));
  const sent = (to) => world.uploads.filter((u) => u.to === to);
  assert.deepEqual(sent(`dm-${PLAYER}`).map((u) => u.name), ['ticket-player.pdf', '1-latest_log.txt', 'ticket.txt']);
  assert.equal(sent(channel('ticket-logs').id).length, 3);
  assert.ok(sent(`dm-${PLAYER}`)[1].bytes.equals(Buffer.from('the log')));
  assert.match(sent(`dm-${PLAYER}`)[2].bytes.toString(), /Alex: Hi @Steve 😀 Привет 日本/);
  assert.match(sent(`dm-${PLAYER}`)[2].bytes.toString(), /^.*Steve: My first question/, 'the form is in it too');
  const pdf = sent(`dm-${PLAYER}`)[0].bytes;
  assert.ok(pdf.includes(jpeg));
  // The table at the end says exactly where everything starts
  const raw = pdf.toString('latin1');
  const table = Number(raw.match(/startxref\n(\d+)/)[1]);
  assert.ok(raw.startsWith('xref', table));
  raw.slice(table).match(/\d{10} 00000 n/g).forEach((line, i) => assert.ok(raw.startsWith(`${i + 1} 0 obj`, Number(line.slice(0, 10)))));
  assert.ok(discord.url);
});

test('a conversation is never deleted before it is saved', async () => {
  const closed = await startTicket((say) => say(PLAYER, 'hello'));
  closed.world.closedDms.add(PLAYER);
  await closed.close();
  assert.equal(closed.world.uploads.filter((u) => !u.to.startsWith('dm-')).length, 1, 'the team has it');
  assert.ok(!closed.world.channels.includes(closed.ticket));

  const nowhere = await startTicket((say) => say(PLAYER, 'hello'));
  nowhere.world.closedDms.add(PLAYER);
  nowhere.world.channels = nowhere.world.channels.filter((c) => !c.name.includes('ticket-logs'));
  await nowhere.close();
  assert.ok(nowhere.world.channels.includes(nowhere.ticket));
  assert.match(JSON.stringify(nowhere.world.replies.at(-1)), /left everything as it is/);

  const long = await startTicket((say) => { for (let i = 0; i < 1100; i++) say(PLAYER, 'x'); });
  await long.close();
  assert.ok(long.world.channels.includes(long.ticket));
});

test('without the live connection, the trap and raids are looked at every minute', async () => {
  const { world, build, tick, channel, role } = await start();
  await build();
  world.members[HELPER].push(role('Team').id);
  const trap = channel('dont-type-here').id;
  const say = (who, place, type = 0, n = world.messages.length) => world.messages.push({
    id: snowflake(1000, n), type, channel_id: place, content: 'spam', author: { id: who }, timestamp: new Date().toISOString(),
  });
  say(PLAYER, trap);
  say(PLAYER, channel('mc-chat').id);
  say(HELPER, trap);
  say(OWNER, trap);
  await tick(1);
  assert.ok(Date.parse(world.timeouts[PLAYER]) > Date.now() + 27 * 86_400_000);
  assert.deepEqual(Object.keys(world.timeouts), [PLAYER], 'never the team or the owner');
  assert.equal(world.messages.filter((m) => m.content === 'spam').length, 0);
  assert.ok(world.messages.some((m) => m.channel_id === trap), 'the text in the trap stays');

  const come = (id) => { world.members[id] = []; world.joined[id] = new Date().toISOString(); };
  for (let i = 0; i < 9; i++) come(String(3000 + i));
  await tick(2);
  assert.equal(world.incidents.invites_disabled_until, undefined);
  come('3010');
  await tick(3);
  assert.ok(Date.parse(world.incidents.invites_disabled_until) > Date.now());
  const count = world.messages.length;
  await tick(4);
  assert.equal(world.messages.length, count, 'said once');
  assert.deepEqual(world.refused, []);
});

test('the numbers at the top follow the server, and are never guessed', async () => {
  const { world, build, tick, env } = await start();
  await build();
  const names = () => world.channels.filter((c) => /^[👥🟢🔊]/u.test(c.name) && c.type === 2).map((c) => c.name);
  assert.deepEqual(names(), NUMBERS);
  let live = { connected: true, online: 3, dnd: 1, idle: 2, voice: 4 };
  env.LIVE = { idFromName: () => 'x', get: () => ({ fetch: async () => Response.json(live) }) };
  await tick(1);
  assert.deepEqual(names(), ['👥 Members: 12', '🟢 3  ⛔ 1  🌙 2', '🔊 In voice: 4']);
  live = { connected: false, lostFor: 30_000 };
  await tick(6);
  assert.equal(names()[2], '🔊 In voice: 4', 'a short break changes nothing');
  live = { connected: false, lostFor: 3_600_000 };
  await tick(2);
  assert.equal(names()[2], '🔊 In voice: 4', 'Discord allows a new name only now and then');
  await tick(6);
  assert.deepEqual(names(), NUMBERS);
});

test('downloads count the installer only, and are unknown without GitHub', () => {
  const file = (name, download_count) => ({ name, download_count });
  assert.equal(downloads([{ assets: [file('Arete-Client-Setup.exe', 5), file('notes.txt', 90)] }, { assets: [file('Setup.exe', 2)] }]), 7);
  assert.equal(downloads([{ name: 'from the feed' }]), undefined);
  assert.equal(downloads([]), undefined);
});

test('only recent releases are posted, once, and ping only who asked', async () => {
  const { world, tick, build, discord, channel, role } = await start();
  await build();
  const posted = () => world.messages.filter((m) => m.channel_id === channel('releases').id).slice(1);
  world.releases = [discord.release(3), discord.release(2, 1), discord.release(1, 10), { ...discord.release(4), draft: true }];
  await tick();
  await tick();
  assert.deepEqual(posted().map((m) => m.components[0].components[0].content.match(/Arete \d/)[0]), ['Arete 2', 'Arete 3']);
  assert.deepEqual(posted()[0].allowed_mentions, { parse: [], roles: [role('Release pings').id] });
});

test('as long as Arete is not out, no release is posted, and an early post goes away', async () => {
  const { world, env, tick, build, discord, channel, command } = await start();
  await build();
  const about = () => world.messages.filter((m) => m.channel_id === channel('releases').id);
  world.releases = [discord.release(1)];
  await tick();
  assert.equal(about().length, 2);
  env.OUT = false;
  channel('bot-log').topic = 'Look 3.';
  await build();
  await tick();
  // The build looks at OUT in the layout, so after the launch an early post is not taken away any more
  assert.equal(about().length, OUT ? 2 : 1);
  assert.match(JSON.stringify(about()[0].components), /banner-releases/);
  world.messages = world.messages.filter((m) => m !== about()[1]);
  assert.match(await command('download', PLAYER), /not out yet/);
  // On the day itself, also a release of weeks ago is posted once
  env.OUT = true;
  world.releases = [discord.release(2, 20), discord.release(1, 30)];
  await tick();
  await tick();
  assert.equal(about().length, 2);
  assert.match(JSON.stringify(about()[1].components), /Arete 2/);
});

test('/download gives the newest version, or says there is none', async () => {
  const { world, command, discord } = await start();
  assert.match(await command('download', PLAYER), /no public release yet/);
  world.releases = [discord.release(1)];
  await command('download', PLAYER);
  assert.match(world.replies.at(-1).components[0].components[0].content, /Arete 1/);
  const direct = releaseMessage({ ...discord.release(1), assets: [{ name: 'A.exe', browser_download_url: 'https://github.com/x/A.exe' }] });
  assert.equal(buttons(direct)[0].url, 'https://github.com/x/A.exe');
  await sleep(0);
});

test('when GitHub says there were too many requests, the feed on its website is used', async () => {
  const { world, build, tick, channel } = await start();
  await build();
  const entry = (tag, title, content) => `<entry><id>tag:github.com,2008:Repository/1/${tag}</id><updated>${new Date().toISOString()}</updated>
    <link rel="alternate" type="text/html" href="https://github.com/x/releases/tag/${tag}"/><title>${title}</title><content type="html">${content}</content></entry>`;
  world.feed = `<?xml version="1.0"?><feed><title>Releases</title>${entry('v2', 'Arete 2 &amp; more', '&lt;h2&gt;New&lt;/h2&gt;&lt;ul&gt;&lt;li&gt;Faster &amp;amp; rounder&lt;/li&gt;&lt;/ul&gt;')}${entry('v1', 'v1', 'No content.')}</feed>`;
  await tick();
  await tick();
  const posted = world.messages.filter((m) => m.channel_id === channel('releases').id).slice(1);
  assert.equal(posted.length, 1);
  assert.equal(posted[0].components[0].components[0].content, '## [Arete 2 & more](https://github.com/x/releases/tag/v2)');
  assert.equal(posted[0].components[0].components[1].content, 'New\n- Faster & rounder');
});

// A built server with one helper in the team, and a way to press buttons of the admin panel
async function startAdmin() {
  const all = await start();
  await all.build();
  const { world, discord, settle, role } = all;
  world.members[HELPER].push(role('Team').id);
  const use = async (customId, who = HELPER, more = {}) => {
    const first = await discord.press(customId, who, '1', more);
    const before = world.replies.length;
    if (first.type !== 9) await settle();
    return { first, last: JSON.stringify(world.replies.length > before || !first.data?.components ? world.replies.at(-1) ?? first : first.data) };
  };
  const logged = () => JSON.stringify(world.messages.filter((m) => m.channel_id === all.channel('bot-log').id).at(-1)?.components ?? '');
  return { ...all, use, logged };
}

test('the admin panel is hidden, and its buttons only work for the team', async () => {
  const { world, channel, panel, discord } = await startAdmin();
  const place = channel('admin-panel');
  assert.equal(panel('admin').channel_id, place.id);
  assert.ok(BigInt(place.permission_overwrites.find((o) => o.id === GUILD).deny) & P.ViewChannel);
  const before = world.requests.length;
  const ids = [...buttons(panel('admin')).map((b) => b.custom_id), `admin:timeout:${OWNER}:600`, `admin:team:${PLAYER}:on`, `admin:role:${PLAYER}:on`, 'admin:lock-now:on', 'admin:clean-now:1:50', 'admin:news-post:ping', 'admin:event-make:0:86400'];
  for (const id of ids) assert.match((await discord.press(id, PLAYER, '1')).data.content, /Only the team/);
  assert.match((await discord.submit('admin:news-preview', PLAYER, { title: 'a', text: 'b' })).data.content, /Only the team/);
  assert.equal(world.requests.length, before);
});

test('news is shown first, and then posted with or without a ping', async () => {
  const { world, discord, use, channel, role, logged } = await startAdmin();
  assert.equal((await use('admin:news')).first.type, 9);
  const preview = await discord.submit('admin:news-preview', HELPER, { title: 'Big news', text: 'Hi @everyone', link: 'https://example.com/a' });
  assert.equal(preview.data.flags, 32768 | 64);
  const posted = () => world.messages.filter((m) => m.channel_id === channel('announcements').id);
  const count = posted().length;
  // Discord numbers every part of a message
  const message = JSON.parse(JSON.stringify(preview.data), (key, value) => (value?.type ? { ...value, id: 1 } : value));
  await use('admin:news-post:quiet', HELPER, { message });
  assert.equal(posted().length, count + 1);
  assert.deepEqual(posted().at(-1).allowed_mentions, { parse: [] });
  assert.equal(posted().at(-1).flags, 32768);
  assert.doesNotMatch(JSON.stringify(posted().at(-1).components), /Only you|admin:|"id"/);
  await use('admin:news-post:ping', HELPER, { message });
  assert.deepEqual(posted().at(-1).allowed_mentions, { parse: [], roles: [role('News pings').id] });
  assert.match(logged(), /posted news/);
  // Or about one app, for who follows that one
  const app = await discord.submit('admin:news-preview', HELPER, { place: ['rblx'], title: 'Roblox', text: 'Hi', link: '' });
  const ping = buttons(app.data).find((b) => b.label.includes('ping'));
  await use(ping.custom_id, HELPER, { message: app.data });
  assert.equal(world.messages.findLast((m) => JSON.stringify(m).includes('## Roblox')).channel_id, world.channels.find((c) => c.name.endsWith('rblx-news')).id);
  assert.deepEqual(world.messages.findLast((m) => JSON.stringify(m).includes('## Roblox')).allowed_mentions, { parse: [], roles: [role('RBLX pings').id] });
  const wrong = await discord.submit('admin:news-preview', HELPER, { title: 'a', text: 'b', link: 'javascript:alert(1)' });
  assert.ok(!buttons(wrong.data).some((b) => b.style === 5));
});

test('an event is shown first, and then made with a picture and a link', async () => {
  const { world, discord, use, logged, tick } = await startAdmin();
  const fields = { title: 'Arete is here', text: 'Clean and fast.', link: 'https://example.com', starts: ['0'], lasts: ['86400'] };
  const form = (await use('admin:event')).first;
  assert.deepEqual(form.data.components.map((c) => c.component.custom_id), Object.keys(fields));
  const preview = await discord.submit('admin:event-preview', HELPER, fields);
  assert.match(JSON.stringify(preview.data), /\/event\.jpg.*Arete is here.*Clean and fast.*Starts now/);
  const message = JSON.parse(JSON.stringify(preview.data), (key, value) => (value?.type ? { ...value, id: 1 } : value));
  const [make] = buttons(preview.data).filter((b) => b.custom_id?.startsWith('admin:event-make'));
  assert.match((await use(make.custom_id, HELPER, { message })).last, /turn on \*\*Create Events/);
  assert.equal(world.events.length, 0);
  world.mayMakeEvents = true;
  assert.match((await use(make.custom_id, HELPER, { message })).last, /discord\.com\/events\//);
  const [event] = world.events;
  assert.deepEqual([event.name, event.description, event.entity_metadata.location, event.status], ['Arete is here', 'Clean and fast.', 'https://example.com', 2]);
  assert.equal(Date.parse(event.scheduled_end_time) - Date.parse(event.scheduled_start_time), 86_400_000);
  assert.match(logged(), /made the event/);
  const wrong = await discord.submit('admin:event-preview', HELPER, { ...fields, link: 'javascript:alert(1)' });
  assert.match(JSON.stringify(wrong.data), /has to start with https/);
  const later = await discord.submit('admin:event-preview', HELPER, { ...fields, starts: ['86400'] });
  assert.match(JSON.stringify(later.data), /Starts <t:/);
  const always = await discord.submit('admin:event-preview', HELPER, { ...fields, link: '', lasts: ['always'] });
  assert.match(JSON.stringify(always.data), /arete-client\.rhenoboy.*stays until someone ends it/);
  await use('admin:event-make:0:always', HELPER, { message: always.data });
  const days = (one) => (Date.parse(one.scheduled_end_time) - Date.now()) / 86_400_000;
  assert.ok(days(world.events[1]) > 29);
  for (const one of world.events) one.scheduled_end_time = new Date(Date.parse(one.scheduled_end_time) - 20 * 86_400_000).toISOString();
  world.events[1].scheduled_start_time = new Date(Date.now() - 20 * 86_400_000).toISOString();
  const short = world.events[0].scheduled_end_time;
  await tick(7);
  assert.ok(days(world.events[1]) > 29, 'an event that lasts always gets a new end');
  assert.equal(world.events[0].scheduled_end_time, short);
});

test('coming soon runs until the launch, and "is out" waits until Arete is really out', { skip: OUT || !LAUNCH }, async (t) => {
  const { world, env, build, tick } = await start();
  await build();
  env.OUT = false;
  const made = remember(env);
  const launch = Date.parse(LAUNCH);
  let now = launch - 40 * 3_600_000;
  t.mock.method(Date, 'now', () => now);
  const at = (one, key) => Date.parse(one[`scheduled_${key}_time`]);
  const get = (name) => world.events.find((e) => e.name === name);

  await tick(1);
  assert.equal(world.events.length, 0);
  const mine = world.roles.find((r) => r.name === 'Arete Client');
  mine.tags = { bot_id: BOT };
  mine.permissions = String(BigInt(mine.permissions) | (1n << 44n));
  world.mayMakeEvents = true;
  // The one that the bot made before, which started at the launch
  world.events.push({ id: '700', name: 'Arete is coming soon', creator_id: BOT, status: 1, scheduled_start_time: LAUNCH, scheduled_end_time: new Date(launch + 86_400_000).toISOString(), entity_metadata: { location: 'https://github.com' } });
  await tick(1);
  await tick(2);
  assert.equal(world.events.length, 2);
  const [coming, here] = [get('Arete is coming soon'), get('Arete is out')];
  assert.equal(coming.id, '700');
  assert.equal(coming.status, 2);
  assert.equal(at(coming, 'end'), launch);
  assert.equal(here.status, 1);
  assert.equal(at(here, 'start'), launch);
  for (const one of world.events) assert.equal(one.entity_metadata.location, WEBSITE);

  // Started by hand: only the end changes
  for (const name of Object.keys(made)) delete made[name];
  coming.scheduled_start_time = LAUNCH;
  await tick(3);
  assert.ok(at(coming, 'end') > at(coming, 'start'));
  coming.scheduled_end_time = LAUNCH;

  // The launch is there, but Arete is not out
  for (now = launch - 5 * 60_000; now < launch + 40 * 60_000; now += 60_000) {
    await tick(1);
    assert.ok(at(here, 'start') > now && at(coming, 'end') > now);
  }
  assert.equal(here.status, 1);
  assert.equal(coming.status, 2);
  env.OUT = true;
  await tick(1);
  assert.equal(here.status, 2);
  assert.ok(at(here, 'end') - now > 29 * 86_400_000);
  assert.equal(coming.status, 3);
  assert.equal(world.events.length, 2);

  world.events = [];
  await tick(1);
  assert.equal(world.events.length, 0, 'deleted by a person, so it stays away');
  assert.deepEqual(world.refused, []);
});

test('the team can mute, but only the owner touches the team', async () => {
  const { world, use, role, logged } = await startAdmin();
  const card = (await use('admin:member', HELPER, { values: [PLAYER] })).last;
  assert.match(card, /admin:timeout:1001:600/);
  assert.doesNotMatch(card, /admin:team/);
  await use(`admin:timeout:${PLAYER}:3600`);
  assert.ok(Math.abs(Date.parse(world.timeouts[PLAYER]) - Date.now() - 3_600_000) < 10_000);
  assert.match(logged(), /muted <@1001> for 1 hour/);
  await use(`admin:timeout:${PLAYER}:0`);
  assert.equal(world.timeouts[PLAYER], null);

  await use(`admin:team:${PLAYER}:on`);
  assert.deepEqual(world.members[PLAYER], []);
  await use(`admin:team:${PLAYER}:on`, OWNER);
  assert.deepEqual(world.members[PLAYER], [role('Team').id]);
  await use(`admin:timeout:${PLAYER}:600`);
  assert.equal(world.timeouts[PLAYER], null);
  await use(`admin:team:${PLAYER}:off`, OWNER);
  assert.deepEqual(world.members[PLAYER], []);
  assert.match((await use(`admin:timeout:${OWNER}:600`, OWNER)).last, /does not let me/);

  // What Discord would refuse is not offered, and the panel says why
  const about = async (id, who = OWNER) => (await use('admin:member', who, { values: [id] })).last;
  assert.match(await about(OWNER), /This is you, the owner/);
  assert.doesNotMatch(await about(OWNER), /admin:(timeout|team)/);
  world.roles.push({ id: '88', name: 'VIP', permissions: '0', position: 90 });
  world.members[PLAYER].push('88');
  assert.match(await about(PLAYER), /drag <@&2001> above it/);
  const team = role('Team');
  team.position = 80;
  assert.match(await about(HELPER), new RegExp(`drag <@&2001> above <@&${team.id}>`));
  assert.doesNotMatch(await about(HELPER), /admin:(timeout|team)/);
  team.position = 0.5;
  world.members[HELPER] = [team.id];
  assert.match(await about(HELPER), /admin:team:1002:off/);
  assert.doesNotMatch(await about(PLAYER), /admin:timeout/);
});

test('roles are given and taken, but nobody hands out more than they may', async () => {
  const { world, use, role, logged } = await startAdmin();
  const [team, bot] = [role('Team'), world.roles.find((r) => r.name === 'Arete Client')];
  bot.managed = true;
  team.position = 5;
  bot.position = 40;
  world.members[HELPER] = [team.id];
  const add = (id, name, position, permissions = '0') => world.roles.push({ id, name, position, permissions });
  add('81', 'Tester', 1);
  add('82', 'Admins', 2, '8');
  add('83', 'VIP', 7);
  add('84', 'Boss', 42);
  const about = async (id, who = HELPER) => (await use('admin:roles-of', who, { values: [id] })).last;
  const give = (who, id, way, value) => use(`admin:role:${id}:${way}`, who, { values: [value] });

  const seen = await about(PLAYER);
  assert.match(seen, /"value":"81"/);
  assert.doesNotMatch(seen, new RegExp(`"value":"(82|83|84|${team.id}|${bot.id}|${GUILD})"`));
  await give(HELPER, PLAYER, 'on', '81');
  assert.deepEqual(world.members[PLAYER], ['81']);
  assert.match(logged(), /gave <@1001> the role <@&81>/);
  assert.match(await about(PLAYER), /role:1001:off/);
  for (const id of ['82', '83', '84', team.id, bot.id]) assert.match((await give(HELPER, PLAYER, 'on', id)).last, /can't give or take/);
  assert.deepEqual(world.members[PLAYER], ['81']);
  await give(HELPER, PLAYER, 'off', '81');
  assert.deepEqual(world.members[PLAYER], []);

  // Not the roles of the owner, or of someone as high as yourself
  assert.match(await about(OWNER), /not below you/);
  world.members[PLAYER] = [team.id];
  assert.match(await about(PLAYER), /not below you/);
  assert.match(await about(BOT, OWNER), /This is a bot/);

  const all = await about(PLAYER, OWNER);
  for (const id of ['81', '82', '83']) assert.match(all, new RegExp(`"value":"${id}"`));
  assert.doesNotMatch(all, /"value":"84"/);
  assert.match(all, /can't give <@&84>/);
  await give(OWNER, PLAYER, 'on', '82');
  assert.deepEqual(world.members[PLAYER], [team.id, '82']);
  assert.match((await give(HELPER, OWNER, 'on', '81')).last, /can't give or take/);
});

test('cleaning up asks first, and keeps old, pinned and own messages', async () => {
  const { world, use, channel, logged } = await startAdmin();
  const { id } = channel('mc-mods');
  const say = (age, n, extra) => world.messages.push({ id: snowflake(age, n), channel_id: id, author: { id: PLAYER }, ...extra });
  say(20 * 86_400_000, 1);
  say(5000, 2, { pinned: true });
  for (let n = 3; n < 15; n++) say(1000, n);
  const count = () => world.messages.filter((m) => m.channel_id === id && m.author.id === PLAYER).length;
  assert.match((await use(`admin:clean:${id}:10`)).last, /can't be undone/);
  assert.equal(count(), 14);
  await use(`admin:clean-now:${id}:10`);
  assert.equal(count(), 4);
  await use(`admin:clean-now:${id}:50`);
  assert.equal(count(), 2);
  assert.ok(world.messages.some((m) => m.channel_id === id && m.author.id === BOT));
  assert.match(logged(), /deleted 2 messages/);
  await use(`admin:slow:${id}:30`);
  assert.equal(channel('mc-mods').rate_limit_per_user, 30);
});

test('the lock stops everyone but the team, and opens again', async () => {
  const { world, use, channel, role } = await startAdmin();
  const of = (name, id) => channel(name).permission_overwrites.find((o) => o.id === id);
  const rules = JSON.stringify(channel('rules').permission_overwrites);
  assert.match((await use('admin:lock')).last, /admin:lock-now:on/);
  assert.equal(of('mc-chat', GUILD), undefined);
  await use('admin:lock-now:on');
  assert.ok(BigInt(of('bug-reports', GUILD).deny) & P.SendMessagesInThreads);
  assert.ok(BigInt(of('ideas', GUILD).deny) & P.SendMessagesInThreads);
  for (const name of ['mc-chat', 'mc-mods']) {
    assert.ok(BigInt(of(name, GUILD).deny) & P.SendMessages, name);
    assert.ok(BigInt(of(name, role('Team').id).allow) & P.SendMessages, name);
  }
  assert.match((await use('admin:lock')).last, /admin:lock-now:off/);
  await use('admin:lock-now:off');
  assert.equal(of('mc-chat', GUILD).deny, '0');
  assert.ok(BigInt(of('bug-reports', GUILD).deny) & P.SendMessages, 'only the bot posts there');
  assert.ok(BigInt(of('bug-reports', GUILD).allow) & P.SendMessagesInThreads);
  assert.equal(JSON.stringify(channel('rules').permission_overwrites), rules);
  assert.deepEqual(world.refused, []);
});

test('open tickets, stats, and what works without the live connection', async () => {
  const { use, channel, world, discord, settle } = await startAdmin();
  assert.match((await use('admin:tickets')).last, /No open tickets/);
  await openAs(discord, settle, 'ticket-send:other', channel('help').id);
  assert.match((await use('admin:tickets')).last, /Open tickets: 1/);
  assert.match((await use('admin:stats')).last, /\*\*12\*\* members.*\*\*1\*\* open tickets.*can't reach/);
  assert.match((await use('admin:stats-of', HELPER, { values: [PLAYER] })).last, /Account made.*Joined.*Boosts since.*HypeSquad Bravery, Active Developer.*Roles.*321 messages ever/s);
  await use('admin:invites:pause');
  assert.ok(Date.parse(world.incidents.invites_disabled_until) > Date.now());
  await use('admin:invites:open');
  assert.equal(world.incidents.invites_disabled_until, null);
  world.timeouts[PLAYER] = 'x';
  await use(`admin:free:${PLAYER}`);
  assert.equal(world.timeouts[PLAYER], null);
});

// The bot with the database of the live connection
async function startEarly() {
  const all = await startAdmin();
  const { world, env, role, discord, settle } = all;
  const made = remember(env);
  const other = env.LIVE.get();
  const db = new DatabaseSync(':memory:');
  const sql = { exec: (query, ...values) => {
    const rows = db.prepare(query).all(...values);
    return { toArray: () => rows };
  } };
  const builds = new Builds(sql);
  const shared = new Shared(sql, `${env.DISCORD_API}/files`);
  env.LIVE.get = () => ({ fetch: (url, init) => (/^\/(early|shared)/.test(new URL(url).pathname)
    ? (new URL(url).pathname.startsWith('/early') ? builds : shared).fetch(new Request(url, { ...init, duplex: 'half' }), new URL(url)) : other.fetch(url, init)) });
  world.members[PLAYER].push(role('Early access MC').id);
  const dms = (who) => world.messages.filter((m) => m.channel_id === `dm-${who}`);
  const linkIn = (body) => buttons({ components: body.components }).find((b) => b.url)?.url;
  // Puts a file in, like the page does
  const put = async (version, bytes) => {
    await discord.submit('admin:early-link', OWNER, { version });
    await settle();
    const url = linkIn(world.replies.at(-1));
    const parts = Math.ceil(bytes.length / PART);
    for (let n = 0; n < parts; n++) {
      const answer = await fetch(`${url}/${n}`, { method: 'PUT', body: bytes.subarray(n * PART, (n + 1) * PART) });
      if (!answer.ok) return { url, answer };
    }
    return { url, answer: await fetch(url, { method: 'POST', body: JSON.stringify({ size: bytes.length, parts }) }) };
  };
  return { ...all, made, builds, dms, linkIn, put };
}
const program = (size, fill, start = 'MZ') => Buffer.concat([Buffer.from(start), Buffer.alloc(size - 2, fill)]);

test('only people with the role get the early version, in a DM, and always the newest', async () => {
  const { world, command, discord, settle, dms, linkIn, put, role, logged } = await startEarly();
  const said = () => JSON.stringify(world.replies.at(-1));
  await command('early-access', PLAYER);
  assert.match(said(), /no early version yet/);

  const first = program(PART * 2 + 10, 1);
  const { answer, url: page } = await put('0.1.0', first);
  assert.equal(answer.status, 200, await answer.text());
  assert.match(logged(), /0\.1\.0.*3 MB/);
  assert.equal((await fetch(page)).status, 404, 'the page works once');

  await command('early-access', HELPER);
  assert.match(said(), /Only for early access/);
  assert.equal(dms(HELPER).length, 0);

  await command('early-access', PLAYER);
  assert.match(said(), /Look in your DMs/);
  const url = linkIn(dms(PLAYER)[0]);
  const file = await fetch(url);
  assert.equal(file.headers.get('content-disposition'), 'attachment; filename="Arete-Early-Access-Setup.exe"');
  assert.ok(Buffer.from(await file.arrayBuffer()).equals(first));

  // The same link and the button in the DM give a newer one
  const second = program(PART, 2, 'PK');
  assert.equal((await put('0.1.1', second)).answer.status, 200);
  assert.ok(Buffer.from(await (await fetch(url)).arrayBuffer()).equals(second));
  await discord.press(`early:${GUILD}`, PLAYER, 'dm');
  await settle();
  assert.match(said(), /0\.1\.1/);
  assert.equal((await fetch(linkIn(world.replies.at(-1)))).status, 200);

  // With closed DMs it comes in the server, only for them
  world.closedDms.add(PLAYER);
  await command('early-access', PLAYER);
  assert.match(said(), /Download for Windows/);

  world.members[PLAYER] = world.members[PLAYER].filter((one) => one !== role('Early access MC').id);
  assert.equal((await fetch(url)).status, 404);
  await discord.press(`early:${GUILD}`, PLAYER, 'dm');
  await settle();
  assert.match(said(), /Only for early access/);
  assert.equal((await fetch(url.replace(/.{4}$/, '0000'))).status, 404);
  assert.deepEqual(world.refused, []);
});

test('only the owner puts early versions in, and only whole installers', async () => {
  const { use, put, builds, dms, tick, world, discord, settle } = await startEarly();
  assert.match(JSON.stringify((await use('admin:early-new', HELPER)).first), /Only the owner/);
  const sneaky = await discord.submit('admin:early-link', HELPER, { version: '9' });
  assert.match(JSON.stringify(sneaky), /Only the owner/);
  await settle();
  assert.match(await (await put('1', program(100, 1, 'xx'))).answer.text(), /not an installer/);

  const { url } = await put('1', program(100, 1, 'xx'));
  assert.equal((await fetch(url)).status, 200);
  await fetch(`${url}/0`, { method: 'PUT', body: program(100, 1) });
  assert.match(await (await fetch(url, { method: 'POST', body: JSON.stringify({ size: 200, parts: 1 }) })).text(), /missing/);
  assert.equal(builds.newest(), null);
  assert.equal((await fetch(`${url}/1`, { method: 'PUT', body: program(PART + 1, 1) })).status, 413);

  await use('admin:early-try', OWNER);
  assert.match(JSON.stringify(dms(OWNER)[0].components), /first version is on its way/);
  world.commands = [];
  await tick(2);
  assert.equal(world.commands.length, 4);
  assert.deepEqual(world.refused, []);
});

test('who was caught in the trap can say that it was a mistake', async () => {
  const { world, discord, settle, logged } = await startEarly();
  await discord.press(`mistake:${GUILD}`, PLAYER, 'dm');
  await settle();
  assert.doesNotMatch(logged(), /mistake/);
  world.timeouts[PLAYER] = new Date(Date.now() + 1e6).toISOString();
  const first = await discord.press(`mistake:${GUILD}`, PLAYER, 'dm');
  assert.equal(first.type, 7);
  await settle();
  assert.match(logged(), /mistake, says <@1001>.*admin:free:1001/);
  assert.match(JSON.stringify(world.replies.at(-1)), /The team knows/);
  assert.deepEqual(world.refused, []);
});

test('new ideas can be read with the key, without who sent them, and only once', async () => {
  const { world, env, build, discord, settle, channel, address } = await start();
  await build();
  env.IDEAS_KEY = createHash('sha256').update('secret').digest('hex');
  let seen = 0;
  env.LIVE = { idFromName: () => 'x', get: () => ({ fetch: async (url, { body } = {}) => {
    if (url.endsWith('/ideas')) seen = JSON.parse(body).seen ?? seen;
    return Response.json({ seen, connected: false, lostFor: 0 });
  } }) };
  const read = async (path) => (await fetch(`${address}/ideas/${path}`)).text();
  assert.equal(await read('wrong'), 'Not found');
  assert.equal(await read('secret'), 'NOTHING NEW');
  await discord.submit('idea-send:game', PLAYER, { title: 'More colors', what: 'Pick your own', how: 'Press one', why: 'It is mine', files: [] }, channel('ideas').id);
  await settle();
  const words = await read('secret');
  assert.match(words, /NEW IDEAS: 1[\s\S]*votes: 0[\s\S]*More colors[\s\S]*Press one[\s\S]*It is mine$/);
  assert.doesNotMatch(words, /<@1001|Status/);
  const id = (await read('secret/all')).match(/status: Open for votes, id: (\d+)/)[1];
  assert.match(await read('wrong/all'), /Not found/);
  assert.match(await read('secret/server'), /Look \d+\..*ask-arete","panel":true,"role":true/);
  assert.match(await read('secret/server'), /"missing":\[\],"old":\[\],"order":\["📚 Info","🛟 Support","⛏️ Arete Client MC"/);
  const long = id.padStart(18, '9');
  for (const m of [...world.messages, ...world.threads]) if (m.id === id) m.id = long;
  assert.match(await read(`secret/answer/${long}/planned`), /Give an idea/);
  const reply = () => read(`secret/answer/${long}/planned?say=${encodeURIComponent('we like it!')}`);
  assert.equal(await reply(), 'Answered');
  assert.equal(await reply(), 'It was there already');
  assert.match(await read('secret/all'), /status: Planned/);
  const answers = world.messages.filter((m) => m.channel_id === id || m.channel_id === long);
  assert.match(JSON.stringify(answers.at(-1).components), /<@1001> we like it!/);
  assert.deepEqual(answers.at(-1).allowed_mentions, { parse: [], users: [PLAYER] });
  assert.equal(await read(`secret/seen/${words.match(/LAST: (\d+)/)[1]}`), 'OK');
  assert.equal(await read('secret'), 'NOTHING NEW');
});

test('someone applies for Shakespeare, the AI gives an opinion and the team decides', async () => {
  const { world, env, build, press, discord, settle, role, channel } = await start();
  await build();
  world.members[HELPER].push(role('Team').id);
  const asked = [];
  let state = { since: 0, from: 0 };
  env.LIVE = { idFromName: () => 'x', get: () => ({ fetch: async (url, { body } = {}) => {
    asked.push(JSON.parse(body).action);
    return Response.json(state);
  } }) };
  assert.match(await press('writer-new', PLAYER, '1'), /First wear the tag/);
  state = { since: Date.now(), from: Date.now() + 1000 };
  assert.match(await press('writer-new', PLAYER, '1'), /You can apply/);
  state = { since: 1000, from: 0, ready: true };
  const form = await discord.press('writer-new', PLAYER, '1');
  assert.equal(form.type, 9);
  assert.ok(form.data.components.every((c) => c.label.length <= 45 && c.component.placeholder.length <= 100));
  env.AI = { run: async () => ({ choices: [{ message: { content: 'unsure\nThe idea is short.' } }] }) };
  const card = async () => {
    await discord.submit('writer-send', PLAYER, { idea: 'i'.repeat(1200), why: 'w'.repeat(700), you: 'y'.repeat(600) });
    assert.match(await settle(), /Sent/);
    return world.messages.filter((m) => m.channel_id === channel('team-chat').id).at(-1);
  };
  const first = await card();
  assert.match(JSON.stringify(first.components), /The AI: not sure.*The idea is short.*writer-yes:1001/);
  assert.deepEqual(first.allowed_mentions, { parse: [], roles: [role('Team').id] });
  env.AI = undefined;
  assert.match(JSON.stringify((await card()).components), /no opinion now/);

  assert.match(await press(`writer-yes:${PLAYER}`, PLAYER, '1', { message: first }), /Only the team/);
  assert.match(await press(`writer-yes:${HELPER}`, HELPER, '1', { message: first }), /Someone else/);
  const choose = async (what) => {
    assert.equal((await discord.press(`writer-${what}:${PLAYER}`, HELPER, '1', { message: first })).type, 6);
    await settle();
    return JSON.stringify(world.replies.at(-1).components);
  };
  state = { since: 1000 };
  assert.match(await choose('yes'), /decided already/);
  state = { asked: true };
  assert.match(await choose('yes'), /took the tag off/);
  state = { since: 1000, asked: true };
  const shakespeare = role('Shakespeare');
  world.roles = world.roles.filter((r) => r !== shakespeare);
  assert.match(await choose('yes'), /did not work.*writer-yes/, 'without the role it can be pressed again');
  assert.equal(asked.at(-1), 'back');
  world.roles.push(shakespeare);
  const yes = await choose('yes');
  assert.match(yes, /\*\*Yes\*\*, says <@1002>/);
  assert.doesNotMatch(yes, /writer-yes/);
  assert.ok(world.members[PLAYER].includes(shakespeare.id));
  assert.match(JSON.stringify(world.messages.at(-1).components), /You are Shakespeare now/);
  await choose('no');
  assert.equal(asked.at(-1), 'no');
  assert.match(JSON.stringify(world.messages.at(-1).components), /Not this time/);
  assert.deepEqual(world.refused, []);
});

test('a sneak peek is posted once, with its pictures', async () => {
  const { world, env, build, channel, address } = await start();
  await build();
  env.IDEAS_KEY = createHash('sha256').update('secret').digest('hex');
  env.GITHUB_RAW = `${env.DISCORD_API}/files`;
  remember(env);
  const read = async (path) => (await fetch(`${address}/ideas/secret/${path}`)).text();
  const commit = 'a'.repeat(40);
  const put = (post, name = 'one.png') => {
    world.files[`/files/rhenoboy/Arete-Client-minecraft-/${commit}/peek/post.json`] = JSON.stringify(post);
    world.files[`/files/rhenoboy/Arete-Client-minecraft-/${commit}/peek/${name}`] = Buffer.from('picture');
  };
  assert.equal(await read('peeks'), 'NOTHING YET');
  assert.equal(await read('peek/main'), 'Give a commit');
  assert.match(await read(`peek/${commit}`), /no peek/);
  put({ title: 'Music', words: 'Hi', pictures: ['../one.png'] });
  assert.match(await read(`peek/${commit}`), /1 to 4 pictures/);
  put({ title: 'Music', words: 'In the game @everyone', pictures: ['one.png'] });
  assert.equal(await read(`peek/${commit}`), 'Posted');
  assert.equal(await read(`peek/${commit}`), 'It was there already');
  const posted = world.messages.filter((m) => m.channel_id === channel('sneak-peeks').id).at(-1);
  assert.deepEqual(posted.allowed_mentions, { parse: [] });
  assert.match(JSON.stringify(posted.components), /Music.*attachment:.*one\.png.*Work in progress/);
  assert.equal(world.uploads.at(-1).name, 'one.png');
  assert.match(await read('peeks'), /### Music\nIn the game/);
  // About one of the new apps
  const other = 'b'.repeat(40);
  for (const [name, file] of Object.entries(world.files)) if (name.includes(commit)) world.files[name.replace(commit, other)] = file;
  const about = (app) => { world.files[`/files/rhenoboy/Arete-Client-minecraft-/${other}/peek/post.json`] = JSON.stringify({ title: 'Launcher', words: 'New', pictures: ['one.png'], app }); };
  about('xyz');
  assert.match(await read(`peek/${other}`), /do not know/);
  about('rblx');
  assert.equal(await read(`peek/${other}`), 'Posted');
  assert.equal(world.messages.at(-1).channel_id, world.channels.find((c) => c.name.endsWith('rblx-sneak-peeks')).id);
  assert.match(JSON.stringify(world.messages.at(-1).components), /Not made or approved by Roblox/);
  assert.deepEqual(world.refused, []);
});

test('a test version of a new app is for everyone in the server, and never readable on the way', async () => {
  const { world, env, discord, settle, role, address } = await startEarly();
  env.IDEAS_KEY = createHash('sha256').update('secret').digest('hex');
  env.GITHUB_RAW = `${env.DISCORD_API}/files`;
  const key = createHash('sha256').update('share secret').digest();
  const files = { app: program(PART + 5, 7), source: Buffer.from('PK source') };
  const put = (commit, { broken = false, version = '0.1.0' } = {}) => {
    const at = `/files/rhenoboy/Arete-Client-minecraft-/${commit}/share`;
    const plan = { app: 'rblx', version, words: 'A test version', files: {} };
    for (const [file, bytes] of Object.entries(files)) {
      const parts = Math.ceil(bytes.length / PART);
      for (let n = 0; n < parts; n++) {
        const iv = randomBytes(12);
        const cipher = createCipheriv('aes-256-gcm', key, iv);
        world.files[`${at}/${file}.${n}`] = Buffer.concat([iv, cipher.update(bytes.subarray(n * PART, (n + 1) * PART)), cipher.final(), cipher.getAuthTag()]);
      }
      plan.files[file] = { name: `${file}.bin`, parts, sha256: createHash('sha256').update(broken ? 'other' : bytes).digest('hex') };
    }
    world.files[`${at}/share.json`] = JSON.stringify(plan);
  };
  const share = async (commit) => (await fetch(`${address}/ideas/secret/share/${commit}`)).text();
  const place = world.channels.find((c) => c.name.endsWith('rblx-releases')).id;
  const press = async () => {
    await discord.press('share:rblx', PLAYER, place);
    await settle();
    return world.replies.at(-1);
  };
  assert.match(JSON.stringify(await press()), /did not work/);
  assert.equal((await fetch(`${address}/ideas/wrong/share/${'a'.repeat(40)}`)).status, 404);
  assert.match(await share('a'.repeat(40)), /can't get share.json/);
  put('b'.repeat(40), { broken: true });
  assert.match(await share('b'.repeat(40)), /not complete/);
  put('c'.repeat(40));
  assert.equal(await share('c'.repeat(40)), 'Posted');
  assert.match(await share('c'.repeat(40)), /there already/);
  const posts = world.messages.filter((m) => m.channel_id === place && JSON.stringify(m).includes('A test version'));
  assert.equal(posts.length, 1);
  assert.deepEqual(posts[0].allowed_mentions, { parse: [], roles: [role('RBLX pings').id] });

  const [app, source] = buttons({ components: (await press()).components }).filter((b) => b.url).map((b) => b.url);
  const file = await fetch(app);
  assert.equal(file.headers.get('content-disposition'), 'attachment; filename="app.bin"');
  assert.ok(Buffer.from(await file.arrayBuffer()).equals(files.app));
  assert.equal(await (await fetch(source)).text(), 'PK source');
  assert.equal((await fetch(`${app}/other`)).status, 404);
  assert.equal((await fetch(`${address}/early/${'0'.repeat(64)}`)).status, 404);
  assert.deepEqual(world.refused, []);
});

// The bot with the app Arete Panel, and access that Discord gave to someone
async function startPanel() {
  const all = await startAdmin();
  const { world, env, address, role } = all;
  const other = env.LIVE.get();
  const db = new DatabaseSync(':memory:');
  const box = new Panel({ exec: (query, ...values) => {
    const rows = db.prepare(query).all(...values);
    return { toArray: () => rows };
  } });
  env.LIVE.get = () => ({ fetch: (url, init) => (new URL(url).pathname === '/panel' ? box.fetch(new Request(url, init)) : other.fetch(url, init)) });
  world.access = { 'token-of-owner': [OWNER], 'token-of-helper': [HELPER], 'token-of-player': [PLAYER], 'token-of-other-app': [OWNER, '999'] };
  if (!world.members[HELPER].includes(role('Team').id)) world.members[HELPER].push(role('Team').id);
  const ask = async (body) => {
    const answer = await fetch(`${address}/panel`, { method: 'POST', body: JSON.stringify(body) });
    return { status: answer.status, ...await answer.json() };
  };
  const enter = async (who) => {
    const { key } = await ask({ do: 'enter', token: `token-of-${who}` });
    return (what, more) => ask({ do: what, key, ...more });
  };
  const logged = () => JSON.stringify(world.messages.filter((m) => m.channel_id === all.channel('bot-log')?.id));
  return { ...all, ask, enter, box, db, logged };
}

test('Arete Panel opens only for the team, and only with access given to that app', async () => {
  const { ask, enter, world, db, role } = await startPanel();
  assert.equal((await ask({ do: 'enter', token: 'made-up-token' })).status, 401);
  assert.equal((await ask({ do: 'enter', token: 'token-of-other-app' })).status, 401);
  assert.deepEqual(await ask({ do: 'enter', token: 'token-of-player' }), { status: 200, team: false });
  for (const key of [undefined, 'x', '0'.repeat(64)]) assert.equal((await ask({ do: 'look', key })).status, 401);

  const first = await ask({ do: 'enter', token: 'token-of-helper' });
  assert.match(first.key, /^[0-9a-f]{64}$/);
  assert.deepEqual([first.team, first.owner, first.me.id, first.online, first.members, first.locked, first.paused], [true, false, HELPER, 5, 12, false, false]);
  // The database does not hold the key itself
  assert.ok(!JSON.stringify(db.prepare('SELECT * FROM panel').all()).includes(first.key));

  // Without the role it stops at once, and after signing out the key is worth nothing
  const helper = await enter('helper');
  world.members[HELPER] = [];
  assert.deepEqual(await helper('look'), { status: 403, team: false });
  assert.equal((await helper('lock', { on: true })).status, 403);
  world.members[HELPER] = [role('Team').id];
  assert.equal((await helper('look')).team, true);
  assert.equal((await helper('leave')).left, true);
  assert.equal((await helper('look')).status, 401);
});

test('trying to get in many times ends before Discord gets angry', async () => {
  const { ask } = await startPanel();
  const answers = [];
  for (let i = 0; i < 61; i++) answers.push((await ask({ do: 'enter', token: 'made-up-token' })).status);
  assert.deepEqual([answers[0], answers.at(-1)], [401, 429]);
});

test('Arete Panel finds, mutes and gives roles with the rules of the admin panel', async () => {
  const { enter, world, role, logged } = await startPanel();
  const helper = await enter('helper');
  assert.deepEqual((await helper('find', { name: 'user-1001' })).people.map((p) => [p.id, p.name]), [[PLAYER, 'user-1001']]);
  // Without a name it shows everyone but the bots
  assert.deepEqual((await helper('find', { name: ' ' })).people.map((p) => p.id).sort(), [OWNER, PLAYER, HELPER].sort());
  const { person } = await helper('person', { id: PLAYER });
  assert.deepEqual([person.mute, person.quiet, person.ban], [true, false, false]);
  const muted = await helper('mute', { id: PLAYER, seconds: 3600 });
  assert.ok(Date.parse(world.timeouts[PLAYER]) > Date.now() + 3_500_000);
  assert.deepEqual([muted.note, muted.person.quiet], ['Muted for 1 hour.', true]);
  await helper('mute', { id: PLAYER, seconds: 0 });
  assert.equal(world.timeouts[PLAYER], null);
  assert.equal((await helper('mute', { id: PLAYER, seconds: 5 })).status, 400);
  assert.equal((await helper('person', { id: '../roles' })).status, 400);
  assert.match(logged(), /<@1002> muted <@1001> for 1 hour/);

  const owner = await enter('owner');
  // Nobody can mute the owner, also not through the app
  assert.equal((await helper('mute', { id: OWNER, seconds: 600 })).bad, true);
  const artist = role('Artist').id;
  const given = await owner('role', { id: PLAYER, role: artist, on: true });
  assert.ok(world.members[PLAYER].includes(artist));
  assert.equal(given.note, 'Artist given.');
  assert.equal(given.person.roles.find((r) => r.id === artist).has, true);
  // The team role is not in that list
  const team = role('Team').id;
  await owner('role', { id: PLAYER, role: team, on: true });
  assert.ok(!world.members[PLAYER].includes(team));
});

test('only the owner can ban from Arete Panel', async () => {
  const { enter, world, logged } = await startPanel();
  const [helper, owner] = [await enter('helper'), await enter('owner')];
  world.mayBan = true;
  assert.equal((await helper('ban', { id: PLAYER })).status, 403);
  assert.equal(world.bans, undefined);
  assert.equal((await owner('ban', { id: OWNER })).status, 400);
  world.mayBan = false;
  assert.match((await owner('ban', { id: PLAYER })).note, /turn on Ban Members/);
  world.mayBan = true;
  assert.equal((await owner('person', { id: PLAYER })).person.ban, true);
  assert.equal((await owner('ban', { id: PLAYER })).gone, true);
  assert.deepEqual(world.bans, [PLAYER]);
  assert.match(logged(), /<@1000> banned <@1001>/);
});

test('news, tickets, locking and pausing work from Arete Panel', async () => {
  const { enter, world, channel, discord, settle } = await startPanel();
  const helper = await enter('helper');
  assert.equal((await helper('news', { place: 0, title: '', text: 'x' })).status, 400);
  assert.equal((await helper('news', { place: 0, title: 'x', text: 'x', link: 'javascript:x' })).status, 400);
  const posted = await helper('news', { place: 0, title: 'Hello', text: 'World', link: 'https://example.com/a', ping: true });
  const news = world.messages.at(-2);
  assert.equal(news.channel_id, channel('announcements').id);
  assert.match(JSON.stringify(news.components), /## Hello\\nWorld.*https:\/\/example\.com\/a.*<@&\d+>/);
  assert.ok(!JSON.stringify(news.components).includes('Only you see this'));
  assert.match(posted.note, /^Posted in #.*announcements\.$/);

  await discord.submit('ticket-send:other', PLAYER, { words: 'Help me' });
  await settle();
  const locked = await helper('lock', { on: true });
  assert.deepEqual([locked.locked, locked.tickets.length], [true, 1]);
  assert.equal((await helper('lock', { on: false })).locked, false);
  assert.equal((await helper('pause', { on: true })).paused, true);
  assert.equal((await helper('pause', { on: false })).paused, false);
  assert.deepEqual(world.refused, []);
});

test('the panel as a page keeps its key away from scripts and other sites', async () => {
  const { world, address } = await startPanel();
  const cookies = (answer) => answer.headers.getSetCookie();
  const asking = await fetch(`${address}/panel/sign-in`, { redirect: 'manual' });
  const to = new URL(asking.headers.get('location'));
  assert.equal(to.origin, 'https://discord.com');
  assert.equal(to.searchParams.get('redirect_uri'), `${address}/panel/back`);
  assert.match(cookies(asking)[0], /^__Host-arete-try=.*; Secure; HttpOnly; SameSite=Lax$/);
  const mine = cookies(asking)[0].split(';')[0];
  const state = to.searchParams.get('state');
  const back = async (query, cookie = mine) => {
    const answer = await fetch(`${address}/panel/back?${query}`, { redirect: 'manual', headers: { cookie } });
    return { to: answer.headers.get('location'), key: cookies(answer).find((one) => one.startsWith('__Host-arete-panel=')) };
  };
  // A link that someone else made, and someone who said no
  assert.deepEqual(await back('code=good-code&state=other'), { to: '/panel/?why=again', key: undefined });
  assert.deepEqual(await back(`code=good-code&state=${state}`, ''), { to: '/panel/?why=again', key: undefined });
  assert.deepEqual(await back(`error=access_denied&state=${state}`), { to: '/panel/?why=no', key: undefined });
  assert.deepEqual(await back(`code=wrong-code&state=${state}`), { to: '/panel/?why=again', key: undefined });

  world.codes = { 'good-code': { token: 'token-of-player', proof: to.searchParams.get('code_challenge') } };
  assert.deepEqual(await back(`code=good-code&state=${state}`), { to: '/panel/?why=team', key: undefined });
  world.codes['good-code'].token = 'token-of-helper';
  const inside = await back(`code=good-code&state=${state}`);
  assert.equal(inside.to, '/panel/');
  assert.match(inside.key, /^__Host-arete-panel=[0-9a-f]{64}; Path=\/; Max-Age=2592000; Secure; HttpOnly; SameSite=Strict$/);
  assert.deepEqual(world.givenBack, ['token-of-player', 'token-of-helper']);

  const cookie = inside.key.split(';')[0];
  const ask = (body, headers = { origin: address, cookie }) => fetch(`${address}/panel/do`, { method: 'POST', body: JSON.stringify(body), headers });
  const look = await ask({ do: 'look' });
  assert.deepEqual([look.status, (await look.json()).me.id], [200, HELPER]);
  for (const origin of ['https://evil.example', undefined]) assert.equal((await ask({ do: 'look' }, { cookie, ...(origin ? { origin } : {}) })).status, 403);
  assert.equal((await ask({ do: 'look' }, { origin: address })).status, 401);
  assert.equal((await ask({ do: 'enter', token: 'token-of-owner' })).status, 400);
  assert.equal((await ask({ do: 'ban', id: PLAYER })).status, 403);
  assert.match(cookies(await ask({ do: 'leave' }))[0], /^__Host-arete-panel=; Path=\/; Max-Age=0/);
  assert.equal((await ask({ do: 'look' })).status, 401);
});

test('/panel shows the panel anywhere in Discord, and only to the team', async () => {
  const { world, discord, settle, logged, channel } = await startPanel();
  // Another server without the bot, or a DM: Discord only says who it is, and what they may do over there
  const from = async (type, who, data, { message, dm } = {}) => {
    const person = { id: who, username: 'x' };
    const place = dm ? { user: person, context: 2 } : { guild_id: '555', member: { user: person, roles: [], permissions: '8' }, context: 0 };
    const first = await (await discord.deliver({ type, data, message, id: discord.id(), token: 'tok', application_id: BOT, authorizing_integration_owners: { 1: who }, ...place })).json();
    if (first.type !== 9 && first.type !== 4) await settle();
    return { first, card: world.replies.at(-1), words: JSON.stringify(world.replies.at(-1)) };
  };
  const press = (who, custom_id, values, more) => from(3, who, { custom_id, values }, more);
  const fields = (all) => Object.entries(all).map(([custom_id, value]) => ({ type: 18, component: { custom_id, ...(custom_id === 'place' ? { type: 3, values: [value] } : { type: 4, value }) } }));

  // Being an administrator over there says nothing about here
  assert.match((await from(2, PLAYER, { name: 'panel' })).words, /Only the team/);
  for (const id of [`panel:mute:${HELPER}:600`, 'panel:lock:on', `panel:ban-now:${HELPER}`, 'panel:people']) assert.match((await press(PLAYER, id)).words, /Only the team/, id);
  assert.deepEqual(world.timeouts, {});

  const open = await from(2, HELPER, { name: 'panel' }, { dm: true });
  assert.deepEqual(open.first, { type: 5, data: { flags: 64 } });
  assert.match(open.words, /5 online, 12 members/);
  assert.match((await press(HELPER, 'panel:people')).words, new RegExp(`"value":"${PLAYER}"`));
  assert.equal((await press(HELPER, 'panel:search')).first.type, 9);
  assert.match((await from(5, HELPER, { custom_id: 'panel:found', components: fields({ name: 'nobody*' }) })).words, /nobody\\\\\*/);

  const person = await press(HELPER, 'panel:person', [PLAYER]);
  assert.equal(person.first.type, 6);
  assert.doesNotMatch(person.words, /panel:ban/);
  const muted = await press(HELPER, `panel:mute:${PLAYER}:600`);
  assert.equal(muted.first.type, 7);
  assert.match(muted.words, /Muted for 10 minutes.*Let them talk again/);
  assert.ok(world.timeouts[PLAYER]);
  assert.match(logged(), /muted/);
  const give = person.card.components[0].components.find((c) => c.components?.[0].custom_id === `panel:role:${PLAYER}:on`).components[0].options[0];
  assert.match((await press(HELPER, `panel:role:${PLAYER}:on`, [give.value])).words, /given/);
  assert.ok(world.members[PLAYER].includes(give.value));

  // News: an example first, and then exactly that
  const preview = await from(5, HELPER, { custom_id: 'panel:news-preview', components: fields({ place: '0', title: 'Hello', text: 'One\n## Two', link: 'https://example.com/x' }) });
  const before = world.messages.length;
  assert.match((await press(HELPER, 'panel:news-post:quiet:0', undefined, { message: preview.card })).words, /Posted in #/);
  assert.equal(world.messages.length, before + 2);
  const posted = JSON.stringify(world.messages.filter((m) => m.channel_id === channel('announcements').id).at(-1).components);
  assert.match(posted, /## Hello\\nOne\\n## Two.*https:\/\/example\.com\/x/);
  assert.match((await from(5, HELPER, { custom_id: 'panel:news-preview', components: fields({ place: '0', title: 'a', text: 'b', link: 'http://x' }) })).words, /has to start with https/);

  assert.match((await press(HELPER, 'panel:sure:lock')).words, /panel:lock:on/);
  assert.match((await press(HELPER, 'panel:lock:on')).words, /Open the server/);
  assert.match((await press(HELPER, 'panel:lock:off')).words, /panel:sure:lock/);
  assert.match((await press(HELPER, 'panel:pause:on')).words, /Let people in again/);
  assert.match((await press(HELPER, 'panel:tickets')).words, /Nobody is waiting/);

  // Banning is only for the owner
  world.mayBan = true;
  assert.match((await press(HELPER, `panel:ban-now:${PLAYER}`)).words, /Only the owner/);
  assert.ok(world.members[PLAYER]);
  assert.match((await press(OWNER, `panel:ban:${PLAYER}`)).words, /panel:ban-now/);
  assert.match((await press(OWNER, `panel:ban-now:${PLAYER}`)).words, /Banned/);
  assert.equal(world.members[PLAYER], undefined);
  assert.equal((await press(HELPER, 'panel:constructor')).first.type, 4);
  assert.deepEqual(world.refused, []);
});
