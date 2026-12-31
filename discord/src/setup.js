// Builds the server from layout.js. Safe to run again: it finds what is already there by
// name, only adds what is missing, and never deletes a channel, role or message
// (only its own posts about releases, as long as Arete is not out, and GONE). After a new
// LOOK it also gives what it built before the new names, colors and texts.
import { OutOfTime, allowIntents } from './discord.js';
import { RELEASE_PAGE } from './releases.js';
import {
  ABOUT, BOOSTER_ROLE, BOT_ROLE, CATEGORIES, CATEGORY, EXTRA_ROLES, FOUNDER, GONE, LOOK, OUT, P, PANELS, ROLES, ROLE_ORDER, SERVER_RULES, TEXT_CHANNEL, WELCOME, bannerFile, bits, iconName, lookTopic, panelFor, plansMessage,
} from './layout.js';

const REASON = 'Arete setup';
// "💬・general" is still "general"
const plain = (name) => name.toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '');
export const sameName = (a, b) => plain(a) === plain(b);

export function overwritesFor(access, ids) {
  const entry = (id, type, allow, deny = 0n) => ({ id, type, allow: String(allow), deny: String(deny) });
  const everyone = (allow, deny) => entry(ids.everyone, 0, allow, deny);
  const bot = entry(ids.bot, 1, bits(P.ViewChannel, P.SendMessages, P.EmbedLinks, P.ReadMessageHistory, P.CreatePublicThreads, P.CreatePrivateThreads, P.SendMessagesInThreads));
  const silent = bits(P.SendMessages, P.CreatePublicThreads, P.CreatePrivateThreads);
  switch (access) {
    case 'read': return [everyone(0n, silent), entry(ids.team, 0, P.SendMessages), bot];
    case 'help': return [everyone(P.SendMessagesInThreads, silent), bot];
    // Without Connect a bot may not change a voice channel, so it needs that itself
    case 'locked': return [everyone(0n, P.Connect), entry(ids.bot, 1, bits(P.ViewChannel, P.Connect))];
    case 'team': return [everyone(0n, P.ViewChannel), entry(ids.team, 0, P.ViewChannel), bot];
    case 'panel': return [everyone(0n, P.ViewChannel | silent), entry(ids.team, 0, P.ViewChannel), bot];
    default: return [];
  }
}

const colorsOf = (spec, guild) => ({
  primary_color: spec.color ?? 0, secondary_color: (guild.features.includes('ENHANCED_ROLE_COLORS') && spec.second) || null, tertiary_color: null,
});
// A name with an emoji is from this bot or chosen by a person. Only bare names get the new one.
const isBare = (name) => !/\p{Extended_Pictographic}/u.test(name);

const roleBody = (spec, guild) => ({
  name: spec.name, permissions: String(spec.permissions ?? 0n), hoist: spec.hoist ?? false, colors: colorsOf(spec, guild),
});

// With the same position, the oldest role is the highest
export const byRank = (a, b) => b.position - a.position || (BigInt(a.id) < BigInt(b.id) ? -1 : 1);
export const bornAt = (id) => Number((BigInt(id) >> 22n) + 1420070400000n);

const LOG = CATEGORIES.flatMap((c) => c.channels).find((c) => c.key === 'log');
const isSpec = (channel, spec) => channel.type === (spec.type ?? TEXT_CHANNEL)
  && (spec.counted ? spec.counted.test(channel.name) : sameName(channel.name, spec.name) || Boolean(spec.was && sameName(channel.name, spec.was)));

/** The channels of this bot in a list, by their key in layout.js. */
export const findChannels = (channels) => Object.fromEntries(CATEGORIES.flatMap((c) => c.channels)
  .map((spec) => [spec.key, channels.find((c) => isSpec(c, spec))]).filter(([, channel]) => channel));

// Built by this bot, but with an older look. Without its log channel there is nothing to go by.
function isOld(guild, channels) {
  const log = channels.find((c) => isSpec(c, LOG));
  return Boolean(log && guild.roles.some((r) => sameName(r.name, FOUNDER.name)) && log.topic !== lookTopic(LOG.topic, guild));
}

