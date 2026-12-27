// Builds the server from layout.js. Safe to run again: it finds what is already there by
// name, only adds what is missing, and never deletes a channel, role or message.
import {
  ActionRowBuilder, AttachmentBuilder, AutoModerationActionType, AutoModerationRuleEventType,
  AutoModerationRuleKeywordPresetType, AutoModerationRuleTriggerType, ButtonBuilder, ButtonStyle,
  ChannelType, EmbedBuilder, GuildSystemChannelFlags, PermissionFlagsBits as P,
} from 'discord.js';
import { BOT_PERMISSIONS, CATEGORIES, GITHUB, GOLD, ROLES, RULES, TEXT } from './layout.js';

const sameName = (a, b) => a.toLowerCase() === b.toLowerCase();

export function missingPermissions(guild) {
  return guild.members.me.permissions.missing(BOT_PERMISSIONS);
}

export function overwritesFor(access, ids) {
  const bot = {
    id: ids.bot,
    allow: [P.ViewChannel, P.SendMessages, P.EmbedLinks, P.AttachFiles, P.ReadMessageHistory, P.CreatePrivateThreads, P.SendMessagesInThreads],
  };
  const silent = [P.SendMessages, P.CreatePublicThreads, P.CreatePrivateThreads];
  switch (access) {
    case 'read':
      return [{ id: ids.everyone, deny: silent }, { id: ids.team, allow: [P.SendMessages] }, bot];
    case 'help':
      return [{ id: ids.everyone, deny: silent, allow: [P.SendMessagesInThreads] }, bot];
    case 'team':
      return [{ id: ids.everyone, deny: [P.ViewChannel] }, { id: ids.team, allow: [P.ViewChannel] }, bot];
    default:
      return [];
  }
}

export function startMessage(banner) {
  const files = banner ? [new AttachmentBuilder(banner, { name: 'arete.gif' })] : [];
  const about = new EmbedBuilder().setColor(GOLD).setTitle(TEXT.startTitle).setDescription(TEXT.start);
  if (banner) about.setImage('attachment://arete.gif');
  const rules = new EmbedBuilder().setColor(GOLD).setTitle('Rules')
    .setDescription(RULES.map((rule, i) => `${i + 1}. ${rule}`).join('\n'));
  const pings = new EmbedBuilder().setColor(GOLD).setTitle('Your pings')
    .setDescription(TEXT.pings).setFooter({ text: TEXT.disclaimer });
  const row = new ActionRowBuilder().addComponents(
    new ButtonBuilder().setCustomId('ping:releases').setLabel('Releases').setStyle(ButtonStyle.Primary),
    new ButtonBuilder().setCustomId('ping:news').setLabel('News').setStyle(ButtonStyle.Primary),
    new ButtonBuilder().setLabel('GitHub').setStyle(ButtonStyle.Link).setURL(GITHUB),
  );
  return { embeds: [about, rules, pings], components: [row], files };
}

export function helpMessage() {
  return {
    embeds: [new EmbedBuilder().setColor(GOLD).setTitle(TEXT.helpTitle).setDescription(TEXT.help)],
    components: [new ActionRowBuilder().addComponents(
      new ButtonBuilder().setCustomId('ticket:open').setLabel('Open a ticket').setStyle(ButtonStyle.Primary),
    )],
  };
}

async function ensureRoles(guild, saved, done) {
  await guild.roles.fetch();
  const roles = {};
  for (const [key, spec] of Object.entries(ROLES)) {
    let role = guild.roles.cache.get(saved.roles?.[key]) ?? guild.roles.cache.find((r) => sameName(r.name, spec.name));
    if (!role) {
      role = await guild.roles.create({
        name: spec.name, colors: spec.color ? { primaryColor: spec.color } : undefined,
        hoist: spec.hoist ?? false, permissions: spec.permissions, reason: 'Arete setup',
      });
      done.push(`role ${spec.name}`);
    }
    roles[key] = role.id;
  }
  return roles;
}

async function ensureChannels(guild, saved, ids, done) {
  await guild.channels.fetch();
  const channels = {};
  for (const category of CATEGORIES) {
    const isTeam = category.channels.every((c) => c.access === 'team');
    let parent = guild.channels.cache.find((c) => c.type === ChannelType.GuildCategory && sameName(c.name, category.name));
    if (!parent) {
      parent = await guild.channels.create({
        name: category.name, type: ChannelType.GuildCategory,
        permissionOverwrites: isTeam ? overwritesFor('team', ids) : [], reason: 'Arete setup',
      });
      done.push(`category ${category.name}`);
    }
    for (const spec of category.channels) {
      const type = spec.type ?? ChannelType.GuildText;
      let channel = guild.channels.cache.get(saved.channels?.[spec.key])
        ?? guild.channels.cache.find((c) => c.type === type && sameName(c.name, spec.name));
      if (!channel) {
        channel = await guild.channels.create({
          name: spec.name, type, parent: parent.id, topic: spec.topic,
          permissionOverwrites: overwritesFor(spec.access, ids), reason: 'Arete setup',
        });
        done.push(`#${spec.name}`);
      }
      channels[spec.key] = channel.id;
    }
  }
  return channels;
}

