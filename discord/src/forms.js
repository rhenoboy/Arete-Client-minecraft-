// The windows with questions: a bug report, and opening a ticket.
import {
  COLORS, P, button, line, message, row, text,
} from './layout.js';

export const VERSIONS = ['26.4.1', '26.3', '26.2', '26.1.2', '1.21.11', '1.21.1', '1.8.9'];
const MOST_BYTES = 8_000_000;
const PUBLIC_THREAD_DAYS = 10_080; // a week, in minutes
export const INVITE = /discord(?:app)?\.(?:gg|com\/invite)/i;

export const AREAS = { launcher: 'The launcher', game: 'In the game', other: 'Something else' };
export const PLACES = { launcher: 'For the launcher', game: 'For in the game', apps: 'For one of the new apps', other: 'For something else' };
export const TOPICS = {
  crash: { name: 'Crash or won\'t start', ask: 'What do you see when it goes wrong?' },
  signin: { name: 'Signing in', ask: 'What happens when you sign in?' },
  mods: { name: 'Mods and FPS', ask: 'Which mods, or how much FPS?' },
  other: { name: 'Something else', ask: 'How can we help?' },
};

const field = (label, component, description) => ({ type: 18, label, ...(description ? { description } : {}), component });
const input = (custom_id, style, max_length, placeholder) => ({ type: 4, custom_id, style, max_length, required: true, ...(placeholder ? { placeholder } : {}) });
const version = field('Minecraft version', {
  type: 3, custom_id: 'version', placeholder: 'Choose a version', required: true,
  options: [...VERSIONS.map((v) => ({ label: v, value: v })), { label: 'I don\'t know, or not about one version', value: 'Not one version' }],
});
const files = field('Screenshots or a log', { type: 19, custom_id: 'files', min_values: 0, max_values: 5, required: false }, 'In Arete the logs are under the version, at Logs.');

export const bugForm = (area) => ({
  type: 9,
  data: {
    custom_id: `bug-send:${area}`, title: 'Report a bug',
    components: [
      field('What is wrong, in a few words?', input('title', 1, 80, 'The game closes when I open a world')),
      version,
      field('What did you do?', input('did', 2, 1000, 'Step by step, so we can do the same')),
      field('What happened?', input('happened', 2, 1000, 'And what did you expect?')),
      files,
    ],
  },
});

export const ideaForm = (area) => ({
  type: 9,
  data: {
    custom_id: `idea-send:${area}`, title: 'Share an idea',
    components: [
      field('Your idea, in a few words', { ...input('title', 1, 80, 'A list of my friends in the launcher'), min_length: 8 }),
      field('What is it?', { ...input('what', 2, 900, 'What does it add or change, and where in Arete is it?'), min_length: 60 }, 'At least two sentences.'),
      field('How does it work, step by step?', { ...input('how', 2, 1200, 'Where do you click, what do you see, and what happens then? Give an example.'), min_length: 120 }, 'As if you explain it to someone who has never seen it.'),
      field('Why do you want it?', { ...input('why', 2, 700, 'What is hard or missing now, and when would you use this?'), min_length: 60 }, 'At least two sentences.'),
      field('Pictures', { type: 19, custom_id: 'files', min_values: 0, max_values: 5, required: false }, 'A drawing, or an example from somewhere else.'),
    ],
  },
});

export const ticketForm = (topic) => ({
  type: 9,
  data: {
    custom_id: `ticket-send:${topic}`, title: TOPICS[topic].name,
    components: [field(TOPICS[topic].ask, input('question', 2, 1500), 'Never share your password or a code.'), version, files],
  },
});

/** What someone filled in, by the name of the field. */
export function answersOf({ components, resolved }) {
  const answers = Object.fromEntries(components.map(({ component: c }) => [c.custom_id, c.type === 19 ? (c.values ?? []) : (c.value ?? c.values?.[0] ?? '').trim()]));
  return { ...answers, files: (answers.files ?? []).map((id) => resolved?.attachments?.[id]).filter(Boolean) };
}

// Discord only keeps the files of a window for a moment, so the bot sends them again itself
export async function takeFiles(discord, attachments) {
  const taken = [];
  let left = MOST_BYTES;
  for (const [i, a] of attachments.entries()) {
    const bytes = a.size <= left ? await discord.download(a.url) : null;
    if (!bytes) continue;
    left -= bytes.length;
    taken.push({ name: `${i + 1}-${a.filename.replace(/[^\w.-]+/g, '_')}`, bytes, type: a.content_type, picture: /^image\/(png|jpe?g|gif|webp)/.test(a.content_type ?? '') });
  }
  const pictures = taken.filter((f) => f.picture);
  return {
    taken, missing: attachments.length - taken.length,
    parts: [
      ...(pictures.length ? [{ type: 12, items: pictures.map(({ name }) => ({ media: { url: `attachment://${name}` } })) }] : []),
      ...taken.filter((f) => !f.picture).map(({ name }) => ({ type: 13, file: { url: `attachment://${name}` } })),
    ],
  };
}

