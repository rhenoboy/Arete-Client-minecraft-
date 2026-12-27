import assert from 'node:assert/strict';
import { once } from 'node:events';
import { afterEach, test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';
import { PermissionFlagsBits as P, PermissionsBitField } from 'discord.js';
import { createBot } from '../src/bot.js';
import { BOT_PERMISSIONS, CATEGORIES } from '../src/layout.js';
import { pickNew, releaseMessage } from '../src/releases.js';
import { GUILD, OWNER, PLAYER, fakeDiscord } from './fake-discord.js';

const ALL = PermissionsBitField.resolve(BOT_PERMISSIONS);
let open = [];
afterEach(async () => {
  for (const stop of open) await stop();
  open = [];
});

async function until(check, what) {
  for (let i = 0; i < 300; i++) {
    const value = check();
    if (value) return value;
    await sleep(10);
  }
  assert.fail(`Never happened: ${what}`);
}

async function start(options = {}) {
  const discord = await fakeDiscord({ botPermissions: ALL, ...options.discord });
  const state = { guilds: {} };
  const releases = [];
  const client = createBot({
    state, save: () => {}, rest: discord.rest, log: () => {}, getReleases: async () => releases,
    assets: { startBanner: Buffer.from('GIF89a'), serverBanner: Buffer.from([0xff, 0xd8, 0xff]) }, ...options.bot,
  });
  open.push(async () => {
    await client.destroy();
    discord.close();
  });
  const ready = once(client, 'areteReady');
  await client.login('x.y.z');
  await ready;
  const { world } = discord;
  const last = () => world.replies.at(-1)?.content ?? '';
  const setup = async () => {
    world.replies.length = 0;
    discord.command('setup', OWNER);
    await until(() => /Done|already|stopped/.test(last()), 'an answer to /setup');
    return last();
  };
  const channel = (name) => world.channels.find((c) => c.name === name);
  return { discord, world, client, state, releases, setup, last, channel };
}

test('setup builds the whole server with only the permissions the bot asks for', async () => {
  const { world, setup, channel } = await start();
  const answer = await setup();
  assert.match(answer, /^Done/);
  assert.doesNotMatch(answer, /Not possible/);
  assert.deepEqual(world.refused, []);
  const wanted = CATEGORIES.flatMap((c) => [c.name, ...c.channels.map((x) => x.name)]);
  assert.deepEqual(world.channels.map((c) => c.name), wanted);
  assert.equal(world.rules.length, 4);
  assert.ok(world.guild.banner);

  const everyone = world.roles.find((r) => r.id === GUILD);
  assert.equal(BigInt(everyone.permissions) & P.MentionEveryone, 0n);
  const founder = world.roles.find((r) => r.name === 'Founder');
  assert.ok(world.members[OWNER].roles.includes(founder.id));

  const denied = (name) => BigInt(channel(name).permission_overwrites.find((o) => o.id === GUILD)?.deny ?? 0);
  assert.ok(denied('start-here') & P.SendMessages);
  assert.ok(denied('help') & P.SendMessages);
  assert.ok(denied('team-chat') & P.ViewChannel);
  assert.ok(denied('bot-log') & P.ViewChannel);
  assert.equal(denied('general'), 0n);

  const panel = world.messages.find((m) => m.channel_id === channel('start-here').id);
  assert.deepEqual(panel.files, ['arete.gif']);
});

test('a second setup adds nothing twice and keeps what was there', async () => {
  const { world, setup } = await start();
  world.channels.push({ id: '9', guild_id: GUILD, name: 'general', type: 0, position: 0, permission_overwrites: [] });
  await setup();
  assert.equal(world.channels.filter((c) => c.name === 'general').length, 1);
  const before = [world.channels.length, world.roles.length, world.messages.length, world.rules.length];
  assert.match(await setup(), /already in place/);
  assert.deepEqual([world.channels.length, world.roles.length, world.messages.length, world.rules.length], before);
  assert.ok(!world.requests.some((r) => r.startsWith('DELETE')));
});

test('setup is for the owner, and says which permission is missing', async () => {
  const { discord, world, last } = await start();
  discord.command('setup', PLAYER);
  await until(() => /Only the owner/.test(last()), 'a refusal');
  assert.equal(world.channels.length, 0);

  const poor = await start({ discord: { botPermissions: ALL & ~P.ManageRoles } });
  assert.match(await poor.setup(), /ManageRoles/);
  assert.equal(poor.world.channels.length, 0);
});

test('ping buttons turn a role on and off', async () => {
  const { discord, world, setup, last, channel } = await start();
  await setup();
  const role = world.roles.find((r) => r.name === 'Release pings').id;
  discord.press('ping:releases', PLAYER, channel('start-here').id);
  await until(() => /are on/.test(last()), 'on');
  assert.deepEqual(world.members[PLAYER].roles, [role]);
  discord.press('ping:releases', PLAYER, channel('start-here').id);
  await until(() => /are off/.test(last()), 'off');
  assert.deepEqual(world.members[PLAYER].roles, []);
});

test('a ticket is private, opens once and can be closed', async () => {
  const { discord, world, setup, last, channel } = await start();
  await setup();
  const help = channel('help').id;
  discord.press('ticket:open', PLAYER, help);
  await until(() => /is open/.test(last()), 'a ticket');
  assert.equal(world.threads.length, 1);
  const [thread] = world.threads;
  assert.equal(thread.type, 12);
  assert.deepEqual(thread.members, [PLAYER]);

  discord.press('ticket:open', PLAYER, help);
  await until(() => /already have/.test(last()), 'the same ticket');
  assert.equal(world.threads.length, 1);

  discord.press('ticket:close', PLAYER, thread.id);
  await until(() => thread.thread_metadata.locked, 'closed');
  discord.press('ticket:open', PLAYER, help);
  await until(() => world.threads.length === 2, 'a new ticket');
});

test('new members get a welcome', async () => {
  const { discord, world, setup, channel } = await start();
  await setup();
  discord.join(PLAYER);
  const hello = await until(() => world.messages.find((m) => m.content.startsWith('Welcome')), 'a welcome');
  assert.equal(hello.channel_id, channel('general').id);
  assert.deepEqual(hello.allowed_mentions.users, [PLAYER]);
  assert.equal(world.guild.system_channel_flags & 1, 1);
});

test('without the members intent the login fails clearly, and Discord does the welcomes', async () => {
  const strict = { discord: { refuseMembers: true } };
  await assert.rejects(start(strict), /disallowed intents/i);
  const { world, setup } = await start({ ...strict, bot: { welcomes: false } });
  await setup();
  assert.equal(world.guild.system_channel_flags & 1, 0);
});

test('only releases from after the first look are posted, once', async () => {
  const { world, client, releases, setup, channel } = await start();
  await setup();
  const release = (id) => ({ id, name: `Arete ${id}`, tag_name: `v${id}`, body: 'Notes', html_url: 'https://github.com/x', assets: [] });
  releases.push(release(1));
  await client.checkReleases();
  const posted = () => world.messages.filter((m) => m.channel_id === channel('releases').id);
  assert.equal(posted().length, 0);
  releases.unshift(release(2));
  await client.checkReleases();
  await client.checkReleases();
  assert.equal(posted().length, 1);
  assert.equal(posted()[0].embeds[0].title, 'Arete 2');
});

test('/download is honest when there is no release', async () => {
  const { discord, last } = await start();
  discord.command('download', PLAYER);
  await until(() => /no public release yet/.test(last()), 'an answer');
});

test('releases: helpers', () => {
  assert.deepEqual(pickNew([{ id: 3 }, { id: 2 }, { id: 1 }], [1]).fresh.map((r) => r.id), [2, 3]);
  const message = releaseMessage({ tag_name: 'v1', html_url: 'https://github.com/x', assets: [{ name: 'A.exe', browser_download_url: 'https://github.com/x/A.exe' }] });
  assert.equal(message.components[0].components[0].data.url, 'https://github.com/x/A.exe');
});
