// Gets the public keys that Mojang signs players' keys with. `node keys.js` writes them down,
// `node keys.js --check` fails when Mojang has other ones by now.
import { readFile, writeFile } from "node:fs/promises";

const FILE = new URL("src/mojang-keys.json", import.meta.url);
const answer = await fetch("https://api.minecraftservices.com/publickeys");
if (!answer.ok) {
  throw new Error(`Mojang answered ${answer.status}`);
}
const keys = (await answer.json()).playerCertificateKeys.map((key) => key.publicKey);
if (keys.length === 0) {
  throw new Error("Mojang gave no keys");
}
if (!process.argv.includes("--check")) {
  await writeFile(FILE, `${JSON.stringify(keys, null, 2)}\n`);
} else if (JSON.stringify(keys) !== JSON.stringify(JSON.parse(await readFile(FILE, "utf8")))) {
  throw new Error("Mojang has other keys now. Run `node keys.js` and publish the service again");
}
console.log(`${keys.length} keys`);
