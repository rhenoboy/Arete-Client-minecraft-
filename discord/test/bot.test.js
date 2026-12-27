import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { afterEach, test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';
import { BOT_PERMISSIONS, CATEGORIES, LOOK, P, PANELS } from '../src/layout.js';
import { releaseMessage } from '../src/releases.js';
import worker, { forgetApp } from '../src/worker.js';
import { BOT, GUILD, HELPER, OWNER, PLAYER, fakeDiscord } from './fake-discord.js';

// Every button in a message, wherever it is
const buttons = (part) => [part, ...(part.components ?? []).flatMap(buttons), ...(part.accessory ? [part.accessory] : [])].filter((c) => c.type === 2);
const plain = (name) => name.replace(/[^\w-]/g, '');

let open = [];
afterEach(() => {
  for (const stop of open) stop();
  open = [];
});

// Runs the Worker behind a normal web server, connected to the fake Discord
async function start({ permissions = BOT_PERMISSIONS, token = 'good' } = {}) {
  forgetApp();
  const discord = await fakeDiscord({ botPermissions: permissions });
  const { world } = discord;
  const pending = [];
  const env = {
    DISCORD_TOKEN: token, DISCORD_API: discord.url, GITHUB_API: discord.url, GITHUB_WEB: discord.url,
    ASSETS: { fetch: async (url) => new Response(readFileSync(new URL(`../public${new URL(url).pathname}`, import.meta.url))) },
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
    tick: () => worker.scheduled({}, env),
    // A whole server takes two runs
    build: async () => {
      await worker.scheduled({}, env);
      await worker.scheduled({}, env);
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
  assert.deepEqual(world.commands.map((c) => c.name), ['setup', 'download']);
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
  for (let run = 0; run < 2; run++) {
    world.requests.length = 0;
    await tick();
    assert.ok(world.requests.length <= 48, `${world.requests.length} requests`);
  }
  assert.deepEqual(world.refused, []);
  assert.deepEqual(world.channels.map((c) => c.name), CATEGORIES.flatMap((c) => [c.name, ...c.channels.map((x) => x.name)]));
  assert.equal(world.rules.length, 4);
  assert.match(world.guild.banner, /^data:image\/jpeg;base64,\/9j/);
  assert.equal(world.guild.system_channel_id, channel('general').id);
  assert.equal(world.guild.system_channel_flags & 1, 0);
  assert.equal(BigInt(role('@everyone').permissions) & P.MentionEveryone, 0n);
  assert.deepEqual(world.members[OWNER], [role('Founder').id]);

  const denied = (name) => BigInt(channel(name).permission_overwrites.find((o) => o.id === GUILD)?.deny ?? 0);
  assert.ok(denied('welcome') & P.SendMessages);
  assert.ok(denied('help') & P.SendMessages);
  assert.ok(denied('team-chat') & P.ViewChannel);
  assert.ok(denied('bot-log') & P.ViewChannel);
  assert.equal(denied('general'), 0n);
  assert.equal(world.messages.length, Object.keys(PANELS).length);
  for (const key of Object.keys(PANELS)) {
    const url = panel(key).components[0].components[0].items[0].media.url;
    assert.equal(url, `${address}/banner-${key}.gif?look=${LOOK}`);
    assert.ok(existsSync(new URL(`../public/banner-${key}.gif`, import.meta.url)));
  }
  assert.ok(role('Founder').colors.secondary_color);
  assert.doesNotMatch(JSON.stringify(world.messages), /undefined/);
});

test('a finished server is left alone, and /setup adds nothing twice', async () => {
  const { world, tick, build, command, channel } = await start();
  await build();
  channel('general').name = 'general🔥';
  channel('screenshots').name = 'Screenshots';
  const count = () => [world.channels.length, world.roles.length, world.messages.length, world.rules.length];
  const before = count();
  world.requests.length = 0;
  await tick();
  assert.ok(world.requests.every((r) => r.startsWith('GET')), world.requests.join());
  assert.match(await command('setup', OWNER), /already in place[\s\S]*ready/);
  assert.deepEqual(count(), before);
  assert.ok(!world.requests.some((r) => r.startsWith('DELETE')));
  assert.ok(world.channels.some((c) => c.name === 'general🔥'), 'a name that rheno chose stays');
});

test('a server with the first look gets the new one, and keeps its channels', async () => {
  const { world, tick, build, channel, role, panel } = await start();
  await build();
  // Back to how the first version left it
  const added = ['rules', 'pings', 'is-it-safe'];
  world.channels = world.channels.filter((c) => !added.includes(plain(c.name)));
  for (const c of world.channels) c.name = c.name.replace(/^[^\w]+/, '').replace(/^welcome$/, 'start-here');
  channel('bot-log').topic = 'What the spam filter stopped.';
  role('Founder').colors = { primary_color: 0xf4b942 };
  const before = { channels: world.channels.map((c) => c.id), start: channel('start-here').id };
  const old = (id, channelId, custom_id) => ({ id, channel_id: channelId, author: { id: BOT }, embeds: [{ title: 'Old' }], components: [{ type: 1, components: [{ type: 2, custom_id }] }] });
  world.messages = [old('70', before.start, 'ping:1'), old('71', channel('help').id, 'ticket-open:1')];
  world.channels.unshift({ id: '9', name: 'jk', type: 0 });
  world.emojis = [];

  for (let run = 0; run < 3; run++) {
    world.requests.length = 0;
    await tick();
    assert.ok(world.requests.length <= 48, `${world.requests.length} requests`);
  }
  assert.ok(world.requests.every((r) => r.startsWith('GET')), 'finished');
  assert.deepEqual(world.refused, []);
  assert.equal(channel('welcome').id, before.start);
  for (const id of before.channels) assert.ok(world.channels.some((c) => c.id === id));
  const names = CATEGORIES.flatMap((c) => [c.name, ...c.channels.map((x) => x.name)]);
  assert.deepEqual(world.channels.filter((c) => c.id !== '9').sort((a, b) => a.position - b.position).map((c) => c.name), names);
  assert.equal(world.channels.find((c) => c.id === '9').name, 'jk');
  assert.equal(panel('welcome').id, '70');
  assert.deepEqual(panel('welcome').embeds, []);
  assert.equal(panel('help').id, '71');
  assert.equal(world.messages.length, Object.keys(PANELS).length);
  assert.ok(role('Founder').colors.secondary_color);
  assert.doesNotMatch(JSON.stringify(world.messages), /undefined/);
});

test('a server that rheno filled is only changed by /setup', async () => {
  const { world, tick, command } = await start();
  world.channels.push({ id: '9', name: 'my-own', type: 0 });
  await tick();
  assert.equal(world.channels.length, 1);
  assert.match(await command('setup', PLAYER), /Only the owner/);
  assert.equal(world.channels.length, 1);
  assert.match(await command('setup', OWNER), /go on by myself/);
  await tick();
  assert.match(await command('setup', OWNER), /already in place[\s\S]*ready/);
  assert.equal(world.channels[0].name, 'my-own');
});

test('a build that is cut off goes on in the next run', async () => {
  const { world, tick, role } = await start();
  world.slowDown = 30;
  await tick();
  assert.equal(role('Founder'), undefined);
  await tick();
  await tick();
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

test('ping buttons turn a role on and off', async () => {
  const { world, build, press, role, panel } = await start();
  await build();
  const [button] = buttons(panel('roles'));
  assert.match(await press(button.custom_id, PLAYER, '1'), /are on/);
  assert.deepEqual(world.members[PLAYER], [role('Release pings').id]);
  assert.match(await press(button.custom_id, PLAYER, '1'), /are off/);
  assert.deepEqual(world.members[PLAYER], []);
});

test('a ticket is private, opens once and can be closed by the right people', async () => {
  const { world, build, press, channel, role, panel } = await start();
  await build();
  const help = channel('help').id;
  const { custom_id: button } = buttons(panel('help'))[0];
  assert.match(await press(button, PLAYER, help), /is open/);
  const [thread] = world.threads;
  assert.equal(thread.type, 12);
  assert.deepEqual(thread.members, [PLAYER]);
  const hello = world.messages.at(-1);
  assert.deepEqual(hello.allowed_mentions, { parse: [], users: [PLAYER], roles: [role('Team').id] });

  assert.match(await press(button, PLAYER, help), /already have/);
  assert.match(await press('ticket-close:someone-else', PLAYER, thread.id), /Only the team/);
  await press(buttons(hello)[0].custom_id, PLAYER, thread.id);
  assert.ok(thread.locked && thread.archived);
  assert.match(await press(button, PLAYER, help), /is open/);
  assert.equal(world.threads.length, 2);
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
const snowflake = (ageMs, n = 0) => String((BigInt(Date.now() - ageMs - 1420070400000) << 22n) + BigInt(n));

test('the admin panel is hidden, and its buttons only work for the team', async () => {
  const { world, channel, panel, discord } = await startAdmin();
  const place = channel('admin-panel');
  assert.equal(panel('admin').channel_id, place.id);
  assert.ok(BigInt(place.permission_overwrites.find((o) => o.id === GUILD).deny) & P.ViewChannel);
  const before = world.requests.length;
  const ids = [...buttons(panel('admin')).map((b) => b.custom_id), `admin:timeout:${OWNER}:600`, `admin:team:${PLAYER}:on`, 'admin:lock-now:on', 'admin:clean-now:1:50', 'admin:news-post:ping'];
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
  const wrong = await discord.submit('admin:news-preview', HELPER, { title: 'a', text: 'b', link: 'javascript:alert(1)' });
  assert.ok(!buttons(wrong.data).some((b) => b.style === 5));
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
});

test('cleaning up asks first, and keeps old, pinned and own messages', async () => {
  const { world, use, channel, logged } = await startAdmin();
  const { id } = channel('screenshots');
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
  assert.equal(channel('screenshots').rate_limit_per_user, 30);
});

test('the lock stops everyone but the team, and opens again', async () => {
  const { world, use, channel, role } = await startAdmin();
  const of = (name, id) => channel(name).permission_overwrites.find((o) => o.id === id);
  const rules = JSON.stringify(channel('rules').permission_overwrites);
  assert.match((await use('admin:lock')).last, /admin:lock-now:on/);
  assert.equal(of('general', GUILD), undefined);
  await use('admin:lock-now:on');
  for (const name of ['general', 'screenshots', 'ideas', 'bug-reports']) {
    assert.ok(BigInt(of(name, GUILD).deny) & P.SendMessages, name);
    assert.ok(BigInt(of(name, role('Team').id).allow) & P.SendMessages, name);
  }
  assert.match((await use('admin:lock')).last, /admin:lock-now:off/);
  await use('admin:lock-now:off');
  assert.equal(of('general', GUILD).deny, '0');
  assert.equal(JSON.stringify(channel('rules').permission_overwrites), rules);
  assert.deepEqual(world.refused, []);
});

test('open tickets and numbers', async () => {
  const { use, press, channel, panel } = await startAdmin();
  assert.match((await use('admin:tickets')).last, /No open tickets/);
  await press(buttons(panel('help'))[0].custom_id, PLAYER, channel('help').id);
  assert.match((await use('admin:tickets')).last, /Open tickets: 1/);
  assert.match((await use('admin:numbers')).last, /\*\*12\*\* members.*\*\*1\*\* open tickets/);
});
