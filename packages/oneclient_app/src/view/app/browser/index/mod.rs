use std::time::Duration;

use freya::animation::{
    AnimNum, Ease, Function, OnChange, OnCreation, use_animation_with_dependencies,
};
use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_common::domain::GameLoader;
use oneclient_common::parse_mc_version;
use oneclient_common::search::normalize_query;
use oneclient_content::packages::types::ProjectSummary;
use oneclient_content::packages::types::{SearchSide, SearchSort};
use oneclient_content::packages::{ContentType, ProviderId};
use oneclient_core::VersionMetadata;
use oneclient_core::clusters::Cluster;
use oneclient_core::settings::ViewLayout;

use crate::components::{
    Dropdown, Icon, IconType, PageHeader, Pagination, ScrollArea, Segment, SegmentedControl,
    TabItem,
};
use crate::hooks::{
    BROWSE_PAGE_SIZE, BrowserUiState, bundle_overrides_map, bundles_with_status_items,
    category_list, cluster_content_items, content_type_for_slug, pick_version_metadata,
    query_error, search_items, search_pending, search_total, settled_or_loading,
    use_browser_compat, use_browser_state_store, use_browser_type, use_bundle_overrides,
    use_bundles_with_status, use_cluster_content, use_clusters, use_debounced,
    use_package_categories, use_package_search, use_versions, use_view_state, versions_metadata,
};
use crate::hooks::{SearchOverride, use_cluster};
use crate::i18n::{t, tf};
use crate::layout::replace_route;
use crate::routes::Route;
use crate::theme::{PAGE_PADDING_PX, colors, pill, text_size};
use crate::ui::{grid_columns_for_width, window_logical_size};
use crate::view::app::cluster::supports_datapacks;
use crate::view::app::clusters::ClusterPickerButton;

use super::{
    EnableButton, EnableVariant, InstallSource, Installed, ModpackVersionPrompt, PackageBanner,
    Thumbnail, WorldInstallPrompt, install_pick, installed_map, minecraft_choices,
    preferred_version, uses_loader, versions_request,
};
use crate::utils::abbreviate_number;

mod cards;
mod override_modal;
mod sidebar;
mod skeletons;
use cards::{empty_state, grid_row, list_row};
use override_modal::OverrideButton;
pub(super) use override_modal::summary as override_summary;
use sidebar::CategorySidebar;
use skeletons::{SkeletonListRow, skeleton_grid_row};

const SCROLLBAR_GUTTER: f32 = 18.;
const SIDEBAR_W: f32 = 220.;
const TOOLBAR_H: f32 = 36.;
const PICKER_W: f32 = 132.;
/// Room next to the sidebar for everything in the toolbar
const ONE_LINE_TOOLBAR_W: f32 = 880.;
const PROVIDER_LABELS_W: f32 = 860.;
const CARD_H: f32 = 232.;
const BANNER_H: f32 = 76.;
const CARD_ICON: f32 = 46.;
/// How far the package icon drops past the banner into the card body
const CARD_ICON_OVERHANG: f32 = 14.;
const MAX_CARD_W: f32 = 300.;
const LIST_ROW_H: f32 = 78.;
const GRID_SPACING: f32 = 16.;
const LIST_SPACING: f32 = 8.;
const SEARCH_DEBOUNCE_MS: u64 = 250;