const RULES = [
  { name: 'Arete: no invites', trigger_type: 1, trigger_metadata: { keyword_filter: ['*discord.gg/*', '*discord.com/invite/*', '*discordapp.com/invite/*'] } },
  { name: 'Arete: no spam', trigger_type: 3 },
  { name: 'Arete: no mass pings', trigger_type: 5, trigger_metadata: { mention_total_limit: 6, mention_raid_protection_enabled: true }, silence: 600 },
  {
    name: 'Arete: no scams', trigger_type: 1, silence: 3600,
    trigger_metadata: {
      keyword_filter: ['*free nitro*', '*nitro for free*', '*nitro giveaway*', '*free robux*', '*steam gift 50*', '*50$ gift*', '*crypto casino*',
        '*dlscord*', '*discorcl*', '*discord-gift*', '*discord-nitro*', '*discordnitro*', '*steamcomrnunity*', '*steamcommunnity*', '*steancommunity*'],
    },
  },
  { name: 'Arete: no slurs or NSFW', trigger_type: 4, trigger_metadata: { presets: [2, 3] } },
];

// True for a server that is still empty, where a build was cut off, or with an older look
export function needsBuild(guild, channels) {
  const has = (name) => guild.roles.some((r) => sameName(r.name, name));
  return !channels.some((c) => c.type === TEXT_CHANNEL) || (has(ROLES.team.name) && !has(FOUNDER.name)) || isOld(guild, channels);
}

// The buttons of the first look, which had no banners of their own
const OLD_BUTTONS = { welcome: '"ping:', help: '"ticket-open:' };

// A number for what is in a message, so that a new look only changes the messages that are really different
export function printOf(body) {
  let [a, b] = [0xdeadbeef, 0x41c6ce57];
  for (const letter of JSON.stringify(body)) {
    a = Math.imul(a ^ letter.codePointAt(0), 2654435761);
    b = Math.imul(b ^ letter.codePointAt(0), 1597334677);
  }
  return (b >>> 11) * 4294967296 + (a >>> 0);
}

/** `same` is whether this is what the bot put there the last time. */
async function panel(discord, channelId, botId, key, body, { isNew, same }) {
  const recent = isNew ? [] : await discord.get(`/channels/${channelId}/messages?limit=100`);
  const mine = recent.filter((m) => m.author.id === botId).map((m) => ({ id: m.id, json: JSON.stringify(m.components ?? []) }));
  const old = mine.find((m) => m.json.includes(`/${bannerFile(key)}`) || (OLD_BUTTONS[key] && m.json.includes(OLD_BUTTONS[key])));
  if (!old) await discord.send(channelId, body);
  // Discord wants exactly these empty values when an old message gets the new layout
  else if (!same) {
    await discord.patch(`/channels/${channelId}/messages/${old.id}`, { ...body, content: null, embeds: [] });
  }
}

/**
 * The new order of the roles, for Discord. Only the roles of this bot trade places. An empty list when it is good already,
 * and null as long as the bot can't do it: all of them have to be under its own role, each on a place of its own.
 */
export function orderOfRoles(roles, guildId, botId) {
  const now = [...roles].sort(byRank);
  const ours = (r) => ROLE_ORDER.findIndex((name) => sameName(name, r.name));
  const top = now.findIndex((r) => r.tags?.bot_id === botId);
  const below = now.slice(top + 1).filter((r) => r.id !== guildId);
  const sorted = below.filter((r) => ours(r) >= 0).sort((a, b) => ours(a) - ours(b));
  if (top < 0 || sorted.length < now.filter((r) => ours(r) >= 0).length || now[top].position <= below.length) return null;
  const wanted = below.map((r) => (ours(r) >= 0 ? sorted.shift() : r));
  return wanted.every((r, i) => r === below[i]) ? [] : wanted.map(({ id }, i) => ({ id, position: wanted.length - i }));
}

