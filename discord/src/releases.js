// Looks at GitHub for new public releases.
import { ActionRowBuilder, ButtonBuilder, ButtonStyle, EmbedBuilder } from 'discord.js';
import { GOLD, REPO } from './layout.js';

export async function fetchReleases(fetcher = fetch) {
  const response = await fetcher(`https://api.github.com/repos/${REPO}/releases?per_page=10`, {
    headers: { accept: 'application/vnd.github+json', 'user-agent': 'arete-discord-bot' },
    signal: AbortSignal.timeout(15_000),
  });
  if (!response.ok) throw new Error(`GitHub answered ${response.status}`);
  return (await response.json()).filter((r) => !r.draft);
}

// The first look only remembers what is there, so old releases are never announced.
export function pickNew(releases, seen) {
  const ids = releases.map((r) => r.id);
  if (!seen) return { fresh: [], seen: ids };
  return { fresh: releases.filter((r) => !seen.includes(r.id)).reverse(), seen: [...new Set([...ids, ...seen])].slice(0, 100) };
}

export function releaseMessage(release) {
  const notes = (release.body ?? '').trim();
  const embed = new EmbedBuilder().setColor(GOLD).setTitle((release.name || release.tag_name).slice(0, 256))
    .setURL(release.html_url).setDescription(notes ? notes.slice(0, 3500) : 'A new version of Arete Client is out.');
  if (release.prerelease) embed.setFooter({ text: 'Early version. Expect rough edges.' });
  const installer = release.assets?.find((a) => a.name.toLowerCase().endsWith('.exe'));
  const row = new ActionRowBuilder().addComponents(
    new ButtonBuilder().setLabel(installer ? 'Download for Windows' : 'Open on GitHub').setStyle(ButtonStyle.Link)
      .setURL(installer?.browser_download_url ?? release.html_url),
  );
  return { embeds: [embed], components: [row] };
}