fn sorts() -> [(SearchSort, &'static str); 4] {
    [
        (
            SearchSort::Relevance,
            t("oneclient.browser.index.sort.relevance"),
        ),
        (
            SearchSort::Downloads,
            t("oneclient.browser.index.sort.downloads"),
        ),
        (SearchSort::Newest, t("oneclient.browser.index.sort.newest")),
        (
            SearchSort::Updated,
            t("oneclient.browser.index.sort.updated"),
        ),
    ]
}

fn loaders() -> [(Option<GameLoader>, &'static str); 4] {
    [
        (None, t("oneclient.browser.index.loader.any")),
        (Some(GameLoader::Fabric), "Fabric"),
        (Some(GameLoader::Forge), "Forge"),
        (Some(GameLoader::NeoForge), "NeoForge"),
    ]
}

fn sides() -> [(Option<SearchSide>, &'static str); 4] {
    [
        (None, t("oneclient.browser.index.side.any")),
        (
            Some(SearchSide::Client),
            t("oneclient.browser.index.side.client"),
        ),
        (
            Some(SearchSide::Server),
            t("oneclient.browser.index.side.server"),
        ),
        (
            Some(SearchSide::Both),
            t("oneclient.browser.index.side.both"),
        ),
    ]
}

fn browse_types() -> [(&'static str, &'static str); 5] {
    [
        ("mod", t("oneclient.browser.index.type.mods")),
        ("texture", t("oneclient.browser.index.type.textures")),
        ("shader", t("oneclient.browser.index.type.shaders")),
        ("datapack", t("oneclient.browser.index.type.datapacks")),
        ("modpack", t("oneclient.browser.index.type.modpacks")),
    ]
}

const DATAPACK_SLUG: &str = "datapack";
const TEXTURE_SLUG: &str = "texture";
const LOADER_SLUGS: [&str; 2] = ["mod", "shader"];

pub(crate) fn browsable_type(package_type: &str, cluster: &Cluster) -> String {
    if cluster.lacks_mod_loader() {
        let unsupported = LOADER_SLUGS.contains(&package_type)
            || (package_type == DATAPACK_SLUG && !supports_datapacks(&cluster.mc_version));
        return if unsupported {
            TEXTURE_SLUG
        } else {
            package_type
        }
        .to_string();
    }
    if package_type == DATAPACK_SLUG && !supports_datapacks(&cluster.mc_version) {
        browse_types()[0].0.to_string()
    } else {
        package_type.to_string()
    }
}

pub(super) fn state_key(cluster_id: i64, package_type: &str, pick_cluster: bool) -> String {
    if pick_cluster && content_type_for_slug(package_type) == ContentType::Modpack {
        package_type.to_string()
    } else {
        format!("{cluster_id}:{package_type}")
    }
}

pub(crate) fn encode_package_id(provider: ProviderId, id: &str) -> String {
    format!("{}:{}", provider as u8, id)
}

#[derive(PartialEq)]
pub struct Browser {
    pub cluster_id: i64,
    pub package_type: String,
    /// Entered from the navbar so the cluster to install into is picked here
    pub pick_cluster: bool,
}

impl Component for Browser {
    fn render(&self) -> impl IntoElement {
        let mut last_type = use_browser_type();
        use_side_effect_with_deps(&self.package_type, move |package_type| {
            last_type.set_if_modified(package_type.clone());
        });

        let redirect = use_cluster(self.cluster_id)
            .filter(Cluster::lacks_mod_loader)
            .map(|c| browsable_type(&self.package_type, &c))
            .filter(|package_type| *package_type != self.package_type)
            .map(|package_type| Route::Browser {
                cluster_id: self.cluster_id,
                package_type,
                pick_cluster: self.pick_cluster,
            });
        use_side_effect_with_deps(&redirect, move |redirect: &Option<Route>| {
            if let Some(route) = redirect.clone() {
                replace_route(route);
            }
        });

        BrowserBody {
            cluster_id: self.cluster_id,
            package_type: self.package_type.clone(),
            pick_cluster: self.pick_cluster,
            key: DiffKey::None,
        }
        .key((
            self.cluster_id,
            self.package_type.as_str(),
            self.pick_cluster,
        ))
    }
}

#[derive(PartialEq)]
struct BrowserBody {
    cluster_id: i64,
    package_type: String,
    pick_cluster: bool,
    key: DiffKey,
}

impl KeyExt for BrowserBody {
    fn key_mut(&mut self) -> &mut DiffKey {
        &mut self.key
    }
}

impl Component for BrowserBody {
    fn render(&self) -> impl IntoElement {
        let cluster_id = self.cluster_id;
        let package_type = self.package_type.clone();
        let content_type = content_type_for_slug(&package_type);
        let cluster_modpacks = content_type == ContentType::Modpack && !self.pick_cluster;

        let store = use_browser_state_store();
        let state_key = state_key(cluster_id, &package_type, self.pick_cluster);
        let saved = store.peek().get(&state_key).cloned().unwrap_or_default();

        let mut query = use_state(|| saved.query.clone());
        let mut provider = use_state(|| saved.provider);
        let view_mode = use_view_state(&format!("browser.{package_type}")).layout;
        let compatible_only = use_browser_compat();
        let mut selected_categories = use_state(|| saved.categories.clone());
        let sort = use_state(|| saved.sort);
        let mut loader = use_state(|| saved.loader);
        let mut side = use_state(|| saved.side);
        let mut search_override = use_state(|| saved.search_override.clone());
        let page = use_state(|| saved.page);

        {
            let mut store = store;
            let key = state_key.clone();
            use_side_effect(move || {
                let snapshot = BrowserUiState {
                    query: query.read().clone(),
                    provider: *provider.read(),
                    categories: selected_categories.read().clone(),
                    sort: *sort.read(),
                    loader: *loader.read(),
                    side: *side.read(),
                    search_override: search_override.read().clone(),
                    page: *page.read(),
                };
                store.write().insert(key.clone(), snapshot);
            });
        }

        // Debounce the search query so typing doesn't fire a request per keystroke
        let debounced_query = use_debounced(
            query.read().clone(),
            Duration::from_millis(SEARCH_DEBOUNCE_MS),
        );

        let cluster = use_cluster(cluster_id);
        let compat = *compatible_only.read();
        // Every site has its own categories so one picked on the other finds nothing and can't be seen
        let mut categories_from = use_state(|| saved.provider);
        if *categories_from.peek() != *provider.read() {
            categories_from.set(*provider.peek());
            selected_categories.set(Vec::new());
        }
        let cats = selected_categories.read().clone();

        let targets_cluster = content_type != ContentType::Modpack;
        let overridden = search_override.read().clone().filter(|_| !cluster_modpacks);
        let compat_cluster = cluster
            .as_ref()
            .filter(|_| compat && (targets_cluster || cluster_modpacks) && overridden.is_none());
        let game_versions = match &overridden {
            Some(o) => o.version.clone().into_iter().collect(),
            None => compat_cluster
                .map(|c| vec![c.mc_version.clone()])
                .unwrap_or_default(),
        };
        let loader_fixed = overridden.is_some()
            || compat_cluster.is_some_and(|c| {
                content_type == ContentType::Mod || (cluster_modpacks && c.mc_loader.is_modded())
            });
        let loader_filterable = uses_loader(content_type) && !loader_fixed;
        let picked_loader = (*loader.read()).filter(|_| loader_filterable);
        let loaders = match (&overridden, compat_cluster) {
            (Some(o), _) => o
                .loader
                .filter(|_| uses_loader(content_type))
                .into_iter()
                .collect(),
            (None, Some(c)) if loader_fixed => vec![c.mc_loader],
            _ => picked_loader.into_iter().collect(),
        };
        let curseforge_blocked = loader_fixed && loaders.contains(&GameLoader::Ornithe);
        if curseforge_blocked && *provider.peek() == ProviderId::CurseForge {
            provider.set(ProviderId::Modrinth);
        }
        let provider_id = *provider.read();
        let side_filterable =
            content_type == ContentType::Mod && provider_id == ProviderId::Modrinth;
        let picked_side = (*side.read()).filter(|_| side_filterable);

        let mut page_state = page;
        // Normalised like the search key so a query differing only by a space does not reset the page
        let sort_by = *sort.read();
        let signature = format!(
            "{provider_id:?}|{}|{compat}|{}|{sort_by:?}|{picked_loader:?}|{picked_side:?}|{overridden:?}",
            normalize_query(&debounced_query.read()).to_lowercase(),
            cats.join(",")
        );
        let mut last_signature = use_state(|| signature.clone());
        if *last_signature.peek() != signature {
            last_signature.set(signature);
            if *page_state.peek() != 0 {
                page_state.set(0);
            }
        }

        let search = use_package_search(
            provider_id,
            content_type,
            debounced_query.read().clone(),
            game_versions,
            loaders,
            cats.clone(),
            sort_by,
            picked_side,
            *page.read(),
        );
        let categories_query = use_package_categories(provider_id, content_type);
        let all_categories = category_list(&categories_query);

        let installed = installed_map(
            cluster_content_items(&use_cluster_content(cluster_id, content_type)),
            &bundles_with_status_items(&use_bundles_with_status(cluster_id)),
            &bundle_overrides_map(&use_bundle_overrides(cluster_id)),
        );
        let installed = if matches!(content_type, ContentType::DataPack | ContentType::Modpack) {
            Default::default()
        } else {
            installed
        };

        let packages = search_items(&search);
        let total = search_total(&search);
        let pending = search_pending(&search);
        let current_page = *page.read();

        // A page switch reports no total until it settles holding the last count keeps the pager in place
        let live_pages = (total > 0).then(|| total.div_ceil(BROWSE_PAGE_SIZE).max(1));
        let mut settled_pages = use_state(|| live_pages);
        if !pending {
            settled_pages.set_if_modified(live_pages);
        }
        let pages = if pending {
            *settled_pages.read()
        } else {
            live_pages
        };

        let mode = *view_mode.read();

        let mut grid_width = use_state(|| 0f32);
        let mut page_width = use_state(|| window_logical_size().width - 2. * PAGE_PADDING_PX);
        let cols = grid_columns_for_width(
            (*grid_width.read() - SCROLLBAR_GUTTER).max(0.),
            MAX_CARD_W,
            GRID_SPACING,
        );

        let fade_dep = (current_page, packages.is_empty(), pending, mode);
        let fade = use_animation_with_dependencies(&fade_dep, |conf, _| {
            conf.on_creation(OnCreation::Run);
            conf.on_change(OnChange::Rerun);
            AnimNum::new(0., 1.)
                .time(240)
                .ease(Ease::Out)
                .function(Function::Cubic)
        });
        let fade_opacity = fade.read().value();

        let sa = ScrollArea::new()
            .reset_key(current_page as u64)
            .padding(Gaps::new(0., SCROLLBAR_GUTTER, 0., 0.));

        let pkg = package_type.clone();
        let ovr = overridden.clone().or_else(|| {
            picked_loader
                .filter(|_| content_type == ContentType::Modpack)
                .map(|loader| SearchOverride {
                    loader: Some(loader),
                    version: None,
                })
        });
        let results = if !packages.is_empty() {
            match mode {
                ViewLayout::Grid => {
                    let rows: Vec<Vec<ProjectSummary>> =
                        packages.chunks(cols).map(|c| c.to_vec()).collect();

                    sa.lazy(rows.len(), CARD_H, GRID_SPACING, move |i| {
                        grid_row(
                            rows[i].clone(),
                            cluster_id,
                            &pkg,
                            &installed,
                            cols,
                            cluster_modpacks,
                            ovr.clone(),
                        )
                        .into_element()
                    })
                }
                ViewLayout::List => sa.lazy(packages.len(), LIST_ROW_H, LIST_SPACING, move |i| {
                    list_row(
                        packages[i].clone(),
                        cluster_id,
                        &pkg,
                        &installed,
                        cluster_modpacks,
                        ovr.clone(),
                    )
                    .into_element()
                }),
            }
        } else if pending {
            match mode {
                ViewLayout::Grid => {
                    let rows = BROWSE_PAGE_SIZE.div_ceil(cols);
                    sa.lazy(rows, CARD_H, GRID_SPACING, move |_| {
                        skeleton_grid_row(cols).into_element()
                    })
                }
                ViewLayout::List => sa.lazy(BROWSE_PAGE_SIZE, LIST_ROW_H, LIST_SPACING, |_| {
                    SkeletonListRow.into_element()
                }),
            }
        } else {
            let empty = if query_error(&search).is_some() {
                empty_state(
                    t("oneclient.browser.index.failed"),
                    Some((
                        t("oneclient.common.retry"),
                        (move |()| search.invalidate()).into(),
                    )),
                )
            } else {
                let filtered = !debounced_query.read().trim().is_empty()
                    || !cats.is_empty()
                    || picked_loader.is_some()
                    || picked_side.is_some()
                    || overridden.is_some();
                empty_state(
                    t("oneclient.browser.index.no_results"),
                    filtered.then(|| {
                        (
                            t("oneclient.browser.index.clear_filters"),
                            (move |()| {
                                query.set(String::new());
                                selected_categories.set(Vec::new());
                                loader.set(None);
                                side.set(None);
                                search_override.set(None);
                            })
                            .into(),
                        )
                    }),
                )
            };
            sa.children([empty.into_element()])
        }
        .into_element();

        let width = *page_width.read();
        let picker = if self.pick_cluster {
            Some(
                ClusterPicker {
                    cluster_id,
                    package_type: package_type.clone(),
                    disabled: !targets_cluster,
                }
                .into_element(),
            )
        } else {
            // Without the picker the cluster is fixed so the same pill is read-only
            cluster
                .as_ref()
                .filter(|_| targets_cluster || cluster_modpacks)
                .map(|cluster| {
                    let verb = if cluster_modpacks {
                        t("oneclient.browser.index.target.adding")
                    } else {
                        t("oneclient.browser.index.target.installing")
                    };
                    target_pill(verb, &cluster.name).into_element()
                })
        };
        let overrides = (!cluster_modpacks).then(|| OverrideButton {
            content_type,
            search_override,
            picked_loader,
            cluster: cluster
                .as_ref()
                .filter(|_| targets_cluster)
                .map(|c| (c.mc_loader, c.mc_version.clone())),
        });

        rect()
            .vertical()
            .width(Size::fill())
            .height(Size::fill())
            .overflow(Overflow::Clip)
            .content(Content::Flex)
            .padding(Gaps::new(
                if self.pick_cluster { 12. } else { 4. },
                PAGE_PADDING_PX,
                20.,
                PAGE_PADDING_PX,
            ))
            .spacing(16.)
            .on_sized(move |event: Event<SizedEventData>| {
                let next = event.data().area.width() - 2. * PAGE_PADDING_PX;
                if (next - *page_width.peek()).abs() > 0.5 {
                    page_width.set(next);
                }
            })
            .child(
                PageHeader::new(
                    t("oneclient.browser.index.title"),
                    query,
                    t("oneclient.browser.index.search"),
                    width,
                )
                .tabs(type_tabs(
                    cluster_id,
                    &package_type,
                    self.pick_cluster,
                    cluster.as_ref(),
                )),
            )
            .child(
                rect()
                    .horizontal()
                    .width(Size::fill())
                    .height(Size::flex(1.0))
                    .content(Content::Flex)
                    .spacing(24.)
                    .child(
                        rect()
                            .vertical()
                            .width(Size::px(SIDEBAR_W))
                            .height(Size::fill())
                            .content(Content::Flex)
                            .spacing(18.)
                            .maybe_child(picker)
                            .maybe_child((!all_categories.is_empty()).then(|| CategorySidebar {
                                categories: all_categories,
                                selected: selected_categories,
                            })),
                    )
                    .child(
                        rect()
                            .vertical()
                            .content(Content::Flex)
                            .width(Size::flex(1.0))
                            .height(Size::fill())
                            .spacing(14.)
                            .child(toolbar(
                                width - SIDEBAR_W >= ONE_LINE_TOOLBAR_W,
                                width >= PROVIDER_LABELS_W,
                                overrides,
                                provider,
                                curseforge_blocked,
                                sort,
                                loader_filterable.then_some(loader),
                                side_filterable.then_some(side),
                                view_mode,
                            ))
                            .child(
                                rect()
                                    .width(Size::fill())
                                    .height(Size::flex(1.0))
                                    .child(results)
                                    .opacity(fade_opacity)
                                    .on_sized(move |event: Event<SizedEventData>| {
                                        let w = event.data().area.width();
                                        if (w - *grid_width.peek()).abs() > 0.5 {
                                            *grid_width.write() = w;
                                        }
                                    }),
                            )
                            .maybe_child(pages.map(|pages| {
                                rect()
                                    .width(Size::fill())
                                    .child(Pagination::new(page, pages).enabled(!pending))
                                    // Nothing instead of an old count while a page is loading
                                    .maybe_child((!pending).then(|| result_count(total)))
                            })),
                    ),
            )
    }

    fn render_key(&self) -> DiffKey {
        self.key.clone().or(self.default_key())
    }
}

/// Reads like the cluster dropdown so a fixed target doesn't look like a missing control
fn target_pill(verb: &'static str, name: &str) -> impl IntoElement {
    rect()
        .horizontal()
        .width(Size::fill())
        .cross_align(Alignment::Center)
        .height(Size::px(TOOLBAR_H))
        .spacing(6.)
        .padding(Gaps::new_symmetric(0., 14.))
        .corner_radius(pill())
        .background(colors::ghost_overlay())
        .child(
            label()
                .text(verb)
                .font_size(text_size(12.))
                .color(colors::fg_secondary()),
        )
        .child(
            label()
                .text(name.to_string())
                .font_size(text_size(12.))
                .max_lines(1)
                .color(colors::fg_primary()),
        )
}

fn result_count(total: usize) -> impl IntoElement {
    let text = if total == 1 {
        "oneclient.browser.index.summary.one"
    } else {
        "oneclient.browser.index.summary"
    };

    rect()
        .position(Position::new_absolute().left(0.).top(0.))
        .height(Size::px(32.))
        .main_align(Alignment::Center)
        .interactive(false)
        .child(
            label()
                .text(tf(text, &[&abbreviate_number(total as u64)]))
                .font_size(text_size(13.))
                .color(colors::fg_secondary()),
        )
}

/// Where the results come from and how they are sorted, on two lines when there is little room
#[allow(clippy::too_many_arguments)]
fn toolbar(
    one_line: bool,
    provider_labels: bool,
    overrides: Option<OverrideButton>,
    provider: State<ProviderId>,
    curseforge_blocked: bool,
    sort: State<SearchSort>,
    loader: Option<State<Option<GameLoader>>>,
    side: Option<State<Option<SearchSide>>>,
    view_mode: State<ViewLayout>,
) -> impl IntoElement {
    let source = rect()
        .horizontal()
        .cross_align(Alignment::Center)
        .spacing(8.)
        .child(
            SegmentedControl::new(provider)
                .no_tint()
                .height(TOOLBAR_H)
                .segments(ProviderId::REMOTE_PROVIDERS.iter().map(move |provider| {
                    let mut segment = Segment::new(*provider).icon(IconType::from(*provider));
                    if curseforge_blocked && *provider == ProviderId::CurseForge {
                        segment = segment
                            .disabled(true)
                            .tooltip(t("oneclient.browser.index.curseforge_blocked"));
                    }
                    if provider_labels {
                        segment.label(provider.to_string())
                    } else {
                        segment
                    }
                })),
        )
        .maybe_child(overrides);
    let order = rect()
        .horizontal()
        .cross_align(Alignment::Center)
        .spacing(8.)
        .maybe_child(side.map(|side| SidePicker { side }))
        .maybe_child(loader.map(|loader| LoaderPicker { loader }))
        .child(SortPicker { sort })
        .child(
            SegmentedControl::new(view_mode)
                .height(TOOLBAR_H)
                .equal_width(32.)
                .icon_size(15.)
                .segment(Segment::new(ViewLayout::Grid).icon(IconType::DotsGrid))
                .segment(Segment::new(ViewLayout::List).icon(IconType::LayoutTop)),
        );

    if one_line {
        rect()
            .horizontal()
            .width(Size::fill())
            .content(Content::Flex)
            .cross_align(Alignment::Center)
            .child(source)
            .child(rect().width(Size::flex(1.0)))
            .child(order)
    } else {
        rect()
            .vertical()
            .width(Size::fill())
            .spacing(8.)
            .child(source)
            .child(order)
    }
}

#[derive(PartialEq)]
struct SortPicker {
    sort: State<SearchSort>,
}

impl Component for SortPicker {
    fn render(&self) -> impl IntoElement {
        let mut sort = self.sort;
        let current = *sort.read();

        let labels: Vec<String> = sorts().iter().map(|(_, l)| (*l).to_string()).collect();
        let selected = sorts()
            .iter()
            .find(|(s, _)| *s == current)
            .map_or(t("oneclient.browser.index.sort.relevance"), |(_, l)| *l);

        Dropdown::new(selected, labels)
            .width(Size::px(PICKER_W))
            .height(Size::px(TOOLBAR_H))
            .leading(
                Icon::new(IconType::Sliders04)
                    .size(13.)
                    .color(colors::fg_secondary()),
            )
            .on_select(move |idx: usize| {
                if let Some((picked, _)) = sorts().get(idx) {
                    sort.set(*picked);
                }
            })
    }
}

#[derive(PartialEq)]
struct LoaderPicker {
    loader: State<Option<GameLoader>>,
}

impl Component for LoaderPicker {
    fn render(&self) -> impl IntoElement {
        let mut loader = self.loader;
        let current = *loader.read();

        let labels: Vec<String> = loaders().iter().map(|(_, l)| (*l).to_string()).collect();
        let selected = loaders()
            .iter()
            .find(|(l, _)| *l == current)
            .map_or(t("oneclient.browser.index.loader.any"), |(_, l)| *l);

        Dropdown::new(selected, labels)
            .width(Size::px(PICKER_W))
            .height(Size::px(TOOLBAR_H))
            .on_select(move |idx: usize| {
                if let Some((picked, _)) = loaders().get(idx) {
                    loader.set(*picked);
                }
            })
    }
}

#[derive(PartialEq)]
struct SidePicker {
    side: State<Option<SearchSide>>,
}

impl Component for SidePicker {
    fn render(&self) -> impl IntoElement {
        let mut side = self.side;
        let current = *side.read();

        let labels: Vec<String> = sides().iter().map(|(_, l)| (*l).to_string()).collect();
        let selected = sides()
            .iter()
            .find(|(s, _)| *s == current)
            .map_or(t("oneclient.browser.index.side.any"), |(_, l)| *l);

        Dropdown::new(selected, labels)
            .width(Size::px(PICKER_W))
            .height(Size::px(TOOLBAR_H))
            .tooltip(t("oneclient.browser.index.side.tooltip"))
            .on_select(move |idx: usize| {
                if let Some((picked, _)) = sides().get(idx) {
                    side.set(*picked);
                }
            })
    }
}

/// Falls back to the bare version while the manifest hasn't arrived or doesn't cover it
fn version_name(metadata: &[VersionMetadata], cluster: &Cluster) -> String {
    if cluster.user_created {
        return cluster.default_name();
    }
    parse_mc_version(&cluster.mc_version)
        .and_then(|parsed| {
            pick_version_metadata(
                metadata,
                parsed.major,
                parsed.key(),
                Some(cluster.mc_loader),
            )
        })
        .map(|m| m.name)
        .unwrap_or_else(|| cluster.mc_version.clone())
}

fn type_tabs(
    cluster_id: i64,
    current: &str,
    pick_cluster: bool,
    cluster: Option<&Cluster>,
) -> Vec<TabItem> {
    let datapacks = cluster.is_none_or(|c| supports_datapacks(&c.mc_version));
    let mod_loader = cluster.is_none_or(|c| !c.lacks_mod_loader());

    browse_types()
        .into_iter()
        .filter(|(slug, _)| datapacks || *slug != DATAPACK_SLUG)
        .filter(|(slug, _)| mod_loader || !LOADER_SLUGS.contains(slug))
        .map(|(slug, title)| {
            let active = slug == current;
            let tab = TabItem::new(title, active);
            if active {
                return tab;
            }
            let route = Route::Browser {
                cluster_id,
                package_type: slug.to_string(),
                pick_cluster,
            };
            tab.on_press(move |_| {
                let _ = RouterContext::get().push(route.clone());
            })
        })
        .collect()
}

/// The choice lives in the route so back and forward keep the cluster being browsed
#[derive(PartialEq)]
struct ClusterPicker {
    cluster_id: i64,
    package_type: String,
    disabled: bool,
}

impl Component for ClusterPicker {
    fn render(&self) -> impl IntoElement {
        let clusters = settled_or_loading(&use_clusters()).unwrap_or_default();
        let metadata = versions_metadata(&use_versions()).unwrap_or_default();
        let selected = clusters
            .iter()
            .find(|c| c.id == self.cluster_id)
            .map(|c| format!("{}, {}", c.name, version_name(&metadata, c)))
            .unwrap_or_else(|| t("oneclient.browser.index.select_version").to_string());

        let package_type = self.package_type.clone();
        let from_key = state_key(self.cluster_id, &package_type, true);
        let mut store = use_browser_state_store();

        ClusterPickerButton {
            label: selected,
            selected: Some(self.cluster_id),
            only: None,
            width: Size::fill(),
            height: TOOLBAR_H,
            disabled: self.disabled,
            on_pick: (move |cluster: Cluster| {
                let to_type = browsable_type(&package_type, &cluster);
                let carried = (to_type == package_type)
                    .then(|| store.peek().get(&from_key).cloned())
                    .flatten();
                if let Some(saved) = carried {
                    store.write().insert(
                        state_key(cluster.id, &to_type, true),
                        BrowserUiState { page: 0, ..saved },
                    );
                }
                replace_route(Route::Browser {
                    cluster_id: cluster.id,
                    package_type: to_type,
                    pick_cluster: true,
                });
            })
            .into(),
        }
    }
}
