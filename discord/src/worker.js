import { admin } from './admin.js';
import { Discord, isFromDiscord } from './discord.js';
import {
  BOT_PERMISSIONS, COMMANDS, GITHUB, P, PRIVATE_THREAD, ROLES, TEXT_CHANNEL, ticketMessage,
} from './layout.js';
import { fetchReleases, postReleases, releaseMessage } from './releases.js';
import { buildServer, needsBuild } from './setup.js';

const EPHEMERAL = 64;
const json = (data, status = 200) => Response.json(data, { status });
const quiet = (content) => json({ type: 4, data: { content, flags: EPHEMERAL } });
const later = (flags = 0) => json({ type: 5, data: { flags } });

// The application does not change while the Worker lives, except for the address in it
let app;
const loadApp = async (discord) => (app ??= await discord.get('/applications/@me'));
const ownerOf = (application) => application.team?.owner_user_id ?? application.owner.id;
export const forgetApp = () => { app = undefined; };

const origin = (application) => (application.interactions_endpoint_url ? new URL(application.interactions_endpoint_url).origin : null);

// The files in public/ that the bot sends to Discord
const filesFrom = (env) => {
  const file = async (name) => {
    const response = await env.ASSETS.fetch(`https://assets.local/${name}`);
    if (!response.ok) throw new Error(`${name} is missing`);
    return response;
  };
  return {
    icons: async () => (await file('icons.json')).json(),
    banner: async () => {
      const bytes = new Uint8Array(await (await file('server-banner.jpg')).arrayBuffer());
      let binary = '';
      for (let i = 0; i < bytes.length; i += 8192) binary += String.fromCharCode(...bytes.subarray(i, i + 8192));
      return `data:image/jpeg;base64,${btoa(binary)}`;
    },
  };
};

