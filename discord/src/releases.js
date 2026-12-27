// Looks at GitHub for new public releases.
import { GOLD, REPO, link, message, row, text } from './layout.js';

/** Every message about a release has this in its link. */
export const RELEASE_PAGE = '/releases/tag/';
const NEWS_FOR = 3 * 24 * 60 * 60_000;

export async function fetchReleases(env) {
  const headers = { 'user-agent': 'arete-discord-bot' };
  const response = await fetch(`${env.GITHUB_API ?? 'https://api.github.com'}/repos/${REPO}/releases?per_page=30`, {
    headers: { ...headers, accept: 'application/vnd.github+json' },
  });
  if (response.ok) return (await response.json()).filter((r) => !r.draft);
  // Without a key GitHub counts requests per address, and Workers share theirs with many others,
  // so this happens often. The feed on the website has no such limit, but knows less.
  const feed = await fetch(`${env.GITHUB_WEB ?? 'https://github.com'}/${REPO}/releases.atom`, { headers });
  if (!feed.ok) throw new Error(`GitHub answered ${response.status}, and its feed ${feed.status}`);
  return readFeed(await feed.text());
}

/** How often the installer was downloaded, or undefined when GitHub did not tell. */
export function downloads(releases) {
  const files = releases.flatMap((r) => r.assets ?? []).filter((a) => a.name.toLowerCase().endsWith('.exe'));
  return releases.some((r) => r.assets) ? files.reduce((sum, a) => sum + a.download_count, 0) : undefined;
}

const unescape = (s) => s.replace(/&(lt|gt|quot|#39|amp);/g, (_, name) => ({ lt: '<', gt: '>', quot: '"', '#39': '\'', amp: '&' })[name]);

export function readFeed(xml) {
  return [...xml.matchAll(/<entry>([\s\S]*?)<\/entry>/g)].map(([, entry]) => {
    const inside = (tag) => unescape(entry.match(new RegExp(`<${tag}[^>]*>([\\s\\S]*?)</${tag}>`))?.[1] ?? '');
    const url = entry.match(/<link[^>]*href="([^"]+)"/)?.[1] ?? '';
    const notes = inside('content')
      .replace(/<li[^>]*>/g, '- ').replace(/<\/(p|li|h\d|ul|ol|div)>|<br[^>]*>/g, '\n').replace(/<[^>]+>/g, '');
    return {
      name: inside('title').trim(), tag_name: decodeURIComponent(url.split('/').pop()), html_url: url,
      published_at: inside('updated').trim(), body: unescape(notes).replace(/\n{3,}/g, '\n\n').trim(),
    };
    // The feed also lists tags that have no release. Those have no text.
  }).filter((r) => r.html_url && r.body && r.body !== 'No content.');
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
// An older one only when the channel has none at all, like on the day that Arete comes out.
// The channel is the bot's memory, so it needs no database.
export async function postReleases(discord, releases, { channelId, roleId, botId }, now = Date.now()) {
  const recent = await discord.get(`/channels/${channelId}/messages?limit=50`);
  const posted = JSON.stringify(recent.filter((m) => m.author.id === botId).map((m) => m.components));
  const fresh = releases.filter((r) => now - Date.parse(r.published_at) < NEWS_FOR).reverse();
  if (!fresh.length && releases.length && !posted.includes(RELEASE_PAGE)) fresh.push(releases[0]);
  let count = 0;
  for (const release of fresh) {
    if (posted.includes(`](${release.html_url})`)) continue;
    await discord.send(channelId, releaseMessage(release, roleId), roleId ? { roles: [roleId] } : {});
    count++;
  }
  return count;
}
