import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { afterEach, test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';
import { BOT_PERMISSIONS, CATEGORIES, P } from '../src/layout.js';
import { releaseMessage } from '../src/releases.js';
import worker, { forgetApp } from '../src/worker.js';
import { GUILD, OWNER, PLAYER, fakeDiscord } from './fake-discord.js';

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
    DISCORD_TOKEN: token, DISCORD_API: discord.url, GITHUB_API: discord.url,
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
    press: async (...args) => {
      const first = await discord.press(...args);
      return first.data?.content ?? settle();
    },
    command: async (...args) => {
      const first = await discord.command(...args);
      return first.data?.content ?? settle();
    },
    channel: (name) => world.channels.find((c) => c.name === name),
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

test('an empty server is built by itself, within one free run', async () => {
  const { world, tick, channel, role, address } = await start();
  world.requests.length = 0;
  await tick();
  assert.deepEqual(world.refused, []);
  assert.ok(world.requests.length <= 48, `${world.requests.length} requests`);
  assert.deepEqual(world.channels.map((c) => c.name), CATEGORIES.flatMap((c) => [c.name, ...c.channels.map((x) => x.name)]));
  assert.equal(world.rules.length, 4);
  assert.match(world.guild.banner, /^data:image\/jpeg;base64,\/9j/);
  assert.equal(world.guild.system_channel_id, channel('general').id);
  assert.equal(world.guild.system_channel_flags & 1, 0);
  assert.equal(BigInt(role('@everyone').permissions) & P.MentionEveryone, 0n);
  assert.deepEqual(world.members[OWNER], [role('Founder').id]);

  const denied = (name) => BigInt(channel(name).permission_overwrites.find((o) => o.id === GUILD)?.deny ?? 0);
  assert.ok(denied('start-here') & P.SendMessages);
  assert.ok(denied('help') & P.SendMessages);
  assert.ok(denied('team-chat') & P.ViewChannel);
  assert.ok(denied('bot-log') & P.ViewChannel);
  assert.equal(denied('general'), 0n);
  assert.equal(world.messages[0].embeds[0].image.url, `${address}/start-here.gif`);
});

test('a finished server is left alone, and /setup adds nothing twice', async () => {
  const { world, tick, command, channel } = await start();
  await tick();
  channel('general').name = '💬・general';
  const count = () => [world.channels.length, world.roles.length, world.messages.length, world.rules.length];
  const before = count();
  world.requests.length = 0;
  await tick();
  assert.ok(world.requests.every((r) => r.startsWith('GET')), world.requests.join());
  assert.match(await command('setup', OWNER), /already in place[\s\S]*ready/);
  assert.deepEqual(count(), before);
  assert.ok(!world.requests.some((r) => r.startsWith('DELETE')));
});

test('a server that rheno filled is only changed by /setup', async () => {
  const { world, tick, command } = await start();
  world.channels.push({ id: '9', name: 'my-own', type: 0 });
  await tick();
  assert.equal(world.channels.length, 1);
  assert.match(await command('setup', PLAYER), /Only the owner/);
  assert.equal(world.channels.length, 1);
  assert.match(await command('setup', OWNER), /ready/);
  assert.equal(world.channels[0].name, 'my-own');
});

test('a build that is cut off goes on in the next run', async () => {
  const { world, tick, role } = await start();
  world.slowDown = 30;
  await tick();
  assert.equal(role('Founder'), undefined);
  await tick();
  assert.ok(role('Founder'));
  const names = world.channels.map((c) => c.name);
  assert.equal(new Set(names).size, names.length);
  assert.equal(world.messages.length, 2);
});

test('/setup says which permission is missing', async () => {
  const { world, command } = await start({ permissions: BOT_PERMISSIONS & ~P.ManageRoles });
  assert.match(await command('setup', OWNER), /ManageRoles/);
  assert.equal(world.channels.length, 0);
});

test('ping buttons turn a role on and off', async () => {
  const { world, tick, press, role } = await start();
  await tick();
  const [button] = world.messages[0].components[0].components;
  assert.match(await press(button.custom_id, PLAYER, '1'), /are on/);
  assert.deepEqual(world.members[PLAYER], [role('Release pings').id]);
  assert.match(await press(button.custom_id, PLAYER, '1'), /are off/);
  assert.deepEqual(world.members[PLAYER], []);
});

test('a ticket is private, opens once and can be closed by the right people', async () => {
  const { world, tick, press, channel, role } = await start();
  await tick();
  const help = channel('help').id;
  const { custom_id: button } = world.messages[1].components[0].components[0];
  assert.match(await press(button, PLAYER, help), /is open/);
  const [thread] = world.threads;
  assert.equal(thread.type, 12);
  assert.deepEqual(thread.members, [PLAYER]);
  const hello = world.messages.at(-1);
  assert.deepEqual(hello.allowed_mentions, { parse: [], users: [PLAYER], roles: [role('Team').id] });

  assert.match(await press(button, PLAYER, help), /already have/);
  assert.match(await press('ticket-close:someone-else', PLAYER, thread.id), /Only the team/);
  await press(hello.components[0].components[0].custom_id, PLAYER, thread.id);
  assert.ok(thread.locked && thread.archived);
  assert.match(await press(button, PLAYER, help), /is open/);
  assert.equal(world.threads.length, 2);
});

test('only recent releases are posted, once, and ping only who asked', async () => {
  const { world, tick, discord, channel, role } = await start();
  await tick();
  const posted = () => world.messages.filter((m) => m.channel_id === channel('releases').id);
  world.releases = [discord.release(3), discord.release(2, 1), discord.release(1, 10), { ...discord.release(4), draft: true }];
  await tick();
  await tick();
  assert.deepEqual(posted().map((m) => m.embeds[0].title), ['Arete 2', 'Arete 3']);
  assert.deepEqual(posted()[0].allowed_mentions, { parse: [], roles: [role('Release pings').id] });
});

test('/download gives the newest version, or says there is none', async () => {
  const { world, command, discord } = await start();
  assert.match(await command('download', PLAYER), /no public release yet/);
  world.releases = [discord.release(1)];
  await command('download', PLAYER);
  assert.equal(world.replies.at(-1).embeds[0].title, 'Arete 1');
  const direct = releaseMessage({ ...discord.release(1), assets: [{ name: 'A.exe', browser_download_url: 'https://github.com/x/A.exe' }] });
  assert.equal(direct.components[0].components[0].url, 'https://github.com/x/A.exe');
  await sleep(0);
});
