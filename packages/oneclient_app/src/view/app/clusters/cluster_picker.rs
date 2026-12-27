use freya::prelude::*;
use oneclient_core::clusters::Cluster;

use super::page::{Filter, Sort, cluster_matches, filter_menu, loader_options, shown};
use crate::components::{
    Button, Icon, IconType, OVERLAY_BASE_LEVEL, OverlayPopup, PAGE_HEADER_HEIGHT_PX, ScrollArea,
    TabBar, TabItem, VersionCard, centered_spinner, search_field,
};
use crate::hooks::{settled_or_loading, use_clusters};
use crate::i18n::t;
use crate::theme::{colors, pill, rounded, text_size};
use crate::ui::border_all_color;
use crate::utils::sort_clusters_for_home;

const DIALOG_W: f32 = 820.;
const DIALOG_PADDING_X: f32 = 22.;
const INLINE_SEARCH_MIN_W: f32 = 640.;
const MAX_COLUMNS: usize = 3;
const CARD_MIN_W: f32 = 200.;
const CARD_H: f32 = 150.;
const CARD_GAP: f32 = 10.;
const SEARCH_W: f32 = 210.;

#[derive(PartialEq)]
pub struct ClusterPickerButton {
    pub label: String,
    pub selected: Option<i64>,
    pub only: Option<Vec<i64>>,
    pub width: Size,
    pub height: f32,
    pub disabled: bool,
    pub on_pick: EventHandler<Cluster>,
}

impl Component for ClusterPickerButton {
    fn render(&self) -> impl IntoElement {
        let mut open = use_state(|| false);
        let mut hovered = use_state(|| false);
        let a11y_id = use_a11y();
        let focus = use_focus(a11y_id);
        let on_pick = self.on_pick.clone();
        let disabled = self.disabled;

        rect()
            .width(self.width.clone())
            .child(
                rect()
                    .horizontal()
                    .width(Size::fill())
                    .content(Content::Flex)
                    .cross_align(Alignment::Center)
                    .height(Size::px(self.height))
                    .spacing(8.)
                    .padding(Gaps::new_symmetric(0., 14.))
                    .corner_radius(pill())
                    .background(if *hovered.read() {
                        colors::ghost_overlay_hover()
                    } else {
                        colors::ghost_overlay()
                    })
                    .maybe(focus().is_focused(), |el| {
                        el.border(border_all_color(1., colors::brand()))
                    })
                    .cursor(if disabled {
                        CursorIcon::NotAllowed
                    } else {
                        CursorIcon::Pointer
                    })
                    .a11y_id(a11y_id)
                    .a11y_focusable(!disabled)
                    .a11y_role(AccessibilityRole::Button)
                    .maybe(disabled, |el| el.opacity(colors::disabled_opacity()))
                    .maybe(!disabled, |el| {
                        el.on_pointer_enter(move |_| hovered.set(true))
                            .on_pointer_leave(move |_| hovered.set(false))
                            .on_press(move |_| open.set(true))
                    })
                    .child(
                        label()
                            .text(self.label.clone())
                            .font_size(text_size(12.))
                            .width(Size::flex(1.))
                            .max_lines(1)
                            .text_overflow(TextOverflow::Ellipsis)
                            .color(colors::fg_primary()),
                    )
                    .child(
                        Icon::new(IconType::ChevronDown)
                            .size(13.)
                            .color(colors::fg_secondary()),
                    ),
            )
            .maybe_child(open.read().then(|| {
                ClusterPickerModal {
                    selected: self.selected,
                    only: self.only.clone(),
                    on_close: (move |()| open.set(false)).into(),
                    on_pick: (move |cluster: Cluster| {
                        open.set(false);
                        on_pick.call(cluster);
                    })
                    .into(),
                }
                .into_element()
            }))
    }
}

#[derive(PartialEq)]
pub struct ClusterPickerModal {
    pub selected: Option<i64>,
    pub only: Option<Vec<i64>>,
    pub on_pick: EventHandler<Cluster>,
    pub on_close: EventHandler<()>,
}

