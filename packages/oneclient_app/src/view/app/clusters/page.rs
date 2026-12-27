use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_core::clusters::Cluster;
use oneclient_core::settings::ViewLayout;

use crate::components::{
    AddTile, FilterMenu, FilterOption, IconType, InstanceRow, PAGE_HEADER_HEIGHT_PX, PageHeader,
    ScrollArea, TabItem, WORLD_CARD_HEIGHT_PX, WorldCard, centered_spinner,
};
use crate::hooks::{settled_or_loading, use_active_cluster_id, use_clusters, use_view_state};
use crate::i18n::t;
use crate::routes::Route;
use crate::theme::{PAGE_PADDING_PX, colors, text_size};
use crate::ui::{fixed_grid, window_logical_size};
use crate::utils::{sort_clusters_for_home, version_sort_key};
use crate::view::app::clusters::CreateInstanceModal;

const GAP_PX: f32 = 16.;
const ROW_GAP_PX: f32 = 8.;
const ROW_HEIGHT_PX: f32 = 60.;
const MIN_CARD_WIDTH_PX: f32 = 225.;
const MIN_ROW_WIDTH_PX: f32 = 420.;

#[derive(Clone, Copy, PartialEq)]
pub(crate) enum Filter {
    All,
    OneClient,
    Custom,
    Modpacks,
}

impl Filter {
    pub(crate) const ALL: [Filter; 4] = [
        Filter::All,
        Filter::OneClient,
        Filter::Custom,
        Filter::Modpacks,
    ];

    pub(crate) fn shows(self, section: Filter) -> bool {
        self == Filter::All || self == section
    }

    pub(crate) fn of(cluster: &Cluster) -> Self {
        if !cluster.is_isolated() {
            Filter::OneClient
        } else if cluster.linked_modpack_hash.is_some() {
            Filter::Modpacks
        } else {
            Filter::Custom
        }
    }

    pub(crate) fn label(self) -> &'static str {
        match self {
            Filter::All => t("oneclient.clusters.page.filter.all"),
            Filter::OneClient => "Arete Client",
            Filter::Custom => t("oneclient.clusters.page.filter.custom"),
            Filter::Modpacks => t("oneclient.clusters.page.filter.modpacks"),
        }
    }
}

pub(crate) fn cluster_matches(cluster: &Cluster, loaders: &[String], needle: &str) -> bool {
    (loaders.is_empty() || loaders.contains(&cluster.mc_loader.to_string()))
        && (needle.is_empty()
            || format!(
                "{} {} {}",
                cluster.name, cluster.mc_version, cluster.mc_loader
            )
            .to_lowercase()
            .contains(needle))
}

pub(crate) fn loader_options(clusters: &[Cluster]) -> Vec<String> {
    let mut loaders: Vec<String> = clusters.iter().map(|c| c.mc_loader.to_string()).collect();
    loaders.sort();
    loaders.dedup();
    loaders
}

#[derive(Clone, Copy, PartialEq)]
pub(crate) enum Sort {
    RecentFirst,
    OldestFirst,
    NameAsc,
    NameDesc,
    VersionNewest,
    VersionOldest,
}

impl Sort {
    const ALL: [Sort; 6] = [
        Sort::RecentFirst,
        Sort::OldestFirst,
        Sort::NameAsc,
        Sort::NameDesc,
        Sort::VersionNewest,
        Sort::VersionOldest,
    ];

    fn label(self) -> &'static str {
        match self {
            Sort::RecentFirst => t("oneclient.clusters.page.sort.recent"),
            Sort::OldestFirst => t("oneclient.clusters.page.sort.oldest"),
            Sort::NameAsc => t("oneclient.clusters.page.sort.name_asc"),
            Sort::NameDesc => t("oneclient.clusters.page.sort.name_desc"),
            Sort::VersionNewest => t("oneclient.clusters.page.sort.version_newest"),
            Sort::VersionOldest => t("oneclient.clusters.page.sort.version_oldest"),
        }
    }
}

