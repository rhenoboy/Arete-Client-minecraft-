// What the server looks like: roles, channels, texts. The bot builds this.

// Give this a new number after changing names, texts or banners: the bot then updates the
// servers that it built. The number is in the topic of the bot's own log channel.
export const LOOK = 24;
// And this one after changing a banner in public/, or Discord goes on showing the old picture
const ART = 20;

export const GOLD = 0xf4b942;
export const REPO = 'rhenoboy/Arete-Client-minecraft-';
export const GITHUB = `https://github.com/${REPO}`;
export const WEBSITE = 'https://arete-client.rhenoboy-fortnite.workers.dev';

// Is Arete officially out? As long as it is not, nothing here says that you can download it, and releases on
// GitHub are not posted. On the day itself: make this true and raise LOOK
export const OUT = true;
// The moment it comes out, like '2027-01-31T20:00:00+01:00'. The welcome channel then counts down to it
export const LAUNCH = '2026-12-28T18:00:00+01:00';
// The events that the bot makes by itself, once: one that runs until that moment, and one that starts then and stays
export const COMING = {
  title: 'Arete is coming soon',
  text: 'A clean and fast Minecraft launcher, with the performance mods already in place. Free, for Windows.',
};
export const HERE = {
  title: 'Arete is out',
  text: 'A clean and fast Minecraft launcher, with the performance mods already in place. Free, for Windows. Download it on the website.',
};
export const GREY = 2; // a button that is not the main one

export const TEXT_CHANNEL = 0;
export const VOICE_CHANNEL = 2;
export const CATEGORY = 4;

// The names and bits are Discord's own
export const P = {
  ManageChannels: 1n << 4n, ManageGuild: 1n << 5n, AddReactions: 1n << 6n, ViewChannel: 1n << 10n, Connect: 1n << 20n,
  SendMessages: 1n << 11n, ManageMessages: 1n << 13n, EmbedLinks: 1n << 14n, AttachFiles: 1n << 15n,
  ReadMessageHistory: 1n << 16n, MentionEveryone: 1n << 17n, ManageRoles: 1n << 28n, ManageThreads: 1n << 34n,
  CreatePublicThreads: 1n << 35n, CreatePrivateThreads: 1n << 36n, SendMessagesInThreads: 1n << 38n, ModerateMembers: 1n << 40n,
};
export const bits = (...list) => list.reduce((all, bit) => all | bit, 0n);

// Everything the bot needs. It can only hand out permissions that it has itself,
// so the ones of the Team role are in here too. No Administrator, no kick, no ban.
export const BOT_PERMISSIONS = bits(...Object.values(P));

export const COLORS = {
  gold: 0xf4b942, brown: 0xc98352, green: 0x7fa65a, plum: 0xc07bb2, blue: 0x7f8ce0, copper: 0xe07a45,
  teal: 0x3fb3a8, violet: 0xa98ae0, sky: 0x5fa3e0, red: 0xe0685f, gray: 0x80848e,
};

