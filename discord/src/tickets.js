// Tickets are private channels. When one is closed, the whole conversation goes to the person
// as a PDF and into the team's archive, and only then the channel is deleted.
import { allowIntents } from './discord.js';
import {
  COLORS, FORM_TEXT, P, TEXT_CHANNEL, bits, button, ROLES, message, row, text, ticketMessage,
} from './layout.js';
import { TOPICS, answersOf, takeFiles } from './forms.js';
import { canWrite, jpegSize, makePdf } from './pdf.js';
import { findChannels, sameName } from './setup.js';

const PAGES = 10; // of 100 messages
const MOST_PICTURES = 12;
const MOST_FILES = 8;
const MOST_BYTES = 8_000_000; // Discord takes 10 MB in one message
const TIME = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/Brussels', day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });

const born = (id) => Number((BigInt(id) >> 22n) + 1420070400000n);
/** The open tickets in a list of channels. The topic says whose it is. */
export const openTickets = (channels) => channels.filter((c) => c.type === TEXT_CHANNEL && c.name.includes('ticket-') && /<@\d+>/.test(c.topic ?? ''));

export const ticketOf = (channels, userId) => openTickets(channels).find((c) => c.topic.includes(`<@${userId}>`));

export async function openTicket(discord, { interaction, app, topic, answer }) {
  const { user } = interaction.member;
  const guildId = interaction.guild_id;
  const [channels, roles] = await Promise.all([discord.get(`/guilds/${guildId}/channels`), discord.get(`/guilds/${guildId}/roles`)]);
  const teamId = roles.find((r) => sameName(r.name, ROLES.team.name)).id;
  const open = ticketOf(channels, user.id);
  if (open) return answer(`You already have a ticket: <#${open.id}>`);
  const see = bits(P.ViewChannel, P.SendMessages, P.ReadMessageHistory, P.AttachFiles, P.EmbedLinks);
  const entry = (id, type, allow, deny = 0n) => ({ id, type, allow: String(allow), deny: String(deny) });
  const channel = await discord.post(`/guilds/${guildId}/channels`, {
    name: `🎫・ticket-${user.username}`, type: TEXT_CHANNEL, topic: `${TOPICS[topic].name}. The ticket of <@${user.id}>. Only this person and the team can see it.`,
    parent_id: channels.find((c) => c.id === interaction.channel.id)?.parent_id,
    permission_overwrites: [entry(guildId, 0, 0n, P.ViewChannel), entry(teamId, 0, see), entry(app.id, 1, see), entry(user.id, 1, see)],
  }, 'Ticket');
  const { question, version, files } = answersOf(interaction.data);
  const { taken, missing, parts } = await takeFiles(discord, files);
  await discord.send(channel.id, ticketMessage({
    userId: user.id, teamId, topic: TOPICS[topic].name, version, question,
    files: [...parts, ...(missing ? [text(`-# ${missing} of the files did not fit. Send them here.`)] : [])],
  }), { users: [user.id], roles: [teamId] }, taken);
  return answer(`Your ticket is open: <#${channel.id}>`);
}

export const askToClose = (userId) => message(
  COLORS.sky,
  text('**Close this ticket?**\nThis channel is deleted. The whole conversation is sent as a PDF.'),
  row(button(`ticket-close-now:${userId}`, 'Close it', null, 4), button('ticket-stay', 'Not yet', null, 2)),
);

