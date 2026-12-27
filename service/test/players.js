import { generateKeyPairSync, randomUUID, sign } from "node:crypto";
import { ownership } from "../src/message.js";

const DER = { publicKeyEncoding: { type: "spki", format: "der" } };

/** Stands in for Mojang: it signs which key belongs to which player. */
export function mojang() {
  const own = generateKeyPairSync("rsa", { modulusLength: 4096, ...DER });
  return {
    publicKey: own.publicKey.toString("base64"),
    player(id = randomUUID(), keyExpires = Date.now() + 3600_000) {
      const pair = generateKeyPairSync("rsa", { modulusLength: 2048, ...DER });
      const keySignature = sign("sha1", ownership(id, keyExpires, pair.publicKey), own.privateKey).toString("base64");
      return {
        id,
        message(changes = {}) {
          const text = JSON.stringify({
            service: "arete-players", player: id, time: Date.now(), here: true, ask: [],
            key: pair.publicKey.toString("base64"), keyExpires, keySignature, ...changes,
          });
          return this.sign(text);
        },
        /** What the game sends to open its connection for friends and parties. */
        login(nonce, changes = {}) {
          return this.sign(JSON.stringify({
            service: "arete-social", player: id, nonce,
            key: pair.publicKey.toString("base64"), keyExpires, keySignature, ...changes,
          }));
        },
        sign(text) {
          return { text, signature: sign("sha256", Buffer.from(text), pair.privateKey).toString("base64") };
        },
      };
    },
  };
}
