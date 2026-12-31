// The panel inside Discord: /panel on someone's own account, so it also works on a phone, in other servers and in DMs.
// It asks the same as the app Arete Panel, and src/panel.js decides everything. Nobody else sees these messages.
import { GOLD, GREY, button, line, link, message, row, text } from './layout.js';
import { panel } from './panel.js';

const EPHEMERAL = 64;
const RED = 4;
const MOST = 25;
const TICKETS = 9;
const json = (data) => Response.json(data);
const card = (...parts) => ({ ...message(GOLD, ...parts), allowed_mentions: { parse: [] } });
// A name is only a name, whatever is in it. Mentions don't work in a server where the member is not
const plain = (name) => name.replace(/[\\*_~`|<>[\]()#@:-]/g, '\\$&');
const pick = (custom_id, placeholder, options) => (options.length ? [row({ type: 3, custom_id, placeholder, options: options.slice(0, MOST) })] : []);
const home = button('panel:home', 'Back', null, GREY);
const input = (custom_id, label, more) => ({ type: 18, label, component: { type: 4, custom_id, style: 1, required: true, ...more } });
const modal = (custom_id, title, components) => json({ type: 9, data: { custom_id, title, components } });
const fieldsOf = (data) => Object.fromEntries((data.components ?? []).map(({ component: c }) => [c.custom_id, (c.value ?? c.values?.[0] ?? '').trim()]));

const homeCard = (all, origin) => card(
  ...(origin ? [{ type: 12, items: [{ media: { url: `${origin}/banner-admin.gif` } }] }] : []),
  text(`## Arete server\n${all.online} online, ${all.members} members`),
  ...(all.locked ? [text('**The server is locked.** Only the team can write now.')] : []),
  ...(all.paused ? [text('**The invites are paused.** Nobody new can join now.')] : []),
  row(button('panel:news', 'Post news', null, GREY), button('panel:people', 'Members', null, GREY)),
  row(button('panel:tickets', all.tickets.length ? `Tickets (${all.tickets.length})` : 'Tickets', null, GREY), button('panel:emergency', 'Emergency', null, GREY)),
);

const peopleCard = (people, name) => card(
  text(name ? `## Members\nFound for **${plain(name)}**: ${people.length || 'nobody'}` : '## Members\nWho came last is on top.'),
  ...pick('panel:person', 'Choose a member', people.map((one) => ({ label: one.name.slice(0, 100), description: `@${one.user}, ${one.note}`.slice(0, 100), value: one.id }))),
  row(button('panel:search', 'Search a name', null, people.length ? GREY : 1), home),
);

const personCard = (one) => card(
  text(`## ${plain(one.name)}\n@${plain(one.user)}\n${one.note}`),
  ...pick(`panel:role:${one.id}:on`, 'Give a role', one.roles.filter((r) => !r.has).map((r) => ({ label: r.name, value: r.id }))),
  ...pick(`panel:role:${one.id}:off`, 'Take a role away', one.roles.filter((r) => r.has).map((r) => ({ label: r.name, value: r.id }))),
  ...(one.mute ? [row(...[[600, 'Mute 10 minutes'], [3600, '1 hour'], [86400, '1 day']].map(([seconds, name]) => button(`panel:mute:${one.id}:${seconds}`, name, null, GREY)))] : []),
  ...(one.quiet ? [row(button(`panel:mute:${one.id}:0`, 'Let them talk again'))] : []),
  line,
  row(...(one.ban ? [button(`panel:ban:${one.id}`, 'Ban', null, RED)] : []), button('panel:people', 'Back', null, GREY)),
);

const ticketsCard = ({ tickets, server }) => card(
  text(tickets.length ? '## Tickets\nThe longest waiting is on top.' : '## Tickets\nNobody is waiting for help.'),
  ...tickets.slice(0, TICKETS).map((one) => ({
    type: 9, components: [text(`**${plain(one.name)}**\n${one.note}`)], accessory: link('Open', `https://discord.com/channels/${server}/${one.id}`),
  })),
  ...(tickets.length > TICKETS ? [text(`And ${tickets.length - TICKETS} more in the server.`)] : []),
  row(home),
);

const emergencyCard = ({ locked, paused }) => card(
  text('## Emergency'),
  text(locked ? '**The server is locked**\nOnly the team can write now.' : '**Lock the server**\nOnly the team can write. Nothing is deleted.'),
  row(locked ? button('panel:lock:off', 'Open the server') : button('panel:sure:lock', 'Lock the server', null, RED)),
  line,
  text(paused ? '**The invites are paused**\nNobody new can join now.' : '**Pause the invites**\nNobody new can join for one hour.'),
  row(paused ? button('panel:pause:off', 'Let people in again') : button('panel:sure:pause', 'Pause for 1 hour', null, RED)),
  line, row(home),
);

const SURE = {
  lock: ['**Lock the server?**\nOnly the team can write until you open it again.', 'Yes, lock it'],
  pause: ['**Pause the invites?**\nNobody new can join for one hour.', 'Yes, pause them'],
};

function newsForm(places) {
  return modal('panel:news-preview', 'Post news', [
    { type: 18, label: 'For who', component: { type: 3, custom_id: 'place', required: true, options: places.map((label, i) => ({ label, value: String(i), default: !i })) } },
    input('title', 'Title', { max_length: 200 }),
    input('text', 'Text', { style: 2, max_length: 3000 }),
    { ...input('link', 'Link for a button', { max_length: 500, required: false }), description: 'Not needed. Starts with https://' },
  ]);
}

function newsCard({ title, text: story, link: address, place }, places) {
  if (address && !/^https:\/\/[^\s/]+\.\S+$/.test(address)) return card(text('**The link has to start with https://**\nNothing is posted.'), row(button('panel:news', 'Try again'), home));
  const name = places[place] ?? places[0];
  return card(
    text(`## ${title}\n${story}`), ...(address ? [row(link('Read more', address))] : []), line,
    text(`-# Only you see this. It is not posted yet. For: ${name}`),
    row(button(`panel:news-post:quiet:${place}`, 'Post it'), button(`panel:news-post:ping:${place}`, 'Post it with a ping', null, GREY), button('panel:home', 'Throw away', null, GREY)),
  );
}

/** Reads the news back out of the example that someone has in front of them. */
function newsOf({ components: [{ components }] }) {
  const [title, ...story] = components[0].content.replace(/^## /, '').split('\n');
  const address = components.find((part) => part.type === 1)?.components.find((one) => one.style === 5)?.url;
  return { title, text: story.join('\n'), ...(address ? { link: address } : {}) };
}

/** Handles /panel, and everything whose custom_id starts with "panel:". Discord has said who this is. */
export function panelCard(interaction, { discord, app, ctx, places, ...rest }) {
  const { data } = interaction;
  const me = (interaction.member?.user ?? interaction.user).id;
  const [, action = 'open', target, extra] = data.custom_id?.split(':') ?? [];
  if (action === 'search') return modal('panel:found', 'Search a member', [input('name', 'Name', { max_length: 32 })]);
  if (action === 'news') return newsForm(places);

  async function ask(what, more) {
    const answer = await (await panel(new Request('https://panel/', { method: 'POST', body: JSON.stringify({ do: what, ...more }) }), { discord, app, ...rest }, me)).json();
    if (answer.team === false) throw Object.assign(new Error('Not in the team'), { say: 'Only the team of the Arete server can use this.' });
    if (answer.error) throw Object.assign(new Error(answer.error), { say: answer.error });
    return answer;
  }
  // What happened goes above the page
  const told = (note, page) => (note ? { ...page, components: [{ ...page.components[0], components: [text(note.startsWith('**') ? note : `**${note}**`), line, ...page.components[0].components] }] } : page);
  const people = async (name = '') => peopleCard((await ask('find', { name })).people, name);

  const pages = {
    open: async () => homeCard(await ask('look'), rest.origin),
    home: async () => homeCard(await ask('look'), rest.origin),
    people: () => people(),
    found: () => people(fieldsOf(data).name),
    person: async () => personCard((await ask('person', { id: data.values?.[0] ?? target })).person),
    tickets: async () => ticketsCard(await ask('look')),
    emergency: async () => emergencyCard(await ask('look')),
    sure: async () => {
      const [question, yes] = SURE[target];
      return card(text(question), row(button(`panel:${target}:on`, yes, null, RED), button('panel:emergency', 'No', null, GREY)));
    },
    ban: async () => {
      const { person: one } = await ask('person', { id: target });
      return card(
        text(`**Ban ${plain(one.name)}?**\n@${plain(one.user)} has to leave and can't come back. Undoing it goes in Server Settings > Bans.`),
        row(button(`panel:ban-now:${target}`, 'Yes, ban', null, RED), button(`panel:person:${target}`, 'No', null, GREY)),
      );
    },
    'news-preview': async () => {
      await ask('look');
      return newsCard(fieldsOf(data), places);
    },
  };
  const actions = {
    mute: async () => {
      const { note, person: one } = await ask('mute', { id: target, seconds: Number(extra) });
      return told(note, personCard(one));
    },
    role: async () => {
      const { note, person: one } = await ask('role', { id: target, role: data.values?.[0], on: extra === 'on' });
      return told(note, personCard(one));
    },
    'ban-now': async () => {
      const { note, gone } = await ask('ban', { id: target });
      return gone ? told(note, await people()) : card(text(note), row(button(`panel:person:${target}`, 'Back', null, GREY)));
    },
    lock: async () => {
      const { note, ...all } = await ask('lock', { on: target === 'on' });
      return told(note, emergencyCard(all));
    },
    pause: async () => {
      const { note, ...all } = await ask('pause', { on: target === 'on' });
      return told(note, emergencyCard(all));
    },
    'news-post': async () => card(text((await ask('news', { ...newsOf(interaction.message), place: Number(extra), ping: target === 'ping' })).note), row(home)),
  };

  const work = Object.hasOwn(pages, action) ? pages[action] : Object.hasOwn(actions, action) ? actions[action] : null;
  if (!work) return json({ type: 4, data: { content: 'This button does not work any more.', flags: EPHEMERAL } });
  const edit = (body) => discord.patch(`/webhooks/${app.id}/${interaction.token}/messages/@original`, body);
  ctx.waitUntil(work().then(edit).catch((error) => {
    if (!error.say) console.error(`Panel in Discord, ${action}: ${error.message}`);
    return edit(card(text(error.say ?? 'That did not work. Try again in a moment.'), ...(action === 'open' ? [] : [row(home)]))).catch(() => {});
  }));
  if (action === 'open') return json({ type: 5, data: { flags: EPHEMERAL } });
  // After pressing something that changes the server the buttons are gone at once, so nothing happens twice
  return json(Object.hasOwn(actions, action) ? { type: 7, data: card(text('One moment...')) } : { type: 6 });
}
