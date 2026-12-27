// Looks at GitHub for new public releases.
import { GOLD, REPO, link, row } from './layout.js';

const NEWS_FOR = 3 * 24 * 60 * 60_000;

export async function fetchReleases(env) {
  const response = await fetch(`${env.GITHUB_API ?? 'https://api.github.com'}/repos/${REPO}/releases?per_page=10`, {
    headers: { accept: 'application/vnd.github+json', 'user-agent': 'arete-discord-bot' },
  });
  if (!response.ok) throw new Error(`GitHub answered ${response.status}`);
  return (await response.json()).filter((r) => !r.draft);
}

export function releaseMessage(release) {
  const notes = (release.body ?? '').trim();
  const installer = release.assets?.find((a) => a.name.toLowerCase().endsWith('.exe'));
  return {
    embeds: [{
      color: GOLD, title: (release.name || release.tag_name).slice(0, 256), url: release.html_url,
      description: notes ? notes.slice(0, 3500) : 'A new version of Arete Client is out.',
      ...(release.prerelease ? { footer: { text: 'Early version. Expect rough edges.' } } : {}),
    }],
    components: [row(link(installer ? 'Download for Windows' : 'Open on GitHub', installer?.browser_download_url ?? release.html_url))],
  };
}

// Posts releases of the last three days that are not in the channel yet, oldest first.
// The channel is the bot's memory, so it needs no database.
export async function postReleases(discord, releases, { channelId, roleId, botId }, now = Date.now()) {
  const fresh = releases.filter((r) => now - Date.parse(r.published_at) < NEWS_FOR).reverse();
  if (!fresh.length) return 0;
  const recent = await discord.get(`/channels/${channelId}/messages?limit=50`);
  const posted = new Set(recent.filter((m) => m.author.id === botId).flatMap((m) => m.embeds.map((e) => e.url)));
  let count = 0;
  for (const release of fresh) {
    if (posted.has(release.html_url)) continue;
    const ping = roleId ? { content: `<@&${roleId}>` } : {};
    await discord.send(channelId, { ...releaseMessage(release), ...ping }, roleId ? { roles: [roleId] } : {});
    count++;
  }
  return count;
}
