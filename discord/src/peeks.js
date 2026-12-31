// Sneak peeks: pictures of what is being made. The words and the pictures come from the folder peek/ of one commit
// in our own repository, so nothing goes online with the bot itself for it.
import { APPS, GOLD, REPO, message, text } from './layout.js';

const MOST = 9_000_000; // bytes, all together
const NOTE = '-# Work in progress, so it can still change.';
const TYPES = { png: 'image/png', jpg: 'image/jpeg', gif: 'image/gif', webp: 'image/webp', mp4: 'video/mp4' };

/** Posts what is in this commit, once. */
export async function peek(discord, { channelId, places = {}, commit, env, live }) {
  if (!/^[0-9a-f]{40}$/.test(commit ?? '')) return 'Give a commit';
  const from = `${env.GITHUB_RAW ?? 'https://raw.githubusercontent.com'}/${REPO}/${commit}/peek`;
  const file = await discord.download(`${from}/post.json`);
  if (!file) return 'There is no peek/post.json in that commit';
  const { title, words, pictures = [], app: key } = JSON.parse(new TextDecoder().decode(file));
  if (!title || !words || title.length > 100 || words.length > 600 || !pictures.length || pictures.length > 4
    || pictures.some((name) => !TYPES[/^[\w-]+\.(\w+)$/.exec(name)?.[1]])) return 'Give a title, words, and 1 to 4 pictures';
  // About one of the new apps: then it belongs in the channel of that app
  const about = APPS.find((one) => one.key === key);
  if (key && !about) return 'I do not know that app';
  const files = [];
  for (const name of pictures) {
    const bytes = await discord.download(`${from}/${name}`);
    if (!bytes) return `I can't get ${name}`;
    files.push({ name, bytes, type: TYPES[name.split('.')[1]] });
  }
  if (files.reduce((all, { bytes }) => all + bytes.length, 0) > MOST) return 'The pictures are too big together';
  const name = `peek ${commit}`;
  const known = await live('/made', { name });
  if (!known) return 'The live connection does not answer';
  if (known.made) return 'It was there already';
  await discord.send(places[`peeks-${key}`]?.id ?? channelId, message(
    about?.color ?? GOLD, text(`### ${title}\n${words}`), { type: 12, items: pictures.map((one) => ({ media: { url: `attachment://${one}` } })) }, text(`${NOTE}${about?.owner ? ` Not made or approved by ${about.owner}.` : ''}`),
  ), {}, files);
  await live('/made', { name, done: true });
  return 'Posted';
}

/** The words of the last sneak peeks, newest first. */
export async function peeks(discord, { channelId, botId }) {
  const posted = (await discord.get(`/channels/${channelId}/messages?limit=30`))
    .filter((m) => m.author.id === botId && JSON.stringify(m.components ?? []).includes(NOTE)).slice(0, 12);
  return posted.map((m) => `${m.timestamp}\n${m.components[0].components[0].content}`).join('\n\n') || 'NOTHING YET';
}
