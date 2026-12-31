# Arete Discord bot

The bot of the Arete Client Discord server. It runs on [Cloudflare Workers](https://developers.cloudflare.com/workers/),
within the free plan, so no computer has to stay on. It uses no libraries.

| What | How |
|---|---|
| Build the server | An empty server is built within a few minutes after the bot is added: roles, channels, messages, pings and AutoMod from [`src/layout.js`](src/layout.js). The owner can type `/setup` to add what is missing later. Nothing is ever deleted |
| Welcome | Everyone who joins gets a card in `#new-members` ([`src/hello.js`](src/hello.js)) with a Minecraft picture, their own face and a button to wave. Not in a raid, and not again for who comes back within 30 days. Discord's own welcome messages are off |
| Apps | Every app has a category with a channel about it and a chat, from `APPS` in `src/layout.js`. What comes next is posted once in `#announcements` |
| Pings | Buttons in `#pings` turn the release and news pings on and off |
| Bug reports and ideas | Buttons in `#bug-reports` and `#ideas` open a form. Everything that is sent in gets its own thread, and the team sets how far it is. Everyone has one vote for an idea |
| AI helper | Answers questions in `#ask-arete`, only from `src/knowledge.js`, on Cloudflare's free models. Something new in Arete has to be written there too |
| Shakespeare | A role for good ideas. Wear the tag of the server for a day, apply with the button in `#ideas`, the AI gives an opinion and the team decides |
| Sneak peeks | Posts what is in the folder `peek/` of one commit in `#sneak-peeks`: `post.json` with a title, words and pictures. Such a commit does not go to main |
| Profile | The bot has its own role with a color (and the logo, when the server may have role icons), a moving banner and a text about Arete. All from `src/layout.js` |
| Support | Buttons in `#help` open a form, and then a private channel with the team. There are quick answers too. Closing it deletes the channel and sends the conversation as a PDF to the person and to `#ticket-logs` |
| Admin panel | Buttons in `#admin-panel`, only for the team: news, events (needs the permission Create Events), members, roles, channels, tickets, stats, and an emergency lock. Adding someone to the team needs an administrator. Nobody can give a role that is not below their own, and roles that can do harm are only for the owner. Changes are written in `#bot-log` |
| Status | The bot's profile shows how many people have Arete open (binding `PLAYERS`, the service of the party), else how often the installer was downloaded, else the slogan |
| Stats | Messages, voice time and emoji of the last 30 days, of everyone or of one member. Only ids and counts are kept, not what people write |
| Numbers | Locked voice channels at the top show the members, who is online and who is in voice. Discord allows a new name about every 5 minutes |
| Protection | AutoMod stops spam, scams, invites and mass pings. Whoever types in `#dont-type-here` or floods the chat is muted. When 10 people join within 2 minutes, the invites are paused for an hour |
| Community | When the owner turns Community on, the bot fills in the channels, the welcome screen and the rules |
| New versions | Looks at the GitHub releases every 5 minutes and posts new ones in `#releases` |
| Coming soon | As long as `OUT` in `src/layout.js` is false, the server says that Arete is not out yet and no release is posted. On the day itself: make it true and raise `LOOK`. When its role has Create Events, the bot makes two events: "Arete is coming soon" runs until `LAUNCH`, and "Arete is out" starts then. They move when `LAUNCH` changes. As long as `OUT` is false the second one never starts: the bot moves it on by 15 minutes each time |
| Arete Panel | A small app that shows the team a panel for news, members, tickets and emergencies. It asks this bot (`POST /panel`, src/panel.js), which presses the same buttons as the admin panel, with the same rules. Discord says who someone is, their Team role is looked up at every action, and only the owner can ban. The bot needs the permission Ban Members for that |
| Arete Panel on a phone | The same panel as a page: `/panel/` on the address of the bot (public/panel, src/panel-web.js). The application it signs in with needs the redirect `<address>/panel/back` |
| Arete Panel in Discord | `/panel` shows the same panel as buttons that only you see (src/panel-card.js). Someone puts it on their own account with the link on the bot's page, and then it works on a phone, in every server and in DMs. It always controls the Arete server. Others than the owner can only add it when the bot is public |
| Early access | Whoever gets the role gets a DM with the newest early version, and `/early-access` sends it again. The owner puts versions in through the admin panel. They are in the Durable Object, and a link works for one person and one hour |
| `/download` | The newest public version |

Discord calls the bot when something happens, and one Durable Object ([`src/live.js`](src/live.js)) stays connected
for what has to be live: who is online, voice, and spam. That uses most of what the free plan gives in a day (10,800 of 13,000 GB-s), so
there is no room for a second one. When it is not connected, the bot looks every minute.

## Put it online

1. In Cloudflare: **Workers & Pages > Create > Import a repository**. Choose this repository and set the root directory to `discord`.
   After that, every change on `main` goes online by itself.
2. In the Worker: **Settings > Variables and Secrets**. Add a secret `DISCORD_TOKEN` with the token from the
   [Discord developer site](https://discord.com/developers/applications). Never put it in a file or on GitHub.
3. Open the address of the Worker once. That connects it to Discord and shows the link to add the bot to a server.

The bot asks for exactly the permissions in `P` in `src/layout.js`, not for Administrator. It turns on
**Message Content**, **Presence** and **Server Members** for itself, for the PDF, the stats, the numbers and early access. It only builds servers of its owner.

## Change it

- Names, colors and texts are in [`src/layout.js`](src/layout.js). Give `LOOK` a new number after a change: the bot then updates
  the server by itself. It renames its own channels and edits its own messages, and leaves everything else alone.
- `python3 art/fonts.py` makes the fonts of the PDF again (needs `fonttools`). They have the SIL Open Font License, see `public/pdf/OFL.txt`.
- `python3 art/make.py` draws the moving banners and the icons again (needs `pillow`, `cairosvg` and `ffmpeg`). The icons are from [Lucide](https://lucide.dev)
  (ISC, see `art/icons/LICENSE`), the pictures are our own Minecraft screenshots.
- `npm test` runs the bot against a small stand-in for Discord.
- `npm run check` builds it the way Cloudflare does, without putting it online.
