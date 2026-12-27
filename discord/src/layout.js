// What the server looks like: roles, channels, texts. The bot builds this.
export const GOLD = 0xf4b942;
export const REPO = 'rhenoboy/Arete-Client-minecraft-';
export const GITHUB = `https://github.com/${REPO}`;

export const TEXT_CHANNEL = 0;
export const VOICE_CHANNEL = 2;
export const CATEGORY = 4;
export const PRIVATE_THREAD = 12;

// The names and bits are Discord's own
export const P = {
  ManageChannels: 1n << 4n, ManageGuild: 1n << 5n, AddReactions: 1n << 6n, ViewChannel: 1n << 10n,
  SendMessages: 1n << 11n, ManageMessages: 1n << 13n, EmbedLinks: 1n << 14n, AttachFiles: 1n << 15n,
  ReadMessageHistory: 1n << 16n, MentionEveryone: 1n << 17n, ManageRoles: 1n << 28n, ManageThreads: 1n << 34n,
  CreatePublicThreads: 1n << 35n, CreatePrivateThreads: 1n << 36n, SendMessagesInThreads: 1n << 38n, ModerateMembers: 1n << 40n,
};
export const bits = (...list) => list.reduce((all, bit) => all | bit, 0n);

// Everything the bot needs. It can only hand out permissions that it has itself,
// so the ones of the Team role are in here too. No Administrator, no kick, no ban.
export const BOT_PERMISSIONS = bits(...Object.values(P));

export const ROLES = {
  team: { name: 'Team', color: 0xe8e4da, hoist: true, permissions: bits(P.ManageMessages, P.ManageThreads, P.ModerateMembers) },
  releases: { name: 'Release pings' },
  news: { name: 'News pings' },
};
// Made last: as long as it is missing, the build is not finished
export const FOUNDER = { name: 'Founder', color: GOLD, hoist: true };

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
      { key: 'lounge', name: 'Lounge', access: 'open', type: VOICE_CHANNEL },
      { key: 'party', name: 'Party', access: 'open', type: VOICE_CHANNEL },
    ],
  },
  {
    name: 'Team',
    channels: [
      { key: 'team', name: 'team-chat', access: 'team', topic: 'Only the team sees this.' },
      { key: 'log', name: 'bot-log', access: 'team', topic: 'What the spam filter stopped.' },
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
  ticket: (userId) => `Hi <@${userId}>! Tell us what is going on and add a screenshot if you can. Someone from the team will reply here.`,
};

export const COMMANDS = [
  {
    name: 'setup', description: 'Build the Arete server. Adds what is missing, deletes nothing.',
    default_member_permissions: String(1n << 3n), contexts: [0], integration_types: [0],
  },
  { name: 'download', description: 'Get the newest version of Arete Client.', contexts: [0], integration_types: [0] },
];

const button = (custom_id, label, style = 1) => ({ type: 2, custom_id, label, style });
export const link = (label, url) => ({ type: 2, style: 5, label, url });
export const row = (...components) => ({ type: 1, components });

export const startPanel = (origin, roles) => ({
  embeds: [
    { color: GOLD, title: TEXT.startTitle, description: TEXT.start, image: origin ? { url: `${origin}/start-here.gif` } : undefined },
    { color: GOLD, title: 'Rules', description: RULES.map((rule, i) => `${i + 1}. ${rule}`).join('\n') },
    { color: GOLD, title: 'Your pings', description: TEXT.pings, footer: { text: TEXT.disclaimer } },
  ],
  components: [row(button(`ping:${roles.releases}`, 'Releases'), button(`ping:${roles.news}`, 'News'), link('GitHub', GITHUB))],
});
export const helpPanel = (roles) => ({
  embeds: [{ color: GOLD, title: TEXT.helpTitle, description: TEXT.help }],
  components: [row(button(`ticket-open:${roles.team}`, 'Open a ticket'))],
});
export const closeButton = (userId) => row(button(`ticket-close:${userId}`, 'Close ticket', 2));