// Edits the message from an earlier run, or posts a new one.
async function ensurePanel(guild, channelId, messageId, payload) {
  const channel = guild.channels.cache.get(channelId);
  if (messageId) {
    const old = await channel.messages.fetch(messageId).catch(() => null);
    if (old) return (await old.edit({ ...payload, attachments: [] })).id;
  }
  return (await channel.send(payload)).id;
}

async function ensureAutoMod(guild, teamId, logId, done) {
  const block = { type: AutoModerationActionType.BlockMessage };
  const alert = { type: AutoModerationActionType.SendAlertMessage, metadata: { channel: logId } };
  const wanted = [
    {
      name: 'Arete: no invites', triggerType: AutoModerationRuleTriggerType.Keyword,
      triggerMetadata: { keywordFilter: ['*discord.gg/*', '*discord.com/invite/*', '*discordapp.com/invite/*'] },
    },
    { name: 'Arete: no spam', triggerType: AutoModerationRuleTriggerType.Spam },
    {
      name: 'Arete: no mass pings', triggerType: AutoModerationRuleTriggerType.MentionSpam,
      triggerMetadata: { mentionTotalLimit: 6 },
    },
    {
      name: 'Arete: no slurs or NSFW', triggerType: AutoModerationRuleTriggerType.KeywordPreset,
      triggerMetadata: { presets: [AutoModerationRuleKeywordPresetType.Slurs, AutoModerationRuleKeywordPresetType.SexualContent] },
    },
  ];
  const existing = await guild.autoModerationRules.fetch();
  const problems = [];
  for (const rule of wanted) {
    const single = rule.triggerType !== AutoModerationRuleTriggerType.Keyword;
    if (existing.some((r) => r.name === rule.name || (single && r.triggerType === rule.triggerType))) continue;
    try {
      await guild.autoModerationRules.create({
        ...rule, eventType: AutoModerationRuleEventType.MessageSend, actions: [block, alert],
        enabled: true, exemptRoles: [teamId], reason: 'Arete setup',
      });
      done.push(rule.name);
    } catch (error) {
      problems.push(`${rule.name}: ${error.message}`);
    }
  }
  return problems;
}

export async function setupGuild(guild, saved, { startBanner, serverBanner, welcomesItself }) {
  const missing = missingPermissions(guild);
  if (missing.length) throw new Error(`I miss these permissions: ${missing.join(', ')}. Invite me again with the link from the bot window.`);

  const done = [];
  const problems = [];
  const roles = await ensureRoles(guild, saved, done);
  const ids = { everyone: guild.roles.everyone.id, team: roles.team, bot: guild.members.me.id };

  const everyone = guild.roles.everyone;
  if (everyone.permissions.has(P.MentionEveryone)) {
    await everyone.setPermissions(everyone.permissions.remove(P.MentionEveryone), 'Arete setup');
    done.push('@everyone pings only for the team');
  }

  const owner = await guild.fetchOwner();
  if (!owner.roles.cache.has(roles.founder)) await owner.roles.add(roles.founder, 'Arete setup');

  const channels = await ensureChannels(guild, saved, ids, done);
  const messages = {
    start: await ensurePanel(guild, channels.start, saved.messages?.start, startMessage(startBanner)),
    help: await ensurePanel(guild, channels.help, saved.messages?.help, helpMessage()),
  };

  // Discord's own join messages, or the bot's: never both.
  await guild.edit({
    systemChannel: channels.general,
    systemChannelFlags: welcomesItself
      ? [GuildSystemChannelFlags.SuppressJoinNotifications, GuildSystemChannelFlags.SuppressGuildReminderNotifications]
      : [GuildSystemChannelFlags.SuppressGuildReminderNotifications],
    reason: 'Arete setup',
  });
  if (serverBanner && !guild.banner && guild.features.includes('BANNER')) {
    try {
      await guild.setBanner(serverBanner, 'Arete setup');
      done.push('server banner');
    } catch (error) {
      problems.push(`Server banner: ${error.message}`);
    }
  }

  problems.push(...await ensureAutoMod(guild, roles.team, channels.log, done));
  return { saved: { ...saved, roles, channels, messages }, done, problems };
}
