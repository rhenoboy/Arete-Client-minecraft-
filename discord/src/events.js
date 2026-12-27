// Events: the card at the top of the server, with a picture and a link. The team makes them in the admin panel.
import { GOLD, GREY, OUT, button, link, message, row, text } from './layout.js';

const HOUR = 3600;
const STARTS = { 0: 'Now', [HOUR]: 'In 1 hour', [24 * HOUR]: 'In 1 day', [72 * HOUR]: 'In 3 days', [168 * HOUR]: 'In 1 week' };
const LASTS = { [24 * HOUR]: '1 day', [72 * HOUR]: '3 days', [168 * HOUR]: '1 week', [336 * HOUR]: '2 weeks' };
// What Discord allows
const MOST = { title: 100, text: 1000, link: 100 };

const choices = (list, chosen) => Object.entries(list).map(([value, label]) => ({ value, label, default: value === String(chosen) }));
const field = (id, label, component, description) => ({ type: 18, label, ...(description ? { description } : {}), component: { custom_id: id, ...component } });

export const eventForm = {
  type: 9,
  data: {
    custom_id: 'admin:event-preview', title: 'Make an event',
    components: [
      field('title', 'Title', { type: 4, style: 1, max_length: MOST.title, required: true, placeholder: OUT ? 'Arete Client is here' : 'Arete is coming soon' }),
      field('text', 'Text', { type: 4, style: 2, max_length: MOST.text, required: true, placeholder: 'A clean and fast Minecraft launcher. Free, for Windows.' }),
      field('link', 'Link', { type: 4, style: 1, max_length: MOST.link, required: true, placeholder: 'https://' }, 'The website that people go to'),
      field('starts', 'It starts', { type: 3, options: choices(STARTS, 0) }),
      field('lasts', 'It lasts', { type: 3, options: choices(LASTS, 72 * HOUR) }),
    ],
  },
};

/** The card that shows an event before it is made. The bot reads the event back from it. */
export function eventPreview(fields, origin) {
  if (!/^https:\/\/[^\s/]+\.\S+$/.test(fields.link)) return message(GOLD, text('The link has to start with https://. Press **Make event** again.'));
  if (!(fields.starts in STARTS && fields.lasts in LASTS)) return message(GOLD, text('That did not work. Press **Make event** again.'));
  const start = Math.floor(Date.now() / 1000) + Number(fields.starts);
  const when = Number(fields.starts) ? `Starts <t:${start}:f>` : 'Starts now';
  return message(
    GOLD,
    { type: 12, items: [{ media: { url: `${origin}/event.jpg` } }] },
    text(`## ${fields.title}`),
    text(fields.text),
    row(link(fields.link.replace('https://', '').slice(0, 80), fields.link)),
    text(`-# ${when}, and ends <t:${start + Number(fields.lasts)}:f>. Only you see this.`),
    row(button(`admin:event-make:${fields.starts}:${fields.lasts}`, 'Make the event'), button('admin:close', 'Throw away', null, GREY)),
  );
}

export async function makeEvent(discord, { guildId, preview, starts, lasts, image, reason }) {
  const [, title, about, links] = preview.components[0].components;
  // Discord refuses a time that has passed
  const start = Date.now() + Math.max(Number(starts), 10) * 1000;
  const path = `/guilds/${guildId}/scheduled-events`;
  const event = await discord.post(path, {
    entity_type: 3, privacy_level: 2, image,
    name: title.content.replace(/^## /, ''), description: about.content, entity_metadata: { location: links.components[0].url },
    scheduled_start_time: new Date(start).toISOString(), scheduled_end_time: new Date(start + Number(lasts) * 1000).toISOString(),
  }, reason);
  if (!Number(starts)) await discord.patch(`${path}/${event.id}`, { status: 2 }, reason).catch((error) => console.error(`Event: ${error.message}`));
  return event;
}
