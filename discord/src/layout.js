// What the server looks like: roles, channels, texts. The bot builds this.

// Give this a new number after changing names, texts or banners: the bot then updates the
// servers that it built. The number is in the topic of the bot's own log channel.
export const LOOK = 3;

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

const COLORS = {
  gold: 0xf4b942, brown: 0xc98352, green: 0x7fa65a, plum: 0xc07bb2, blue: 0x7f8ce0, copper: 0xe07a45,
  teal: 0x3fb3a8, violet: 0xa98ae0, sky: 0x5fa3e0, red: 0xe0685f,
};

// `second` makes it a gradient, for servers that have those
export const ROLES = {
  team: { name: 'Team', color: 0x8fb4ff, second: 0xc79bff, hoist: true, permissions: bits(P.ManageMessages, P.ManageThreads, P.ModerateMembers) },
  releases: { name: 'Release pings' },
  news: { name: 'News pings' },
};
// Made last: as long as it is missing, the build is not finished
export const FOUNDER = { name: 'Founder', color: GOLD, second: 0xff8a4c, hoist: true };

// access: 'open' = everyone talks, 'read' = only the team posts, 'help' = tickets only, 'team' = hidden, 'panel' = hidden and only the bot posts
// was: the name in an older look, so the channel is renamed and not made again
export const CATEGORIES = [
  {
    name: '✨ Arete',
    channels: [
      { key: 'welcome', name: '👋・welcome', was: 'start-here', access: 'read', topic: 'What Arete is and where to find everything.' },
      { key: 'rules', name: '📜・rules', access: 'read', topic: 'Five short rules.' },
      { key: 'roles', name: '🔔・pings', access: 'read', topic: 'Choose what you want to hear about.' },
      { key: 'announcements', name: '📣・announcements', access: 'read', topic: 'News about Arete Client.' },
      { key: 'releases', name: '🚀・releases', access: 'read', topic: 'New versions, straight from GitHub.' },
      { key: 'safe', name: '🔒・is-it-safe', access: 'read', topic: 'What Arete does with your account and your PC.' },
    ],
  },
  {
    name: '💬 Community',
    channels: [
      { key: 'general', name: '💬・general', access: 'open', topic: 'Talk about Arete, Minecraft and everything around it.' },
      { key: 'screenshots', name: '📸・screenshots', access: 'open', topic: 'Your worlds, builds and shaders.' },
      { key: 'ideas', name: '💡・ideas', access: 'open', topic: 'What should Arete do next?' },
    ],
  },
  {
    name: '🛟 Support',
    channels: [
      { key: 'help', name: '🎫・help', access: 'help', topic: 'Stuck? Open a private ticket with the team.' },
      { key: 'bugs', name: '🐛・bug-reports', access: 'open', topic: 'Say your Minecraft version, what you did and what happened.' },
    ],
  },
  {
    name: '🔊 Voice',
    channels: [
      { key: 'lounge', name: '🛋️ Lounge', access: 'open', type: VOICE_CHANNEL },
      { key: 'party', name: '🎮 Party', access: 'open', type: VOICE_CHANNEL },
    ],
  },
  {
    name: '🔧 Team',
    channels: [
      { key: 'admin', name: '🎛️・admin-panel', access: 'panel', topic: 'Run the server with buttons. Only the team sees this.' },
      { key: 'team', name: '🔧・team-chat', access: 'team', topic: 'Only the team sees this.' },
      { key: 'log', name: '🧹・bot-log', access: 'team', topic: 'What the spam filter stopped.' },
    ],
  },
];
export const lookTopic = (topic) => `${topic} Look ${LOOK}.`;

export const COMMANDS = [
  {
    name: 'setup', description: 'Build the Arete server. Adds what is missing, deletes nothing.',
    default_member_permissions: String(1n << 3n), contexts: [0], integration_types: [0],
  },
  { name: 'download', description: 'Get the newest version of Arete Client.', contexts: [0], integration_types: [0] },
];

// Discord calls these "components v2": 40 parts and 4000 letters in one message at most
const V2 = 1 << 15;
export const text = (content) => ({ type: 10, content });
export const line = { type: 14, divider: true, spacing: 1 };
export const row = (...components) => ({ type: 1, components });
export const button = (custom_id, label, icon, style = 1) => ({ type: 2, custom_id, label, style, ...(icon ? { emoji: { id: icon } } : {}) });
export const link = (label, url) => ({ type: 2, style: 5, label, url });
// A line of text with its button right beside it
const beside = (content, accessory) => ({ type: 9, components: [text(content)], accessory });
export const message = (color, ...components) => ({ flags: V2, components: [{ type: 17, accent_color: color, components }] });

export const bannerFile = (key) => `banner-${key}.gif`;

