pub const DUMMY_REPLACE_NEWLINE: &str = "\n";

/// The Microsoft app of Arete Client. It is public by design, but whoever makes
/// their own version of this app needs their own: docs/microsoft-login.md
pub const MICROSOFT_CLIENT_ID: &str = match option_env!("ARETE_MICROSOFT_CLIENT_ID") {
    Some(id) if !id.is_empty() => id,
    _ => "4e9c45d5-ab54-4b20-bd4e-9061107033a7",
};
pub const MINECRAFT_SCOPES: &str = "XboxLive.SignIn XboxLive.offline_access";
/// Set at build time, or by the player under Settings > APIs
pub const CURSEFORGE_API_KEY: &str = match option_env!("ARETE_CURSEFORGE_API_KEY") {
    Some(key) => key,
    None => "",
};
/// The Discord app of Arete Client, public by design. Discord shows the name of this app as the
/// game, so whoever makes their own version needs their own. Empty turns Discord presence off
pub const DISCORD_CLIENT_ID: &str = match option_env!("ARETE_DISCORD_CLIENT_ID") {
    Some(id) => id,
    None => "1586756993584996414",
};
/// Discord loads this picture itself, so it has to be a public address
pub const DISCORD_IMAGE_URL: &str = "https://raw.githubusercontent.com/rhenoboy/Arete-Client-minecraft-/main/data/arete/discord/logo.png";

pub const HOMEPAGE_URL: &str = "https://github.com/rhenoboy/Arete-Client-minecraft-";

pub const MODRINTH_API_URL: &str = "https://api.modrinth.com";
pub const MODRINTH_CDN_PREFIX: &str = "https://cdn.modrinth.com/data/";
pub const CURSEFORGE_API_URL: &str = "https://api.curseforge.com/v1";
pub const CURSEFORGE_GAME_ID: u32 = 432;
pub const METADATA_API_URL: &str = "https://meta.polyfrost.org";
pub const MCLOGS_API_URL: &str = "https://api.mclo.gs/1";
pub const SKYCLIENT_BASE_URL: &str =
    "https://raw.githubusercontent.com/SkyblockClient/SkyblockClient-REPO/refs/heads/main/v1";
/// Our own mod lists and version cards, the `data` folder of the repository. A test build can
/// point this at a local server
pub const META_URL_BASE: &str = match option_env!("ARETE_META_URL_BASE") {
    Some(url) => url,
    None => "https://raw.githubusercontent.com/rhenoboy/Arete-Client-minecraft-/main/data",
};
pub const TOS_URL: &str = "https://polyfrost.org/legal/terms";
pub const PRIVACY_URL: &str = "https://polyfrost.org/legal/privacy";
pub const PLUS_BACKEND_URL: &str = "https://plus.polyfrost.org";
pub const CRASH_DATA_URL: &str =
    "https://raw.githubusercontent.com/Polyfrost/CrashData/refs/heads/main/crashes.json";

pub const SUPPORT_URL: &str = "https://github.com/rhenoboy/Arete-Client-minecraft-/issues";

pub const SENTRY_DSN: &str = match option_env!("ARETE_SENTRY_DSN") {
    Some(dsn) => dsn,
    None => "",
};

pub const LAUNCHER_LABEL: &str = concat!(
    "Arete Client v",
    env!("CARGO_PKG_VERSION"),
    cfg_select! {
        debug_assertions => " (debug)",
        _ => " (release)"
    }
);

pub const TARGET_OS: &str = cfg_select! {
    target_os = "windows" => "windows",
    target_os = "macos" => "osx",
    target_os = "linux" => "linux"
};

pub const NATIVE_ARCH: &str = cfg_select! {
    target_arch = "x86" => "32",
    target_arch = "x86_64" => "64",
    _ => "64"
};

pub const JAVA_BIN: &str = if cfg!(windows) { "javaw.exe" } else { "java" };

pub const ARCH_WIDTH: &str = if cfg!(target_pointer_width = "64") {
    "64"
} else {
    "32"
};

pub const LINE_ENDING: &str = if cfg!(windows) { "\r\n" } else { "\n" };
pub const CLASSPATH_SEPARATOR: &str = if cfg!(windows) { ";" } else { ":" };