// Every app of Arete has a category of its own. `talk` are its extra channels where everyone writes: sign, name and text. `now` says how far it is, and it has to stay true.
// When one comes out: take `soon` away and raise LOOK. The bot then gives its category and channels their normal names
export const APPS = [
  {
    key: 'mc', name: 'Arete Client MC', icon: '⛏️', color: COLORS.green, what: 'For Minecraft', game: 'Minecraft',
    text: 'A clean and fast launcher, with the performance mods already in place.', now: 'Out now, free for Windows.',
    talk: {
      mods: ['🧩', 'mods', 'Which mods do you play with? Share the good ones, and ask what works together.'],
      packs: ['🎨', 'texture-packs', 'Show your texture packs and shaders, with a picture and a link.'],
      pvp: ['⚔️', 'pvp', 'Clips, tips and people to train with.'],
      servers: ['🌍', 'servers', 'Where do you play? Share the servers you like.'],
      fps: ['⚡', 'fps', 'Low FPS, or a tip that helped you? Tell it here, with your PC.'],
    },
  },
  {
    key: 'rblx', name: 'Arete Client RBLX', icon: '🧱', color: COLORS.sky, what: 'For Roblox', game: 'Roblox',
    text: 'A launcher of our own for Roblox.', now: 'An early version for Windows is here, for everyone in this server. It is tested with the real Roblox on one PC so far, so tell us how it runs on yours.', rules: 'https://devforum.roblox.com/t/a-reminder-about-third-party-apps-launchers-and-extensions/5027773/1', owner: 'Roblox Corporation',
    talk: { games: ['🎮', 'games', 'Which games do you play? Share your favorites, and find people to play with.'], fps: ['⚡', 'fps', 'Low FPS, or a tip that helped you? Tell it here, with your PC.'] },
  },
  {
    key: 'sp', name: 'Arete Client SP', icon: '🎵', color: COLORS.teal, what: 'For Spotify', game: 'Spotify', soon: true,
    text: 'Made to keep Spotify light on your PC.', now: 'After Roblox. Nothing is built yet.', owner: 'Spotify AB',
    talk: { music: ['🎧', 'playlists', 'What are you listening to? Share your playlists and songs.'] },
  },
];
// Discord writes the names of channels in small letters, and those of categories as they are
const appCategory = ({ key, name, icon, soon, talk = {} }) => {
  const named = (normal, early) => (soon ? { name: early, was: normal } : { name: normal, was: early });
  // `before` is how the bot called it first, without a sign of its own. Eyes beside the eyes would be too much
  const channel = (kind, sign, short, access, topic) => ({
    key: `${kind}-${key}`, ...named(`${sign}・${short}`, `👀soon👀${sign === '👀' ? '🎬' : sign}・${short}`), before: `👀soon👀・${short}`, access, topic,
  });
  return {
    ...named(`${icon} ${name}`, `${icon} ${name} 👀 SOON 👀`),
    channels: [
      channel('about', '📌', `about-${key}`, 'read', `What ${name} is and how far it is.`),
      channel('news', '📣', `${key}-news`, 'read', `News about ${name}.`),
      // Minecraft was first, so its sneak peeks and releases are in Info
      ...(key === 'mc' ? [] : [
        channel('peeks', '👀', `${key}-sneak-peeks`, 'read', `What we are making for ${name}. Nothing here is finished.`),
        channel('releases', '🚀', `${key}-releases`, 'read', `New versions of ${name}.`),
      ]),
      channel('chat', '💬', `${key}-chat`, 'open', `Talk about ${name}.`),
      ...Object.entries(talk).map(([kind, [sign, short, about]]) => channel(kind, sign, `${key}-${short}`, 'open', about)),
    ],
  };
};

// `second` makes it a gradient, for servers that have those
export const ROLES = {
  team: { name: 'Team', color: 0x4f9be8, second: 0x9fdcf7, hoist: true, icon: 'role-team.png', permissions: bits(P.ManageMessages, P.ManageThreads, P.ModerateMembers) },
  releases: { name: 'Release pings' },
  news: { name: 'News pings' },
  // Who follows an app, by the key of that app
  ...Object.fromEntries(APPS.map(({ key }) => [`follow-${key}`, { name: `${key.toUpperCase()} pings` }])),
};
// Made last: as long as it is missing, the build is not finished
export const FOUNDER = { name: 'Founder', color: GOLD, second: 0xff8a4c, hoist: true, icon: 'role-founder.png' };