#[derive(PartialEq)]
pub struct Clusters;

impl Component for Clusters {
    fn render(&self) -> impl IntoElement {
        let mut show_create = use_state(|| false);
        let mut filter = use_state(|| Filter::All);
        let query = use_state(String::new);
        let loaders = use_state(Vec::<String>::new);
        let sort = use_state(|| Sort::RecentFirst);
        let layout = use_view_state("clusters").layout;
        let mut width = use_state(|| window_logical_size().width - 2. * PAGE_PADDING_PX);

        let active_id = use_active_cluster_id();
        let loaded = settled_or_loading(&use_clusters());
        let clusters = sort_clusters_for_home(loaded.unwrap_or_default());

        let tab = *filter.read();
        let needle = query.read().trim().to_lowercase();
        let picked_loaders = loaders.read().clone();
        let found = shown(&clusters.iter().collect::<Vec<_>>(), *sort.read(), |c| {
            tab.shows(Filter::of(c)) && cluster_matches(c, &picked_loaders, &needle)
        });

        let tabs = Filter::ALL.map(|value| {
            TabItem::new(value.label(), tab == value).on_press(move |_| filter.set(value))
        });
        let filters = filter_menu(&loader_options(&clusters), loaders, sort, Some(layout));

        let browse_for = active_id
            .read()
            .or_else(|| clusters.first().map(|cluster| cluster.id));
        let grid = *layout.read() == ViewLayout::Grid;
        let searching = !needle.is_empty() || !picked_loaders.is_empty();
        let mut tiles = Vec::new();
        if !searching && matches!(tab, Filter::All | Filter::Custom) {
            tiles.push(
                AddTile {
                    icon: IconType::Plus,
                    title: t("oneclient.clusters.page.new_instance"),
                    caption: t("oneclient.clusters.page.new_instance.caption"),
                    flat: !grid,
                    on_press: (move |()| show_create.set(true)).into(),
                }
                .into_element(),
            );
        }
        if !searching
            && matches!(tab, Filter::All | Filter::Modpacks)
            && let Some(cluster_id) = browse_for
        {
            tiles.push(
                AddTile {
                    icon: IconType::Download01,
                    title: t("oneclient.clusters.page.import_modpack"),
                    caption: t("oneclient.clusters.page.import_modpack.caption"),
                    flat: !grid,
                    on_press: (move |()| {
                        let _ = RouterContext::get().push(Route::Browser {
                            cluster_id,
                            package_type: "modpack".to_string(),
                            pick_cluster: true,
                        });
                    })
                    .into(),
                }
                .into_element(),
            );
        }

        let width_now = *width.read();
        let content = if clusters.is_empty() {
            centered_spinner(t("oneclient.clusters.page.syncing"))
        } else if found.is_empty() && tiles.is_empty() {
            label()
                .text(t("oneclient.clusters.page.no_matches"))
                .font_size(text_size(14.))
                .color(colors::fg_secondary())
                .into_element()
        } else if grid {
            mosaic(&found, tiles, width_now)
        } else {
            list(&found, tiles, width_now)
        };

        rect()
            .vertical()
            .width(Size::fill())
            .height(Size::fill())
            .overflow(Overflow::Clip)
            .content(Content::Flex)
            .padding(Gaps::new(12., 0., 0., 0.))
            .spacing(20.)
            .child(
                rect()
                    .width(Size::fill())
                    .padding(Gaps::new_symmetric(0., PAGE_PADDING_PX))
                    .child(
                        PageHeader::new(
                            t("oneclient.clusters.page.title"),
                            query,
                            t("oneclient.clusters.page.search"),
                            width_now,
                        )
                        .tabs(tabs)
                        .control(filters),
                    ),
            )
            .child(
                ScrollArea::new()
                    .width(Size::fill())
                    .height(Size::flex(1.0))
                    .padding(Gaps::new(4., PAGE_PADDING_PX, 32., PAGE_PADDING_PX))
                    .child(
                        rect()
                            .width(Size::fill())
                            .on_sized(move |event: Event<SizedEventData>| {
                                let next = event.data().area.width();
                                if (next - *width.peek()).abs() > 0.5 {
                                    width.set(next);
                                }
                            })
                            .child(content),
                    ),
            )
            .maybe_child(create_modal(show_create))
    }
}

