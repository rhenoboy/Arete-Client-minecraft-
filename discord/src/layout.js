// What the server looks like: roles, channels, texts. /setup builds this.
import { ChannelType, PermissionFlagsBits as P } from 'discord.js';

export const GOLD = 0xf4b942;
export const REPO = 'rhenoboy/Arete-Client-minecraft-';
export const GITHUB = `https://github.com/${REPO}`;

// Everything the bot needs. It can only hand out permissions that it has itself,
// so the ones of the Team role are in here too. No Administrator, no kick, no ban.
export const BOT_PERMISSIONS = [
  P.ViewChannel, P.ManageChannels, P.ManageRoles, P.ManageGuild,
  P.SendMessages, P.SendMessagesInThreads, P.CreatePublicThreads, P.CreatePrivateThreads,
  P.EmbedLinks, P.AttachFiles, P.AddReactions, P.ReadMessageHistory,
  P.MentionEveryone, P.ManageMessages, P.ManageThreads, P.ModerateMembers,
];

export const ROLES = {
  founder: { name: 'Founder', color: GOLD, hoist: true, permissions: [] },
  team: {
    name: 'Team', color: 0xe8e4da, hoist: true,
    permissions: [P.ManageMessages, P.ManageThreads, P.ModerateMembers],
  },
  releases: { name: 'Release pings', permissions: [] },
  news: { name: 'News pings', permissions: [] },
};

// access: 'open' = everyone talks, 'read' = only the team posts, 'help' = tickets only, 'team' = hidden
export const CATEGORIES = [
  {
    name: 'Arete',
    channels: [
      { key: 'start', name: 'start-here', access: 'read', topic: 'What Arete is, the rules, and your pings.' },
      { key: 'announcements', name: 'announcements', access: 'read', topic: 'News about Arete Client.' },
      { key: 'releases', name: 'releases', access: 'read', topic: 'New versions, straight from GitHub.' },
    ],
  },
  {
    name: 'Community',
    channels: [
      { key: 'general', name: 'general', access: 'open', topic: 'Talk about Arete, Minecraft and everything around it.' },
      { key: 'screenshots', name: 'screenshots', access: 'open', topic: 'Your worlds, builds and shaders.' },
      { key: 'ideas', name: 'ideas', access: 'open', topic: 'What should Arete do next?' },
    ],
  },
  {
    name: 'Support',
    channels: [
      { key: 'help', name: 'help', access: 'help', topic: 'Stuck? Open a private ticket with the team.' },
      { key: 'bugs', name: 'bug-reports', access: 'open', topic: 'Say your Minecraft version, what you did and what happened.' },
    ],
  },
  {
    name: 'Voice',
    channels: [
      { key: 'lounge', name: 'Lounge', access: 'open', type: ChannelType.GuildVoice },
      { key: 'party', name: 'Party', access: 'open', type: ChannelType.GuildVoice },
    ],
  },
  {
    name: 'Team',
    channels: [
      { key: 'team', name: 'team-chat', access: 'team', topic: 'Only the team sees this.' },
      { key: 'log', name: 'bot-log', access: 'team', topic: 'What the bot did.' },
    ],
  },
];

export const RULES = [
  '**Be kind.** No hate, harassment or threats.',
  '**No cheats.** Arete is a clean client. Don\'t ask for hacks or share them.',
  '**No spam or ads.** That includes server invites and unasked DMs.',
  '**Keep it safe for everyone.** No NSFW, no scams, no pirated accounts.',
  '**Protect your account.** The team never asks for your password, code or token.',
];

export const TEXT = {
  startTitle: 'Welcome to Arete Client',
  start: 'A clean and fast open source Minecraft launcher. Pick a version, press Play, and the performance mods are already in place.\n\n'
    + '*Arete is ancient Greek for excellence: becoming the best version of yourself.*',
  pings: 'Choose what you want to hear about. Press again to turn it off.',
  disclaimer: 'Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.',
  helpTitle: 'Need a hand?',
  help: 'Press the button and a private ticket opens. Only you and the team can see it.\n\n'
    + 'Handy to have ready: your Minecraft version, what you did and what went wrong.',
  ticket: (user) => `Hi ${user}! Tell us what is going on and add a screenshot if you can. Someone from the team will reply here.`,
  welcome: (user, start) => `Welcome ${user}! Everything you need is in ${start}.`,
};
