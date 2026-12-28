use std::cell::Cell;

use cargo_packager_updater::Update;
use cargo_packager_updater::semver::Version;
use oneclient_cli::update::{UPDATER_PUBKEY, can_self_update, check_for_update};
use oneclient_events::{Choice, EventBus, Prompt};
use oneclient_net::{NetConfig, RequestClient};
use uuid::Uuid;

use crate::constants::{EARLY_ACCESS, RELEASES_URL};
use crate::i18n::{t, tf};

/// The file players download, under this name in every release
const INSTALLER: &str = "Arete-Client-Setup.exe";

pub const UPDATE_CHOICE_INSTALL: &str = "update.install";

enum UpdateAnswer {
    Install,
}

fn update_prompt(version: &str) -> Prompt<UpdateAnswer> {
    Prompt::new(
        t("oneclient.updater.available.title"),
        tf("oneclient.updater.prompt.body", &[&version]),
    )
    .option(
        Choice::primary(UPDATE_CHOICE_INSTALL, t("oneclient.updater.prompt.install")),
        UpdateAnswer::Install,
    )
    .dismiss(t("oneclient.updater.prompt.not_now"))
}

const PROGRESS_STEP: u64 = 256 * 1024;

pub fn spawn_update_check(auto_install: bool, events: EventBus) {
    tokio::spawn(async move {
        // Without a signing key nothing can install itself, so players only hear about it
        let result = if UPDATER_PUBKEY.is_empty() {
            tell_about_newer_release(&events).await
        } else {
            run_check(auto_install, events).await
        };
        if let Err(err) = result {
            tracing::warn!("update check failed: {err:#}");
        }
    });
}

/// Debug-only drives the full auto-update UX
pub fn spawn_simulated_update() {
    tokio::spawn(async move {
        if let Err(err) = run_simulated_update().await {
            tracing::warn!("simulated update failed: {err:#}");
        }
    });
}

async fn run_simulated_update() -> anyhow::Result<()> {
    const FAKE_VERSION: &str = "9999.9999.9999";
    const FAKE_TOTAL: u64 = 48 * 1024 * 1024;

    let events = crate::launcher::state()?.services.events.clone();

    if events.ask(update_prompt(FAKE_VERSION)).await?.is_none() {
        tracing::info!("user declined simulated update");
        return Ok(());
    }

    let progress_id = Uuid::new_v4();
    let label = tf("oneclient.updater.downloading", &[&FAKE_VERSION]);

    let mut downloaded = 0u64;
    events.progress(progress_id, &label, downloaded, FAKE_TOTAL);
    while downloaded < FAKE_TOTAL {
        downloaded = (downloaded + PROGRESS_STEP * 8).min(FAKE_TOTAL);
        events.progress(progress_id, &label, downloaded, FAKE_TOTAL);
        tokio::time::sleep(std::time::Duration::from_millis(50)).await;
    }

    events.finish_progress(
        progress_id,
        t("oneclient.updater.finished.title"),
        tf("oneclient.updater.finished.body", &[&FAKE_VERSION]),
    );

    Ok(())
}

async fn tell_about_newer_release(events: &EventBus) -> anyhow::Result<()> {
    if std::env::var_os("ARETE_DISABLE_AUTOUPDATE").is_some_and(|val| val == "1") {
        return Ok(());
    }

    // Its own client: this also runs when the launcher could not start, to offer a repaired version
    let client = RequestClient::new(NetConfig::default())?;
    let current = env!("CARGO_PKG_VERSION").parse()?;
    if let Some(version) = newer_release(&client, RELEASES_URL, &current, EARLY_ACCESS).await? {
        tracing::info!("newer release available: {version}");
        events
            .notify(t("oneclient.updater.available.title"))
            .body(tf("oneclient.updater.newer.body", &[&version]))
            .link(RELEASES_URL)
            .send();
    }
    Ok(())
}

