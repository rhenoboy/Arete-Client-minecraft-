// The admin panel in #admin-panel. Every button answers with a message only the person who
// pressed it can see, and everything that changes something is written in the bot's log channel.
import {
  APPS, BOT_ROLE, GOLD, GREY, P, ROLES, TALKS, TEXT_CHANNEL, button, line, link, message, row, text,
} from './layout.js';
import { earlyCard, earlyForm, uploadCard, welcomeEarly } from './early.js';
import { eventForm, eventPreview, makeEvent, readPreview } from './events.js';
import { bornAt, byRank as above, findChannels, sameName } from './setup.js';
import { openTickets } from './tickets.js';

const EPHEMERAL = 64;
const ADMIN = 1n << 3n;
const RED = 4;
const FOURTEEN_DAYS = 14 * 24 * 60 * 60_000;
const LOCKABLE = TALKS;
// Here people only talk in threads
const IN_THREADS = ['bugs', 'ideas'];
const TALK = (key) => (IN_THREADS.includes(key) ? P.SendMessagesInThreads : P.SendMessages | P.SendMessagesInThreads);
const TIMEOUTS = { 600: '10 minutes', 3600: '1 hour', 86400: '1 day' };

const json = (data) => Response.json(data);
const card = (...parts) => message(GOLD, ...parts);
const note = (content) => card(text(content));
const highestOf = (roles, ids, guildId) => roles.filter((r) => ids.includes(r.id)).sort(above)[0] ?? roles.find((r) => r.id === guildId);
const born = (id) => Math.floor(bornAt(id) / 1000);
const isLocked = (channel, everyone) => Boolean(BigInt(channel.permission_overwrites?.find((o) => o.id === everyone)?.deny ?? 0) & P.SendMessages);

const pickMember = row({ type: 5, custom_id: 'admin:member', placeholder: 'Choose a member' });
const pickChannel = row({ type: 8, custom_id: 'admin:channel', placeholder: 'Choose a channel', channel_types: [TEXT_CHANNEL] });

const pickRoles = row({ type: 5, custom_id: 'admin:roles-of', placeholder: 'Choose a member' });
// Roles with one of these can do harm, so only the owner of the server hands them out
const HEAVY = ADMIN | P.ManageGuild | P.ManageRoles | P.ManageChannels | P.ManageMessages | P.ManageThreads | P.ModerateMembers | P.MentionEveryone
  | (1n << 1n) | (1n << 2n) | (1n << 27n) | (1n << 29n); // Kick, Ban, Manage Nicknames, Manage Webhooks
const MOST_ROLES = 25;

const pickStats = row({ type: 5, custom_id: 'admin:stats-of', placeholder: 'See the stats of one member' });
const number = (n) => (n ?? 0).toLocaleString('en-US');
const hours = (seconds) => (seconds < 3600 ? `${Math.floor(seconds / 60)} min` : `${(seconds / 3600).toFixed(1)} h`);
const top = (list, name, amount) => list.map((one, i) => `${i + 1}. ${name(one.name)}  **${amount(one.amount)}**`).join('\n') || 'Nothing yet';
const since = (stats) => `-# The last 30 days, counted since <t:${Math.floor(stats.since / 1000)}:D>.`;
const NOT_LIVE = 'I can\'t reach the counted numbers now. Try again in a few minutes.';

// The badges that Discord shows to bots. Nitro is not one of them.
const BADGES = {
  0: 'Discord Staff', 1: 'Discord Partner', 2: 'HypeSquad Events', 3: 'Bug Hunter', 6: 'HypeSquad Bravery', 7: 'HypeSquad Brilliance', 8: 'HypeSquad Balance',
  9: 'Early Supporter', 14: 'Bug Hunter Gold', 17: 'Early Verified Bot Developer', 18: 'Moderator Programs Alumni', 22: 'Active Developer',
};
const badgesOf = (user) => Object.entries(BADGES).filter(([bit]) => (user.public_flags ?? 0) & (1 << bit)).map(([, name]) => name);
const pictureOf = ({ id, avatar }) => (avatar
  ? `https://cdn.discordapp.com/avatars/${id}/${avatar}.png?size=128` : `https://cdn.discordapp.com/embed/avatars/${Number((BigInt(id) >> 22n) % 6n)}.png`);

