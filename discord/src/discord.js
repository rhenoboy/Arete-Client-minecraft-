// A small client for Discord's web API that knows what one Worker run may cost.
export class OutOfTime extends Error {}

export class Discord {
  // The free plan allows 50 requests in one run, and 30 seconds after an answer to Discord.
  constructor(env, { requests = 46, seconds = 25 } = {}) {
    this.base = env.DISCORD_API ?? 'https://discord.com/api/v10';
    this.token = env.DISCORD_TOKEN?.trim();
    this.requests = requests;
    this.deadline = Date.now() + seconds * 1000;
  }

  /** Counts something that costs a request. */
  spend() {
    if (this.requests-- <= 0 || Date.now() > this.deadline) throw new OutOfTime('This run is full');
  }

  async call(method, path, body, reason) {
    const isForm = body instanceof FormData;
    for (;;) {
      this.spend();
      const response = await fetch(this.base + path, {
        method,
        headers: {
          authorization: `Bot ${this.token}`,
          'user-agent': 'DiscordBot (https://github.com/rhenoboy/Arete-Client-minecraft-, 2.0.0)',
          ...(body === undefined || isForm ? {} : { 'content-type': 'application/json' }),
          ...(reason ? { 'x-audit-log-reason': reason } : {}),
        },
        body: body === undefined || isForm ? body : JSON.stringify(body),
      });
      if (response.status === 429) {
        const wait = Number((await response.json().catch(() => ({}))).retry_after ?? 5) * 1000 + 100;
        if (Date.now() + wait > this.deadline) throw new OutOfTime('Discord asked to slow down');
        await new Promise((resolve) => setTimeout(resolve, wait));
        continue;
      }
      if (response.status === 204) return null;
      const text = await response.text();
      if (!response.ok) {
        let message = text.slice(0, 200);
        try {
          const answer = JSON.parse(text);
          message = answer.message ?? message;
          if (answer.errors) message += ` ${JSON.stringify(answer.errors).slice(0, 500)}`;
        } catch { /* not JSON */ }
        throw Object.assign(new Error(`${message} (${method} ${path.replace(/\/webhooks\/.*/, '/webhooks')}: ${response.status})`), { status: response.status });
      }
      return text ? JSON.parse(text) : null;
    }
  }

  get(path) { return this.call('GET', path); }
  post(path, body, reason) { return this.call('POST', path, body, reason); }
  patch(path, body, reason) { return this.call('PATCH', path, body, reason); }
  put(path, body, reason) { return this.call('PUT', path, body, reason); }

  // Only what is named in `pings` can be pinged by a message.
  send(channelId, message, pings = {}, files = []) {
    const body = { ...message, allowed_mentions: { parse: [], ...pings } };
    if (!files.length) return this.post(`/channels/${channelId}/messages`, body);
    const form = new FormData();
    form.append('payload_json', JSON.stringify({ ...body, attachments: files.map(({ name }, id) => ({ id, filename: name })) }));
    files.forEach(({ name, bytes, type = 'application/octet-stream' }, i) => form.append(`files[${i}]`, new Blob([bytes], { type }), name));
    return this.post(`/channels/${channelId}/messages`, form);
  }

  /** Sends someone a DM. False when they don't want one. */
  async dm(userId, message) {
    try {
      const channel = await this.post('/users/@me/channels', { recipient_id: userId });
      await this.send(channel.id, message);
      return true;
    } catch (error) {
      if (error.status !== 403) throw error;
      return false;
    }
  }

  // A file that someone posted, or null. Without the token: this is not the API.
  async download(url) {
    this.spend();
    try {
      const response = await fetch(url);
      return response.ok ? new Uint8Array(await response.arrayBuffer()) : null;
    } catch {
      return null;
    }
  }
}

export const ownerOf = (app) => app.team?.owner_user_id ?? app.owner.id;

// Discord only shows a bot what people write, who is online, and who gets a role, when the bot says that it needs that.
// Two bits each: the first is for big bots, the second for small ones.
const CONTENT = [1 << 18, 1 << 19];
const PRESENCE = [1 << 12, 1 << 13];
const MEMBERS = [1 << 14, 1 << 15];
export async function allowIntents(discord, app) {
  const flags = app.flags ?? 0;
  const wanted = [CONTENT, PRESENCE, MEMBERS].filter((pair) => !pair.some((bit) => flags & bit)).reduce((all, [, small]) => all | small, 0);
  if (wanted) Object.assign(app, await discord.patch('/applications/@me', { flags: flags | wanted }));
}

const fromHex = (hex) => Uint8Array.from(hex.match(/../g) ?? [], (pair) => parseInt(pair, 16));

export async function isFromDiscord(request, body, publicKey) {
  const signature = request.headers.get('x-signature-ed25519') ?? '';
  const timestamp = request.headers.get('x-signature-timestamp') ?? '';
  if (!/^[0-9a-f]{128}$/i.test(signature) || !timestamp) return false;
  const key = await crypto.subtle.importKey('raw', fromHex(publicKey), { name: 'Ed25519' }, false, ['verify']);
  return crypto.subtle.verify('Ed25519', key, fromHex(signature), new TextEncoder().encode(timestamp + body));
}