// Everything that people send in with a form: how far it can be, and what the bot says about it.
// `by` is also how the bot finds back who sent it
const KINDS = {
  bug: {
    by: 'Reported by', color: COLORS.red, name: 'Bug report', first: 'new',
    states: {
      new: { name: 'New', color: COLORS.red },
      working: { name: 'We are working on it', color: COLORS.gold, button: ['Working on it', 2], tell: 'we are working on this.' },
      fixed: { name: 'Fixed', color: COLORS.green, button: ['Fixed', 3], tell: 'this is fixed! You get it in the next version.', ends: true },
      closed: { name: 'Closed', color: COLORS.gray, button: ['Close', 2], tell: 'the team closed this report.', ends: true },
    },
  },
  idea: {
    by: 'Idea of', color: COLORS.violet, name: 'Idea', first: 'open',
    states: {
      open: { name: 'Open for votes', color: COLORS.violet },
      planned: { name: 'Planned', color: COLORS.gold, button: ['Planned', 2], tell: 'your idea is planned!' },
      done: { name: 'Done', color: COLORS.green, button: ['Done', 2], tell: 'your idea is in Arete! You get it in the next version.', ends: true },
      no: { name: 'Not now', color: COLORS.gray, button: ['Not now', 2], tell: 'the team is not going to do this now. Thank you for thinking along.', ends: true },
    },
  },
};
const STATE = 70; // the number of the line that says how far it is
const VOTE = 71; // and of the button to vote
const stateLine = (kind, state) => ({ ...text(`**Status**  ${KINDS[kind].states[state].name}`), id: STATE });
const teamButtons = (kind) => Object.entries(KINDS[kind].states).filter(([, s]) => s.button).map(([state, { button: [label, style] }]) => button(`${kind}-state:${state}`, label, null, style));
const voteButton = (amount) => ({ ...button('idea-vote', amount ? `I want this  ${amount}` : 'I want this'), id: VOTE });

export const isState = (kind, state) => Boolean(KINDS[kind]?.states[state]?.button);

/** Puts the card in the channel, with a thread under it for the files and the talking. */
async function sendIn(discord, { interaction, answer, kind, title, words, files: attached, parts, buttons = [], thanks }) {
  const { by, states, first, color } = KINDS[kind];
  const { user } = interaction.member;
  const channelId = interaction.channel.id;
  if (INVITE.test(words)) return answer('Please leave the server invite out of it.');
  const recent = await discord.get(`/channels/${channelId}/messages?limit=20`);
  const mine = recent.find((m) => JSON.stringify(m.components ?? []).includes(`${by} <@${user.id}>`));
  if (mine && Date.now() - Date.parse(mine.timestamp) < 60_000) return answer('You just sent one. Wait a minute before the next.');

  const sent = await discord.send(channelId, message(
    states[first].color, ...parts, line, stateLine(kind, first), text(`-# ${by} <@${user.id}>`), row(...buttons, ...teamButtons(kind)),
  ));
  const thread = await discord.post(`/channels/${channelId}/messages/${sent.id}/threads`, { name: title.slice(0, 90), auto_archive_duration: PUBLIC_THREAD_DAYS });
  const { taken, missing, parts: shown } = await takeFiles(discord, attached);
  await discord.send(thread.id, message(
    color,
    text(`Thank you <@${user.id}>! ${thanks}`),
    ...(missing ? [text(`-# ${missing} of the files did not fit. Send them here.`)] : []),
    ...shown,
  ), { users: [user.id] }, taken);
  return answer(`It is in: <#${thread.id}>`);
}

const heading = (title) => `### ${title.replace(/\s+/g, ' ')}`;

export function sendBug(discord, { interaction, area, answer }) {
  const { title, version: about, did, happened, files: attached } = answersOf(interaction.data);
  return sendIn(discord, {
    interaction, answer, kind: 'bug', title, words: `${title} ${did} ${happened}`, files: attached,
    parts: [text(`${heading(title)}\n${AREAS[area]}, Minecraft ${about}`), line, text(`**What they did**\n${did}`), text(`**What happened**\n${happened}`)],
    thanks: 'The team can ask you more here. Do you have this too? Tell us here.',
  });
}

