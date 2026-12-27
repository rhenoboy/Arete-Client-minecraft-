// A small stand-in for Discord's web API: just enough for these tests. Like the real one, it
// signs what it sends, checks the bot's address, and refuses to let the bot hand out
// permissions that it does not have.
import { generateKeyPairSync, sign } from 'node:crypto';
import { createServer } from 'node:http';

export const OWNER = '1000';
export const PLAYER = '1001';
export const BOT = '1586756993584996414';
export const GUILD = '2000';
const BOT_ROLE = '2001';
const DAY = 86_400_000;

export async function fakeDiscord({ botPermissions, port = 0 }) {
  let nextId = 5000n;
  const id = () => String(nextId++);
  const allowed = BigInt(botPermissions);
  const { publicKey, privateKey } = generateKeyPairSync('ed25519');
  const role = (rid, name, permissions, extra = {}) => ({ id: rid, name, permissions: String(permissions), ...extra });
  const world = {
    app: {
      id: BOT, name: 'Arete Client', owner: { id: OWNER }, team: null, interactions_endpoint_url: null,
      verify_key: publicKey.export({ format: 'der', type: 'spki' }).subarray(-32).toString('hex'),
    },
    guild: { id: GUILD, name: 'Arete test', owner_id: OWNER, features: ['BANNER'], banner: null, system_channel_id: null, system_channel_flags: 1 },
    roles: [role(GUILD, '@everyone', (1n << 17n) | (1n << 10n) | (1n << 11n)), role(BOT_ROLE, 'Arete Client', allowed)],
    channels: [], messages: [], rules: [], threads: [], replies: [], commands: [], requests: [], refused: [], releases: [],
    members: { [OWNER]: [], [PLAYER]: [], [BOT]: [BOT_ROLE] },
    slowDown: 0,
  };

  async function deliver(payload, tamper = false) {
    const body = JSON.stringify(payload);
    const timestamp = String(Math.floor(Date.now() / 1000));
    const signature = sign(null, Buffer.from(timestamp + body), privateKey).toString('hex');
    return fetch(world.app.interactions_endpoint_url, {
      method: 'POST', body, headers: {
        'content-type': 'application/json', 'x-signature-timestamp': timestamp,
        'x-signature-ed25519': tamper ? signature.replace(/^../, (s) => (s === '00' ? '01' : '00')) : signature,
      },
    });
  }

  const refuse = (what) => {
    world.refused.push(what);
    return [403, { code: 50013, message: 'Missing Permissions' }];
  };

  async function answer(method, path, body, token) {
    if (path.startsWith('/repos/')) return [200, world.releases];
    if (token !== 'Bot good' && !path.startsWith('/webhooks/')) return [401, { message: '401: Unauthorized' }];
    if (world.slowDown > 0) {
      world.slowDown--;
      return [429, { retry_after: 0.01 }];
    }
    const p = path.split('/').filter(Boolean);
    if (path === '/applications/@me') {
      if (method === 'PATCH') {
        const before = world.app.interactions_endpoint_url;
        world.app.interactions_endpoint_url = body.interactions_endpoint_url;
        const pong = await deliver({ type: 1 });
        const bad = await deliver({ type: 1 }, true);
        if (pong.status !== 200 || (await pong.json()).type !== 1 || bad.status !== 401) {
          world.app.interactions_endpoint_url = before;
          return [400, { message: 'The interactions endpoint could not be verified' }];
        }
      }
      return [200, world.app];
    }
    if (p[0] === 'applications') {
      world.commands = body;
      return [200, body];
    }
    if (p[0] === 'webhooks') {
      world.replies.push(body);
      return [200, {}];
    }
    if (path === '/users/@me/guilds') return [200, [{ id: GUILD }]];
    if (p[0] === 'guilds') {
      if (p.length === 2) {
        if (method === 'PATCH') Object.assign(world.guild, body);
        return [200, { ...world.guild, roles: world.roles }];
      }
      if (p[2] === 'roles') {
        if (BigInt(body.permissions) & ~allowed && method === 'POST') return refuse(`role ${body.name}`);
        if (method === 'POST') {
          world.roles.push({ ...body, id: id() });
          return [200, world.roles.at(-1)];
        }
        const found = world.roles.find((r) => r.id === p[3]);
        if ((BigInt(body.permissions) ^ BigInt(found.permissions)) & ~allowed) return refuse(`change ${found.name}`);
        found.permissions = body.permissions;
        return [200, found];
      }
      if (p[2] === 'channels') {
        if (method === 'GET') return [200, world.channels];
        for (const o of body.permission_overwrites) {
          if ((BigInt(o.allow) | BigInt(o.deny)) & ~allowed) return refuse(`channel ${body.name}`);
        }
        world.channels.push({ ...body, id: id() });
        return [201, world.channels.at(-1)];
      }
      if (p[2] === 'members') {
        if (p[4] === 'roles') {
          world.members[p[3]] = world.members[p[3]].filter((r) => r !== p[5]);
          if (method === 'PUT') world.members[p[3]].push(p[5]);
          return [204];
        }
        return [200, { roles: world.members[p[3]] }];
      }
      if (p[2] === 'threads') return [200, { threads: world.threads.filter((t) => !t.archived) }];
      if (p[2] === 'auto-moderation') {
        if (method === 'POST') world.rules.push({ ...body, id: id() });
        return [200, method === 'POST' ? world.rules.at(-1) : world.rules];
      }
    }
    if (p[0] === 'channels') {
      if (p[2] === 'messages') {
        if (method === 'GET') return [200, world.messages.filter((m) => m.channel_id === p[1])];
        if (method === 'PATCH') {
          Object.assign(world.messages.find((m) => m.id === p[3]), body);
          return [200, {}];
        }
        world.messages.push({ embeds: [], ...body, id: id(), channel_id: p[1], author: { id: BOT } });
        return [200, world.messages.at(-1)];
      }
      if (p[2] === 'threads') {
        world.threads.push({ ...body, id: id(), parent_id: p[1], members: [] });
        return [201, world.threads.at(-1)];
      }
      const thread = world.threads.find((t) => t.id === p[1]);
      if (p[2] === 'thread-members') thread.members.push(p[3]);
      else Object.assign(thread, body);
      return p[2] ? [204] : [200, thread];
    }
    throw new Error(`The fake Discord does not know ${method} ${path}`);
  }

  const server = createServer(async (request, response) => {
    const chunks = [];
    for await (const chunk of request) chunks.push(chunk);
    const raw = Buffer.concat(chunks).toString();
    const path = request.url.split('?')[0];
    world.requests.push(`${request.method} ${path}`);
    let status;
    let data;
    try {
      [status, data] = await answer(request.method, path, raw ? JSON.parse(raw) : undefined, request.headers.authorization);
    } catch (error) {
      world.refused.push(error.message);
      [status, data] = [400, { message: error.message }];
    }
    response.writeHead(status, { 'content-type': 'application/json' });
    response.end(status === 204 ? undefined : JSON.stringify(data));
  });
  await new Promise((resolve) => server.listen(port, '127.0.0.1', resolve));

  const interact = (type, who, channelId, data) => deliver({
    type, data, id: id(), token: 'tok', application_id: BOT, guild_id: GUILD, channel: { id: channelId },
    member: { user: { id: who, username: who === OWNER ? 'owner' : 'player' }, roles: world.members[who], permissions: who === OWNER ? '8' : '0' },
  }).then((r) => r.json());
  return {
    world, deliver, url: `http://127.0.0.1:${server.address().port}`,
    command: (name, who) => interact(2, who, '1', { name }),
    press: (customId, who, channelId) => interact(3, who, channelId, { custom_id: customId }),
    release: (n, daysAgo = 0) => ({
      id: n, name: `Arete ${n}`, tag_name: `v${n}`, body: 'Notes', html_url: `https://github.com/x/v${n}`, assets: [],
      published_at: new Date(Date.now() - daysAgo * DAY).toISOString(),
    }),
    close: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}
