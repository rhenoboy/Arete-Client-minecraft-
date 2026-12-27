//! Lets the game show all mods of its instance and switch them on or off
//!
//! At a launch the list goes into the `arete` folder of the instance. The game writes down there
//! what the player switched, and the launcher applies that once the game has stopped, because the
//! jars of a running game can't be moved on Windows

use std::collections::{BTreeMap, HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::Arc;

use futures_util::StreamExt;
use oneclient_common::domain::{ContentType, ProviderId};
use oneclient_common::paths;
use oneclient_content::bundles;
use oneclient_content::packages::{
    LinkedArtifactInfo, PackageStore, fetch_package_meta, read_cached_package_meta,
};
use oneclient_db::dao::cluster_bundle as bundle_dao;
use oneclient_db::models::OverrideType;
use serde::{Deserialize, Serialize};

use crate::LauncherResult;
use crate::bisect::{ModMeta, Predicate, is_implicit, jar_meta};
use crate::clusters::Cluster;
use crate::game::clash::{answers_to, mods_in};
use crate::game::shared_dir::mod_jar_path;
use crate::state::LauncherState;

const FORMAT: u32 = 1;
const LIST_FILE: &str = "mods.json";
const SWITCH_FILE: &str = "switch.json";
/// Tells the game where both files are
const FOLDER_PROPERTY: &str = "arete.dir";
const MAX_SWITCH_BYTES: u64 = 1024 * 1024;
/// The game reads PNG but not WebP, so every icon is made into a small PNG
const ICON_EDGE: u32 = 64;
const ICON_SOURCE_EDGE: u32 = 128;
const ICONS_AT_ONCE: usize = 4;
const JARS_AT_ONCE: usize = 4;

#[derive(Debug, Serialize)]
struct ModList {
    version: u32,
    cluster: i64,
    mods: Vec<ListedMod>,
}

#[derive(Debug, Default, Serialize)]
struct ListedMod {
    /// What the game gives back to say which mod it means
    key: String,
    /// The mod itself first, then the ones packed inside its jar
    ids: Vec<String>,
    file: Option<String>,
    name: String,
    description: String,
    enabled: bool,
    /// Not for the player to switch, such as the helpers that come along with other mods
    locked: bool,
    icon: Option<PathBuf>,
    #[serde(skip)]
    icon_url: Option<String>,
    /// Where to find its name, description and icon
    #[serde(skip)]
    about: Option<(ProviderId, String)>,
}

#[derive(Debug, Deserialize)]
struct Switches {
    version: u32,
    cluster: i64,
    #[serde(default)]
    switch: BTreeMap<String, bool>,
}

fn folder(cluster: &Cluster) -> LauncherResult<PathBuf> {
    Ok(cluster.dir()?.join("arete"))
}

pub(super) fn folder_argument(cluster: &Cluster) -> LauncherResult<String> {
    Ok(format!(
        "-D{FOLDER_PROPERTY}={}",
        folder(cluster)?.display()
    ))
}

/// Writes the list next to the start of the game, which takes much longer than this
pub(super) fn spawn_mod_list(state: &Arc<LauncherState>, cluster: &Cluster) {
    let state = Arc::clone(state);
    let cluster = cluster.clone();
    tokio::spawn(async move {
        if let Err(err) = write_mod_list(&state, &cluster).await {
            tracing::warn!(cluster_id = cluster.id, error = %err, "could not write the mod list for the game");
        }
    });
}

/// Icons that are not on this computer yet follow in a second version of the list
pub async fn write_mod_list(state: &Arc<LauncherState>, cluster: &Cluster) -> LauncherResult<()> {
    let folder = folder(cluster)?;
    polyio::create_dir_all(&folder).await?;
    let path = folder.join(LIST_FILE);
    polyio::remove_file(&path).await.ok();

    let mut mods = installed_mods(state, cluster).await?;
    mods.extend(offers(state, cluster).await?.into_iter().map(Offer::listed));
    describe(state, &mut mods).await;
    mods.sort_by_cached_key(|listed| listed.name.to_lowercase());

    let mut list = ModList {
        version: FORMAT,
        cluster: cluster.id,
        mods,
    };
    for listed in &mut list.mods {
        if let Some(icon) = listed
            .icon_url
            .as_deref()
            .and_then(|url| icon_path(url).ok())
            && polyio::try_exists(&icon).await.unwrap_or(false)
        {
            listed.icon = Some(icon);
        }
    }
    save(&path, &list).await?;

    let missing: Vec<(usize, String)> = list
        .mods
        .iter()
        .enumerate()
        .filter(|(_, listed)| listed.icon.is_none())
        .filter_map(|(index, listed)| Some((index, listed.icon_url.clone()?)))
        .collect();
    if missing.is_empty() {
        return Ok(());
    }
    let icons: Vec<(usize, PathBuf)> = futures_util::stream::iter(missing)
        .map(async |(index, url)| Some((index, make_icon(state, &url).await?)))
        .buffer_unordered(ICONS_AT_ONCE)
        .filter_map(async |icon| icon)
        .collect()
        .await;
    for (index, icon) in icons {
        list.mods[index].icon = Some(icon);
    }
    save(&path, &list).await
}

async fn save(path: &Path, list: &ModList) -> LauncherResult<()> {
    let json = serde_json::to_vec(list)?;
    polyio::write_atomic(path, &json).await?;
    Ok(())
}

/// Mods that the instance has, but not the copies that stay out of the game for another mod
async fn installed_mods(
    state: &Arc<LauncherState>,
    cluster: &Cluster,
) -> LauncherResult<Vec<ListedMod>> {
    let hidden =
        bundles::hidden_bundle_hashes(cluster.id, &state.bundles, &state.services.content())
            .await?;
    let unused = crate::game::shadowed_bundle_mods(state, cluster.id).await;

    let mut mods = Vec::new();
    for Installed { link, meta } in linked_mods(state, cluster.id).await? {
        if unused.shadowed.contains(&link.hash)
            || unused.outranked.contains(&link.hash)
            || unused.clashing.contains_key(&link.hash)
        {
            continue;
        }
        let about = match (link.provider, link.project_id) {
            (Some(provider), Some(project)) if provider != ProviderId::Local => (provider, project),
            _ => (ProviderId::Local, link.hash.clone()),
        };
        mods.push(ListedMod {
            locked: hidden.contains(&link.hash),
            key: link.hash,
            ids: meta.as_ref().map(ids).unwrap_or_default(),
            name: meta
                .and_then(|meta| meta.name)
                .or(link.display_name)
                .unwrap_or_else(|| link.cluster_file_name.clone()),
            file: Some(link.cluster_file_name),
            enabled: link.enabled,
            about: Some(about),
            ..ListedMod::default()
        });
    }
    Ok(mods)
}

fn ids(meta: &ModMeta) -> Vec<String> {
    mods_in(meta)
        .filter(|(_, meta)| !meta.loose_id)
        .map(|(_, meta)| meta.id.clone())
        .collect()
}

struct Installed {
    link: LinkedArtifactInfo,
    meta: Option<ModMeta>,
}

async fn linked_mods(
    state: &Arc<LauncherState>,
    cluster_id: i64,
) -> LauncherResult<Vec<Installed>> {
    let links = PackageStore::list_linked_artifacts(cluster_id, &state.services.content()).await?;
    let mods = links
        .into_iter()
        .filter(|link| link.content_type == ContentType::Mod);
    Ok(futures_util::stream::iter(mods)
        .map(async |link| {
            let meta = match mod_jar_path(&state.services, &link.hash).await {
                Some(jar) => jar_meta(&link.hash, &jar, &link.cluster_file_name).await,
                None => None,
            };
            Installed { link, meta }
        })
        .buffered(JARS_AT_ONCE)
        .collect()
        .await)
}

/// A mod from the launcher's own list that is off and not on this computer
struct Offer {
    bundle: String,
    package: String,
    name: String,
    about: (ProviderId, String),
}

impl Offer {
    fn key(&self) -> String {
        format!("{}/{}", self.bundle, self.package)
    }

    fn listed(self) -> ListedMod {
        ListedMod {
            key: self.key(),
            name: self.name,
            about: Some(self.about),
            ..ListedMod::default()
        }
    }
}

async fn offers(state: &Arc<LauncherState>, cluster: &Cluster) -> LauncherResult<Vec<Offer>> {
    if !cluster.uses_bundles() {
        return Ok(Vec::new());
    }
    let ctx = state.services.content();
    let archives = state
        .bundles
        .archives_for(&ctx, &cluster.mc_version, cluster.mc_loader)
        .await?;
    let taken = bundles::taken_bundle_names(cluster.id, &archives, &ctx).await?;
    let mut known: HashSet<String> =
        bundle_dao::list_bundle_tracked(&state.services.db, cluster.id)
            .await?
            .into_iter()
            .filter_map(|row| row.package_id)
            .collect();
    let mut switched_off = HashSet::new();
    for (_, package, choice) in bundles::list_cluster_bundle_overrides(cluster.id, &ctx).await? {
        // Taken away by the player, or on its way with the next start
        if choice == OverrideType::Disabled.as_str() {
            switched_off.insert(package);
        } else {
            known.insert(package);
        }
    }

    let mut offers = Vec::new();
    for archive in archives
        .iter()
        .filter(|archive| taken.contains(&archive.manifest.name))
    {
        for file in &archive.manifest.files {
            let package = file.kind.package_id();
            if file.hidden
                || (file.enabled && !switched_off.contains(&package))
                || file.content_type() != ContentType::Mod
                || !known.insert(package.clone())
            {
                continue;
            }
            offers.push(Offer {
                bundle: archive.manifest.name.clone(),
                package,
                name: file.display_name(),
                about: (file.kind.metadata_provider(), file.kind.metadata_id()),
            });
        }
    }
    Ok(offers)
}

/// Names, descriptions and icons as the launcher shows them
async fn describe(state: &Arc<LauncherState>, mods: &mut [ListedMod]) {
    let ctx = state.services.content();
    let mut wanted: HashMap<ProviderId, Vec<String>> = HashMap::new();
    for (provider, id) in mods.iter().filter_map(|listed| listed.about.clone()) {
        wanted.entry(provider).or_default().push(id);
    }
    let mut known = HashMap::new();
    for (provider, ids) in wanted {
        let found = match fetch_package_meta(&ctx, provider, &ids).await {
            Ok(found) => found,
            Err(err) => {
                tracing::debug!(%err, "no new package details for the mod list; using what is stored");
                read_cached_package_meta(&ctx, provider, &ids).await
            }
        };
        known.extend(found.into_iter().map(|(id, meta)| ((provider, id), meta)));
    }

    for listed in mods {
        let Some(meta) = listed.about.take().and_then(|about| known.get(&about)) else {
            continue;
        };
        if !meta.name.is_empty() {
            listed.name.clone_from(&meta.name);
        }
        listed.description.clone_from(&meta.summary);
        listed.icon_url.clone_from(&meta.icon_url);
    }
}

fn icon_path(url: &str) -> LauncherResult<PathBuf> {
    let name = format!("{}_game.png", polyio::sha1_bytes(url.as_bytes()));
    Ok(paths::images_cache_dir()?.join(name))
}

async fn make_icon(state: &Arc<LauncherState>, url: &str) -> Option<PathBuf> {
    let path = icon_path(url).ok()?;
    let bytes = state
        .images
        .get(&state.services.requester, url, ICON_SOURCE_EDGE)
        .await
        .inspect_err(|err| tracing::debug!(%err, "no icon for the mod list"))
        .ok()?;
    let png = tokio::task::spawn_blocking(move || small_png(&bytes))
        .await
        .ok()??;
    polyio::write_atomic(&path, &png).await.ok()?;
    Some(path)
}

fn small_png(bytes: &[u8]) -> Option<Vec<u8>> {
    let icon = crate::images::decode_limited(bytes).ok()?.resize_exact(
        ICON_EDGE,
        ICON_EDGE,
        image::imageops::FilterType::Triangle,
    );
    let mut png = std::io::Cursor::new(Vec::new());
    icon.to_rgba8()
        .write_to(&mut png, image::ImageFormat::Png)
        .ok()?;
    Some(png.into_inner())
}

/// Applies what the player switched in the game. Does nothing when there is nothing new
pub async fn apply_switches(state: &Arc<LauncherState>, cluster: &Cluster) {
    let Ok(folder) = folder(cluster) else {
        return;
    };
    let Some(switches) = take_switches(&folder.join(SWITCH_FILE), cluster.id).await else {
        return;
    };
    if let Err(err) = switch_mods(state, cluster, &switches).await {
        tracing::warn!(cluster_id = cluster.id, error = %err, "could not switch the mods as asked in the game");
        state
            .services
            .events
            .notify("Mods not switched")
            .body(err.to_string())
            .error()
            .send();
    }
}

/// Gone after this, so a file that can't be used doesn't come back every time
async fn take_switches(path: &Path, cluster_id: i64) -> Option<BTreeMap<String, bool>> {
    let size = tokio::fs::metadata(path).await.ok()?.len();
    let bytes = (size <= MAX_SWITCH_BYTES).then(|| polyio::read(path));
    let bytes = match bytes {
        Some(read) => read.await.ok(),
        None => None,
    };
    if let Err(err) = polyio::remove_file(path).await {
        tracing::warn!(cluster_id, error = %err, "could not remove the switched mods; leaving them");
        return None;
    }
    match serde_json::from_slice::<Switches>(&bytes?) {
        Ok(switches) if switches.version == FORMAT && switches.cluster == cluster_id => {
            Some(switches.switch)
        }
        Ok(_) => {
            tracing::warn!(cluster_id, "the switched mods are for something else");
            None
        }
        Err(err) => {
            tracing::warn!(cluster_id, error = %err, "unreadable list of switched mods");
            None
        }
    }
}

async fn switch_mods(
    state: &Arc<LauncherState>,
    cluster: &Cluster,
    switches: &BTreeMap<String, bool>,
) -> LauncherResult<()> {
    let ctx = state.services.content();
    let hidden = bundles::hidden_bundle_hashes(cluster.id, &state.bundles, &ctx).await?;
    let mods = linked_mods(state, cluster.id).await?;
    let candidates: Vec<Candidate> = mods
        .iter()
        .map(|Installed { link, meta }| Candidate {
            on: link.enabled,
            wanted: switches
                .get(&link.hash)
                .copied()
                .filter(|_| !hidden.contains(&link.hash)),
            meta: meta.as_ref(),
        })
        .collect();

    let plan = plan(&candidates);
    for (index, &on) in plan.on.iter().enumerate() {
        let link = &mods[index].link;
        if on != link.enabled {
            tracing::info!(cluster_id = cluster.id, file = %link.cluster_file_name, on, "switched in the game");
            bundles::set_artifact_enabled_to(cluster.id, &link.hash, on, &ctx).await?;
        }
    }
    for offer in offers(state, cluster).await? {
        if switches.get(&offer.key()) == Some(&true) {
            tracing::info!(cluster_id = cluster.id, package = %offer.package, "added in the game");
            bundles::set_bundle_package_enabled(
                cluster.id,
                &offer.bundle,
                &offer.package,
                true,
                false,
                &ctx,
            )
            .await?;
        }
    }

    let name = |index: usize| {
        let Installed { link, meta } = &mods[index];
        meta.as_ref()
            .and_then(|meta| meta.name.as_deref())
            .unwrap_or(&link.cluster_file_name)
    };
    for (kept, needed_by) in plan.kept {
        state
            .services
            .events
            .notify(format!("{} stays on", name(kept)))
            .body(format!("{} needs it.", name(needed_by)))
            .send();
    }
    Ok(())
}

struct Candidate<'a> {
    on: bool,
    wanted: Option<bool>,
    meta: Option<&'a ModMeta>,
}

