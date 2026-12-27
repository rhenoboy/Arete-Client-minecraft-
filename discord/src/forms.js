// The windows with questions: a bug report, and opening a ticket.
import {
  COLORS, P, button, line, message, row, text,
} from './layout.js';

export const VERSIONS = ['26.4.1', '26.3', '26.2', '26.1.2', '1.21.11', '1.21.1', '1.8.9'];
const MOST_BYTES = 8_000_000;
const PUBLIC_THREAD_DAYS = 10_080; // a week, in minutes
const INVITE = /discord(?:app)?\.(?:gg|com\/invite)/i;

export const AREAS = { launcher: 'The launcher', game: 'In the game', other: 'Something else' };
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

const STATES = {
  new: { name: 'New', color: COLORS.red },
  working: { name: 'We are working on it', color: COLORS.gold },
  fixed: { name: 'Fixed', color: COLORS.green },
  closed: { name: 'Closed', color: COLORS.gray },
};
const STATE = 70; // the number of the line that says how far it is
const stateLine = (state) => ({ ...text(`**Status**  ${STATES[state].name}`), id: STATE });

export async function sendBug(discord, { interaction, area, answer }) {
  const { user } = interaction.member;
  const channelId = interaction.channel.id;
  const { title, version: about, did, happened, files: attached } = answersOf(interaction.data);
  if (INVITE.test(`${title} ${did} ${happened}`)) return answer('Please leave the server invite out of your report.');
  const recent = await discord.get(`/channels/${channelId}/messages?limit=20`);
  const mine = recent.find((m) => JSON.stringify(m.components ?? []).includes(`Reported by <@${user.id}>`));
  if (mine && Date.now() - Date.parse(mine.timestamp) < 60_000) return answer('You just sent one. Wait a minute before the next.');

  const card = message(
    STATES.new.color,
    text(`### ${title.replace(/\s+/g, ' ')}\n${AREAS[area]}, Minecraft ${about}`),
    line,
    text(`**What they did**\n${did}`),
    text(`**What happened**\n${happened}`),
    line,
    stateLine('new'),
    text(`-# Reported by <@${user.id}>`),
    row(button('bug-state:working', 'Working on it', null, 2), button('bug-state:fixed', 'Fixed', null, 3), button('bug-state:closed', 'Close', null, 2)),
  );
  const sent = await discord.send(channelId, card);
  const thread = await discord.post(`/channels/${channelId}/messages/${sent.id}/threads`, { name: title.slice(0, 90), auto_archive_duration: PUBLIC_THREAD_DAYS });
  const { taken, missing, parts } = await takeFiles(discord, attached);
  await discord.send(thread.id, message(
    COLORS.red,
    text(`Thank you <@${user.id}>! The team can ask you more here. Do you have this too? Tell us here.`),
    ...(missing ? [text(`-# ${missing} of the files did not fit. Send them here.`)] : []),
    ...parts,
  ), { users: [user.id] }, taken);
  return answer(`Your report is in: <#${thread.id}>`);
}

/** The team says how far a bug is. Gives the changed card. */
export function changeBug({ message: old }, state) {
  const [card] = old.components;
  const parts = card.components.map((part) => (part.id === STATE ? stateLine(state) : part));
  return { flags: old.flags, components: [{ ...card, accent_color: STATES[state].color, components: parts }] };
}
export async function tellBug(discord, { message: old, guild_id: guildId }, state) {
  // A thread has the same number as the message it is under
  const user = JSON.stringify(old.components).match(/Reported by <@(\d+)>/)?.[1];
  if (!user) return;
  const said = { working: 'we are working on this.', fixed: 'this is fixed! You get it in the next version.', closed: 'the team closed this report.' }[state];
  await discord.send(old.id, message(STATES[state].color, text(`<@${user}> ${said}`)), { users: [user] });
  if (state !== 'working') await discord.patch(`/channels/${old.id}`, { archived: true }, `Bug report in ${guildId}`);
}

export const QUICK = message(
  COLORS.sky,
  text('### Quick answers'),
  text('**Windows shows a warning**\nThe installer is not signed yet, so Windows does not know it. Only download Arete from our GitHub.'),
  text('**The game crashes after I added a mod**\nTurn that mod off and press Play again. Not sure which one it is? Arete can find it for you: it turns your mods off in halves, and puts them back when it is done.'),
  text('**I can\'t sign in**\nUse the Microsoft account that owns Minecraft: Java Edition. Does it say that the session expired? Then sign in again under Accounts.'),
  text('**Low FPS**\nClose other programs, and turn the shaders off to see if they are the cause. The performance mods are on by default.'),
  text('**Where is my log?**\nOpen your version in Arete and go to Logs. A log helps the team the most.'),
);

export const isTeam = (member) => Boolean(BigInt(member.permissions) & (P.ManageThreads | (1n << 3n)));
