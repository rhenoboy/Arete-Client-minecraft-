# Microsoft sign-in

Playing needs a Microsoft account that owns Minecraft. For that, a launcher needs its own app id from Microsoft. The id of
OneClient belongs to Polyfrost, so Arete Client does not use it.

1. Make a free [Azure account](https://azure.microsoft.com/free). Microsoft asks for a phone number and a bank card to check
   who you are. An app id costs nothing, also after the trial ends, so you do not need a paid plan.
2. Sign in at <https://entra.microsoft.com> and go to **Entra ID > App registrations > New registration**. Call it Arete
   Client and choose **Personal accounts only**. [Microsoft's guide](https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app)
   shows every step.
3. Under **Authentication**, add the platform **Mobile and desktop applications** with the address `http://localhost`, and
   allow **public client flows**. A client secret is not needed.
4. Copy the **Application (client) ID** and ask for access to Minecraft with it at <https://aka.ms/mce-reviewappid>. A person
   at Microsoft reviews this. Until they approve it, signing in fails at the last step.
5. In this repository, go to **Settings > Secrets and variables > Actions > Variables** and add the id as
   `ARETE_MICROSOFT_CLIENT_ID`.
6. Open [Windows build](https://github.com/rhenoboy/Arete-Client-minecraft-/actions/workflows/windows.yml), pick
   **Run workflow**, and install the new version when it is done.

The app id is public, not a password. Building on your own computer? Set the same name as an environment variable first.