impl Component for ClusterPickerModal {
    fn render(&self) -> impl IntoElement {
        let loaded = settled_or_loading(&use_clusters());
        let loading = loaded.is_none();
        let mut clusters = sort_clusters_for_home(loaded.unwrap_or_default());
        if let Some(only) = &self.only {
            clusters.retain(|c| only.contains(&c.id));
        }
        let mut category = use_state(|| Filter::All);
        let current = *category.read();
        let query = use_state(String::new);
        let loaders = use_state(Vec::<String>::new);
        let sort = use_state(|| Sort::RecentFirst);
        let mut content_w = use_state(|| DIALOG_W - 2. * DIALOG_PADDING_X);

        let needle = query.read().trim().to_lowercase();
        let picked_loaders = loaders.read().clone();
        let matches = |c: &Cluster| cluster_matches(c, &picked_loaders, &needle);
        let available_loaders = loader_options(&clusters);

        let tabs = Filter::ALL
            .into_iter()
            .filter(|f| *f == Filter::All || clusters.iter().any(|c| Filter::of(c) == *f))
            .map(|f| TabItem::new(f.label(), f == current).on_press(move |_| category.set(f)));

        let found: Vec<Cluster> = shown(&clusters.iter().collect::<Vec<_>>(), *sort.read(), |c| {
            current.shows(Filter::of(c)) && matches(c)
        })
        .into_iter()
        .cloned()
        .collect();

        let selected = self.selected;
        let on_pick = self.on_pick.clone();
        let body = if loading {
            centered_spinner(t("oneclient.clusters.picker.loading"))
        } else if found.is_empty() {
            label()
                .text(t("oneclient.clusters.picker.empty"))
                .font_size(text_size(13.))
                .color(colors::fg_secondary())
                .into_element()
        } else {
            ScrollArea::new()
                .width(Size::fill())
                .height(Size::fill())
                .lazy_grid(
                    found.len(),
                    CARD_H,
                    CARD_GAP,
                    CARD_MIN_W,
                    MAX_COLUMNS,
                    move |idx| {
                        let cluster = &found[idx];
                        let on_pick = on_pick.clone();
                        let picked = cluster.clone();
                        VersionCard::new(cluster, Some(cluster.id) == selected, move |_| {
                            on_pick.call(picked.clone())
                        })
                        .into_element()
                    },
                )
                .into_element()
        };

        let close = self.on_close.clone();
        let outside = self.on_close.clone();
        let inline_search = *content_w.read() >= INLINE_SEARCH_MIN_W;

        let filters = rect()
            .horizontal()
            .cross_align(Alignment::Center)
            .spacing(8.)
            .child(filter_menu(&available_loaders, loaders, sort, None))
            .child(
                Button::new()
                    .ghost()
                    .icon()
                    .on_press(move |_| close.call(()))
                    .child(
                        Icon::new(IconType::XClose)
                            .size(16.)
                            .color(colors::fg_secondary()),
                    ),
            )
            .into_element();

        OverlayPopup::new()
            .overlay_level(OVERLAY_BASE_LEVEL + 2)
            .on_close(self.on_close.clone())
            .child(
                rect()
                    .width(Size::window_percent(100.))
                    .height(Size::window_percent(100.))
                    .center()
                    .on_press(move |e: Event<PressEventData>| {
                        e.stop_propagation();
                        outside.call(());
                    })
                    .child(
                        rect()
                            .vertical()
                            .width(Size::px(DIALOG_W))
                            .height(Size::Inner)
                            .max_width(Size::window_percent(95.))
                            .max_height(Size::window_percent(85.))
                            .padding(Gaps::new_all(DIALOG_PADDING_X))
                            .spacing(14.)
                            .corner_radius(rounded(16.))
                            .background(colors::page())
                            .border(border_all_color(1., colors::component_border()))
                            .on_press(|e: Event<PressEventData>| e.stop_propagation())
                            .on_sized(move |e: Event<SizedEventData>| {
                                let w = e.data().area.width() - 2. * DIALOG_PADDING_X;
                                if (w - *content_w.peek()).abs() > 0.5 {
                                    *content_w.write() = w;
                                }
                            })
                            .child(
                                rect()
                                    .horizontal()
                                    .width(Size::fill())
                                    .height(Size::px(PAGE_HEADER_HEIGHT_PX))
                                    .cross_align(Alignment::Center)
                                    .content(Content::Flex)
                                    .spacing(8.)
                                    .child(
                                        TabBar::new()
                                            .width(Size::auto())
                                            .height(Size::fill())
                                            .font_size(14.)
                                            .tabs(tabs),
                                    )
                                    .child(rect().width(Size::flex(1.)))
                                    .maybe_child(inline_search.then(|| {
                                        search_field(
                                            query,
                                            t("oneclient.clusters.page.search"),
                                            Size::px(SEARCH_W),
                                            PAGE_HEADER_HEIGHT_PX,
                                        )
                                    }))
                                    .maybe_child(inline_search.then(|| filters.clone())),
                            )
                            .maybe_child((!inline_search).then(|| {
                                rect()
                                    .horizontal()
                                    .width(Size::fill())
                                    .content(Content::Flex)
                                    .spacing(8.)
                                    .child(search_field(
                                        query,
                                        t("oneclient.clusters.page.search"),
                                        Size::flex(1.),
                                        PAGE_HEADER_HEIGHT_PX,
                                    ))
                                    .child(filters)
                                    .into_element()
                            }))
                            .child(
                                rect()
                                    .width(Size::fill())
                                    .height(Size::window_percent(60.))
                                    .child(body),
                            ),
                    ),
            )
    }
}
