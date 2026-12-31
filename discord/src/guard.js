// The trap for spam bots, raids, people who flood the chat, and the numbers at the top of the server.
// Discord's own AutoMod (in setup.js) stops spam at once, before anyone sees it.
import {
  COLORS, ROLES, TALKS, button, message, row, text,
} from './layout.js';
import { bornAt, findChannels, sameName } from './setup.js';

const HOUR = 3_600_000;
const LONGEST = 28 * 24 * HOUR - 60_000; // the longest that Discord allows
const LOST = 10 * 60_000;
export const RAID = { joins: 10, within: 2 * 60_000 };
const REASON = 'Arete protection';

// They can't write in the server any more, so a DM is the only way to tell them
const caught = (guild, trapId) => message(
  COLORS.red,
  text(`### You can't talk in ${guild.name} now\nYou wrote in <#${trapId}>. That channel is a trap for spam bots. You are muted for 28 days, and your messages of the last hour are deleted.`),
  text('Didn\'t write that yourself? Then someone else may be using your account, so change your password.'),
  row(button(`mistake:${guild.id}`, 'It was a mistake', null, 2)),
  text('-# The button tells the team, and they can let you talk again.'),
);
const slowDown = message(COLORS.red, text('### Slow down a little\nYou sent too much at once in the Arete server. You can talk again in 10 minutes.'));
const told = (sent) => (sent === false ? ' Their DMs are closed, so they did not get a message.' : '');

const attempt = (name, action) => action().catch((error) => console.error(`${name}: ${error.message}`));

/** `joined` is how many people the live connection just saw coming in. */
export async function guard(discord, { guild, channels, app, joined = 0 }) {
  const found = findChannels(channels);
  const team = guild.roles.find((r) => sameName(r.name, ROLES.team.name));
  const tell = (body, pings) => found.log && discord.send(found.log.id, body, pings);

  if (found.trap) await attempt('Trap', trap);
  await attempt('Raid', raid);

  async function trap() {
    const typed = (await discord.get(`/channels/${found.trap.id}/messages?limit=50`)).filter((m) => m.author.id !== app.id);
    for (const [id, { author }] of new Map(typed.map((m) => [m.author.id, m]))) {
      const person = author.bot ? null : await discord.get(`/guilds/${guild.id}/members/${id}`).catch((error) => {
        if (error.status === 404) return null;
        throw error;
      });
      if (person && id !== guild.owner_id && !person.roles.includes(team?.id)) {
        // A run that was cut off here is done again. They and the team hear it once
        if (!(Date.parse(person.communication_disabled_until ?? 0) > Date.now() + LONGEST - HOUR)) {
          await discord.patch(`/guilds/${guild.id}/members/${id}`, { communication_disabled_until: new Date(Date.now() + LONGEST).toISOString() }, REASON);
          const sent = await attempt('DM', () => discord.dm(id, caught(guild, found.trap.id)));
          await tell(message(
            COLORS.red,
            text(`**Caught in the trap**\n<@${id}> typed in <#${found.trap.id}>. They can't talk for 28 days, and what they wrote in the last hour is deleted.${told(sent)}`),
            row(button(`admin:free:${id}`, 'It was a mistake', null, 2)),
          ));
        }
        for (const key of ['ask', 'ideas', 'bugs', ...TALKS]) {
          // A channel where nobody wrote in the last hour costs no request
          const last = found[key]?.last_message_id;
          if (found[key] && !(last && Date.now() - bornAt(last) > HOUR)) await wipe(found[key].id, id);
        }
      }
      // Last, so that a run that fails halfway is done again
      for (const m of typed.filter((one) => one.author.id === id)) await discord.call('DELETE', `/channels/${found.trap.id}/messages/${m.id}`, undefined, REASON);
    }
  }

  async function wipe(channelId, userId) {
    const recent = await discord.get(`/channels/${channelId}/messages?limit=100`);
    const ids = recent.filter((m) => m.author.id === userId && Date.now() - Date.parse(m.timestamp) < HOUR).map((m) => m.id);
    if (ids.length > 1) await discord.post(`/channels/${channelId}/messages/bulk-delete`, { messages: ids }, REASON);
    else if (ids.length) await discord.call('DELETE', `/channels/${channelId}/messages/${ids[0]}`, undefined, REASON);
  }

  async function raid() {
    if (Date.parse(guild.incidents_data?.invites_disabled_until ?? 0) > Date.now()) return;
    const joins = joined >= RAID.joins ? joined
      : (await discord.get(`/guilds/${guild.id}/members?limit=1000`)).filter((m) => Date.now() - Date.parse(m.joined_at) < RAID.within).length;
    if (joins < RAID.joins) return;
    const until = Date.now() + HOUR;
    const time = new Date(until).toISOString();
    await discord.put(`/guilds/${guild.id}/incident-actions`, { invites_disabled_until: time, dms_disabled_until: time }, REASON);
    await tell(message(
      COLORS.red,
      text(`**This looks like a raid**\n${joins} people joined within 2 minutes. Nobody can join until <t:${Math.floor(until / 1000)}:t>, and members can't DM each other.${team ? `\n<@&${team.id}>` : ''}`),
      row(button('admin:invites:open', 'Let people in again')),
    ), team ? { roles: [team.id] } : {});
  }
}

/** Ten minutes of silence for someone who floods the chat, and their last messages are deleted. */
export async function punish(discord, { guildId, logId, userId, messages }) {
  await discord.patch(`/guilds/${guildId}/members/${userId}`, { communication_disabled_until: new Date(Date.now() + 600_000).toISOString() }, REASON);
  for (const channel of new Set(messages.map((m) => m.channel))) {
    const ids = messages.filter((m) => m.channel === channel).map((m) => m.id);
    await attempt('Spam', () => (ids.length > 1
      ? discord.post(`/channels/${channel}/messages/bulk-delete`, { messages: ids }, REASON)
      : discord.call('DELETE', `/channels/${channel}/messages/${ids[0]}`, undefined, REASON)));
  }
  const sent = await attempt('DM', () => discord.dm(userId, slowDown));
  if (logId) await discord.send(logId, message(
    COLORS.red,
    text(`**Stopped for spam**\n<@${userId}> sent too much at once. They can't talk for 10 minutes, and those messages are deleted.${told(sent)}`),
    row(button(`admin:free:${userId}`, 'It was a mistake', null, 2)),
  ));
}

/** Puts the numbers in the names at the top. `live` is what the live connection knows, or nothing. */
export async function count(discord, { guild, channels, live, minute, mayName }) {
  const found = findChannels(channels);
  const known = live?.connected;
  // Discord closes a connection now and then, and it is back within a minute. Until then the last numbers stay
  if (!known && (live?.lostFor < LOST || (!live && minute % 30))) {
    delete found.online;
    delete found.voice;
  }
  const names = {
    members: `👥 Members: ${guild.approximate_member_count ?? '–'}`,
    online: known ? `🟢 ${live.online}  ⛔ ${live.dnd}  🌙 ${live.idle}` : '🟢 –  ⛔ –  🌙 –',
    voice: `🔊 In voice: ${known ? live.voice : '–'}`,
  };
  for (const [key, name] of Object.entries(names)) {
    const channel = found[key];
    if (!channel || channel.name === name) continue;
    // Discord allows two new names in 10 minutes. The live connection keeps count, and without it there is one in 6 minutes
    const may = await mayName?.(channel.id);
    if (/\d/.test(channel.name) && !(may ?? minute % 6 === 0)) continue;
    await attempt('Numbers', () => discord.patch(`/channels/${channel.id}`, { name }));
  }
}