/// Cards in rows, where the version you played last gets the room of four
fn mosaic(clusters: &[&Cluster], tiles: Vec<Element>, width: f32) -> Element {
    let columns = columns_for(width, clusters.len() + tiles.len());
    let cell = (width - GAP_PX * (columns - 1) as f32) / columns as f32;

    let big = columns >= 3 && !clusters.is_empty() && clusters.len() + tiles.len() >= 3;
    let mut cells: Vec<Element> = clusters
        .iter()
        .skip(usize::from(big))
        .map(|cluster| WorldCard::new(cluster).into_element())
        .chain(tiles)
        .collect();
    if !big {
        return fixed_grid(cells, columns, WORLD_CARD_HEIGHT_PX, GAP_PX);
    }

    let beside = 2 * (columns - 2);
    let rest = cells.split_off(beside.min(cells.len()));
    rect()
        .vertical()
        .width(Size::fill())
        .spacing(GAP_PX)
        .child(
            rect()
                .horizontal()
                .width(Size::fill())
                .height(Size::px(2. * WORLD_CARD_HEIGHT_PX + GAP_PX))
                .content(Content::Flex)
                .spacing(GAP_PX)
                .child(
                    rect()
                        .key(clusters[0].id)
                        .width(Size::px(2. * cell + GAP_PX))
                        .height(Size::fill())
                        .child(WorldCard::new(clusters[0]).big()),
                )
                .child(rect().width(Size::flex(1.)).child(fixed_grid(
                    cells,
                    columns - 2,
                    WORLD_CARD_HEIGHT_PX,
                    GAP_PX,
                ))),
        )
        .maybe_child(
            (!rest.is_empty()).then(|| fixed_grid(rest, columns, WORLD_CARD_HEIGHT_PX, GAP_PX)),
        )
        .into_element()
}

fn list(clusters: &[&Cluster], tiles: Vec<Element>, width: f32) -> Element {
    let columns = if width >= 2. * MIN_ROW_WIDTH_PX + ROW_GAP_PX {
        2
    } else {
        1
    };
    let rows = clusters
        .iter()
        .map(|cluster| InstanceRow::new(cluster).into_element())
        .chain(tiles)
        .collect();
    fixed_grid(rows, columns, ROW_HEIGHT_PX, ROW_GAP_PX)
}

/// As many columns as fit, but not so many that a few cards leave a hole in the first rows
fn columns_for(width: f32, cards: usize) -> usize {
    let fit = ((width + GAP_PX) / (MIN_CARD_WIDTH_PX + GAP_PX)).floor() as usize;
    fit.clamp(1, 6).min((cards / 2 + 2).max(3))
}

fn create_modal(mut show_create: State<bool>) -> Option<Element> {
    show_create
        .read()
        .then(|| CreateInstanceModal::new(move |()| show_create.set(false)).into_element())
}

pub(crate) fn shown<'a>(
    list: &[&'a Cluster],
    sort: Sort,
    keep: impl Fn(&Cluster) -> bool,
) -> Vec<&'a Cluster> {
    let mut list: Vec<&Cluster> = list.iter().copied().filter(|c| keep(c)).collect();
    match sort {
        Sort::RecentFirst => {}
        Sort::OldestFirst => list.reverse(),
        Sort::NameAsc => list.sort_by_key(|c| c.name.to_lowercase()),
        Sort::NameDesc => list.sort_by_key(|c| std::cmp::Reverse(c.name.to_lowercase())),
        Sort::VersionNewest => {
            list.sort_by(|a, b| compare_versions(&a.mc_version, &b.mc_version, true))
        }
        Sort::VersionOldest => {
            list.sort_by(|a, b| compare_versions(&a.mc_version, &b.mc_version, false))
        }
    }
    list
}