// The first message of a channel. `icons` and `channels` are ids by name, `roles` too.
export const PANELS = {
  welcome: {
    color: COLORS.brown,
    parts: ({ channels }) => {
      const to = (key, what) => `<#${channels[key]}>  ${what}`;
      return [
        text('### A clean and fast Minecraft launcher\nPick a version and press Play. The performance mods are already in place.'),
        line,
        text([
          to('rules', 'Read these first'),
          to('roles', 'Choose what you hear about'),
          to('releases', 'Every new version'),
          to('general', 'Say hi'),
          to('help', 'Private help from the team'),
        ].join('\n')),
        line,
        beside('Arete is open source. Anyone can read the code.', link('GitHub', GITHUB)),
        text('-# Arete is ancient Greek for becoming the best version of yourself.\n'
          + '-# Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.'),
      ];
    },
  },
  rules: {
    color: COLORS.green,
    parts: () => [
      text([
        '**1. Be kind**\nNo hate, harassment or threats.',
        '**2. No cheats**\nArete is a clean client. Don\'t ask for hacks or share them.',
        '**3. No spam or ads**\nThat includes server invites and unasked DMs.',
        '**4. Keep it safe for everyone**\nNo NSFW, no scams, no pirated accounts.',
        '**5. Protect your account**\nThe team never asks for your password, code or token.',
      ].join('\n\n')),
    ],
  },
  roles: {
    color: COLORS.plum,
    parts: ({ roles, icons }) => [
      text('Press a button to turn it on. Press again to turn it off.'),
      line,
      beside('**Releases**\nWhen there is a new version.', button(`ping:${roles.releases}`, 'Releases', icons.releases)),
      beside('**News**\nWhat we are working on.', button(`ping:${roles.news}`, 'News', icons.announcements)),
    ],
  },
  announcements: {
    color: COLORS.blue,
    parts: ({ channels }) => [text(`News about Arete Client comes here. Want a ping for it? Turn it on in <#${channels.roles}>.`)],
  },
  releases: {
    color: COLORS.copper,
    parts: ({ channels }) => [
      text(`New versions come here by themselves, with what changed and a download button. Want a ping? Turn it on in <#${channels.roles}>.`),
      text('-# Type /download anywhere to get the newest version.'),
    ],
  },
  safe: {
    color: COLORS.teal,
    parts: () => [
      text([
        '**Your account**\nYou sign in on Microsoft\'s own page. Arete never sees your password.',
        '**The code**\nEverything is open source, so anyone can check what it does.',
        '**The Windows warning**\nThe installer is not signed yet, so Windows shows a warning. Only download Arete from our GitHub.',
      ].join('\n\n')),
      line,
      beside('Look for yourself.', link('Read the code', GITHUB)),
    ],
  },
  general: { color: COLORS.green, parts: () => [text('Talk about Arete, Minecraft and everything around it.')] },
  screenshots: { color: COLORS.gold, parts: () => [text('Show your worlds, builds and shaders.')] },
  ideas: { color: COLORS.violet, parts: () => [text('What should Arete do next? One idea per message, so people can react to it.')] },
  help: {
    color: COLORS.sky,
    parts: ({ roles, icons }) => [
      beside('**Need a hand?**\nOpen a private ticket. Only you and the team can see it.', button(`ticket-open:${roles.team}`, 'Open a ticket', icons.help)),
      text('-# Handy to have ready: your Minecraft version, what you did and what went wrong.'),
    ],
  },
  bugs: {
    color: COLORS.red,
    parts: () => [text('**Tell us three things**\n1. Your Minecraft version\n2. What you did\n3. What happened\n\nA screenshot helps a lot.')],
  },
  admin: {
    color: COLORS.gold,
    parts: ({ icons }) => [
      text('Only the team sees this. Every answer is only for you, and what you change is written in the log.'),
      line,
      beside('**News**\nWrite it, look at it, then post it.', button('admin:news', 'Post news', icons.announcements)),
      beside('**Members**\nMute someone, or change the team.', button('admin:members', 'Members', icons.members)),
      beside('**Channels**\nSlow mode, and cleaning up messages.', button('admin:channels', 'Channels', icons.channels)),
      beside('**Tickets**\nWho is waiting for help.', button('admin:tickets', 'Open tickets', icons.help)),
      beside('**Numbers**\nMembers, online and tickets.', button('admin:numbers', 'Numbers', icons.numbers)),
      line,
      beside('**Emergency**\nStop everyone from writing, and open it again.', button('admin:lock', 'Lock', icons.lock, 4)),
    ],
  },
};

export const iconName = (name) => `arete_${name}`;

export function panelFor(key, { origin, ...ids }) {
  const { color, parts } = PANELS[key];
  const banner = { type: 12, items: [{ media: { url: `${origin}/${bannerFile(key)}?look=${LOOK}` } }] };
  return message(color, ...(origin ? [banner] : []), ...parts(ids));
}

export const ticketMessage = (userId, teamId) => message(
  COLORS.sky,
  text(`### Hi <@${userId}>\nTell us what is going on and add a screenshot if you can. Someone from <@&${teamId}> will reply here.`),
  row(button(`ticket-close:${userId}`, 'Close ticket', null, 2)),
);