export async function closeTicket(discord, { interaction, app, userId, files }) {
  const { channel, guild_id: guildId } = interaction;
  await allowIntents(discord, app);
  const [guild, channels] = await Promise.all([discord.get(`/guilds/${guildId}`), discord.get(`/guilds/${guildId}/channels`)]);
  const teamId = guild.roles.find((r) => r.name === 'Team')?.id;

  const messages = [];
  for (let page = 0, before = ''; ; page++) {
    if (page === PAGES) throw new Error('This ticket is too long for a PDF');
    const some = await discord.get(`/channels/${channel.id}/messages?limit=100${before && `&before=${before}`}`);
    messages.push(...some);
    if (some.length < 100) break;
    before = some.at(-1).id;
  }
  // What the person filled in to open the ticket is theirs, even though the bot wrote it down
  const allParts = (part) => [part, ...(part.components ?? []).flatMap(allParts)];
  for (const m of messages.filter((one) => one.author.id === app.id)) {
    const form = (m.components ?? []).flatMap(allParts).find((part) => part.id === FORM_TEXT && part.type === 10);
    if (form) Object.assign(m, { content: form.content, author: m.mentions?.find((u) => u.id === userId) ?? { id: userId, username: 'member' }, components: [] });
  }
  // Oldest first, without what the bot said and without lines like "pinned a message"
  const said = messages.reverse().filter((m) => m.author.id !== app.id && [0, 19, 20, 23].includes(m.type ?? 0));
  const isEmpty = (m) => !m.content && !['attachments', 'embeds', 'sticker_items', 'message_snapshots', 'components'].some((key) => m[key]?.length) && !m.poll;
  if (said.some(isEmpty)) throw new Error('Discord does not let me read the messages. Turn on Message Content Intent for this bot');

  const roleName = (id) => guild.roles.find((r) => r.id === id)?.name ?? 'role';
  const channelName = (id) => channels.find((c) => c.id === id)?.name ?? 'channel';
  const nameOf = (user) => user.global_name ?? user.username;
  const readable = (content, m) => content
    .replace(/<@!?(\d+)>/g, (_, id) => `@${nameOf(m.mentions?.find((u) => u.id === id) ?? { username: 'someone' })}`)
    .replace(/<@&(\d+)>/g, (_, id) => `@${roleName(id)}`)
    .replace(/<#(\d+)>/g, (_, id) => `#${channelName(id)}`)
    .replace(/<a?(:\w+:)\d+>/g, '$1')
    .replace(/<t:(\d+)(?::\w)?>/g, (_, time) => TIME.format(time * 1000));

  // Pictures go in the PDF. Other files, and pictures that do not fit, go along with it.
  const beside = [];
  let bytesLeft = MOST_BYTES;
  let picturesLeft = MOST_PICTURES;
  async function keep(attachment, images, notes) {
    if (/^image\//.test(attachment.content_type ?? '') && attachment.width && picturesLeft-- > 0) {
      const scale = Math.min(1, 1000 / attachment.width);
      const size = `width=${Math.round(attachment.width * scale)}&height=${Math.round(attachment.height * scale)}`;
      const small = await discord.download(`${attachment.proxy_url}${attachment.proxy_url.includes('?') ? '&' : '?'}format=jpeg&${size}`);
      if (small && small.length <= bytesLeft && jpegSize(small)) {
        bytesLeft -= small.length;
        images.push(small);
        return;
      }
    }
    const fits = beside.length < MOST_FILES && attachment.size <= bytesLeft;
    const bytes = fits ? await discord.download(attachment.url) : null;
    if (!bytes) {
      notes.push(`File: ${attachment.filename} (too big to keep)`);
      return;
    }
    bytesLeft -= bytes.length;
    const name = `${beside.length + 1}-${attachment.filename.replace(/[^\w.-]+/g, '_')}`;
    beside.push({ name, bytes });
    notes.push(`File: ${attachment.filename} (sent along as ${name})`);
  }

  const lines = [];
  let previous;
  for (const m of said) {
    const parts = [m, ...(m.message_snapshots ?? []).map((s) => s.message)];
    const images = [];
    const notes = [];
    for (const part of parts) for (const attachment of part.attachments ?? []) await keep(attachment, images, notes);
    notes.push(...(m.sticker_items ?? []).map((s) => `Sticker: ${s.name}`), ...(m.poll ? [`Poll: ${m.poll.question?.text ?? ''}`] : []));
    lines.push({
      name: nameOf(m.author), team: m.author.id !== userId, time: TIME.format(born(m.id)), images, notes,
      text: parts.map((part) => readable(part.content ?? '', m)).filter(Boolean).join('\n'),
      follows: previous?.author.id === m.author.id && born(m.id) - born(previous.id) < 5 * 60_000,
    });
    previous = m;
  }

  const closer = interaction.member.user;
  const owner = said.find((m) => m.author.id === userId)?.author ?? (closer.id === userId ? closer : null);
  const username = owner?.username ?? channel.name?.split('ticket-')[1] ?? userId;
  const fonts = await files.fonts();
  const pdf = await makePdf({
    title: `Ticket of ${owner ? nameOf(owner) : username}`,
    about: [
      guild.name, `Opened ${TIME.format(born(channel.id))}`, `Closed ${TIME.format(Date.now())} by ${nameOf(closer)}`, 'Times are in Belgian time.',
    ],
    messages: lines,
  }, fonts, files.font);
  // Letters that are not in the fonts are boxes in the PDF, so then the plain text goes along
  const plain = lines.map((l) => `${l.time}  ${l.name}: ${[l.text, ...l.notes].filter(Boolean).join('\n')}`).join('\n');
  if (!canWrite(plain, fonts)) beside.push({ name: 'ticket.txt', bytes: new TextEncoder().encode(plain), type: 'text/plain' });

  const all = [{ name: `ticket-${username.replace(/[^\w.-]+/g, '_')}.pdf`, bytes: pdf, type: 'application/pdf' }, ...beside];
  const shown = all.map(({ name }) => ({ type: 13, file: { url: `attachment://${name}` } }));
  const { ticketlogs } = findChannels(channels);
  const sent = await (async () => {
    const dm = await discord.post('/users/@me/channels', { recipient_id: userId });
    await discord.send(dm.id, message(COLORS.sky, text('**Your ticket is closed**\nHere is the whole conversation. Need more help? Open a new one in the server.'), ...shown), {}, all);
    return true;
  })().catch((error) => {
    console.log(`Ticket not sent to the person: ${error.message}`);
    return false;
  });
  const kept = ticketlogs && await discord.send(ticketlogs.id, message(
    COLORS.sky,
    text(`**Ticket of <@${userId}>**\nClosed by <@${closer.id}>. ${sent ? 'The PDF was sent to them.' : 'Their DMs are closed, so they did not get the PDF.'}`), ...shown,
  ), {}, all).then(() => true, (error) => {
    console.error(`Ticket logs: ${error.message}`);
    return false;
  });
  // Never throw a conversation away that is not saved somewhere
  if (!sent && !kept) throw new Error('The PDF could not be sent anywhere');
  await discord.call('DELETE', `/channels/${channel.id}`, undefined, 'Ticket closed');
}