/** The channels that are not in the look any more, with what people wrote in them. The same name in another category is someone else's. */
export async function leftovers(discord, channels) {
  const parent = channels.find((c) => c.type === CATEGORY && sameName(c.name, GONE.category));
  const left = channels.filter((c) => c.type === TEXT_CHANNEL && bornAt(c.id) < Date.parse(GONE.before) && (!c.parent_id || c.parent_id === parent?.id) && GONE.channels.some((name) => sameName(name, c.name)));
  // Type 0 and 19 are messages and answers. The rest is Discord's own, like "joined the server"
  return Promise.all(left.map(async (channel) => ({
    channel, people: (await discord.get(`/channels/${channel.id}/messages?limit=100`)).filter((m) => !m.author.bot && [0, 19].includes(m.type ?? 0)),
  })));
}

/** Returns what was added, what did not work, and whether the build is finished. */
export async function buildServer(discord, { guild, channels, app, origin, files: given, live = async () => null }) {
  // A file of the bot itself counts for the free plan too
  const files = Object.fromEntries(Object.entries(given).map(([name, get]) => [name, (...args) => {
    discord.spend();
    return get(...args);
  }]));
  const done = [];
  const problems = [];
  try {
    await build();
    return { done, problems, finished: true };
  } catch (error) {
    if (!(error instanceof OutOfTime)) throw error;
    return { done, problems, finished: false };
  }

  async function build() {
    const old = isOld(guild, channels);
    const base = `/guilds/${guild.id}`;
    const me = await discord.get(`${base}/members/${app.id}`);
    const everyone = guild.roles.find((r) => r.id === guild.id);
    const mine = guild.roles.filter((r) => me.roles.includes(r.id)).reduce((all, r) => all | BigInt(r.permissions), BigInt(everyone.permissions));
    const isAdmin = mine & (1n << 3n);
    const missing = Object.keys(P).filter((name) => !isAdmin && !(mine & P[name]));
    if (missing.length) throw new Error(`I miss these permissions: ${missing.join(', ')}. Invite me again with the link on my page.`);

    const roles = {};
    for (const [key, spec] of Object.entries(ROLES)) {
      let role = guild.roles.find((r) => sameName(r.name, spec.name));
      if (!role) {
        role = await makeRole(spec);
      } else if (old) await recolor(role, spec);
      roles[key] = role.id;
    }
    if (BigInt(everyone.permissions) & P.MentionEveryone) {
      await discord.patch(`${base}/roles/${guild.id}`, { permissions: String(BigInt(everyone.permissions) & ~P.MentionEveryone) }, REASON);
      done.push('@everyone pings only for the team');
    }

    const ids = { everyone: guild.id, team: roles.team, bot: app.id };
    const found = {};
    const fresh = new Set();
    const order = [];
    for (const category of CATEGORIES) {
      let parent = category.name && (channels.find((c) => c.type === CATEGORY && sameName(c.name, category.name))
        ?? (category.was && channels.find((c) => c.type === CATEGORY && sameName(c.name, category.was))));
      const absent = category.channels.filter((spec) => {
        const channel = channels.find((c) => isSpec(c, spec));
        if (channel) found[spec.key] = channel;
        return !channel;
      });
      if (old && parent && parent.name !== category.name && (isBare(parent.name) || (category.was && sameName(parent.name, category.was)))) await rename(parent, { name: category.name });
      if (!parent && category.name && absent.length) {
        const hidden = category.channels.every((c) => ['team', 'panel'].includes(c.access));
        parent = await discord.post(`${base}/channels`, {
          name: category.name, type: CATEGORY, permission_overwrites: hidden ? overwritesFor('team', ids) : [],
        }, REASON);
      }
      for (const spec of absent) {
        const channel = await discord.post(`${base}/channels`, {
          name: spec.name, type: spec.type ?? TEXT_CHANNEL, parent_id: parent?.id, topic: spec.topic,
          permission_overwrites: overwritesFor(spec.access, ids),
        }, REASON);
        found[spec.key] = channel;
        fresh.add(channel.id);
        done.push(`#${spec.name}`);
      }
      if (parent) order.push(parent);
      for (const spec of category.channels) {
        const channel = found[spec.key];
        if ((channel.parent_id ?? undefined) === parent?.id) order.push(channel);
        // The topic of the log says which look this is, so that one comes last
        const topic = spec === LOG ? channel.topic : spec.topic;
        const name = isBare(channel.name) || channel.name === spec.before || (spec.was && sameName(channel.name, spec.was)) ? spec.name : channel.name;
        if (old && (channel.name !== name || (channel.topic ?? undefined) !== topic)) await rename(channel, { name, topic });
      }
    }
    // A channel that got buttons in a new look: from then on only the bot starts something there
    for (const spec of old ? CATEGORIES.flatMap((c) => c.channels).filter((c) => c.access === 'help' && !fresh.has(found[c.key].id)) : []) {
      const now = found[spec.key].permission_overwrites ?? [];
      const wanted = overwritesFor('help', ids).filter((o) => {
        const has = now.find((one) => one.id === o.id) ?? { allow: '0', deny: '0' };
        return (BigInt(has.allow) & BigInt(o.allow)) !== BigInt(o.allow) || (BigInt(has.deny) & BigInt(o.deny)) !== BigInt(o.deny);
      });
      // The bot itself first, or it would lock itself out
      for (const { id, ...change } of wanted.reverse()) await attempt(`rights in ${spec.name}`, () => discord.put(`/channels/${found[spec.key].id}/permissions/${id}`, change, REASON));
    }
    // Also when an earlier run made them, because a big build takes more than one
    if (old && order.some(({ id }) => Date.now() - bornAt(id) < 3_600_000)) await attempt('order of the channels', () => discord.patch(`${base}/channels`, order.map(({ id }, position) => ({ id, position })), REASON));

    const icons = await loadIcons();
    const idOf = Object.fromEntries(Object.entries(found).map(([key, channel]) => [key, channel.id]));
    // The live connection remembers what the bot put there, so what did not change costs nothing.
    // In a finished server only for a moment: /setup then looks whether they are all still there
    const since = needsBuild(guild, channels) ? 0 : Date.now() - 600_000;
    const memory = await live('/panels', {});
    // Just after an update the live connection can still run the version before this one
    if (memory && !memory.known) throw new OutOfTime('The live connection is not up to date yet');
    const ready = {};
    try {
      for (const key of Object.keys(PANELS)) {
        const id = idOf[key];
        const isNew = fresh.has(id);
        const body = panelFor(key, { origin, roles, icons, channels: idOf });
        const print = printOf(body);
        const last = memory?.known[id];
        const same = last?.print === print;
        if (same && last.at > since && !isNew) continue;
        await panel(discord, id, app.id, key, body, { isNew, same });
        ready[id] = print;
      }
    } finally {
      if (Object.keys(ready).length) await live('/panels', { ready });
    }

    if (old && !OUT) {
      const recent = await discord.get(`/channels/${idOf.releases}/messages?limit=100`);
      const early = recent.filter((m) => m.author.id === app.id && JSON.stringify(m.components ?? []).includes(RELEASE_PAGE));
      for (const { id } of early) await attempt('a release that is not out yet', () => discord.call('DELETE', `/channels/${idOf.releases}/messages/${id}`, undefined, REASON));
    }

    // The bot says hello to new members itself (hello.js), so flag 1 turns Discord's own message off
    if (guild.system_channel_id !== idOf.hello || !(guild.system_channel_flags & 1)) {
      await discord.patch(base, { system_channel_id: idOf.hello, system_channel_flags: guild.system_channel_flags | 1 }, REASON);
      done.push('welcome messages');
    }
    if (!guild.banner && guild.features.includes('BANNER')) {
      const image = await files.picture('server-banner.jpg').catch(() => null);
      if (image) await attempt('server banner', () => discord.patch(base, { banner: image }, REASON));
    }

    if (old) await clear();

    const existing = await discord.get(`${base}/auto-moderation/rules`);
    for (const { silence, ...rule } of RULES) {
      const actions = [
        { type: 1 }, { type: 2, metadata: { channel_id: idOf.log } }, ...(silence ? [{ type: 3, metadata: { duration_seconds: silence } }] : []),
      ];
      const own = existing.find((r) => r.name === rule.name);
      if (own) {
        // What a person chose for a rule stays, except in what the new look changes
        if (old && silence && !own.actions?.some((a) => a.type === 3)) {
          await attempt(rule.name, () => discord.patch(`${base}/auto-moderation/rules/${own.id}`, { trigger_metadata: rule.trigger_metadata, actions }, REASON));
        }
        continue;
      }
      if (rule.trigger_type !== 1 && existing.some((r) => r.trigger_type === rule.trigger_type)) continue;
      await attempt(rule.name, () => discord.post(`${base}/auto-moderation/rules`, {
        ...rule, event_type: 1, enabled: true, exempt_roles: [roles.team], actions,
      }, REASON));
    }
    if (old || !guild.roles.some((r) => sameName(r.name, FOUNDER.name))) await settings();
    // For the PDF of a ticket, and the numbers. If this fails, it is tried again when it is needed
    try {
      await allowIntents(discord, app);
    } catch (error) {
      if (error instanceof OutOfTime) throw error;
      problems.push(`reading messages: ${error.message}`);
    }

    // Last, because this role is the sign that everything above is there
    let founder = guild.roles.find((r) => sameName(r.name, FOUNDER.name));
    if (!founder) {
      founder = await makeRole(FOUNDER);
      await discord.put(`${base}/members/${guild.owner_id}/roles/${founder.id}`, undefined, REASON);
    } else if (old) await recolor(founder, FOUNDER);
    if (found.log.topic !== lookTopic(LOG.topic, guild)) await dress();
    if (found.log.topic !== lookTopic(LOG.topic, guild)) {
      await discord.patch(`/channels/${idOf.log}`, { topic: lookTopic(LOG.topic, guild) }, REASON);
      if (old) done.push(`look ${LOOK}`);
    }

    async function clear() {
      const gone = (await leftovers(discord, channels)).filter(({ people }) => !people.length).map(({ channel }) => channel);
      for (const { id, name } of gone) await attempt(`taking #${name} away`, () => discord.call('DELETE', `/channels/${id}`, undefined, REASON));
      const parent = channels.find((c) => c.type === CATEGORY && sameName(c.name, GONE.category));
      if (parent && !channels.some((c) => c.parent_id === parent.id && !gone.includes(c))) await attempt(`taking ${parent.name} away`, () => discord.call('DELETE', `/channels/${parent.id}`, undefined, REASON));
      for (const { id, name } of guild.roles.filter((r) => GONE.roles.some((one) => sameName(one, r.name)))) await attempt(`taking the role ${name} away`, () => discord.call('DELETE', `${base}/roles/${id}`, undefined, REASON));
      // The bot's own news about what comes next tells it too
      const said = (await discord.get(`/channels/${idOf.announcements}/messages?limit=50`))
        .find((m) => m.author.id === app.id && JSON.stringify(m.components ?? []).includes(GONE.app));
      if (said) await attempt('the news about the new apps', () => discord.patch(`/channels/${idOf.announcements}/messages/${said.id}`, { ...plansMessage({ channels: idOf, roleId: roles.news, origin }), content: null, embeds: [] }));
    }

    // The bot's own name and profile. What does not work here is not worth stopping for
    async function dress() {
      const role = guild.roles.find((r) => sameName(r.name, BOT_ROLE.name));
      // The role can be there already without the bot having it, when the last run was cut off in between
      if (!role || !me.roles.includes(role.id)) await attempt('the bot has its role', async () => discord.put(`${base}/members/${app.id}/roles/${(role ?? await makeRole(BOT_ROLE)).id}`, undefined, REASON));
      if (role) await recolor(role, BOT_ROLE);
      for (const spec of EXTRA_ROLES) {
        if (guild.roles.some((r) => sameName(r.name, spec.name))) continue;
        // With a new name it is still the same role, so everyone who has it keeps it
        const before = spec.was && guild.roles.find((r) => sameName(r.name, spec.was));
        await attempt(`role ${spec.name}`, () => (before ? discord.patch(`${base}/roles/${before.id}`, { name: spec.name }, REASON) : makeRole(spec)), false);
      }
      const booster = guild.roles.find((r) => r.tags && 'premium_subscriber' in r.tags);
      // Only when nobody has chosen a color or an icon for it yet
      if (booster && !booster.icon && [0, 0xf47fff].includes(booster.colors?.primary_color ?? 0)) await recolor(booster, BOOSTER_ROLE);
      await attempt('profile banner', async () => discord.patch('/users/@me', { banner: await files.picture('profile.gif') }));
      if (app.description !== ABOUT()) await attempt('about me', () => discord.patch('/applications/@me', { description: ABOUT() }));
    }

    async function settings() {
      const change = {};
      // New accounts have to wait 5 minutes before they can talk, and a stricter choice stays
      if ((guild.verification_level ?? 0) < 2) change.verification_level = 2;
      // Discord looks at the pictures of everyone, and a phone only buzzes when someone means you
      if (guild.explicit_content_filter !== 2) change.explicit_content_filter = 2;
      if (guild.default_message_notifications !== 1) change.default_message_notifications = 1;
      if (Object.keys(change).length) await attempt('safe settings', () => discord.patch(base, change, REASON));

      // Only the owner can turn Community on, because they accept Discord's guidelines for it
      if (!guild.features.includes('COMMUNITY')) return;
      await attempt('Community', () => discord.patch(base, {
        rules_channel_id: idOf.rules, public_updates_channel_id: idOf.team, safety_alerts_channel_id: idOf.log,
        ...(guild.description ? {} : { description: WELCOME.description }),
      }, REASON));
      await attempt('welcome screen', () => discord.patch(`${base}/welcome-screen`, {
        enabled: true, description: WELCOME.description,
        welcome_channels: WELCOME.channels.map(([key, emoji_name, description]) => ({ channel_id: idOf[key], emoji_id: null, emoji_name, description })),
      }, REASON));
      // Discord has no official way for bots to do this. If it says no, the owner does it in the settings
      if (!guild.features.includes('MEMBER_VERIFICATION_GATE_ENABLED')) {
        await attempt('agreeing to the rules', () => discord.patch(`${base}/member-verification`, {
          enabled: true, form_fields: [{ field_type: 'TERMS', label: 'Read and agree to the server rules', required: true, values: SERVER_RULES }],
        }, REASON));
      }
    }
  }

  function rename(channel, changes) {
    return attempt(`#${changes.name}`, () => discord.patch(`/channels/${channel.id}`, changes, REASON));
  }

  // Pictures behind a name are only for servers with enough boosts
  async function iconOf({ icon }) {
    return icon && guild.features.includes('ROLE_ICONS') ? { icon: await files.picture(icon) } : {};
  }

  async function makeRole(spec) {
    const role = await discord.post(`/guilds/${guild.id}/roles`, { ...roleBody(spec, guild), ...await iconOf(spec) }, REASON);
    done.push(`role ${spec.name}`);
    return role;
  }

  async function recolor(role, spec) {
    const colors = colorsOf(spec, guild);
    const same = role.colors?.primary_color === colors.primary_color && (role.colors.secondary_color ?? null) === colors.secondary_color;
    const change = { ...(same ? {} : { colors }), ...(role.icon || role.unicode_emoji ? {} : await iconOf(spec)) };
    if (Object.keys(change).length) await attempt(`look of ${spec.name}`, () => discord.patch(`/guilds/${guild.id}/roles/${role.id}`, change, REASON));
  }

  // The app has its own emoji, which work in every server. Without them the messages are still fine.
  async function loadIcons() {
    const icons = {};
    try {
      const { items } = await discord.get(`/applications/${app.id}/emojis`);
      for (const [name, image] of Object.entries(await files.icons())) {
        const there = items.find((e) => e.name === iconName(name));
        icons[name] = (there ?? await discord.post(`/applications/${app.id}/emojis`, { name: iconName(name), image: `data:image/png;base64,${image}` })).id;
      }
    } catch (error) {
      if (error instanceof OutOfTime) throw error;
      problems.push(`icons: ${error.message}`);
    }
    return icons;
  }

  async function attempt(name, action, tell = true) {
    try {
      await action();
      if (tell) done.push(name);
    } catch (error) {
      if (error instanceof OutOfTime) throw error;
      problems.push(`${name}: ${error.message}`);
    }
  }
}