/// GitHub sends the address of the latest release on to the page of its tag, so the version can be
/// read from there without the API and its limit per hour
async fn newer_release(
    client: &RequestClient,
    latest_url: &str,
    current: &Version,
    early_access: bool,
) -> anyhow::Result<Option<Version>> {
    let request = client.http().get(latest_url).build()?;
    let mut page = client
        .send(request)
        .await?
        .error_for_status()?
        .url()
        .clone();

    let path = page.path().to_owned();
    let Some((releases, tag)) = path.rsplit_once("/tag/") else {
        return Ok(None);
    };
    let Ok(latest) = tag.strip_prefix('v').unwrap_or(tag).parse::<Version>() else {
        return Ok(None);
    };
    if latest < *current || (latest == *current && !early_access) {
        return Ok(None);
    }

    // A release can be announced a while before its installer is there
    page.set_path(&format!("{releases}/download/{tag}/{INSTALLER}"));
    let request = client.http().head(page).build()?;
    let installer = client.send(request).await?;
    Ok(installer.status().is_success().then_some(latest))
}

async fn run_check(auto_install: bool, events: EventBus) -> anyhow::Result<()> {
    // `check_update` performs a blocking HTTP request so offload it to a thread pool
    let Some(update) = tokio::task::spawn_blocking(check_for_update).await?? else {
        tracing::info!("no update available");
        return Ok(());
    };

    tracing::info!("update available: {}", update.version);

    // cargo-packager-updater can only replace an AppImage in place deb/rpm installs live
    // under a package-managed path that an install would fail on or clobber
    if !can_self_update() {
        tracing::info!("install is not self-updatable (non-AppImage Linux); notifying only");
        notify_manual_update(&events, &update.version);
        return Ok(());
    }

    if !auto_install && events.ask(update_prompt(&update.version)).await?.is_none() {
        tracing::info!("user declined update {}", update.version);
        return Ok(());
    }

    download_and_install(update, events).await
}

fn notify_manual_update(events: &EventBus, version: &str) {
    events
        .notify(t("oneclient.updater.available.title"))
        .body(tf(
            "oneclient.updater.manual.body",
            &[&version, &RELEASES_URL],
        ))
        .link(RELEASES_URL)
        .send();
}

/// Debug-only shows the notify-only toast that non-self-updatable installs get
pub fn simulate_manual_update_toast() {
    match crate::launcher::state() {
        Ok(state) => notify_manual_update(&state.services.events, "9999.9999.9999"),
        Err(err) => tracing::warn!("simulated update toast failed: {err:#}"),
    }
}

async fn download_and_install(update: Update, events: EventBus) -> anyhow::Result<()> {
    let progress_id = Uuid::new_v4();
    let version = update.version.clone();
    let label = tf("oneclient.updater.downloading", &[&version]);

    events.progress(progress_id, &label, 0, 0);

    tokio::task::spawn_blocking(move || -> anyhow::Result<()> {
        let downloaded = Cell::new(0u64);
        let last_sent = Cell::new(0u64);

        let bytes = update.download_extended(
            |chunk, total| {
                let now = downloaded.get() + chunk as u64;
                downloaded.set(now);
                let total = total.unwrap_or(0);

                if now == chunk as u64
                    || (total > 0 && now >= total)
                    || now - last_sent.get() >= PROGRESS_STEP
                {
                    last_sent.set(now);
                    events.progress(progress_id, &label, now, total);
                }
            },
            || {},
        )?;

        let total = downloaded.get().max(1);
        events.progress(progress_id, &label, total, total);

        if let Err(err) = install(&update, bytes) {
            events.fail_progress(
                progress_id,
                t("oneclient.updater.failed.title"),
                tf("oneclient.updater.manual.body", &[&version, &RELEASES_URL]),
            );
            return Err(err);
        }

        // Converts the same download card into its finished state rather than adding a second
        events.finish_progress(
            progress_id,
            t("oneclient.updater.finished.title"),
            tf("oneclient.updater.finished.body", &[&version]),
        );
        Ok(())
    })
    .await??;

    tracing::info!("update installed; restart to apply");
    Ok(())
}

