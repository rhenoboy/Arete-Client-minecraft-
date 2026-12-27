// Looks at GitHub for new public releases.
import { GOLD, REPO, link, message, row, text } from './layout.js';

const NEWS_FOR = 3 * 24 * 60 * 60_000;

export async function fetchReleases(env) {
  const response = await fetch(`${env.GITHUB_API ?? 'https://api.github.com'}/repos/${REPO}/releases?per_page=10`, {
    headers: { accept: 'application/vnd.github+json', 'user-agent': 'arete-discord-bot' },
  });
  if (!response.ok) throw new Error(`GitHub answered ${response.status}`);
  return (await response.json()).filter((r) => !r.draft);
}

export function releaseMessage(release, roleId) {
  const notes = (release.body ?? '').trim();
  const installer = release.assets?.find((a) => a.name.toLowerCase().endsWith('.exe'));
  const small = [release.prerelease ? 'Early version. Expect rough edges.' : '', roleId ? `<@&${roleId}>` : ''].filter(Boolean);
  return message(
    GOLD,
    text(`## [${(release.name || release.tag_name).slice(0, 200)}](${release.html_url})`),
    text(notes ? notes.slice(0, 3300) : 'A new version of Arete Client is out.'),
    row(link(installer ? 'Download for Windows' : 'Open on GitHub', installer?.browser_download_url ?? release.html_url)),
    ...(small.length ? [text(`-# ${small.join(' ')}`)] : []),
  );
}

// Posts releases of the last three days that are not in the channel yet, oldest first.
// The channel is the bot's memory, so it needs no database.
export async function postReleases(discord, releases, { channelId, roleId, botId }, now = Date.now()) {
  const fresh = releases.filter((r) => now - Date.parse(r.published_at) < NEWS_FOR).reverse();
  if (!fresh.length) return 0;
  const recent = await discord.get(`/channels/${channelId}/messages?limit=50`);
  const posted = JSON.stringify(recent.filter((m) => m.author.id === botId).map((m) => m.components));
  let count = 0;
  for (const release of fresh) {
    if (posted.includes(`](${release.html_url})`)) continue;
    await discord.send(channelId, releaseMessage(release, roleId), roleId ? { roles: [roleId] } : {});
    count++;
  }
  return count;
}