export function sendIdea(discord, { interaction, area, answer }) {
  const { title, what, how, why, files: attached } = answersOf(interaction.data);
  return sendIn(discord, {
    interaction, answer, kind: 'idea', title, words: `${title} ${what} ${how} ${why}`, files: attached,
    parts: [text(`${heading(title)}\n${PLACES[area]}`), line, text(`**What it is**\n${what}`), text(`**How it works**\n${how}`), text(`**Why**\n${why}`)],
    buttons: [voteButton(0)], thanks: 'Here everyone can talk about it.',
  });
}

/** The ideas in these messages, oldest first, without who sent them. */
export const readIdeas = (messages, botId) => messages.filter((m) => m.author.id === botId && JSON.stringify(m.components ?? []).includes(`${KINDS.idea.by} <@`))
  .map((m) => {
    const parts = m.components[0].components;
    const votes = parts.flatMap((p) => p.components ?? []).find((c) => c.custom_id === 'idea-vote')?.label.match(/\d+$/)?.[0] ?? '0';
    const end = parts.findIndex((p) => p.content?.startsWith('**Status**'));
    return { id: m.id, state: parts[end]?.content.replace('**Status**', '').trim(), time: Date.parse(m.timestamp), votes, words: parts.slice(0, end).filter((p) => p.type === 10).map((p) => p.content).join('\n') };
  }).reverse();

const changed = (part, id, now) => (part.id === id ? now : part.components ? { ...part, components: part.components.map((one) => changed(one, id, now)) } : part);

/** The team says how far it is. Gives the changed card. */
export function changeState({ message: old }, kind, state) {
  const card = changed(old.components[0], STATE, stateLine(kind, state));
  return { flags: old.flags, components: [{ ...card, accent_color: KINDS[kind].states[state].color }] };
}

/** The card with the new number of votes. */
export const changeVotes = ({ message: old }, amount) => ({ flags: old.flags, components: [changed(old.components[0], VOTE, voteButton(amount))] });

export async function tellState(discord, { message: old, guild_id: guildId }, kind, state, words) {
  const { by, name, states } = KINDS[kind];
  // A thread has the same number as the message it is under
  const user = JSON.stringify(old.components).match(new RegExp(`${by} <@(\\d+)>`))?.[1];
  if (!user) return;
  const { color, tell, ends } = states[state];
  await discord.send(old.id, message(color, text(`<@${user}> ${words ?? tell}`)), { users: [user] });
  if (ends) await discord.patch(`/channels/${old.id}`, { archived: true }, `${name} in ${guildId}`);
}

/** The bot answers an idea in its thread with these words, and sets the state. Twice the same does nothing. */
export async function answerIdea(discord, { channelId, id, guildId, botId, state, words }) {
  const old = await discord.get(`/channels/${channelId}/messages/${id}`);
  if (old.author.id !== botId || !JSON.stringify(old.components ?? []).includes(`${KINDS.idea.by} <@`)) throw new Error('That is not an idea');
  const said = await discord.get(`/channels/${id}/messages?limit=100`);
  if (said.some((m) => m.author.id === botId && m.components?.[0]?.components?.[0]?.content?.endsWith(`> ${words}`))) return 'It was there already';
  await discord.patch(`/channels/${channelId}/messages/${id}`, { ...changeState({ message: old }, 'idea', state), content: null, embeds: [], allowed_mentions: { parse: [] } });
  await tellState(discord, { message: old, guild_id: guildId }, 'idea', state, words);
  return 'Answered';
}

export const QUICK = message(
  COLORS.sky,
  text('### Quick answers'),
  text('**Windows shows a warning**\nThe installer is not signed yet, so Windows does not know it. Only download Arete from our website or our GitHub.'),
  text('**The game crashes after I added a mod**\nTurn that mod off and press Play again. Not sure which one it is? Arete can find it for you: it turns your mods off in halves, and puts them back when it is done.'),
  text('**I can\'t sign in**\nUse the Microsoft account that owns Minecraft: Java Edition. Does it say that the session expired? Then sign in again under Accounts.'),
  text('**Low FPS**\nClose other programs, and turn the shaders off to see if they are the cause. The performance mods are on by default.'),
  text('**Where is my log?**\nOpen your version in Arete and go to Logs. A log helps the team the most.'),
);

export const isTeam = (member) => Boolean(BigInt(member.permissions) & (P.ManageThreads | (1n << 3n)));
