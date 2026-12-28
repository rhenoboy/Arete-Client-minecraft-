pub const WINDOW_APP_ID: &str = "arete-client";
pub const WINDOW_TITLE: &str = if EARLY_ACCESS {
    "Arete Client (early access)"
} else {
    "Arete Client"
};

/// Testers get this build before the release with the same version number
pub const EARLY_ACCESS: bool =
    matches!(option_env!("ARETE_EARLY_ACCESS"), Some(value) if !value.is_empty());

pub use oneclient_cli::update::RELEASES_URL;
