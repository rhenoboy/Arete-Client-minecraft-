// Events: the card at the top of the server, with a picture and a link. The team makes them in the admin panel.
import { GITHUB, GOLD, GREY, LAUNCH, OUT, button, link, message, row, text } from './layout.js';

const HOUR = 3600;
const DAY = 24 * HOUR;
const STARTS = { 0: 'Now', [HOUR]: 'In 1 hour', [DAY]: 'In 1 day', [2 * DAY]: 'In 2 days', [72 * HOUR]: 'In 3 days', [168 * HOUR]: 'In 1 week' };
const LASTS = { [24 * HOUR]: '1 day', [72 * HOUR]: '3 days', [168 * HOUR]: '1 week', [336 * HOUR]: '2 weeks', always: 'Always, until someone ends it' };
// Discord wants an end for every event. One that lasts always gets a new end long before it is there
const LONG = 30 * DAY;
const secondsOf = (lasts) => (lasts === 'always' ? LONG : Number(lasts));
const launch = () => (Date.parse(LAUNCH ?? 0) > Date.now() ? { launch: 'At the launch' } : {});
const startOf = (starts) => (starts === 'launch' ? Date.parse(LAUNCH) : Date.now() + Number(starts) * 1000);
// What Discord allows
const MOST = { title: 100, text: 1000, link: 100 };

const choices = (list, chosen) => Object.entries(list).map(([value, label]) => ({ value, label, default: value === String(chosen) }));
const field = (id, label, component, description) => ({ type: 18, label, ...(description ? { description } : {}), component: { custom_id: id, ...component } });

export const eventForm = () => ({
  type: 9,
  data: {
    custom_id: 'admin:event-preview', title: 'Make an event',
    components: [
      field('title', 'Title', { type: 4, style: 1, max_length: MOST.title, required: true, placeholder: OUT ? 'Arete Client is here' : 'Arete is coming soon' }),
      field('text', 'Text', { type: 4, style: 2, max_length: MOST.text, required: true, placeholder: 'A clean and fast Minecraft launcher. Free, for Windows.' }),
      field('link', 'Link', { type: 4, style: 1, max_length: MOST.link, required: false, placeholder: 'https://' }, 'Where people go. Empty is our GitHub'),
      field('starts', 'It starts', { type: 3, options: choices({ ...launch(), ...STARTS }, LAUNCH && launch().launch ? 'launch' : 0) }),
      field('lasts', 'It lasts', { type: 3, options: choices(LASTS, 72 * HOUR) }),
    ],
  },
});

/** The card that shows an event before it is made. The bot reads the event back from it. */
export function eventPreview(given, origin) {
  const fields = { ...given, link: given.link || GITHUB };
  if (!/^https:\/\/[^\s/]+\.\S+$/.test(fields.link)) return message(GOLD, text('The link has to start with https://. Press **Make event** again.'));
  if (!(fields.starts in { ...launch(), ...STARTS } && fields.lasts in LASTS)) return message(GOLD, text('That did not work. Press **Make event** again.'));
  const start = Math.floor(startOf(fields.starts) / 1000);
  const when = fields.starts === '0' ? 'Starts now' : `Starts <t:${start}:f>`;
  const end = fields.lasts === 'always' ? 'stays until someone ends it' : `ends <t:${start + Number(fields.lasts)}:f>`;
  return message(
    GOLD,
    { type: 12, items: [{ media: { url: `${origin}/event.jpg` } }] },
    text(`## ${fields.title}`),
    text(fields.text),
    row(link(fields.link.replace('https://', '').slice(0, 80), fields.link)),
    text(`-# ${when}, and ${end}. Only you see this.`),
    row(button(`admin:event-make:${fields.starts}:${fields.lasts}`, 'Make the event'), button('admin:close', 'Throw away', null, GREY)),
  );
}

export async function makeEvent(discord, { guildId, preview, starts, lasts, image, reason }) {
  const [, title, about, links] = preview.components[0].components;
  // Discord refuses a time that has passed
  const start = Math.max(startOf(starts), Date.now() + 10_000);
  const path = `/guilds/${guildId}/scheduled-events`;
  const event = await discord.post(path, {
    entity_type: 3, privacy_level: 2, image,
    name: title.content.replace(/^## /, ''), description: about.content, entity_metadata: { location: links.components[0].url },
    scheduled_start_time: new Date(start).toISOString(), scheduled_end_time: new Date(start + secondsOf(lasts) * 1000).toISOString(),
  }, reason);
  if (starts === '0') await discord.patch(`${path}/${event.id}`, { status: 2 }, reason).catch((error) => console.error(`Event: ${error.message}`));
  return event;
}

/** Gives the events that last always a new end. Only what the bot made itself, and what was that long from the start. */
export async function renewEvents(discord, { guildId, botId }) {
  const path = `/guilds/${guildId}/scheduled-events`;
  for (const event of await discord.get(path)) {
    const end = Date.parse(event.scheduled_end_time);
    const long = end - Date.parse(event.scheduled_start_time) >= (LONG - DAY) * 1000;
    if (event.creator_id !== botId || event.status !== 2 || !long || end - Date.now() > (LONG / 2) * 1000) continue;
    await discord.patch(`${path}/${event.id}`, { scheduled_end_time: new Date(Date.now() + LONG * 1000).toISOString() }, 'This event lasts always');
  }
}
