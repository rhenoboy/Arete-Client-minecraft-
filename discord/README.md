# Arete Discord bot

The bot of the Arete Client Discord server. It runs on [Cloudflare Workers](https://developers.cloudflare.com/workers/),
within the free plan, so no computer has to stay on. It uses no libraries.

| What | How |
|---|---|
| Build the server | An empty server is built within 10 minutes after the bot is added: roles, channels, messages, pings and AutoMod from [`src/layout.js`](src/layout.js). The owner can type `/setup` to add what is missing later. Nothing is ever deleted |
| Welcome | Discord's own welcome messages, in `#general` |
| Pings | Buttons in `#pings` turn the release and news pings on and off |
| Support | A button in `#help` opens a private ticket with the team |
| Admin panel | Buttons in `#admin-panel`, only for the team: post news, mute members, slow mode, clean up, open tickets, numbers, and a lock for emergencies. Adding someone to the team needs an administrator. Changes are written in `#bot-log` |
| New versions | Looks at the GitHub releases every 5 minutes and posts new ones in `#releases` |
| `/download` | The newest public version |

Discord calls the bot when something happens, so the bot shows as offline in the member list. That is normal.

## Put it online

1. In Cloudflare: **Workers & Pages > Create > Import a repository**. Choose this repository and set the root directory to `discord`.
   After that, every change on `main` goes online by itself.
2. In the Worker: **Settings > Variables and Secrets**. Add a secret `DISCORD_TOKEN` with the token from the
   [Discord developer site](https://discord.com/developers/applications). Never put it in a file or on GitHub.
3. Open the address of the Worker once. That connects it to Discord and shows the link to add the bot to a server.

The bot asks for exactly the permissions in `P` in `src/layout.js`, not for Administrator. It only builds servers of its owner.

## Change it

- Names, colors and texts are in [`src/layout.js`](src/layout.js). Give `LOOK` a new number after a change: the bot then updates
  the server by itself. It renames its own channels and edits its own messages, and leaves everything else alone.
- `python3 art/make.py` draws the moving banners and the icons again (needs `pillow`, `cairosvg` and `ffmpeg`). The icons are from [Lucide](https://lucide.dev)
  (ISC, see `art/icons/LICENSE`), the pictures are our own Minecraft screenshots.
- `npm test` runs the bot against a small stand-in for Discord.
- `npm run check` builds it the way Cloudflare does, without putting it online.