#[cfg(windows)]
fn install(update: &Update, bytes: Vec<u8>) -> anyhow::Result<()> {
    use cargo_packager_updater::UpdateFormat;

    if !matches!(update.format, UpdateFormat::Nsis) {
        return Ok(update.install(bytes)?);
    }

    let temp = std::env::temp_dir();
    remove_leftover_installers(&temp);

    let installer = temp.join(format!("{INSTALLER_PREFIX}{}.exe", Uuid::new_v4()));
    let started = std::fs::write(&installer, &bytes)
        .map_err(anyhow::Error::from)
        .and_then(|()| shell_execute(&installer, &command_line(&installer_args(update))));
    if let Err(err) = started {
        let _ = std::fs::remove_file(&installer);
        return Err(err.context("installer failed to start"));
    }

    oneclient_cli::ipc::send(oneclient_cli::ipc::IpcCommand::Quit);
    Ok(())
}

#[cfg(windows)]
const INSTALLER_PREFIX: &str = "arete-update-";

#[cfg(windows)]
fn remove_leftover_installers(dir: &std::path::Path) {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let name = entry.file_name();
        let name = name.to_string_lossy();
        if name.starts_with(INSTALLER_PREFIX) && name.ends_with(".exe") {
            let _ = std::fs::remove_file(entry.path());
        }
    }
}

#[cfg(windows)]
fn installer_args(update: &Update) -> Vec<String> {
    let win_config = update.config.windows.clone().unwrap_or_default();
    win_config
        .install_mode
        .unwrap_or_default()
        .nsis_args()
        .iter()
        .map(|arg| (*arg).to_string())
        .chain(win_config.installer_args.unwrap_or_default())
        .collect()
}

#[cfg(windows)]
fn command_line(args: &[String]) -> String {
    let quote = |arg: &String| {
        if !arg.is_empty() && !arg.contains([' ', '\t', '"']) {
            return arg.clone();
        }
        let mut quoted = String::from('"');
        let mut slashes = 0;
        for c in arg.chars() {
            if c == '\\' {
                slashes += 1;
                continue;
            }
            let escapes = if c == '"' { slashes * 2 + 1 } else { slashes };
            quoted.extend(std::iter::repeat_n('\\', escapes));
            quoted.push(c);
            slashes = 0;
        }
        quoted.extend(std::iter::repeat_n('\\', slashes * 2));
        quoted.push('"');
        quoted
    };
    args.iter().map(quote).collect::<Vec<_>>().join(" ")
}

#[cfg(windows)]
fn shell_execute(file: &std::path::Path, parameters: &str) -> anyhow::Result<()> {
    use windows::Win32::UI::Shell::{
        SEE_MASK_FLAG_NO_UI, SEE_MASK_NOASYNC, SHELLEXECUTEINFOW, ShellExecuteExW,
    };
    use windows::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;
    use windows::core::{HSTRING, PCWSTR, w};

    let file = HSTRING::from(file);
    let parameters = HSTRING::from(parameters);
    let mut info = SHELLEXECUTEINFOW {
        cbSize: size_of::<SHELLEXECUTEINFOW>() as u32,
        fMask: SEE_MASK_NOASYNC | SEE_MASK_FLAG_NO_UI,
        lpVerb: w!("open"),
        lpFile: PCWSTR(file.as_ptr()),
        lpParameters: PCWSTR(parameters.as_ptr()),
        nShow: SW_SHOWNORMAL.0,
        ..Default::default()
    };
    unsafe { ShellExecuteExW(&mut info) }?;
    Ok(())
}