// The bot's own role "Arete Client" can only be changed by a person. This one gives its name a color
export const BOT_ROLE = { name: 'Official bot', color: 0xd9982b, second: 0xffdd8c, hoist: true, icon: 'role.png' };
// Roles without any power, for people to be proud of. The team gives them in the admin panel. The bot makes them once:
// what a person changes in them, or a role with the same name that was there already, stays as it is
// Early access to one app, or to all of them. Only the one for Minecraft gives a download, as long as the others are not there
export const EARLY = 'Early access MC';
export const EARLY_ALL = 'All early access';
// For who has good ideas and wears the tag of the server (writer.js)
export const WRITER = { name: 'Shakespeare', tag: 'ART' };
export const EXTRA_ROLES = [
  { name: 'Artist', color: 0x9b7be8, second: 0xcdb2ff, hoist: true, icon: 'role-artist.png' },
  { name: 'Creator', color: 0x5fae4e, second: 0xbfe07a, icon: 'role-creator.png' },
  { name: 'Bug hunter', color: 0xe0584f, second: 0xff9e7a, icon: 'role-bughunter.png' },
  { name: WRITER.name, color: 0xb08a5e, second: 0xf0dcb4, icon: 'role-shakespeare.png' },
  { name: EARLY_ALL, color: 0xe07a45, second: 0xffd08a, icon: 'role-early-all.png' },
  { name: EARLY, was: 'Early access', color: 0x2fb8a6, second: 0xa5ebcb, icon: 'role-early.png' },
  { name: 'Early access RBLX', color: 0x4f93d8, second: 0xb5dcff, icon: 'role-early-rblx.png' },
  { name: 'Early access SP', color: 0x3fa866, second: 0xb8efb4, icon: 'role-early-sp.png' },
];
// Discord makes this one itself for people who boost, in pink
export const BOOSTER_ROLE = { name: 'Server Booster', color: 0xaebbd0, second: 0xf4f7fc, icon: 'role-booster.png' };
// From high to low. Someone with more roles gets the color and the icon of the highest one
export const ROLE_ORDER = [FOUNDER.name, 'Artist', ROLES.team.name, BOT_ROLE.name, 'Creator', WRITER.name, 'Bug hunter', EARLY_ALL, EARLY, 'Early access RBLX', 'Early access SP',
  ROLES.releases.name, ROLES.news.name, ...APPS.map(({ key }) => ROLES[`follow-${key}`].name)];
// "About me" on the bot's profile
export const ABOUT = () => [
  '**Minecraft, clean and fast.**', 'The ART of a Minecraft client.', '',
  OUT ? 'Out now, free for Windows.' : `${LAUNCH ? `Out <t:${Date.parse(LAUNCH) / 1000}:R>` : 'Coming soon'}. Free, for Windows.`,
  `[Go to the website](${WEBSITE})`,
].join('\n');

// access: 'open' = everyone talks, 'read' = only the team posts, 'help' = only the bot posts, and people talk in threads, 'team' = hidden, 'panel' = hidden and only the bot posts
// 'locked' = a voice channel that nobody can join. counted: how to know one whose name has numbers in it
// was: the name in an older look, so the channel is renamed and not made again
export const CATEGORIES = [
  {
    // No category, so these are at the very top
    channels: [
      { key: 'trap', name: '🚫・dont-type-here', access: 'open', topic: 'A trap for spam bots. Whoever types here can\'t talk any more.' },
      { key: 'members', name: '👥 Members: –', access: 'locked', type: VOICE_CHANNEL, counted: /Members: / },
      { key: 'online', name: '🟢 –  ⛔ –  🌙 –', access: 'locked', type: VOICE_CHANNEL, counted: /^🟢/u },
      { key: 'voice', name: '🔊 In voice: –', access: 'locked', type: VOICE_CHANNEL, counted: /In voice: / },
    ],
  },
  {
    name: '📚 Info', was: 'Arete',
    channels: [
      { key: 'welcome', name: '👋・welcome', was: 'start-here', access: 'read', topic: 'What Arete is and where to find everything.' },
      { key: 'hello', name: '🌱・new-members', access: 'read', topic: 'Everyone who joins gets a welcome here. Give them a wave.' },
      { key: 'rules', name: '📜・rules', access: 'read', topic: 'Five short rules.' },
      { key: 'roles', name: '🔔・pings', access: 'read', topic: 'Choose what you want to hear about.' },
      { key: 'announcements', name: '📣・announcements', access: 'read', topic: 'News about Arete Client.' },
      { key: 'peeks', name: '👀・sneak-peeks', access: 'read', topic: 'What we are making right now. Nothing here is finished.' },
      { key: 'releases', name: '🚀・releases', access: 'read', topic: 'New versions, straight from GitHub.' },
      { key: 'safe', name: '🔒・is-it-safe', access: 'read', topic: 'What Arete does with your account and your PC.' },
    ],
  },
  // Close to the top, so that people reach it fast
  {
    name: '🛟 Support',
    channels: [
      { key: 'ideas', name: '💡・ideas', access: 'help', topic: 'What should Arete do next? Share it with a button, and vote.' },
      { key: 'ask', name: '🤖・ask-arete', access: 'open', topic: 'Ask our AI anything about Arete. It answers right away.' },
      { key: 'help', name: '🎫・help', access: 'help', topic: 'Stuck? Open a private ticket with the team.' },
      { key: 'bugs', name: '🐛・bug-reports', access: 'help', topic: 'Something broken? Report it with a button.' },
    ],
  },
  ...APPS.map(appCategory),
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
      { key: 'ticketlogs', name: '🗂️・ticket-logs', access: 'panel', topic: 'Every closed ticket as a PDF.' },
      { key: 'log', name: '🧹・bot-log', access: 'team', topic: 'What was stopped, and what the team changed.' },
    ],
  },
];
// What was here before. The owner stopped the app for Discord on 31 December 2026 and wants it out of the server.
// A channel where people wrote something stays, until the owner has seen that
export const GONE = {
  category: '👾 Arete Client DC 👀 SOON 👀', before: '2027-01-01', app: 'Arete Client DC',
  channels: ['📌・about-dc', '📣・dc-news', '🎬・dc-sneak-peeks', '🚀・dc-releases', '💬・dc-chat', '⚡・dc-tips'].map((name) => `👀soon👀${name}`),
  roles: ['Early access DC', 'DC pings'],
};
// The channels where everyone just talks
export const TALKS = APPS.flatMap(({ key, talk }) => ['chat', ...Object.keys(talk ?? {})].map((kind) => `${kind}-${key}`));
// With Community on there is more to set, so the bot then goes over everything once more
export const lookTopic = (topic, guild) => `${topic} Look ${LOOK}.${guild.features.includes('COMMUNITY') ? ' Community.' : ''}`;

