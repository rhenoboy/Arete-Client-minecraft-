import {
  ActionRowBuilder, ButtonBuilder, ButtonStyle, ChannelType, Client, Events, GatewayIntentBits,
  InteractionContextType, MessageFlags, OAuth2Scopes, PermissionFlagsBits as P, SlashCommandBuilder,
} from 'discord.js';
import { BOT_PERMISSIONS, GITHUB, ROLES, TEXT } from './layout.js';
import { fetchReleases, pickNew, releaseMessage } from './releases.js';
import { setupGuild } from './setup.js';

const COMMANDS = [
  new SlashCommandBuilder().setName('setup').setDescription('Build the Arete server. Adds what is missing, deletes nothing.')
    .setDefaultMemberPermissions(P.Administrator).setContexts(InteractionContextType.Guild),
  new SlashCommandBuilder().setName('download').setDescription('Get the newest version of Arete Client.')
    .setContexts(InteractionContextType.Guild),
];
const quiet = (content) => ({ content, flags: MessageFlags.Ephemeral });

export function createBot({ state, save, assets = {}, welcomes = true, rest, getReleases = fetchReleases, log = console.log }) {
  const intents = [GatewayIntentBits.Guilds];
  if (welcomes) intents.push(GatewayIntentBits.GuildMembers);
  // Nothing the bot sends can ping, unless that message says so itself.
  const client = new Client({ intents, rest, allowedMentions: { parse: [] } });
  const guildState = (id) => (state.guilds[id] ??= {});
  const building = new Set();
  const opening = new Set();

  client.inviteLink = () => client.generateInvite({
    scopes: [OAuth2Scopes.Bot, OAuth2Scopes.ApplicationsCommands], permissions: BOT_PERMISSIONS,
  });

  async function runSetup(interaction) {
    const { guild } = interaction;
    if (interaction.user.id !== guild.ownerId) return interaction.reply(quiet('Only the owner of the server can do this.'));
    if (building.has(guild.id)) return interaction.reply(quiet('I am already building.'));
    building.add(guild.id);
    try {
      await interaction.deferReply({ flags: MessageFlags.Ephemeral });
      const result = await setupGuild(guild, guildState(guild.id), { ...assets, welcomesItself: welcomes });
      state.guilds[guild.id] = result.saved;
      save(state);
      const lines = [result.done.length ? `Done. Added: ${result.done.join(', ')}.` : 'Everything was already in place.'];
      if (result.problems.length) lines.push(`Not possible: ${result.problems.join(' | ')}`);
      log(lines.join('\n'));
      await interaction.editReply(lines.join('\n').slice(0, 1900));
    } catch (error) {
      log(`Setup stopped: ${error.message}`);
      if (interaction.deferred) await interaction.editReply(`I stopped halfway: ${error.message}\nFix that and run /setup again, it goes on where it was.`.slice(0, 1900));
      else throw error;
    } finally {
      building.delete(guild.id);
    }
  }

  async function togglePing(interaction, key) {
    const roleId = guildState(interaction.guildId).roles?.[key];
    if (!roleId || !ROLES[key]) return interaction.reply(quiet('This button does not work any more.'));
    await interaction.deferReply({ flags: MessageFlags.Ephemeral });
    const on = !interaction.member.roles.cache.has(roleId);
    await interaction.member.roles[on ? 'add' : 'remove'](roleId);
    await interaction.editReply(on ? `${ROLES[key].name} are on.` : `${ROLES[key].name} are off.`);
  }

  async function openTicket(interaction) {
    const { guild, user, channel } = interaction;
    const saved = guildState(guild.id);
    const lock = `${guild.id}:${user.id}`;
    if (opening.has(lock)) return interaction.reply(quiet('Your ticket is opening.'));
    opening.add(lock);
    try {
      await interaction.deferReply({ flags: MessageFlags.Ephemeral });
      const tickets = (saved.tickets ??= {});
      if (tickets[user.id]) {
        const old = await channel.threads.fetch(tickets[user.id]).catch(() => null);
        if (old && !old.locked) return await interaction.editReply(`You already have a ticket: ${old}`);
      }
      const thread = await channel.threads.create({
        name: `ticket-${user.username}`.slice(0, 100), type: ChannelType.PrivateThread, invitable: false,
      });
      tickets[user.id] = thread.id;
      save(state);
      await thread.members.add(user.id);
      await thread.send({
        content: `${TEXT.ticket(`<@${user.id}>`)}${saved.roles?.team ? `\n<@&${saved.roles.team}>` : ''}`,
        allowedMentions: { users: [user.id], roles: saved.roles?.team ? [saved.roles.team] : [] },
        components: [new ActionRowBuilder().addComponents(
          new ButtonBuilder().setCustomId('ticket:close').setLabel('Close ticket').setStyle(ButtonStyle.Secondary),
        )],
      });
      await interaction.editReply(`Your ticket is open: ${thread}`);
    } finally {
      opening.delete(lock);
    }
  }

  async function closeTicket(interaction) {
    const tickets = guildState(interaction.guildId).tickets ?? {};
    const owner = Object.keys(tickets).find((id) => tickets[id] === interaction.channelId);
    const allowed = interaction.user.id === owner || interaction.memberPermissions.has(P.ManageThreads);
    if (!allowed) return interaction.reply(quiet('Only the team or the person who opened it can close this.'));
    await interaction.reply('Ticket closed. Need more help? Open a new one.');
    if (owner) {
      delete tickets[owner];
      save(state);
    }
    await interaction.channel.edit({ archived: true, locked: true });
  }

  async function download(interaction) {
    await interaction.deferReply();
    const [latest] = await getReleases();
    await interaction.editReply(latest ? releaseMessage(latest)
      : `There is no public release yet. It will show up in ${guildState(interaction.guildId).channels ? `<#${guildState(interaction.guildId).channels.releases}>` : 'the releases channel'} first. The code is on [GitHub](<${GITHUB}>).`);
  }

  client.checkReleases = async () => {
    const releases = await getReleases();
    for (const [guildId, saved] of Object.entries(state.guilds)) {
      const channel = client.guilds.cache.get(guildId)?.channels.cache.get(saved.channels?.releases);
      if (!channel) continue;
      const { fresh, seen } = pickNew(releases, saved.releases);
      for (const release of fresh) {
        const role = saved.roles?.releases;
        await channel.send({
          ...releaseMessage(release), content: role ? `<@&${role}>` : undefined,
          allowedMentions: { roles: role ? [role] : [] },
        });
        saved.releases = [release.id, ...saved.releases];
        save(state);
      }
      saved.releases = seen;
      save(state);
    }
  };

  client.on(Events.GuildMemberAdd, async (member) => {
    const { channels } = guildState(member.guild.id);
    if (!channels || member.user.bot) return;
    try {
      await member.guild.channels.cache.get(channels.general)?.send({
        content: TEXT.welcome(`<@${member.id}>`, `<#${channels.start}>`), allowedMentions: { users: [member.id] },
      });
    } catch (error) {
      log(`No welcome sent: ${error.message}`);
    }
  });

  client.on(Events.InteractionCreate, async (interaction) => {
    try {
      if (!interaction.inCachedGuild()) return;
      if (interaction.isChatInputCommand()) {
        if (interaction.commandName === 'setup') await runSetup(interaction);
        if (interaction.commandName === 'download') await download(interaction);
      } else if (interaction.isButton()) {
        const [kind, value] = interaction.customId.split(':');
        if (kind === 'ping') await togglePing(interaction, value);
        if (interaction.customId === 'ticket:open') await openTicket(interaction);
        if (interaction.customId === 'ticket:close') await closeTicket(interaction);
      }
    } catch (error) {
      log(`Something went wrong: ${error.message}`);
      const sorry = quiet('That did not work. Try again in a moment, or tell the team.');
      await (interaction.deferred || interaction.replied ? interaction.editReply(sorry.content) : interaction.reply(sorry)).catch(() => {});
    }
  });

  client.on(Events.Error, (error) => log(`Discord: ${error.message}`));
  client.once(Events.ClientReady, async () => {
    try {
      await client.application.commands.set(COMMANDS);
      client.emit('areteReady');
    } catch (error) {
      log(`The commands were not saved: ${error.message}`);
    }
  });
  return client;
}
