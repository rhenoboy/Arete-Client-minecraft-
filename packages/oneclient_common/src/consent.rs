//! Arete Client is independent from Polyfrost. The upstream launcher can talk to
//! Polyfrost accounts, chat, cosmetics, cloud sync and crash reporting; none of
//! that is ours to use, so every request to those hosts is refused before it
//! leaves the machine.

/// Hosts Arete Client never talks to
const GATED_DOMAINS: &[&str] = &["polyfrost.org", "sentry.io"];

/// Public Minecraft and loader version lists, the only exception
const ALLOWED_HOSTS: &[&str] = &["meta.polyfrost.org"];

pub const fn init(_declined: bool) {}

pub const fn decline() {}

/// Upstream asks this at runtime; here the answer never changes. Controls that need those services,
/// like share codes and cloud sync, stay out of the UI
#[must_use]
pub const fn declined() -> bool {
    true
}

#[must_use]
pub fn blocks_url(url: &str) -> bool {
    is_gated_url(url)
}

#[must_use]
pub fn is_gated_url(url: &str) -> bool {
    url::Url::parse(url)
        .ok()
        .and_then(|parsed| parsed.host_str().map(is_gated_host))
        .unwrap_or(true)
}

#[must_use]
pub fn is_gated_host(host: &str) -> bool {
    let host = host.trim_end_matches('.').to_ascii_lowercase();

    if ALLOWED_HOSTS.contains(&host.as_str()) {
        return false;
    }

    GATED_DOMAINS
        .iter()
        .any(|domain| host == *domain || host.ends_with(&format!(".{domain}")))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn upstream_services_are_always_blocked() {
        init(false);
        assert!(declined());
        for url in [
            "https://plus.polyfrost.org/account/login",
            "wss://plus.polyfrost.org/websocket",
            "https://PLUS.POLYFROST.ORG./",
            "https://data-v2.polyfrost.org/oneclient/tos.json",
            "https://status.polyfrost.org/index.json",
            "https://translations.r2.polyfrost.org/oneclient/v1",
            "https://o4511714343124992.ingest.us.sentry.io/1",
            "https://meta.polyfrost.org.evil.polyfrost.org/",
        ] {
            assert!(blocks_url(url), "expected {url} to be blocked");
        }
    }

    #[test]
    fn the_game_and_mod_hosts_stay_reachable() {
        for url in [
            "https://meta.polyfrost.org/fabric/v2/manifest.json",
            "https://api.modrinth.com/v2/search",
            "https://api.curseforge.com/v1",
            "https://api.minecraftservices.com/",
            "https://raw.githubusercontent.com/rhenoboy/Arete-Client-minecraft-/main/data",
            "https://notpolyfrost.org",
            "https://polyfrost.org.attacker.com",
        ] {
            assert!(!blocks_url(url), "unexpected block on {url}");
        }
    }

    #[test]
    fn unparseable_urls_fail_closed() {
        assert!(blocks_url("not a url"));
        assert!(blocks_url(""));
        assert!(blocks_url("file:///etc/hosts"));
    }
}