#[derive(Debug, PartialEq)]
struct Plan {
    /// Whether each mod is on afterwards
    on: Vec<bool>,
    /// Mods that were switched off but stay on, each with a mod that needs it
    kept: Vec<(usize, usize)>,
}

/// Switches on what a mod needs along with it, and keeps on what another mod still needs
fn plan(mods: &[Candidate]) -> Plan {
    let before: Vec<bool> = mods.iter().map(|found| found.on).collect();
    let mut on: Vec<bool> = mods
        .iter()
        .map(|found| found.wanted.unwrap_or(found.on))
        .collect();
    let mut kept = Vec::new();
    while let Some((helper, needed_by)) = missing_helper(mods, &before, &on) {
        on[helper] = true;
        if mods[helper].wanted == Some(false) {
            kept.push((helper, needed_by));
        }
    }
    Plan { on, kept }
}

/// A mod that is off, with a mod that is on and needs it. What was missing all along is left alone
fn missing_helper(mods: &[Candidate], before: &[bool], on: &[bool]) -> Option<(usize, usize)> {
    let has = |index: usize, dep: &str, wanted: &[Predicate]| {
        mods[index].meta.is_some_and(|meta| {
            mods_in(meta).any(|(_, meta)| {
                answers_to(meta, dep) && wanted.iter().any(|want| want.test(&meta.version))
            })
        })
    };
    let any = |state: &[bool], dep: &str, wanted: &[Predicate]| {
        (0..mods.len()).any(|index| state[index] && has(index, dep, wanted))
    };

    (0..mods.len())
        .filter(|&index| on[index])
        .flat_map(|index| {
            mods[index]
                .meta
                .into_iter()
                .flat_map(mods_in)
                .flat_map(|(_, meta)| &meta.depends)
                .map(move |need| (index, need))
        })
        .filter(|(_, (dep, _))| !is_implicit(dep))
        .filter(|(index, (dep, wanted))| {
            !any(on, dep, wanted) && (!before[*index] || any(before, dep, wanted))
        })
        .find_map(|(index, (dep, wanted))| {
            (0..mods.len())
                .find(|&helper| !on[helper] && has(helper, dep, wanted))
                .map(|helper| (helper, index))
        })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::bisect::parse_fabric_meta;

    fn meta(json: &str) -> ModMeta {
        parse_fabric_meta(json).expect("a readable fabric.mod.json")
    }

    fn candidate(meta: &ModMeta, on: bool, wanted: Option<bool>) -> Candidate<'_> {
        Candidate {
            on,
            wanted,
            meta: Some(meta),
        }
    }

    #[test]
    fn a_mod_that_another_one_needs_stays_on() {
        let library = meta(r#"{"id":"library","version":"2.0.0"}"#);
        let user = meta(r#"{"id":"user","version":"1.0.0","depends":{"library":">=2"}}"#);
        let mods = [
            candidate(&library, true, Some(false)),
            candidate(&user, true, None),
        ];
        assert_eq!(
            plan(&mods),
            Plan {
                on: vec![true, true],
                kept: vec![(0, 1)]
            }
        );
    }

    #[test]
    fn mods_that_need_each_other_can_go_off_together() {
        let library = meta(r#"{"id":"library","version":"2.0.0"}"#);
        let user = meta(r#"{"id":"user","version":"1.0.0","depends":{"library":"*"}}"#);
        let mods = [
            candidate(&library, true, Some(false)),
            candidate(&user, true, Some(false)),
        ];
        assert_eq!(
            plan(&mods),
            Plan {
                on: vec![false, false],
                kept: Vec::new()
            }
        );
    }

    #[test]
    fn brings_along_what_a_mod_needs() {
        let deep = meta(r#"{"id":"deep","version":"1.0.0"}"#);
        let library =
            meta(r#"{"id":"library","version":"1.0.0","provides":["lib"],"depends":{"deep":"*"}}"#);
        let old = meta(r#"{"id":"library","version":"0.5.0"}"#);
        let user = meta(
            r#"{"id":"user","version":"1.0.0","depends":{"library":">=1","minecraft":"*","nowhere":"*"}}"#,
        );
        let mods = [
            candidate(&deep, false, None),
            candidate(&old, false, None),
            candidate(&library, false, None),
            candidate(&user, false, Some(true)),
        ];
        assert_eq!(
            plan(&mods),
            Plan {
                on: vec![true, false, true, true],
                kept: Vec::new()
            }
        );
    }

    #[test]
    fn leaves_what_was_already_missing_alone() {
        let library = meta(r#"{"id":"library","version":"1.0.0"}"#);
        let broken = meta(r#"{"id":"broken","version":"1.0.0","depends":{"library":"*"}}"#);
        let other = meta(r#"{"id":"other","version":"1.0.0"}"#);
        let mods = [
            candidate(&library, false, None),
            candidate(&broken, true, None),
            candidate(&other, true, Some(false)),
        ];
        assert_eq!(plan(&mods).on, [false, true, false]);
    }

    #[test]
    fn icons_become_small_png_files() {
        let picture = image::RgbImage::from_pixel(200, 100, image::Rgb([200, 40, 40]));
        for format in [
            image::ImageFormat::Jpeg,
            image::ImageFormat::Png,
            image::ImageFormat::WebP,
        ] {
            let mut file = std::io::Cursor::new(Vec::new());
            picture.write_to(&mut file, format).unwrap();
            let png = small_png(&file.into_inner()).unwrap();
            let icon = image::load_from_memory_with_format(&png, image::ImageFormat::Png).unwrap();
            assert_eq!((icon.width(), icon.height()), (ICON_EDGE, ICON_EDGE));
        }
    }
}
