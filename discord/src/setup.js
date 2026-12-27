// Builds the server from layout.js. Safe to run again: it finds what is already there by
// name, only adds what is missing, and never deletes a channel, role or message.
import { OutOfTime } from './discord.js';
import {
  BOT_PERMISSIONS, CATEGORIES, CATEGORY, FOUNDER, P, ROLES, TEXT_CHANNEL, bits, helpPanel, startPanel,
} from './layout.js';

const REASON = 'Arete setup';
// "💬・general" is still "general"
const plain = (name) => name.toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '');
const sameName = (a, b) => plain(a) === plain(b);

export function overwritesFor(access, ids) {
  const entry = (id, type, allow, deny = 0n) => ({ id, type, allow: String(allow), deny: String(deny) });
  const everyone = (allow, deny) => entry(ids.everyone, 0, allow, deny);
  const bot = entry(ids.bot, 1, bits(P.ViewChannel, P.SendMessages, P.EmbedLinks, P.ReadMessageHistory, P.CreatePrivateThreads, P.SendMessagesInThreads));
  const silent = bits(P.SendMessages, P.CreatePublicThreads, P.CreatePrivateThreads);
  switch (access) {
    case 'read': return [everyone(0n, silent), entry(ids.team, 0, P.SendMessages), bot];
    case 'help': return [everyone(P.SendMessagesInThreads, silent), bot];
    case 'team': return [everyone(0n, P.ViewChannel), entry(ids.team, 0, P.ViewChannel), bot];
    default: return [];
  }
}

const roleBody = (spec) => ({
  name: spec.name, permissions: String(spec.permissions ?? 0n), hoist: spec.hoist ?? false,
  ...(spec.color ? { colors: { primary_color: spec.color } } : {}),
});

const RULES = [
  { name: 'Arete: no invites', trigger_type: 1, trigger_metadata: { keyword_filter: ['*discord.gg/*', '*discord.com/invite/*', '*discordapp.com/invite/*'] } },
  { name: 'Arete: no spam', trigger_type: 3 },
  { name: 'Arete: no mass pings', trigger_type: 5, trigger_metadata: { mention_total_limit: 6 } },
  { name: 'Arete: no slurs or NSFW', trigger_type: 4, trigger_metadata: { presets: [2, 3] } },
];

// True for a server that is still empty, or where a build was cut off
export function needsBuild(guild, channels) {
  const has = (name) => guild.roles.some((r) => sameName(r.name, name));
  return !channels.some((c) => c.type === TEXT_CHANNEL) || (has(ROLES.team.name) && !has(FOUNDER.name));
}

async function panel(discord, channelId, botId, prefix, message) {
  const recent = await discord.get(`/channels/${channelId}/messages?limit=50`);
  const old = recent.find((m) => m.author.id === botId
    && m.components?.some((r) => r.components?.some((c) => c.custom_id?.startsWith(prefix))));
  if (old) await discord.patch(`/channels/${channelId}/messages/${old.id}`, message);
  else await discord.send(channelId, message);
}

/** Returns what was added, what did not work, and whether the build is finished. */
export async function buildServer(discord, { guild, channels, app, origin, banner }) {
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
        role = await discord.post(`${base}/roles`, roleBody(spec), REASON);
        done.push(`role ${spec.name}`);
      }
      roles[key] = role.id;
    }
    if (BigInt(everyone.permissions) & P.MentionEveryone) {
      await discord.patch(`${base}/roles/${guild.id}`, { permissions: String(BigInt(everyone.permissions) & ~P.MentionEveryone) }, REASON);
      done.push('@everyone pings only for the team');
    }

    const ids = { everyone: guild.id, team: roles.team, bot: app.id };
    const found = {};
    for (const category of CATEGORIES) {
      let parent = channels.find((c) => c.type === CATEGORY && sameName(c.name, category.name));
      const absent = category.channels.filter((spec) => {
        const channel = channels.find((c) => c.type === (spec.type ?? TEXT_CHANNEL) && sameName(c.name, spec.name));
        if (channel) found[spec.key] = channel.id;
        return !channel;
      });
      if (!parent && absent.length) {
        const hidden = category.channels.every((c) => c.access === 'team');
        parent = await discord.post(`${base}/channels`, {
          name: category.name, type: CATEGORY, permission_overwrites: hidden ? overwritesFor('team', ids) : [],
        }, REASON);
      }
      for (const spec of absent) {
        const channel = await discord.post(`${base}/channels`, {
          name: spec.name, type: spec.type ?? TEXT_CHANNEL, parent_id: parent.id, topic: spec.topic,
          permission_overwrites: overwritesFor(spec.access, ids),
        }, REASON);
        found[spec.key] = channel.id;
        done.push(`#${spec.name}`);
      }
    }

    await panel(discord, found.start, app.id, 'ping:', startPanel(origin, roles));
    await panel(discord, found.help, app.id, 'ticket-open:', helpPanel(roles));

    // Discord itself says hello to new members, in #general (flag 1 would turn that off)
    if (guild.system_channel_id !== found.general || guild.system_channel_flags & 1) {
      await discord.patch(base, { system_channel_id: found.general, system_channel_flags: guild.system_channel_flags & ~1 }, REASON);
      done.push('welcome messages');
    }
    if (!guild.banner && guild.features.includes('BANNER')) {
      const image = await banner().catch(() => null);
      if (image) await attempt('server banner', () => discord.patch(base, { banner: image }, REASON));
    }

    const existing = await discord.get(`${base}/auto-moderation/rules`);
    for (const rule of RULES) {
      const once = rule.trigger_type !== 1;
      if (existing.some((r) => r.name === rule.name || (once && r.trigger_type === rule.trigger_type))) continue;
      await attempt(rule.name, () => discord.post(`${base}/auto-moderation/rules`, {
        ...rule, event_type: 1, enabled: true, exempt_roles: [roles.team],
        actions: [{ type: 1 }, { type: 2, metadata: { channel_id: found.log } }],
      }, REASON));
    }

    // Last, because this role is the sign that everything above is there
    let founder = guild.roles.find((r) => sameName(r.name, FOUNDER.name));
    if (!founder) {
      founder = await discord.post(`${base}/roles`, roleBody(FOUNDER), REASON);
      done.push(`role ${FOUNDER.name}`);
      await discord.put(`${base}/members/${guild.owner_id}/roles/${founder.id}`, undefined, REASON);
    }
  }

  async function attempt(name, action) {
    try {
      await action();
      done.push(name);
    } catch (error) {
      if (error instanceof OutOfTime) throw error;
      problems.push(`${name}: ${error.message}`);
    }
  }
}
