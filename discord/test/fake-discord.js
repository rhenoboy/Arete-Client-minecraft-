// A small stand-in for Discord: just enough of the web API and the gateway for these tests.
// Like the real one, it refuses to let the bot hand out permissions that it does not have.
import { createServer } from 'node:http';
import { WebSocketServer } from 'ws';

export const OWNER = '1000';
export const PLAYER = '1001';
export const BOT = '1586756993584996414';
export const GUILD = '2000';
const BOT_ROLE = '2001';

const user = (id, username) => ({ id, username, discriminator: '0', global_name: username, avatar: null });

export async function fakeDiscord({ botPermissions, features = ['BANNER'], refuseMembers = false, refuseLogin = false }) {
  let nextId = 5000n;
  const id = () => String(nextId++);
  const allowed = BigInt(botPermissions);
  const guild = {
    id: GUILD, name: 'Arete test', owner_id: OWNER, features, banner: null, icon: null, preferred_locale: 'en-US',
    system_channel_id: null, system_channel_flags: 0, afk_timeout: 300, premium_tier: 3, nsfw_level: 0,
    verification_level: 1, default_message_notifications: 0, explicit_content_filter: 0, mfa_level: 0, emojis: [], stickers: [],
  };
  const role = (rid, name, permissions, position, extra = {}) => ({
    id: rid, name, permissions: String(permissions), position, color: 0, colors: { primary_color: 0 }, hoist: false, managed: false, mentionable: false, flags: 0, ...extra,
  });
  const everyoneStart = (1n << 17n) | (1n << 10n) | (1n << 11n);
  const world = {
    guild, roles: [role(GUILD, '@everyone', everyoneStart, 0), role(BOT_ROLE, 'Arete Client', allowed, 1, { managed: true })],
    channels: [], messages: [], rules: [], threads: [], replies: [], commands: [], requests: [], refused: [],
    members: {
      [OWNER]: { user: user(OWNER, 'owner'), roles: [] },
      [PLAYER]: { user: user(PLAYER, 'player'), roles: [] },
      [BOT]: { user: { ...user(BOT, 'Arete Client'), bot: true }, roles: [BOT_ROLE] },
    },
  };
  const memberJson = (uid) => ({ ...world.members[uid], joined_at: '2026-01-01T00:00:00Z', deaf: false, mute: false, flags: 0 });
  let socket;
  let sequence = 0;
  const dispatch = (t, d) => socket?.send(JSON.stringify({ op: 0, t, s: ++sequence, d }));
  const refuse = (what) => {
    world.refused.push(what);
    return [403, { code: 50013, message: 'Missing Permissions' }];
  };

  function answer(method, path, body) {
    const p = path.split('/').filter(Boolean);
    const route = `${method} ${path}`;
    if (route === 'GET /gateway/bot') {
      if (refuseLogin) return [401, { code: 0, message: '401: Unauthorized' }];
      return [200, { url: `ws://127.0.0.1:${server.address().port}`, shards: 1, session_start_limit: { total: 1, remaining: 1, reset_after: 0, max_concurrency: 1 } }];
    }
    if (p[0] === 'applications' && method === 'PUT') {
      world.commands = body.map((c) => ({ ...c, id: id(), application_id: BOT, version: '1' }));
      return [200, world.commands];
    }
    if (p[0] === 'interactions') {
      world.replies.push(body.data ?? { deferred: body.type });
      return [204];
    }
    if (p[0] === 'webhooks') {
      world.replies.push(body);
      return [200, { id: id(), channel_id: '1', content: body.content ?? '', author: world.members[BOT].user, embeds: [], attachments: [], timestamp: '2026-01-01T00:00:00Z', type: 0 }];
    }
    if (p[0] === 'guilds') {
      if (p.length === 2 && method === 'PATCH') {
        Object.assign(guild, body, body.banner ? { banner: 'abc' } : {});
        return [200, { ...guild, roles: world.roles }];
      }
      if (p[2] === 'roles') {
        if (method === 'GET') return [200, world.roles];
        if (BigInt(body.permissions ?? 0) & ~allowed && method === 'POST') return refuse(`role ${body.name}`);
        if (method === 'POST') {
          const made = role(id(), body.name, body.permissions ?? 0, 1, { hoist: body.hoist, colors: body.colors ?? { primary_color: 0 } });
          world.roles.push(made);
          return [200, made];
        }
        const found = world.roles.find((r) => r.id === p[3]);
        const changed = BigInt(body.permissions) ^ BigInt(found.permissions);
        if (changed & ~allowed) return refuse(`change ${found.name}`);
        found.permissions = body.permissions;
        return [200, found];
      }
      if (p[2] === 'channels') {
        if (method === 'GET') return [200, world.channels];
        for (const o of body.permission_overwrites ?? []) {
          if ((BigInt(o.allow) | BigInt(o.deny)) & ~allowed) return refuse(`channel ${body.name}`);
        }
        const made = { ...body, id: id(), guild_id: GUILD, position: world.channels.length, permission_overwrites: body.permission_overwrites ?? [] };
        world.channels.push(made);
        return [201, made];
      }
      if (p[2] === 'members') {
        const member = world.members[p[3]];
        if (p[4] === 'roles') {
          member.roles = member.roles.filter((r) => r !== p[5]);
          if (method === 'PUT') member.roles.push(p[5]);
          return [204];
        }
        return [200, memberJson(p[3])];
      }
      if (p[2] === 'auto-moderation') {
        if (method === 'GET') return [200, world.rules];
        const made = { ...body, id: id(), guild_id: GUILD, creator_id: BOT, trigger_metadata: body.trigger_metadata ?? {}, exempt_channels: [] };
        world.rules.push(made);
        return [200, made];
      }
    }
    if (p[0] === 'channels') {
      const channel = world.channels.find((c) => c.id === p[1]) ?? world.threads.find((c) => c.id === p[1]);
      if (!channel) return [404, { code: 10003, message: 'Unknown Channel' }];
      if (p[2] === 'messages') {
        if (method === 'POST') {
          const made = { ...body, content: body.content ?? '', id: id(), channel_id: p[1], author: world.members[BOT].user, attachments: [], timestamp: '2026-01-01T00:00:00Z', type: 0 };
          world.messages.push(made);
          return [200, made];
        }
        const found = world.messages.find((m) => m.id === p[3]);
        if (!found) return [404, { code: 10008, message: 'Unknown Message' }];
        if (method === 'PATCH') Object.assign(found, body, { attachments: [], edited: true });
        return [200, found];
      }
      if (p[2] === 'threads') {
        const made = {
          ...body, id: id(), guild_id: GUILD, parent_id: p[1], owner_id: BOT, members: [],
          thread_metadata: { archived: false, locked: false, auto_archive_duration: 4320, archive_timestamp: '2026-01-01T00:00:00Z', invitable: body.invitable },
        };
        world.threads.push(made);
        return [201, made];
      }
      if (p[2] === 'thread-members') {
        channel.members.push(p[3]);
        return [204];
      }
      if (method === 'PATCH') Object.assign(channel.thread_metadata, { archived: body.archived, locked: body.locked });
      return [200, channel];
    }
    throw new Error(`The fake Discord does not know ${route}`);
  }

  const server = createServer(async (request, response) => {
    const chunks = [];
    for await (const chunk of request) chunks.push(chunk);
    const raw = Buffer.concat(chunks).toString('latin1');
    let body;
    if (request.headers['content-type']?.startsWith('multipart/')) {
      body = JSON.parse(raw.match(/name="payload_json"\r\n\r\n([\s\S]*?)\r\n--/)[1]);
      body.files = [...raw.matchAll(/filename="([^"]+)"/g)].map((m) => m[1]);
    } else if (raw) body = JSON.parse(raw);
    const path = request.url.replace(/^\/api\/v\d+/, '').split('?')[0];
    world.requests.push(`${request.method} ${path}`);
    let status = 500;
    let json = { message: 'fake', code: 0 };
    try {
      [status, json] = answer(request.method, path, body);
    } catch (error) {
      world.refused.push(error.message);
      status = 400;
      json = { message: error.message, code: 0 };
    }
    response.writeHead(status, status === 204 ? {} : { 'content-type': 'application/json' });
    response.end(status === 204 ? undefined : JSON.stringify(json));
  });

  const gateway = new WebSocketServer({ server });
  gateway.on('connection', (ws) => {
    socket = ws;
    ws.send(JSON.stringify({ op: 10, d: { heartbeat_interval: 40_000 } }));
    ws.on('message', (data) => {
      const packet = JSON.parse(data);
      if (packet.op === 1) ws.send(JSON.stringify({ op: 11 }));
      if (packet.op !== 2) return;
      world.intents = packet.d.intents;
      if (refuseMembers && packet.d.intents & 2) return ws.close(4014, 'Disallowed intent(s).');
      dispatch('READY', { v: 10, user: world.members[BOT].user, guilds: [{ id: GUILD, unavailable: true }], session_id: 's', resume_gateway_url: 'ws://127.0.0.1', application: { id: BOT, flags: 0 } });
      dispatch('GUILD_CREATE', { ...guild, roles: world.roles, channels: world.channels, members: [memberJson(BOT)], member_count: 3, threads: [], presences: [], voice_states: [], joined_at: '2026-01-01T00:00:00Z', stage_instances: [], guild_scheduled_events: [], soundboard_sounds: [] });
    });
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));

  const interact = (type, who, data, channelId, message) => dispatch('INTERACTION_CREATE', {
    id: id(), application_id: BOT, type, token: 'tok', version: 1, guild_id: GUILD, guild: { id: GUILD, features, locale: 'en-US' },
    channel_id: channelId, channel: world.channels.find((c) => c.id === channelId) ?? world.threads.find((c) => c.id === channelId) ?? { id: channelId, type: 0 },
    member: { ...memberJson(who), permissions: who === OWNER ? String((1n << 34n) | (1n << 3n)) : '0' },
    locale: 'en-US', app_permissions: String(allowed), entitlements: [], authorizing_integration_owners: {}, context: 0, attachment_size_limit: 1, data, message,
  });
  return {
    world, dispatch,
    rest: { api: `http://127.0.0.1:${server.address().port}/api`, retries: 0 },
    command: (name, who) => interact(2, who, { id: '1', name, type: 1 }, world.channels[0]?.id ?? '1'),
    press: (customId, who, channelId) => interact(3, who, { custom_id: customId, component_type: 2 }, channelId,
      { id: '1', channel_id: channelId, content: '', author: world.members[BOT].user, embeds: [], attachments: [], timestamp: '2026-01-01T00:00:00Z', type: 0 }),
    join: (who) => dispatch('GUILD_MEMBER_ADD', { ...memberJson(who), guild_id: GUILD }),
    close: () => {
      gateway.clients.forEach((c) => c.terminate());
      server.closeAllConnections();
      server.close();
    },
  };
}