const RULES = [
  ['Be kind', 'No hate, harassment or threats.'],
  ['No cheats', 'Arete is a clean client. Don\'t ask for hacks or share them.'],
  ['No spam or ads', 'That includes server invites and unasked DMs.'],
  ['Keep it safe for everyone', 'No NSFW, no scams, no pirated accounts.'],
  ['Protect your account', 'The team never asks for your password, code or token.'],
];
// The same rules, for the page where new members agree to them
export const SERVER_RULES = RULES.map(([title, more]) => `${title}. ${more}`);

// What new members see in a Community server. Discord shows five channels at most
export const WELCOME = {
  description: `A clean and fast Minecraft launcher. ${OUT ? 'Pick a version and press Play.' : 'Coming soon.'}`,
  channels: [
    ['rules', '📜', 'Read these first'], ['roles', '🔔', 'Choose what you hear about'], ['releases', '🚀', OUT ? 'Get the newest version' : 'The first version comes here'],
    ['chat-mc', '💬', 'Say hi'], ['help', '🎫', 'Private help from the team'],
  ],
};

export const COMMANDS = [
  {
    name: 'setup', description: 'Build the Arete server. Adds what is missing, deletes nothing.',
    default_member_permissions: String(1n << 3n), contexts: [0], integration_types: [0],
  },
  { name: 'download', description: 'Get the newest version of Arete Client.', contexts: [0], integration_types: [0] },
  { name: 'early-access', description: 'Get the newest early version. Only for people with the role.', contexts: [0], integration_types: [0] },
  // Not on the server but on someone's own account, so it works everywhere and nobody else has it in their list
  { name: 'panel', description: 'The panel of the Arete server. Only for the team.', contexts: [0, 1, 2], integration_types: [1] },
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

// What comes next. The bot posts it once in announcements
export const plansMessage = ({ channels, roleId, origin }) => message(
  GOLD,
  { type: 12, items: [{ media: { url: `${origin}/event.jpg` }, description: 'The word Arete behind the trees of a Minecraft world' }] },
  text('## Arete is getting bigger\nMinecraft was the first. Two new apps are coming, one at a time.'),
  line,
  text(APPS.slice(1).map(({ name, icon, text: about }, i) => `**${i + 1}. ${icon} ${name}**\n${about}`).join('\n\n')),
  line,
  text('**And for Minecraft**\nWe are working on a music player with lyrics, wings, capes and emotes, parties with your friends, and a lot of PvP modules.'),
  text(`There are no dates yet, and plans can still change. Watch <#${channels.peeks}> to see it grow, and tell us what you want in <#${channels.ideas}>.${roleId ? `\n-# <@&${roleId}>` : ''}`),
);

export const bannerFile = (key) => `banner-${key}.gif`;

// The first message of a channel. `icons` and `channels` are ids by name, `roles` too.
export const PANELS = {
  welcome: {
    color: COLORS.brown,
    parts: ({ channels }) => {
      const to = (key, what) => `<#${channels[key]}>  ${what}`;
      return [
        text(OUT
          ? '### A clean and fast Minecraft launcher\nPick a version and press Play. The performance mods are already in place.'
          : '### Arete is coming soon\nA clean and fast Minecraft launcher, with the performance mods already in place. It is not out yet. '
            + (LAUNCH ? `It comes out <t:${Date.parse(LAUNCH) / 1000}:R>, on <t:${Date.parse(LAUNCH) / 1000}:F>.` : 'You hear it here first.')),
        line,
        text([
          to('rules', 'Read these first'),
          to('roles', 'Choose what you hear about'),
          to('releases', OUT ? 'Every new version' : 'The first version comes here'),
          to('chat-mc', 'Say hi'),
          to('ask', 'Ask anything, and get an answer right away'),
          to('help', 'Private help from the team'),
        ].join('\n')),
        line,
        beside('See what it looks like.', link('Website', WEBSITE)),
        beside('Arete is open source. Anyone can read the code.', link('GitHub', GITHUB)),
        text('-# Arete is ancient Greek for becoming the best version of yourself.\n'
          + '-# Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.'),
      ];
    },
  },
  rules: {
    color: COLORS.green,
    parts: () => [text(RULES.map(([title, more], i) => `**${i + 1}. ${title}**\n${more}`).join('\n\n'))],
  },
  roles: {
    color: COLORS.plum,
    parts: ({ roles, icons }) => [
      text('Press a button to turn it on. Press again to turn it off.'),
      line,
      beside('**Releases**\nWhen there is a new version.', button(`ping:${roles.releases}`, 'Releases', icons.releases)),
      beside('**News**\nWhat we are working on.', button(`ping:${roles.news}`, 'News', icons.announcements)),
      line,
      text('**Which apps do you follow?**\nYou get a ping when there is news about that one.'),
      ...APPS.map(({ key, name, game, soon }) => beside(`**${name}**\n${soon ? `Coming for ${game}.` : `For ${game}.`}`, button(`ping:${roles[`follow-${key}`]}`, 'Follow', icons.tag, GREY))),
    ],
  },
  announcements: {
    color: COLORS.blue,
    parts: ({ channels }) => [text(`News about Arete Client comes here. Want a ping for it? Turn it on in <#${channels.roles}>.`)],
  },
  peeks: {
    color: COLORS.gold,
    parts: ({ channels }) => [text(`**See what we are making right now**\nPictures straight from our work. Nothing here is finished, so it can still change. Got an idea yourself? Share it in <#${channels.ideas}>.`)],
  },
  releases: {
    color: COLORS.copper,
    parts: ({ channels }) => [
      text(`${OUT ? 'New versions come here by themselves' : '**Arete is not out yet**\nThe first version comes here by itself'}, with what changed and a download button. Want a ping? Turn it on in <#${channels.roles}>.`),
      ...(OUT ? [text('-# Type /download anywhere to get the newest version.')] : []),
    ],
  },
  safe: {
    color: COLORS.teal,
    parts: () => [
      text([
        '**Your account**\nYou sign in on Microsoft\'s own page. Arete never sees your password.',
        '**The code**\nEverything is open source, so anyone can check what it does.',
        OUT
          ? '**The Windows warning**\nThe installer is not signed yet, so Windows shows a warning. Only download Arete from our website or our GitHub.'
          : '**Arete is not out yet**\nDoes someone send you a file and say it is Arete? Don\'t open it, and tell the team.',
      ].join('\n\n')),
      line,
      beside('Look for yourself.', link('Read the code', GITHUB)),
    ],
  },
  ...Object.fromEntries(APPS.flatMap(({ key, name, color, what, text: about, now, owner, rules, soon, game, talk = {} }) => [
    [`about-${key}`, {
      color,
      parts: ({ channels }) => [
        text(`### ${what}\n${about}`),
        line,
        ...(key === 'mc'
          ? [beside(`**How far it is**\n${now}`, link('Download', WEBSITE)), text(`New versions come in <#${channels.releases}>. Stuck? Ask in <#${channels.ask}>.`)]
          : [soon ? text(`**How far it is**\n${now}`) : beside(`**How far it is**\n${now}`, button(`share:${key}`, 'Download')), text(`Got an idea for it? Share it in <#${channels.ideas}>.\n-# Not made or approved by ${owner}.`)]),
      ],
    }],
    [`news-${key}`, {
      color,
      parts: ({ channels }) => [text(`News about ${name} comes here. Want a ping for it? Turn it on in <#${channels.roles}>.${key === 'mc' ? `\nNew versions are in <#${channels.releases}>, and what we are making is in <#${channels.peeks}>.` : ''}`)],
    }],
    ...(key === 'mc' ? [] : [
      [`peeks-${key}`, { color, parts: ({ channels }) => [text(`Pictures of ${name} come here while we make it. Got an idea? Share it in <#${channels.ideas}>.`)] }],
      [`releases-${key}`, { color, parts: () => (soon ? [text(`**${name} is not out yet**\nThe first version comes here. Does someone send you a file and say it is ${name}? Don't open it, and tell the team.`)] : [
        beside(`**The newest version**\nFor Windows, and only from this button. Never open a file that someone sends you.`, button(`share:${key}`, 'Download')),
        text(`-# A free fan project, not made or approved by ${owner}. ${game} [does not want other launchers](${rules}), so you choose for yourself.`),
      ]) }],
    ]),
    [`chat-${key}`, { color, parts: () => [text(`Talk about ${name} here.`)] }],
    ...Object.entries(talk).map(([kind, [, , words]]) => [`${kind}-${key}`, { color, parts: () => [text(words)] }]),
  ])),
  hello: { color: COLORS.gold, parts: () => [text('Everyone who joins gets a welcome here. Give them a wave.')] },
  ideas: {
    color: COLORS.violet,
    parts: ({ icons }) => [
      text('**What should Arete do next?**\nTell us everything: what it is, how it works and why you want it. Your idea comes here for everyone, and you can vote for the ones you want too.'),
      line,
      beside('**The launcher**\nSomething new in Arete itself.', button('idea-new:launcher', 'Share an idea', icons.launcher)),
      beside('**In the game**\nMenus, mods or how it looks.', button('idea-new:game', 'Share an idea', icons.game)),
      beside('**The new apps**\nFor Roblox or Spotify.', button('idea-new:apps', 'Share an idea', icons.mods)),
      beside('**Something else**\nThe website, this server or anything else.', button('idea-new:other', 'Share an idea', icons.ideas)),
      line,
      beside(`**Full of ideas?**\nWear our tag ${WRITER.tag} for a full day, and apply for the role ${WRITER.name}.`, button('writer-new', 'Apply', icons.feather, GREY)),
      text('-# The team says when an idea is planned or done, and you get a ping when it is yours.'),
    ],
  },
  ask: {
    color: COLORS.sky,
    parts: () => [
      text('**Ask anything about Arete**\nType your question here, in your own language. An AI answers it right away: installing, signing in, mods, shaders, FPS, settings and more.'),
      line,
      beside('**Rather talk to a person?**\nOpen a private ticket with the team.', button('ticket-new:other', 'Open a ticket', null, GREY)),
      text('-# The AI can be wrong. Everyone can read this channel, so never share a password or a code.'),
    ],
  },
  help: {
    color: COLORS.sky,
    parts: ({ icons }) => [
      text('**What do you need help with?**\nYou answer a few short questions, and get a private channel with the team.'),
      line,
      beside('**Crash or won\'t start**\nMinecraft closes, or never opens.', button('ticket-new:crash', 'Get help', icons.crash)),
      beside('**Signing in**\nYour Microsoft account does not work.', button('ticket-new:signin', 'Get help', icons.signin)),
      beside('**Mods and FPS**\nA mod does not work, or the game is slow.', button('ticket-new:mods', 'Get help', icons.mods)),
      beside('**Something else**\nAny other question for the team.', button('ticket-new:other', 'Get help', icons.other)),
      line,
      beside('**In a hurry?**\nThe answers to what people ask most.', button('quick', 'Quick answers', icons.ideas, 2)),
      text('-# The team never asks for your password. When the ticket closes, you get the conversation as a PDF.'),
    ],
  },
  bugs: {
    color: COLORS.red,
    parts: ({ icons, channels }) => [
      text('**Found something that is broken?**\nChoose where it is and fill in the form. Everyone can follow your report here.'),
      line,
      beside('**The launcher**\nInstalling, starting or a screen in Arete.', button('bug-new:launcher', 'Report', icons.launcher)),
      beside('**In the game**\nMinecraft itself, a mod or our menus.', button('bug-new:game', 'Report', icons.game)),
      beside('**Something else**\nThe website, this server or anything else.', button('bug-new:other', 'Report', icons.bugs)),
      text(`-# A screenshot or a log helps a lot. Is it private? Then open a ticket in <#${channels.help}>.`),
    ],
  },
  trap: {
    color: COLORS.red,
    parts: () => [text('**This is a trap for spam bots**\nWhoever types here can\'t talk for 28 days, and their messages are deleted. Just leave it empty.')],
  },
  ticketlogs: {
    color: COLORS.sky,
    parts: () => [text('Every closed ticket is kept here as a PDF. Only the team sees this.')],
  },
  admin: {
    color: COLORS.gold,
    parts: ({ icons }) => [
      text('Only the team sees this. Every answer is only for you, and what you change is written in the log.'),
      line,
      beside('**News**\nWrite it, look at it, then post it.', button('admin:news', 'Post news', icons.announcements)),
      beside('**Events**\nA card at the top of the server, with a picture and a link.', button('admin:event', 'Make event', icons.event)),
      beside('**Members**\nMute someone, or change the team.', button('admin:members', 'Members', icons.members)),
      beside('**Roles**\nGive someone a role, or take it away.', button('admin:roles', 'Roles', icons.tag)),
      beside('**Early access**\nThe newest early version, and the message that people get.', button('admin:early', 'Early access', icons.launcher)),
      beside('**Channels**\nSlow mode, and cleaning up messages.', button('admin:channels', 'Channels', icons.channels)),
      beside('**Tickets**\nWho is waiting for help.', button('admin:tickets', 'Open tickets', icons.help)),
      beside('**Stats**\nMessages, voice and emoji, of everyone or one member.', button('admin:stats', 'Stats', icons.numbers)),
      line,
      beside('**Emergency**\nStop everyone from writing, or stop new people from joining.', button('admin:lock', 'Emergency', icons.lock, 4)),
    ],
  },
};

export const iconName = (name) => `arete_${name}`;

export function panelFor(key, { origin, ...ids }) {
  const { color, parts } = PANELS[key];
  const banner = { type: 12, items: [{ media: { url: `${origin}/${bannerFile(key)}?look=${ART}` } }] };
  return message(color, ...(origin ? [banner] : []), ...parts({ ...ids, origin }));
}

// The number of the text that the person wrote in the form. The PDF takes it from there
export const FORM_TEXT = 77;
export const ticketMessage = ({ userId, teamId, topic, version, question, files = [] }) => message(
  COLORS.sky,
  text(`### ${topic}\nHi <@${userId}>, someone from <@&${teamId}> will reply here.`),
  line,
  ...(question ? [text(`**Minecraft version**  ${version}`), { ...text(question), id: FORM_TEXT }, ...files, line] : []),
  row(button('ticket-take', 'I will help', null, 1), button(`ticket-close:${userId}`, 'Close ticket', null, 2)),
);