#[cfg(not(windows))]
fn install(update: &Update, bytes: Vec<u8>) -> anyhow::Result<()> {
    Ok(update.install(bytes)?)
}

#[cfg(test)]
mod tests {
    use std::io::{Read, Write};

    use super::*;

    #[cfg(windows)]
    #[test]
    fn installer_arguments_survive_windows_command_line_parsing() {
        let args: Vec<String> = ["/P", "", "a b", r#"say "hi""#, r"C:\my dir\", r#"x\"y"#]
            .map(String::from)
            .to_vec();
        assert_eq!(
            command_line(&args),
            r#"/P "" "a b" "say \"hi\"" "C:\my dir\\" "x\\\"y""#
        );
    }

    #[cfg(windows)]
    #[test]
    fn leftover_installers_are_removed_and_other_files_kept() {
        let dir = std::env::temp_dir().join(format!("oneclient-updater-test-{}", Uuid::new_v4()));
        std::fs::create_dir(&dir).unwrap();
        let leftover = dir.join(format!("{INSTALLER_PREFIX}old.exe"));
        let unrelated = dir.join("other.exe");
        std::fs::write(&leftover, b"").unwrap();
        std::fs::write(&unrelated, b"").unwrap();

        remove_leftover_installers(&dir);

        assert!(!leftover.exists());
        assert!(unrelated.exists());
        std::fs::remove_dir_all(&dir).unwrap();
    }

    /// Answers like GitHub does: the latest release is a redirect to its tag
    fn github(target: &str, installer: bool) -> String {
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let address = listener.local_addr().unwrap();
        let target = target.to_owned();
        std::thread::spawn(move || {
            for stream in listener.incoming() {
                let mut stream = stream.unwrap();
                let mut request = [0u8; 4096];
                let read = stream.read(&mut request).unwrap();
                let request = String::from_utf8_lossy(&request[..read]).into_owned();
                let file = format!(
                    "HEAD {} ",
                    target.replace("/tag/", "/download/") + "/" + INSTALLER
                );
                let reply = if request.starts_with("GET /releases/latest ") {
                    format!("302 Found\r\nLocation: {target}")
                } else if request.starts_with("GET /releases")
                    || (installer && request.starts_with(&file))
                {
                    "200 OK".to_owned()
                } else {
                    "404 Not Found".to_owned()
                };
                write!(
                    stream,
                    "HTTP/1.1 {reply}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                )
                .unwrap();
            }
        });
        format!("http://{address}/releases/latest")
    }

    async fn check(target: &str, installer: bool, early_access: bool) -> Option<String> {
        let client = RequestClient::new(NetConfig::default()).unwrap();
        let url = github(target, installer);
        newer_release(&client, &url, &Version::new(0, 1, 0), early_access)
            .await
            .unwrap()
            .map(|version| version.to_string())
    }

    #[tokio::test]
    async fn only_a_newer_release_is_reported() {
        for (tag, expected) in [
            ("v0.1.1", Some("0.1.1")),
            ("v0.10.0", Some("0.10.0")),
            ("v0.1.0", None),
            ("v0.0.9", None),
            ("test-build", None),
        ] {
            let found = check(&format!("/releases/tag/{tag}"), true, false).await;
            assert_eq!(found.as_deref(), expected, "{tag}");
        }
        assert_eq!(check("/releases", true, false).await, None);
    }

    #[tokio::test]
    async fn early_access_hears_about_the_release_with_its_own_version() {
        let same = "/releases/tag/v0.1.0";
        assert_eq!(check(same, true, true).await.as_deref(), Some("0.1.0"));
        assert_eq!(check("/releases/tag/v0.0.9", true, true).await, None);
    }

    #[tokio::test]
    async fn a_release_without_its_installer_is_not_reported_yet() {
        assert_eq!(check("/releases/tag/v0.1.1", false, false).await, None);
        assert_eq!(check("/releases/tag/v0.1.0", false, true).await, None);
    }
}