const page = (body, status = 200) => new Response(`<!doctype html><html lang="nl"><meta charset="utf-8">
<meta name="viewport" content="width=device-width"><meta name="robots" content="noindex"><title>Arete bot</title>
<style>body{font:18px/1.6 system-ui,sans-serif;max-width:32rem;margin:15vh auto;padding:0 1.5rem;background:#17151a;color:#f4f1ea}
a{display:inline-block;margin-top:1rem;padding:.7rem 1.4rem;border-radius:99px;background:#f4b942;color:#17151a;font-weight:600;text-decoration:none}</style>
${body}</html>`, { status, headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store' } });

// Opening the bot's page connects it: it tells Discord its commands and its own address.
async function connect(request, env) {
  if (!env.DISCORD_TOKEN?.trim()) return page('<h1>Bijna klaar</h1><p>Het geheim <b>DISCORD_TOKEN</b> staat nog niet bij deze Worker.</p>', 503);
  const discord = new Discord(env);
  const endpoint = `${new URL(request.url).origin}/interactions`;
  try {
    const application = await discord.get('/applications/@me');
    app = application;
    if (application.interactions_endpoint_url !== endpoint) {
      await discord.put(`/applications/${application.id}/commands`, COMMANDS);
      app = await discord.patch('/applications/@me', { interactions_endpoint_url: endpoint });
    }
    const invite = `https://discord.com/oauth2/authorize?client_id=${application.id}&scope=bot+applications.commands&permissions=${BOT_PERMISSIONS}`;
    return page(`<h1>De Arete-bot staat aan</h1><p>Zet hem in je server. Een lege server bouwt hij binnen 5 minuten vanzelf op.</p><a href="${invite}">Zet de bot in je server</a>`);
  } catch (error) {
    console.error(`Connecting failed: ${error.message}`);
    return page(error.status === 401
      ? '<h1>Het token klopt niet</h1><p>Maak op de Discord-site een nieuw token en zet dat bij <b>DISCORD_TOKEN</b>.</p>'
      : '<h1>Dat lukte niet</h1><p>Ververs deze pagina over een minuut. Lukt het dan nog niet, kijk dan bij Logs in Cloudflare.</p>', 502);
  }
}

async function interact(request, env, ctx) {
  const body = await request.text();
  const discord = new Discord(env);
  const application = await loadApp(discord);
  if (!await isFromDiscord(request, body, application.verify_key)) return new Response('Bad signature', { status: 401 });

  const interaction = JSON.parse(body);
  if (interaction.type === 1) return json({ type: 1 });
  if (!interaction.guild_id) return quiet('I only work in a server.');

  const answer = (content) => discord.patch(
    `/webhooks/${application.id}/${interaction.token}/messages/@original`, typeof content === 'string' ? { content } : content,
  );
  // Discord wants an answer in 3 seconds, so the work goes on after "thinking..."
  const work = (action, flags = EPHEMERAL) => {
    ctx.waitUntil(action().catch(async (error) => {
      console.error(error.message);
      await answer('That did not work. Try again in a moment, or tell the team.').catch(() => {});
    }));
    return later(flags);
  };
  const user = interaction.member.user;

  if (interaction.type === 2 && interaction.data.name === 'setup') {
    if (user.id !== ownerOf(application)) return quiet('Only the owner of this bot can do this.');
    return work(async () => {
      let text;
      try {
        const [guild, channels] = await Promise.all([discord.get(`/guilds/${interaction.guild_id}`), discord.get(`/guilds/${interaction.guild_id}/channels`)]);
        text = report(await buildServer(discord, { guild, channels, app: application, origin: origin(application), files: filesFrom(env) }));
      } catch (error) {
        text = `I stopped halfway: ${error.message}`;
      }
      console.log(text);
      // A fresh budget: the build may have used all of its own
      await new Discord(env, { requests: 2, seconds: 4 }).patch(`/webhooks/${application.id}/${interaction.token}/messages/@original`, { content: text.slice(0, 1900) });
    });
  }
  if (interaction.type === 2 && interaction.data.name === 'download') {
    return work(async () => {
      const [latest] = await fetchReleases(env);
      await answer(latest ? releaseMessage(latest) : `There is no public release yet. It will be posted in this server first. The code is on [GitHub](<${GITHUB}>).`);
    }, 0);
  }
  if (interaction.data.custom_id?.startsWith('admin:')) return admin(interaction, { discord, app: application, ctx });
  if (interaction.type !== 3) return quiet('I don\'t know that one.');

  const [action, value] = interaction.data.custom_id.split(':');
  if (action === 'ping') {
    return work(async () => {
      const on = !interaction.member.roles.includes(value);
      await discord.call(on ? 'PUT' : 'DELETE', `/guilds/${interaction.guild_id}/members/${user.id}/roles/${value}`);
      await answer(on ? 'These pings are on.' : 'These pings are off.');
    });
  }
  if (action === 'ticket-open') return work(() => openTicket(discord, interaction, value, answer));
  if (action === 'ticket-close') {
    const isTeam = BigInt(interaction.member.permissions) & (P.ManageThreads | (1n << 3n));
    if (user.id !== value && !isTeam) return quiet('Only the team or the person who opened it can close this.');
    return work(async () => {
      await answer('Ticket closed. Need more help? Open a new one.');
      await discord.patch(`/channels/${interaction.channel.id}`, { archived: true, locked: true });
    }, 0);
  }
  return quiet('This button does not work any more.');
}

async function openTicket(discord, interaction, teamId, answer) {
  const user = interaction.member.user;
  const name = `ticket-${user.username}`;
  const { threads } = await discord.get(`/guilds/${interaction.guild_id}/threads/active`);
  const open = threads.find((t) => t.parent_id === interaction.channel.id && t.name === name);
  if (open) return answer(`You already have a ticket: <#${open.id}>`);
  const thread = await discord.post(`/channels/${interaction.channel.id}/threads`, { name, type: PRIVATE_THREAD, invitable: false });
  await discord.put(`/channels/${thread.id}/thread-members/${user.id}`);
  await discord.send(thread.id, ticketMessage(user.id, teamId), { users: [user.id], roles: [teamId] });
  return answer(`Your ticket is open: <#${thread.id}>`);
}

function report({ done, problems, finished }) {
  const lines = [done.length ? `Added: ${done.join(', ')}.` : 'Everything was already in place.'];
  if (problems.length) lines.push(`Not possible: ${problems.join(' | ')}`);
  lines.push(finished ? 'The server is ready.' : 'I go on by myself within 5 minutes.');
  return lines.join('\n');
}

async function tick(env) {
  const discord = new Discord(env, { seconds: 120 });
  const application = await loadApp(discord);
  const releases = await fetchReleases(env).catch((error) => {
    console.error(`Releases: ${error.message}`);
    return [];
  });
  for (const { id } of await discord.get('/users/@me/guilds')) {
    const guild = await discord.get(`/guilds/${id}`);
    if (guild.owner_id !== ownerOf(application)) continue;
    const channels = await discord.get(`/guilds/${id}/channels`);
    if (needsBuild(guild, channels)) {
      console.log(report(await buildServer(discord, { guild, channels, app: application, origin: origin(application), files: filesFrom(env) })));
      return;
    }
    const channel = channels.find((c) => c.type === TEXT_CHANNEL && c.name.endsWith('releases'));
    const role = guild.roles.find((r) => r.name === ROLES.releases.name);
    if (channel) await postReleases(discord, releases, { channelId: channel.id, roleId: role?.id, botId: application.id });
  }
}

export default {
  async fetch(request, env, ctx) {
    const { pathname } = new URL(request.url);
    if (pathname === '/interactions' && request.method === 'POST') return interact(request, env, ctx);
    if (pathname === '/' && request.method === 'GET') return connect(request, env);
    return new Response('Not found', { status: 404 });
  },
  async scheduled(event, env) {
    if (env.DISCORD_TOKEN?.trim()) await tick(env);
  },
};
