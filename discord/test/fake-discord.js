// A small stand-in for Discord's web API: just enough for these tests. Like the real one, it
// signs what it sends, checks the bot's address, and refuses to let the bot hand out
// permissions that it does not have.
import { createHash, generateKeyPairSync, sign } from 'node:crypto';
import { createServer } from 'node:http';

export const OWNER = '1000';
export const PLAYER = '1001';
export const BOT = '1586756993584996414';
export const GUILD = '2000';
export const HELPER = '1002';
const BOT_ROLE = '2001';
const DAY = 86_400_000;

export async function fakeDiscord({ botPermissions, port = 0 }) {
  let nextId = 5000n;
  const id = () => String(nextId++);
  const bornNow = () => String((BigInt(Date.now() - 1420070400000) << 22n) + BigInt(id()));
  const allowed = BigInt(botPermissions);
  const { publicKey, privateKey } = generateKeyPairSync('ed25519');
  let position = 0;
  const role = (rid, name, permissions, extra = {}) => ({ id: rid, name, position: position++, permissions: String(permissions), ...extra });
  const world = {
    app: {
      id: BOT, name: 'Arete Client', owner: { id: OWNER }, team: null, interactions_endpoint_url: null, flags: 1 << 23,
      verify_key: publicKey.export({ format: 'der', type: 'spki' }).subarray(-32).toString('hex'),
    },
    joined: {},
    guild: { id: GUILD, name: 'Arete test', owner_id: OWNER, features: ['BANNER', 'ENHANCED_ROLE_COLORS'], banner: null, system_channel_id: null, system_channel_flags: 1 },
    roles: [role(GUILD, '@everyone', (1n << 17n) | (1n << 20n) | (1n << 10n) | (1n << 11n)), { ...role(BOT_ROLE, 'Arete Client', allowed), managed: true }],
    channels: [], messages: [], rules: [], threads: [], replies: [], commands: [], requests: [], refused: [], releases: [], emojis: [], events: [],
    members: { [OWNER]: [], [PLAYER]: [], [HELPER]: [], [BOT]: [BOT_ROLE] },
    timeouts: {}, incidents: {}, files: {}, uploads: [], closedDms: new Set(), slowDown: 0,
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

  // The rules for messages in the new layout. Returns what is wrong with one.
  function wrongWith(message, editing) {
    if (!(message?.flags & 32768)) return null;
    if (editing && (message.content !== null || !Array.isArray(message.embeds))) return 'editing wants content: null and embeds: []';
    if (message.content || message.embeds?.length) return 'content and embeds do not go with the new layout';
    let parts = 0;
    let letters = 0;
    let wrong = null;
    const look = (c) => {
      parts++;
      letters += c.content?.length ?? 0;
      if (c.type === 10 && !c.content) wrong = 'empty text';
      if (c.type === 9 && !c.accessory) wrong = 'a section needs something beside it';
      if (c.type === 13 && !message.attachments?.some((a) => c.file.url === `attachment://${a.filename}`)) wrong = 'unknown file';
      if (c.emoji && !world.emojis.some((e) => e.id === c.emoji.id)) wrong = 'unknown emoji';
      for (const child of [...(c.components ?? []), ...(c.accessory ? [c.accessory] : [])]) look(child);
    };
    message.components.forEach(look);
    if (parts > 40 || letters > 4000) wrong = `${parts} parts, ${letters} letters`;
    return wrong;
  }

  async function answer(method, path, body, token, query) {
    // A code for access works with the proof it was asked with
    if (path === '/oauth2/token') {
      const { token: access, proof } = world.codes?.[body.code] ?? {};
      return access && createHash('sha256').update(body.code_verifier).digest('base64url') === proof ? [200, { access_token: access }] : [400, { error: 'invalid_grant' }];
    }
    if (path === '/oauth2/token/revoke') {
      world.givenBack = [...(world.givenBack ?? []), body.token];
      return [200, {}];
    }
    // Whose access this is, and which application got it
    if (path === '/oauth2/@me') {
      const [who, application = '1588235357701542061'] = world.access?.[token.replace('Bearer ', '')] ?? [];
      return who ? [200, { application: { id: application }, user: { id: who }, scopes: ['identify'] }] : [401, { message: '401: Unauthorized' }];
    }
    if (path.startsWith('/files/')) return world.files[path] ? [200, world.files[path]] : [404, {}];
    if (path.startsWith('/repos/')) return world.feed ? [403, { message: 'API rate limit exceeded' }] : [200, world.releases];
    if (path.endsWith('/releases.atom')) return [200, world.feed];
    if (token !== 'Bot good' && !path.startsWith('/webhooks/')) return [401, { message: '401: Unauthorized' }];
    if (world.slowDown > 0) {
      world.slowDown--;
      return [429, { retry_after: 0.01 }];
    }
    const p = path.split('/').filter(Boolean);
    if (path === '/applications/@me') {
      if (method === 'PATCH' && 'description' in body) {
        if (body.description.length > 400) return refuse('about me');
        world.app.description = body.description;
      }
      if (method === 'PATCH' && 'flags' in body) world.app.flags = body.flags;
      if (method === 'PATCH' && body.integration_types_config) world.app.integration_types_config = body.integration_types_config;
      if (method === 'PATCH' && body.interactions_endpoint_url) {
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
    if (p[2] === 'emojis') {
      if (method === 'GET') return [200, { items: world.emojis }];
      if (!/^\w{2,32}$/.test(body.name) || !body.image.startsWith('data:image/png;base64,iVBOR')) return refuse(`emoji ${body.name}`);
      world.emojis.push({ id: id(), name: body.name });
      return [201, world.emojis.at(-1)];
    }
    if (p[0] === 'applications') {
      if (body.some((c) => c.integration_types.some((type) => !(world.app.integration_types_config ?? { 0: {} })[type]))) return refuse('a command for a place where the app can not be');
      world.commands = body;
      return [200, body];
    }
    if (p[0] === 'webhooks') {
      const wrong = wrongWith(body);
      if (wrong) return refuse(wrong);
      world.replies.push(body);
      return [200, {}];
    }
    if (path === '/users/@me/channels') return [200, { id: `dm-${body.recipient_id}` }];
    if (p[1]?.startsWith('dm-') && world.closedDms.has(p[1].slice(3))) return [403, { code: 50007, message: 'Cannot send messages to this user' }];
    if (path === '/users/@me') {
      if (!body.banner.startsWith('data:image/gif;base64,R0lGOD')) return refuse('profile banner');
      world.profile = body;
      return [200, {}];
    }
    if (path === '/users/@me/guilds') return [200, [{ id: GUILD }]];
    if (p[0] === 'guilds') {
      if (p.length === 2) {
        if (method === 'PATCH') Object.assign(world.guild, body);
        return [200, { ...world.guild, incidents_data: world.incidents, approximate_member_count: 12, approximate_presence_count: 5, roles: world.roles }];
      }
      if (p[2] === 'scheduled-events') {
        if (method === 'GET') return [200, world.events];
        if (!world.mayMakeEvents) return [403, { code: 50013, message: 'Missing Permissions' }];
        if (method === 'PATCH') {
          const event = world.events.find((e) => e.id === p[3]);
          if (body.scheduled_start_time && (event.status !== 1 || Date.parse(body.scheduled_start_time) <= Date.now())) return refuse('start of an event');
          if (body.status && ![[1, 2], [2, 3], [1, 4]].some(([from, to]) => event.status === from && body.status === to)) return refuse('status of an event');
          const next = { ...event, ...body };
          if (Date.parse(next.scheduled_end_time) <= Date.parse(next.scheduled_start_time)) return refuse('end of an event');
          return [200, Object.assign(event, body)];
        }
        if (Date.parse(body.scheduled_start_time) <= Date.now() || body.scheduled_end_time <= body.scheduled_start_time) return refuse('event time');
        if (body.name.length > 100 || body.entity_metadata.location.length > 100 || !body.image.startsWith('data:image/jpeg;base64,/9j/')) return refuse('event');
        world.events.push({ ...body, id: id(), status: 1, creator_id: BOT });
        return [200, world.events.at(-1)];
      }
      if (p[2] === 'roles') {
        if (method === 'GET') return [200, world.roles];
        if (body?.icon && !body.icon.startsWith?.('data:image/png;base64,iVBOR')) return refuse('role icon');
        if (method === 'POST' && BigInt(body.permissions ?? 0) & ~allowed) return refuse(`role ${body.name}`);
        if (method === 'POST') {
          // New roles come at the bottom, and all others move up
          for (const one of world.roles.slice(1)) one.position += 1;
          world.roles.push({ ...body, id: bornNow(), position: 1 });
          return [200, world.roles.at(-1)];
        }
        if (!p[3]) {
          for (const { id: rid, position } of body) {
            const moved = world.roles.find((r) => r.id === rid);
            if (moved.position >= world.roles.find((r) => r.id === BOT_ROLE).position) return refuse(`move ${moved.name}`);
            moved.position = position;
          }
          return [200, world.roles];
        }
        const found = world.roles.find((r) => r.id === p[3]);
        if (method === 'DELETE') {
          world.roles = world.roles.filter((r) => r !== found);
          return [204];
        }
        if (body.icon && !world.guild.features.includes('ROLE_ICONS')) return refuse('role icon');
        if (body.colors || body.icon) return [200, Object.assign(found, body)];
        if ((BigInt(body.permissions ?? found.permissions) ^ BigInt(found.permissions)) & ~allowed) return refuse(`change ${found.name}`);
        Object.assign(found, body);
        return [200, found];
      }
      if (p[2] === 'channels') {
        if (method === 'GET') return [200, world.channels];
        if (method === 'PATCH') {
          for (const { id: cid, position } of body) world.channels.find((c) => c.id === cid).position = position;
          return [204];
        }
        for (const o of body.permission_overwrites) {
          if ((BigInt(o.allow) | BigInt(o.deny)) & ~(allowed | BigInt(world.roles[0].permissions))) return refuse(`channel ${body.name}`);
        }
        world.channels.push({ ...body, id: bornNow() });
        return [201, world.channels.at(-1)];
      }
      if (p[2] === 'bans') {
        if (!world.mayBan) return refuse('ban');
        world.bans = [...(world.bans ?? []), p[3]];
        delete world.members[p[3]];
        return [204];
      }
      if (p[2] === 'members' && p[3] === 'search') {
        return [200, Object.entries(world.members).map(([mid, roles]) => ({ user: { id: mid, username: `user-${mid}` }, roles, joined_at: '2026-01-01T00:00:00Z' })).filter((m) => m.user.username.startsWith(query.get('query')))];
      }
      if (p[2] === 'members' && p[3] && !world.members[p[3]]) return [404, { message: 'Unknown Member' }];
      if (p[2] === 'members') {
        if (!p[3]) return [200, Object.entries(world.members).map(([mid, roles]) => ({ user: { id: mid, username: `user-${mid}`, bot: mid === BOT, primary_guild: world.tags?.[mid] ?? null }, roles, joined_at: world.joined[mid] ?? '2026-01-01T00:00:00Z' }))];
        if (p[4] === 'roles') {
          world.members[p[3]] = world.members[p[3]].filter((r) => r !== p[5]);
          if (method === 'PUT') world.members[p[3]].push(p[5]);
          return [204];
        }
        if (method === 'PATCH') {
          if (p[3] === OWNER) return refuse('timeout of the owner');
          world.timeouts[p[3]] = body.communication_disabled_until;
        }
        return [200, {
          user: { id: p[3], username: 'player', avatar: null, public_flags: (1 << 6) | (1 << 22), bot: p[3] === BOT }, roles: world.members[p[3]], joined_at: '2026-01-01T00:00:00Z', premium_since: '2026-02-01T00:00:00Z',
          communication_disabled_until: world.timeouts[p[3]] ?? null,
        }];
      }
      if (['welcome-screen', 'member-verification'].includes(p[2])) {
        if (!world.guild.features.includes('COMMUNITY')) return refuse(p[2]);
        world[p[2]] = body;
        return [200, body];
      }
      if (p[2] === 'incident-actions') return [200, Object.assign(world.incidents, body)];
      if (p[2] === 'messages') return [200, { total_results: 321, messages: [] }];
      if (p[2] === 'threads') return [200, { threads: world.threads.filter((t) => !t.archived) }];
      if (p[2] === 'auto-moderation') {
        // Only these two kinds can silence someone
        if (body?.actions.some((a) => a.type === 3) && ![1, 5].includes(body.trigger_type ?? world.rules.find((r) => r.id === p[4]).trigger_type)) return refuse('timeout rule');
        if (method === 'PATCH') return [200, Object.assign(world.rules.find((r) => r.id === p[4]), body)];
        if (method === 'POST') world.rules.push({ ...body, id: id() });
        return [200, method === 'POST' ? world.rules.at(-1) : world.rules];
      }
    }
    if (p[0] === 'channels') {
      if (p[2] === 'messages' && p[4] === 'threads') {
        world.threads.push({ ...body, id: p[3], parent_id: p[1], members: [] });
        return [201, world.threads.at(-1)];
      }
      if (p[2] === 'typing') return [204];
      if (p[4] === 'reactions') {
        world.reactions = [...(world.reactions ?? []), decodeURIComponent(p[5])];
        return [204];
      }
      if (p[2] === 'messages') {
        // Newest first, like the real one, and empty without the right to read them
        if (method === 'GET' && p[3]) return [200, world.messages.find((m) => m.id === p[3])];
        if (method === 'GET') {
          const may = world.app.flags & (1 << 19);
          const all = world.messages.filter((m) => m.channel_id === p[1]).reverse();
          const from = query.get('before') ? all.findIndex((m) => m.id === query.get('before')) + 1 : 0;
          return [200, all.slice(from, from + Number(query.get('limit') ?? 50))
            .map((m) => (may || m.author.id === BOT ? m : { ...m, content: '', attachments: [], embeds: [] }))];
        }
        if (p[3] === 'bulk-delete') {
          const old = body.messages.some((m) => Date.now() - Number((BigInt(m) >> 22n) + 1420070400000n) > 14 * DAY);
          if (old || body.messages.length < 2 || body.messages.length > 100) return [400, { message: 'bulk delete refused' }];
          world.messages = world.messages.filter((m) => !body.messages.includes(m.id));
          return [204];
        }
        if (method === 'DELETE') {
          world.messages = world.messages.filter((m) => m.id !== p[3]);
          return [204];
        }
        const wrong = wrongWith(body, method === 'PATCH');
        if (method !== 'GET' && wrong) {
          world.refused.push(wrong);
          return [400, { message: wrong }];
        }
        if (method === 'PATCH') {
          Object.assign(world.messages.find((m) => m.id === p[3]), body);
          return [200, {}];
        }
        world.messages.push({ embeds: [], mentions: (body.allowed_mentions?.users ?? []).map((one) => ({ id: one, username: 'player', global_name: 'Steve' })), ...body, id: id(), channel_id: p[1], author: { id: BOT }, timestamp: new Date().toISOString() });
        return [200, world.messages.at(-1)];
      }
      if (p[2] === 'threads') {
        world.threads.push({ ...body, id: id(), parent_id: p[1], members: [] });
        return [201, world.threads.at(-1)];
      }
      const channel = world.channels.find((c) => c.id === p[1]);
      if (channel && method === 'DELETE') {
        world.channels = world.channels.filter((c) => c !== channel);
        return [200, channel];
      }
      if (p[2] === 'permissions') {
        if ((BigInt(body.allow) | BigInt(body.deny)) & ~allowed) return refuse(`permissions of ${channel.name}`);
        channel.permission_overwrites = [...channel.permission_overwrites.filter((o) => o.id !== p[3]), { ...body, id: p[3] }];
        return [204];
      }
      if (channel) return [200, Object.assign(channel, body)];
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
    const type = request.headers['content-type'] ?? '';
    let body;
    if (type.startsWith('multipart/')) {
      const form = await new Response(Buffer.concat(chunks), { headers: { 'content-type': type } }).formData();
      body = JSON.parse(form.get('payload_json'));
      for (const file of [...form.values()].slice(1)) world.uploads.push({ to: request.url.split('/')[2], name: file.name, bytes: Buffer.from(await file.arrayBuffer()) });
    } else if (type.startsWith('application/x-www-form-urlencoded')) body = Object.fromEntries(new URLSearchParams(Buffer.concat(chunks).toString()));
    else if (chunks.length) body = JSON.parse(Buffer.concat(chunks).toString());
    const query = new URL(request.url, 'http://x').searchParams;
    const path = request.url.split('?')[0];
    world.requests.push(`${request.method} ${path}`);
    let status;
    let data;
    try {
      [status, data] = await answer(request.method, path, body, request.headers.authorization, query);
    } catch (error) {
      world.refused.push(error.message);
      [status, data] = [400, { message: error.message }];
    }
    response.writeHead(status, { 'content-type': 'application/json' });
    response.end(status === 204 ? undefined : typeof data === 'string' || Buffer.isBuffer(data) ? data : JSON.stringify(data));
  });
  await new Promise((resolve) => server.listen(port, '127.0.0.1', resolve));

  // The team has ManageMessages, ManageThreads and ModerateMembers
  const powerOf = (who) => {
    if (who === OWNER) return '8';
    const team = world.roles.find((r) => r.name === 'Team');
    return world.members[who].includes(team?.id) ? team.permissions : '0';
  };
  const interact = (type, who, channelId, data, message) => deliver(channelId === 'dm' ? {
    type, data, message, id: id(), token: 'tok', application_id: BOT, channel: { id: `dm-${who}` }, user: { id: who, username: 'player' },
  } : {
    type, data, message, id: id(), token: 'tok', application_id: BOT, guild_id: GUILD, channel: { id: channelId, name: world.channels.find((c) => c.id === channelId)?.name },
    member: { user: { id: who, username: who === OWNER ? 'owner' : 'player' }, roles: world.members[who], permissions: powerOf(who) },
  }).then((r) => r.json());
  return {
    world, deliver, id, url: `http://127.0.0.1:${server.address().port}`,
    command: (name, who) => interact(2, who, '1', { name }),
    press: (customId, who, channelId, { values, message } = {}) => interact(3, who, channelId, { custom_id: customId, values }, message),
    submit: (customId, who, fields, channelId = '1', files = {}) => interact(5, who, channelId, {
      custom_id: customId, resolved: { attachments: files },
      components: Object.entries(fields).map(([name, value], i) => ({ type: 18, id: 2 * i + 1, component: { ...(Array.isArray(value) ? { type: name === 'files' ? 19 : 3, values: value } : { type: 4, value }), id: 2 * i + 2, custom_id: name } })),
    }),
    release: (n, daysAgo = 0) => ({
      id: n, name: `Arete ${n}`, tag_name: `v${n}`, body: 'Notes', html_url: `https://github.com/x/releases/tag/v${n}`, assets: [],
      published_at: new Date(Date.now() - daysAgo * DAY).toISOString(),
    }),
    close: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}
