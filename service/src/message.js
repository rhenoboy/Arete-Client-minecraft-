// Checks that a message really comes from the player it names, without asking Mojang.
//
// Mojang refuses its sign-in check to everything that runs on Cloudflare. But Minecraft holds a key for each
// player, for signed chat, together with Mojang's signature that the key belongs to that player. So the game
// signs its message with that key, and Mojang's public keys are all that is needed here.

const MAX_CLOCK_DIFFERENCE = 10 * 60 * 1000;
const MAX_ASKED = 250;
const PLAYER = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

/** A message that is refused, with the HTTP status that says why. */
export class Refused extends Error {
  constructor(status, reason) {
    super(reason);
    this.status = status;
  }
}

/**
 * Reads the message `text`, signed with `signature` (base64).
 * Gives `{ player, here, ask }`, or throws `Refused`.
 */
export async function read(text, signature, mojangKeys, now = Date.now()) {
  let message;
  try {
    message = JSON.parse(text);
  } catch {
    throw new Refused(400, "not JSON");
  }
  const { service, player, time, here, ask } = message ?? {};
  if (
    service !== "arete-players" ||
    typeof here !== "boolean" ||
    !Number.isSafeInteger(time) ||
    !Array.isArray(ask) || ask.length > MAX_ASKED || !ask.every(isPlayer)
  ) {
    throw new Refused(400, "wrong message");
  }
  if (Math.abs(now - time) > MAX_CLOCK_DIFFERENCE) {
    throw new Refused(409, "wrong time");
  }
  await prove(message, text, signature, mojangKeys, now);
  return { player, here, ask };
}

export function isPlayer(id) {
  return typeof id === "string" && PLAYER.test(id);
}

/** Throws `Refused` unless `text`, which is `message` as it was sent, was signed by the player that it names. */
export async function prove(message, text, signature, mojangKeys, now = Date.now()) {
  const { player, key, keyExpires, keySignature } = message;
  if (!isPlayer(player) || !Number.isSafeInteger(keyExpires) || keyExpires < 0) {
    throw new Refused(400, "wrong message");
  }
  if (keyExpires < now) {
    throw new Refused(403, "old key");
  }

  const keyBytes = fromBase64(key);
  const byMojang = fromBase64(keySignature);
  const owned = ownership(player, keyExpires, keyBytes);
  let real = false;
  for (const mojangKey of mojangKeys) {
    real ||= await verify(fromBase64(mojangKey), "SHA-1", byMojang, owned);
  }
  if (!real || !(await verify(keyBytes, "SHA-256", fromBase64(signature), new TextEncoder().encode(text)))) {
    throw new Refused(403, "wrong signature");
  }
}

/** What Mojang signs: the player's id, when the key expires, and the key. */
export function ownership(player, keyExpires, keyBytes) {
  const bytes = new Uint8Array(24 + keyBytes.length);
  const view = new DataView(bytes.buffer);
  const id = player.replaceAll("-", "");
  view.setBigUint64(0, BigInt(`0x${id.slice(0, 16)}`));
  view.setBigUint64(8, BigInt(`0x${id.slice(16)}`));
  view.setBigUint64(16, BigInt(keyExpires));
  bytes.set(keyBytes, 24);
  return bytes;
}

async function verify(keyBytes, hash, signature, bytes) {
  const kind = { name: "RSASSA-PKCS1-v1_5", hash };
  let key;
  try {
    key = await crypto.subtle.importKey("spki", keyBytes, kind, false, ["verify"]);
  } catch {
    throw new Refused(400, "wrong key");
  }
  return crypto.subtle.verify(kind, key, signature, bytes);
}

function fromBase64(text) {
  try {
    if (typeof text !== "string") {
      throw new TypeError();
    }
    return Uint8Array.from(atob(text), (letter) => letter.charCodeAt(0));
  } catch {
    throw new Refused(400, "not base64");
  }
}