// Where news can go, and who hears it. Without an app it is for everyone
const PLACES = {
  all: { name: 'Announcements, for everyone', channel: 'announcements', role: 'news' },
  ...Object.fromEntries(APPS.map(({ key, name }) => [key, { name: `News of ${name}`, channel: `news-${key}`, role: `follow-${key}` }])),
};
const newsForm = {
  type: 9,
  data: {
    custom_id: 'admin:news-preview', title: 'Post news',
    components: [
      { type: 18, label: 'Where', component: { type: 3, custom_id: 'place', required: true, options: Object.entries(PLACES).map(([value, { name }]) => ({ value, label: name, default: value === 'all' })) } },
      { type: 18, label: 'Title', component: { type: 4, custom_id: 'title', style: 1, max_length: 200, required: true } },
      { type: 18, label: 'Text', component: { type: 4, custom_id: 'text', style: 2, max_length: 3000, required: true } },
      { type: 18, label: 'Link for a button', description: 'Not needed. Starts with https://', component: { type: 4, custom_id: 'link', style: 1, max_length: 500, required: false } },
    ],
  },
};

const withoutIds = (part) => {
  const { id, ...rest } = part;
  if (rest.components) rest.components = rest.components.map(withoutIds);
  return rest;
};

/** Handles everything whose custom_id starts with "admin:". */
export function admin(interaction, { discord, app, ctx, live, files, origin }) {
  const { member, guild_id: guildId, data } = interaction;
  const mine = BigInt(member.permissions);
  if (!(mine & (P.ManageThreads | ADMIN))) return json({ type: 4, data: { content: 'Only the team can use this.', flags: EPHEMERAL } });

  const base = `/guilds/${guildId}`;
  const [, action, target, extra] = data.custom_id.split(':');
  const me = member.user.id;
  const edit = (body) => discord.patch(`/webhooks/${app.id}/${interaction.token}/messages/@original`, body);
  const run = (work) => ctx.waitUntil(work().then(edit).catch((error) => {
    console.error(`Admin panel, ${action}: ${error.message}`);
    return edit(note(error.status === 403
      ? `Discord does not let me do that. ${['timeout', 'team', 'role'].includes(action) ? 'Choose this member again in the panel, and I tell you why.' : 'I may not have access to that channel.'}`
      : 'That did not work. Try again in a moment.')).catch(() => {});
  }));
  const only = (body) => ({ ...body, flags: body.flags | EPHEMERAL });
  // A new message, or a change of the message that the button is in
  const open = (body) => json({ type: 4, data: only(body) });
  const openLater = (work) => {
    run(work);
    return json({ type: 5, data: { flags: EPHEMERAL } });
  };
  const change = (body) => json({ type: 7, data: body });
  // The buttons are gone at once, so nothing happens twice
  const changeLater = (work) => {
    run(work);
    return change(note('One moment...'));
  };

  const channels = async () => {
    const all = await discord.get(`${base}/channels`);
    return { all, ...findChannels(all) };
  };
  const log = async (what, list) => {
    const { log: channel } = list ?? await channels();
    if (channel) await discord.send(channel.id, card(text(`<@${me}> ${what}`))).catch((error) => console.error(`Log: ${error.message}`));
  };

  async function memberCard(userId, done) {
    const [person, roles, guild, self] = await Promise.all([
      discord.get(`${base}/members/${userId}`), discord.get(`${base}/roles`), discord.get(base), discord.get(`${base}/members/${app.id}`),
    ]);
    const team = roles.find((r) => sameName(r.name, ROLES.team.name));
    const inTeam = person.roles.includes(team?.id);
    const until = Date.parse(person.communication_disabled_until ?? 0);
    const quiet = until > Date.now();
    // Discord's own rules: nobody can mute the owner or an administrator, and a bot only people below its highest role
    const [myRole, theirRole] = [self, person].map((one) => highestOf(roles, one.roles, guildId));
    const isAdmin = roles.some((r) => person.roles.includes(r.id) && BigInt(r.permissions) & ADMIN);
    let reason;
    if (person.user.bot) reason = 'This is a bot.';
    else if (userId === guild.owner_id) reason = userId === me ? 'This is you, the owner of the server. Discord lets nobody mute the owner.' : 'This is the owner of the server. Discord lets nobody mute the owner.';
    else if (userId === me) reason = 'This is you.';
    else if (isAdmin) reason = 'This is an administrator. Discord lets nobody mute an administrator.';
    else if (inTeam && !(mine & ADMIN)) reason = 'This is someone of the team. Only the owner can mute them.';
    else if (above(myRole, theirRole) >= 0) {
      reason = `My role <@&${myRole.id}> is not above <@&${theirRole.id}>. Go to **Server Settings > Roles** and drag <@&${myRole.id}> above it. Then I can mute this member.`;
    }
    const canMute = !reason;
    const mayTeam = mine & ADMIN && team && !person.user.bot && userId !== guild.owner_id;
    const canTeam = mayTeam && above(myRole, team) < 0;
    if (mayTeam && !canTeam) {
      reason = `My role <@&${myRole.id}> is not above <@&${team.id}>, so I can't give that role or mute someone who has it. Go to **Server Settings > Roles** and drag <@&${myRole.id}> above <@&${team.id}>.`;
    }
    return card(
      ...(done ? [text(done), line] : []),
      text([
        `### <@${userId}>`,
        `Joined the server <t:${Math.floor(Date.parse(person.joined_at) / 1000)}:R>`,
        `Account made <t:${born(userId)}:R>`,
        ...(inTeam ? ['Member of the team'] : []),
        ...(quiet ? [`Can't talk until <t:${Math.floor(until / 1000)}:f>`] : []),
      ].join('\n')),
      ...(reason ? [text(`-# ${reason}`)] : []),
      ...(canMute ? [
        row(
          ...Object.entries(TIMEOUTS).map(([seconds, name]) => button(`admin:timeout:${userId}:${seconds}`, `Mute ${name}`, null, GREY)),
          ...(quiet ? [button(`admin:timeout:${userId}:0`, 'Let them talk')] : []),
        ),
      ] : []),
      // Only an administrator decides who is in the team
      ...(canTeam ? [row(button(`admin:team:${userId}:${inTeam ? 'off' : 'on'}`, inTeam ? 'Remove from the team' : 'Add to the team', null, inTeam ? RED : 1))] : []),
      line, pickMember,
    );
  }

  /** The roles that this person may give to or take from someone, or the reason why there are none. */
  async function rolesFor(userId) {
    const [person, roles, guild, self] = await Promise.all([
      discord.get(`${base}/members/${userId}`), discord.get(`${base}/roles`), discord.get(base), discord.get(`${base}/members/${app.id}`),
    ]);
    const owner = me === guild.owner_id;
    const [myRole, theirs, yours] = [self.roles, person.roles, member.roles].map((ids) => highestOf(roles, ids, guildId));
    const found = { person, list: [], over: [], myRole };
    if (person.user.bot) return { ...found, reason: 'This is a bot. Its roles stay as they are.' };
    if (!owner && userId !== me && (userId === guild.owner_id || above(yours, theirs) >= 0)) return { ...found, reason: 'This member is not below you, so you can\'t change their roles.' };
    // The team has a button of its own, and roles of bots and boosters can't be given
    const possible = roles.filter((r) => r.id !== guildId && !r.managed && !sameName(r.name, ROLES.team.name) && !sameName(r.name, BOT_ROLE.name)
      && (owner || (above(yours, r) < 0 && !(BigInt(r.permissions) & HEAVY)))).sort(above);
    return { ...found, list: possible.filter((r) => above(myRole, r) < 0), over: possible.filter((r) => above(myRole, r) >= 0) };
  }

  async function rolesCard(userId, done) {
    const { person, list, over, myRole, reason } = await rolesFor(userId);
    const pick = (way, placeholder, options) => (options.length ? [row({
      type: 3, custom_id: `admin:role:${userId}:${way}`, placeholder, options: options.slice(0, MOST_ROLES).map((r) => ({ label: r.name, value: r.id })),
    })] : []);
    const has = (r) => person.roles.includes(r.id);
    return card(
      ...(done ? [text(done), line] : []),
      text(`### <@${userId}>\n**Roles**  ${person.roles.slice(0, 30).map((id) => `<@&${id}>`).join(' ') || 'None yet'}`),
      ...(reason ? [text(`-# ${reason}`)] : [
        ...pick('on', 'Give a role', list.filter((r) => !has(r))),
        ...pick('off', 'Take a role away', list.filter(has)),
        ...(list.length ? [] : [text('There is no role here that you can give.')]),
        ...(over.length ? [text(`-# I can't give ${over.slice(0, 5).map((r) => `<@&${r.id}>`).join(' ')}, because my role <@&${myRole.id}> is not above it. Go to **Server Settings > Roles** and drag <@&${myRole.id}> up.`)] : []),
      ]),
      line, pickRoles,
    );
  }

  async function channelCard(id, done) {
    const channel = await discord.get(`/channels/${id}`);
    const slow = channel.rate_limit_per_user ?? 0;
    const speed = (seconds, name) => button(`admin:slow:${id}:${seconds}`, name, null, slow === seconds ? 1 : GREY);
    return card(
      ...(done ? [text(done), line] : []),
      text(`### <#${id}>\n**Slow mode**\nHow long people wait between two messages.`),
      row(speed(0, 'Off'), speed(5, '5 seconds'), speed(30, '30 seconds'), speed(300, '5 minutes')),
      text('**Clean up**\nMy own messages and pinned messages stay.'),
      row(button(`admin:clean:${id}:10`, 'Delete last 10', null, RED), button(`admin:clean:${id}:50`, 'Delete last 50', null, RED)),
      line, pickChannel,
    );
  }

  switch (action) {
    case 'news': return json(newsForm);
    case 'news-preview': {
      const fields = Object.fromEntries(data.components.map(({ component }) => [component.custom_id, (component.value ?? component.values?.[0] ?? '').trim()]));
      const good = /^https:\/\/[^\s/]+\.\S+$/.test(fields.link);
      const where = PLACES[fields.place] ? fields.place : 'all';
      const preview = card(text(`## ${fields.title}\n${fields.text}`), ...(good ? [row(link('Read more', fields.link))] : []));
      preview.components.push(
        text(`-# Only you see this. It goes to: ${PLACES[where].name}.${fields.link && !good ? ' The link did not start with https://, so I left it out.' : ''}`),
        row(button(`admin:news-post:quiet:${where}`, 'Post it'), button(`admin:news-post:ping:${where}`, 'Post it with a ping', null, 1), button('admin:close', 'Throw away', null, GREY)),
      );
      return open(preview);
    }
    case 'news-post': return changeLater(async () => {
      const list = await channels();
      const where = PLACES[extra] ?? PLACES.all;
      const place = list[where.channel];
      if (!place) return note('I can\'t find that channel.');
      const news = withoutIds(interaction.message.components[0]);
      let pings = {};
      if (target === 'ping') {
        const role = (await discord.get(`${base}/roles`)).find((r) => sameName(r.name, ROLES[where.role].name));
        if (role) {
          news.components.push(text(`-# <@&${role.id}>`));
          pings = { roles: [role.id] };
        }
      }
      await discord.send(place.id, { flags: interaction.message.flags & ~EPHEMERAL, components: [news] }, pings);
      await log(`posted news in <#${place.id}>`, list);
      return note(`Posted in <#${place.id}>.`);
    });
    case 'event': return json(eventForm());
    case 'event-preview': {
      const fields = Object.fromEntries(data.components.map(({ component: c }) => [c.custom_id, (c.value ?? c.values?.[0] ?? '').trim()]));
      return open(eventPreview(fields, origin));
    }
    case 'event-make': return changeLater(async () => {
      try {
        const event = await makeEvent(discord, {
          guildId, fields: readPreview(interaction.message), starts: target, lasts: extra, image: await files.picture('event.jpg'), reason: `Admin panel, by ${me}`,
        });
        await log(`made the event **${event.name}**`);
        return note(`**The event is there**\nhttps://discord.com/events/${guildId}/${event.id}`);
      } catch (error) {
        if (error.status !== 403) throw error;
        return note(`**I may not make events yet**\nGo to **Server Settings > Roles**, open the role of ${app.name ?? 'the bot'}, turn on **Create Events**, and press **Make event** again.`);
      }
    });
    case 'members': return open(card(text('**Who is it about?**'), pickMember));
    case 'member': return changeLater(() => memberCard(data.values[0]));
    case 'timeout': return changeLater(async () => {
      const seconds = Number(extra);
      const person = await discord.get(`${base}/members/${target}`);
      const team = (await discord.get(`${base}/roles`)).find((r) => sameName(r.name, ROLES.team.name));
      if (person.roles.includes(team?.id) && !(mine & ADMIN)) return note('Only the owner can do that to someone of the team.');
      const until = seconds ? new Date(Date.now() + seconds * 1000).toISOString() : null;
      await discord.patch(`${base}/members/${target}`, { communication_disabled_until: until }, `Admin panel, by ${me}`);
      await log(seconds ? `muted <@${target}> for ${TIMEOUTS[seconds]}` : `let <@${target}> talk again`);
      return memberCard(target, seconds ? `Muted for ${TIMEOUTS[seconds]}.` : 'They can talk again.');
    });
    case 'team': {
      if (!(mine & ADMIN)) return change(note('Only the owner can change the team.'));
      return changeLater(async () => {
        const team = (await discord.get(`${base}/roles`)).find((r) => sameName(r.name, ROLES.team.name));
        await discord.call(extra === 'on' ? 'PUT' : 'DELETE', `${base}/members/${target}/roles/${team.id}`, undefined, `Admin panel, by ${me}`);
        await log(extra === 'on' ? `added <@${target}> to the team` : `removed <@${target}> from the team`);
        return memberCard(target, extra === 'on' ? 'Added to the team.' : 'Removed from the team.');
      });
    }
    case 'roles': return open(card(text('**Who is it about?**'), pickRoles));
    case 'roles-of': return changeLater(() => rolesCard(data.values[0]));
    case 'role': return changeLater(async () => {
      // Looked up again, because the message can be old
      const role = (await rolesFor(target)).list.find((r) => r.id === data.values[0]);
      if (!role) return rolesCard(target, 'You can\'t give or take that role.');
      const on = extra === 'on';
      await discord.call(on ? 'PUT' : 'DELETE', `${base}/members/${target}/roles/${role.id}`, undefined, `Admin panel, by ${me}`);
      await log(on ? `gave <@${target}> the role <@&${role.id}>` : `took the role <@&${role.id}> from <@${target}>`);
      return rolesCard(target, on ? `<@&${role.id}> given.` : `<@&${role.id}> taken away.`);
    });
    case 'early': return openLater(async () => {
      const state = await live('/early', {});
      return state ? earlyCard(state.build) : note('I can\'t reach the versions now. Try again in a few minutes.');
    });
    case 'early-new': return mine & ADMIN ? json(earlyForm) : open(note('Only the owner can put a new version here.'));
    case 'early-link': {
      if (!(mine & ADMIN)) return open(note('Only the owner can put a new version here.'));
      return openLater(async () => {
        const version = data.components[0].component.value.replace(/[^\w. -]/g, '').trim() || 'early access';
        const state = await live('/early', { link: 'put', user: me, guild: guildId, version });
        return state ? uploadCard(version, `${origin}/early/${state.key}`) : note('I can\'t reach the versions now. Try again in a few minutes.');
      });
    }
    case 'early-try': return changeLater(async () => {
      const { build } = await live('/early', {}) ?? {};
      return earlyCard(build, await welcomeEarly(discord, { guildId, userId: me, build }) ? 'Sent. Look in your DMs.' : 'Your DMs are closed for this server.');
    });
    case 'channels': return open(card(text('**Which channel?**'), pickChannel));
    case 'channel': return changeLater(() => channelCard(data.values?.[0] ?? target));
    case 'slow': return changeLater(async () => {
      await discord.patch(`/channels/${target}`, { rate_limit_per_user: Number(extra) }, `Admin panel, by ${me}`);
      await log(Number(extra) ? `set slow mode in <#${target}> to ${extra} seconds` : `turned slow mode off in <#${target}>`);
      return channelCard(target);
    });
    case 'clean': return change(card(
      text(`**Delete the last ${extra} messages in <#${target}>?**\nThis can't be undone.`),
      row(button(`admin:clean-now:${target}:${extra}`, 'Delete them', null, RED), button(`admin:channel:${target}`, 'Go back', null, GREY)),
    ));
    case 'clean-now': return changeLater(async () => {
      const recent = await discord.get(`/channels/${target}/messages?limit=100`);
      // Discord deletes many at once only when they are younger than two weeks
      const ids = recent.filter((m) => m.author.id !== app.id && !m.pinned && Date.now() - born(m.id) * 1000 < FOURTEEN_DAYS - 60_000)
        .slice(0, Number(extra)).map((m) => m.id);
      if (ids.length > 1) await discord.post(`/channels/${target}/messages/bulk-delete`, { messages: ids }, `Admin panel, by ${me}`);
      else if (ids.length) await discord.call('DELETE', `/channels/${target}/messages/${ids[0]}`, undefined, `Admin panel, by ${me}`);
      if (ids.length) await log(`deleted ${ids.length} ${ids.length === 1 ? 'message' : 'messages'} in <#${target}>`);
      return channelCard(target, ids.length ? `Deleted: ${ids.length}.` : 'There was nothing to delete.');
    });
    case 'tickets': return openLater(async () => {
      const list = openTickets((await channels()).all);
      if (!list.length) return note('**No open tickets**\nNobody is waiting for help.');
      const shown = list.sort((a, b) => (BigInt(a.id) < BigInt(b.id) ? -1 : 1)).slice(0, 20);
      return card(text(`**Open tickets: ${list.length}**\nThe longest waiting is on top.`), line, text(shown.map((t) => `<#${t.id}>  opened <t:${born(t.id)}:R>`).join('\n')));
    });
    case 'stats': return openLater(async () => {
      const [guild, stats, { all }] = await Promise.all([discord.get(`${base}?with_counts=true`), live('/stats'), channels()]);
      return card(
        text(`### ${guild.name}\n**${number(guild.approximate_member_count)}** members, **${number(guild.approximate_presence_count)}** online, **${openTickets(all).length}** open tickets`),
        ...(stats ? [
          line,
          text(`**Messages**  ${number(stats.messages)}\n${top(stats.writers, (id) => `<@${id}>`, number)}`),
          ...(stats.channels.length ? [text(`**Busiest channels**\n${top(stats.channels, (id) => `<#${id}>`, number)}`)] : []),
          text(`**Voice**  ${hours(stats.voice)}\n${top(stats.talkers, (id) => `<@${id}>`, hours)}`),
          text(`**Emoji**\n${top(stats.emoji, (sign) => sign, number)}`),
          text(since(stats)),
        ] : [text(NOT_LIVE)]),
        line, pickStats,
      );
    });
    case 'stats-of': return changeLater(async () => {
      const [userId] = data.values;
      const [person, stats, ever] = await Promise.all([
        discord.get(`${base}/members/${userId}`), live(`/stats?user=${userId}`),
        discord.get(`${base}/messages/search?author_id=${userId}&limit=1`).catch(() => null),
      ]);
      const status = { online: '🟢 Online', idle: '🌙 Idle', dnd: '⛔ Do not disturb', offline: 'Offline' }[stats?.status];
      const { user } = person;
      const badges = badgesOf(user);
      const day = (seconds) => `<t:${Math.floor(seconds)}:D> (<t:${Math.floor(seconds)}:R>)`;
      return card(
        {
          type: 9, accessory: { type: 11, media: { url: pictureOf(user) } },
          components: [text([
            `### <@${userId}>`,
            `**Username**  \`${user.username}\``,
            ...(status ? [status + (stats.inVoice ? ` in <#${stats.inVoice}>` : '')] : []),
            ...(stats?.playing ? [`**Playing**  ${stats.playing}`] : []),
          ].join('\n'))],
        },
        text([
          `**Account made**  ${day(born(userId))}`,
          `**Joined**  ${day(Date.parse(person.joined_at) / 1000)}`,
          ...(person.premium_since ? [`**Boosts since**  ${day(Date.parse(person.premium_since) / 1000)}`] : []),
          ...(user.primary_guild?.tag ? [`**Server tag**  ${user.primary_guild.tag}`] : []),
          `**Badges**  ${badges.join(', ') || 'None that Discord shows me'}`,
          `**Roles**  ${person.roles.slice(0, 15).map((id) => `<@&${id}>`).join(' ') || 'None'}`,
        ].join('\n')),
        line,
        // Discord first has to make a list of all messages, and says so instead of giving a number
        text(`**In this server**${ever?.total_results === undefined ? '' : `\n${number(ever.total_results)} messages ever`}`),
        ...(stats ? [
          text(`**Messages**  ${number(stats.messages)}\n${top(stats.channels, (id) => `<#${id}>`, number)}`),
          text(`**Voice**  ${hours(stats.voice)}\n${top(stats.voiceChannels, (id) => `<#${id}>`, hours)}`),
          text(`**Emoji**\n${top(stats.emoji, (sign) => sign, number)}`),
          text(since(stats)),
        ] : [text(NOT_LIVE)]),
        line, pickStats,
      );
    });
    case 'lock': return openLater(async () => {
      const [guild, list] = await Promise.all([discord.get(base), channels()]);
      const paused = Date.parse(guild.incidents_data?.invites_disabled_until ?? 0) > Date.now();
      const locked = LOCKABLE.some((key) => list[key] && isLocked(list[key], guildId));
      return card(
        ...(locked
          ? [text('**The server is locked**\nOnly the team can write now.'), row(button('admin:lock-now:off', 'Open the server'))]
          : [
            text('**Lock the server?**\nNobody can write in the open channels, only the team. Nothing is deleted, and you open it again here.'),
            row(button('admin:lock-now:on', 'Lock the server', null, RED)),
          ]),
        line,
        ...(paused
          ? [text('**Nobody can join now**\nThe invites are paused.'), row(button('admin:invites:open', 'Let people in again'))]
          : [text('**Pause the invites?**\nNobody can join for an hour. In a raid I do this by myself.'), row(button('admin:invites:pause', 'Pause for 1 hour', null, RED))]),
      );
    });
    case 'lock-now': return changeLater(async () => {
      const on = target === 'on';
      const [list, roles] = await Promise.all([channels(), discord.get(`${base}/roles`)]);
      const team = roles.find((r) => sameName(r.name, ROLES.team.name));
      for (const key of [...LOCKABLE, ...IN_THREADS].filter((one) => list[one])) {
        const channel = list[key];
        const talk = TALK(key);
        const now = (id) => channel.permission_overwrites?.find((o) => o.id === id) ?? { allow: '0', deny: '0' };
        const everyone = now(guildId);
        const set = (id, allow, deny) => discord.put(`/channels/${channel.id}/permissions/${id}`, { type: 0, allow: String(allow), deny: String(deny) }, `Admin panel, by ${me}`);
        // The team first, so that they can always go on writing
        if (on && team) await set(team.id, BigInt(now(team.id).allow) | talk, BigInt(now(team.id).deny) & ~talk);
        const allow = on ? BigInt(everyone.allow) & ~talk : BigInt(everyone.allow) | (IN_THREADS.includes(key) ? talk : 0n);
        await set(guildId, allow, on ? BigInt(everyone.deny) | talk : BigInt(everyone.deny) & ~talk);
      }
      await log(on ? 'locked the server' : 'opened the server', list);
      return note(on ? '**The server is locked**\nPress Emergency again to open it.' : '**The server is open again**');
    });
    case 'invites': return openLater(async () => {
      const until = target === 'pause' ? new Date(Date.now() + 3_600_000).toISOString() : null;
      await discord.put(`${base}/incident-actions`, { invites_disabled_until: until, dms_disabled_until: null }, `Admin panel, by ${me}`);
      await log(until ? 'paused the invites for an hour' : 'opened the invites again');
      return note(until ? '**Nobody can join for an hour**' : '**People can join again**');
    });
    // Under a message in the log, so this answers with a message of its own
    case 'free': return openLater(async () => {
      await discord.patch(`${base}/members/${target}`, { communication_disabled_until: null }, `Admin panel, by ${me}`);
      await log(`let <@${target}> talk again`);
      return note(`<@${target}> can talk again.`);
    });
    case 'close': return change(note('Closed.'));
    default: return json({ type: 4, data: { content: 'This button does not work any more.', flags: EPHEMERAL } });
  }
}
