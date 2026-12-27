//! Minecraft smooths every texture four times over by default (`RGSS`). A
//! laptop without a strong graphics card pays for that in every frame, so
//! Arete's own instances start without it. Everything else stays as it is, and
//! a player who turns it on again keeps it

use std::path::Path;

use serde::Deserialize;

use crate::LauncherResult;

const OPTIONS_FILE: &str = "options.txt";
/// There once the game folder had its turn
const DONE_FILE: &str = ".arete-video.json";

/// 1.21.11, the first version with these settings
const FIRST_DATA_VERSION: u32 = 4671;

const PRESET: &str = "graphicsPreset";
const FILTER: &str = "textureFiltering";
/// A preset puts its own values back at every start, so the game has to know that this isn't one
const CUSTOM: &str = "\"custom\"";
const FILTER_OFF: &str = "0";
const FILTER_SMOOTH: &str = "1";
/// From the game's own preset: without one it draws clouds twice as far
const CLOUDS: &str = "cloudRange:64";

pub(super) async fn set_video_defaults(game_dir: &Path, client_jar: &Path) {
    if let Err(err) = try_set(game_dir, client_jar).await {
        tracing::warn!(error = %err, "could not set the video defaults");
    }
}

async fn try_set(game_dir: &Path, client_jar: &Path) -> LauncherResult<()> {
    let Some(version) = data_version(client_jar)
        .await
        .filter(|version| *version >= FIRST_DATA_VERSION)
    else {
        return Ok(());
    };
    let path = game_dir.join(OPTIONS_FILE);
    let done = game_dir.join(DONE_FILE);
    let options = if polyio::try_exists(&path).await? {
        Some(polyio::read_to_string(&path).await?)
    } else {
        None
    };
    let had_its_turn = polyio::try_exists(&done).await?;

    if let Some(changed) = with_defaults(options.as_deref(), version, had_its_turn) {
        polyio::write_atomic(&path, changed).await?;
        tracing::info!(folder = %game_dir.display(), "turned the texture smoothing off");
    }
    if !had_its_turn {
        polyio::write_atomic(&done, "{\"version\":1}").await?;
    }
    Ok(())
}

/// How the game counts its versions, from its own jar
async fn data_version(client_jar: &Path) -> Option<u32> {
    #[derive(Deserialize)]
    struct Version {
        world_version: u32,
    }

    let file = tokio::fs::File::open(client_jar).await.ok()?;
    let json = polyio::try_read_zip_entry_bytes(tokio::io::BufReader::new(file), "version.json")
        .await
        .ok()?;
    let version: Version = serde_json::from_slice(&json).ok()?;
    Some(version.world_version)
}

/// `None` when nothing has to change
fn with_defaults(options: Option<&str>, version: u32, had_its_turn: bool) -> Option<String> {
    let Some(options) = options else {
        return Some(format!(
            "version:{version}\n{PRESET}:{CUSTOM}\n{FILTER}:{FILTER_OFF}\n{CLOUDS}\n"
        ));
    };
    let value = |key: &str| {
        options
            .lines()
            .find_map(|line| line.strip_prefix(key)?.strip_prefix(':'))
    };
    // Only what the game chose by itself, or what the player put together
    if !matches!(value(PRESET), None | Some("\"fancy\"" | CUSTOM)) {
        return None;
    }
    match value(FILTER) {
        // An older version throws away the lines that it doesn't know
        None => {}
        Some(FILTER_SMOOTH) if !had_its_turn => {}
        Some(_) => return None,
    }

    let mut changed: String = options
        .split_inclusive('\n')
        .filter(|line| {
            !matches!(line.split_once(':'), Some((key, _)) if key == PRESET || key == FILTER)
        })
        .collect();
    if !changed.is_empty() && !changed.ends_with('\n') {
        changed.push('\n');
    }
    changed.push_str(&format!("{PRESET}:{CUSTOM}\n{FILTER}:{FILTER_OFF}\n"));
    Some(changed)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_new_folder_starts_without_smoothing() {
        assert_eq!(
            with_defaults(None, 5023, false).as_deref(),
            Some("version:5023\ngraphicsPreset:\"custom\"\ntextureFiltering:0\ncloudRange:64\n")
        );
    }

    #[test]
    fn the_games_own_choice_changes_once() {
        let options = "version:5023\r\ngraphicsPreset:\"fancy\"\r\ntextureFiltering:1\r\nfov:0.5";
        assert_eq!(
            with_defaults(Some(options), 5023, false).as_deref(),
            Some("version:5023\r\nfov:0.5\ngraphicsPreset:\"custom\"\ntextureFiltering:0\n")
        );
        assert_eq!(with_defaults(Some(options), 5023, true), None);
    }

    #[test]
    fn what_the_player_chose_stays() {
        for options in [
            "graphicsPreset:\"fabulous\"\ntextureFiltering:1\n",
            "graphicsPreset:\"fast\"\ntextureFiltering:0\n",
            "graphicsPreset:\"custom\"\ntextureFiltering:2\n",
            "graphicsPreset:\"custom\"\ntextureFiltering:0\n",
        ] {
            assert_eq!(with_defaults(Some(options), 5023, false), None, "{options}");
        }
    }

    #[test]
    fn comes_back_after_an_older_version_dropped_it() {
        assert_eq!(
            with_defaults(Some("version:3955\nfov:0.5\n"), 5023, true).as_deref(),
            Some("version:3955\nfov:0.5\ngraphicsPreset:\"custom\"\ntextureFiltering:0\n")
        );
    }
}