/// Orders Minecraft versions numerically, so `1.21.10` comes after `1.21.2`, and versions that
/// don't parse, like snapshots, go last either way
fn compare_versions(a: &str, b: &str, newest_first: bool) -> std::cmp::Ordering {
    let key = |version: &str| Some(version_sort_key(version)).filter(|key| *key != (0, 0, 0));
    match (key(a), key(b)) {
        (Some(a), Some(b)) if newest_first => b.cmp(&a),
        (Some(a), Some(b)) => a.cmp(&b),
        (Some(_), None) => std::cmp::Ordering::Less,
        (None, Some(_)) => std::cmp::Ordering::Greater,
        (None, None) => std::cmp::Ordering::Equal,
    }
}

/// Sorting, the loaders and, with a `layout`, how the page shows its versions
pub(crate) fn filter_menu(
    available: &[String],
    mut loaders: State<Vec<String>>,
    mut sort: State<Sort>,
    layout: Option<State<ViewLayout>>,
) -> Element {
    let picked = loaders.read().clone();
    let sort_by = *sort.read();

    let menu = FilterMenu::new(!picked.is_empty() || sort_by != Sort::RecentFirst)
        .size(PAGE_HEADER_HEIGHT_PX)
        .section(
            t("oneclient.clusters.page.sort_by"),
            Sort::ALL.map(|option| {
                FilterOption::new(option.label(), sort_by == option, move |()| {
                    sort.set(option)
                })
            }),
        )
        .section(
            t("oneclient.clusters.page.loader"),
            available.iter().map(|loader| {
                let name = loader.clone();
                FilterOption::new(loader.clone(), picked.contains(loader), move |()| {
                    let mut next = loaders.peek().clone();
                    if next.contains(&name) {
                        next.retain(|l| *l != name);
                    } else {
                        next.push(name.clone());
                    }
                    loaders.set(next);
                })
            }),
        );

    match layout {
        Some(mut layout) => {
            let current = *layout.read();
            menu.section(
                t("oneclient.clusters.page.layout"),
                [
                    (ViewLayout::Grid, t("oneclient.clusters.page.layout.grid")),
                    (ViewLayout::List, t("oneclient.clusters.page.layout.list")),
                ]
                .map(|(option, text)| {
                    FilterOption::new(text, current == option, move |()| layout.set(option))
                }),
            )
            .into_element()
        }
        None => menu.into_element(),
    }
}

#[cfg(test)]
mod layout_tests {
    use super::*;

    #[test]
    fn a_wider_page_gets_more_columns() {
        assert_eq!(columns_for(736., 9), 3);
        assert_eq!(columns_for(1136., 9), 4);
        assert_eq!(columns_for(1856., 9), 6);
        assert_eq!(columns_for(400., 9), 1);
    }

    #[test]
    fn a_few_cards_stay_close_together() {
        assert_eq!(columns_for(1856., 3), 3);
        assert_eq!(columns_for(1856., 5), 4);
    }
}

#[cfg(test)]
mod version_sort_tests {
    use super::compare_versions;

    fn sorted(newest_first: bool) -> Vec<&'static str> {
        let mut list = vec![
            "1.21.10", "26.1.2", "1.8.9", "25w14a", "1.21.2", "26.3", "1.21",
        ];
        list.sort_by(|a, b| compare_versions(a, b, newest_first));
        list
    }

    #[test]
    fn versions_sort_by_number_not_by_text() {
        assert_eq!(
            sorted(true),
            [
                "26.3", "26.1.2", "1.21.10", "1.21.2", "1.21", "1.8.9", "25w14a"
            ]
        );
        assert_eq!(
            sorted(false),
            [
                "1.8.9", "1.21", "1.21.2", "1.21.10", "26.1.2", "26.3", "25w14a"
            ]
        );
    }
}
