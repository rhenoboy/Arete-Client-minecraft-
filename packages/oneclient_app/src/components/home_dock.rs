use freya::animation::*;
use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_core::clusters::Cluster;

use crate::components::cluster_menu::open_menu_at;
use crate::components::{
    ART_PREVIEW_EDGE, Button, ClusterContextMenu, ClusterMenuTarget, DynamicArt, Icon, IconType,
    LocalImage, TooltipPlacement, use_home_stack, use_stage, use_tooltip_anchor,
};
use crate::hooks::{
    settled_or_loading, use_active_cluster_id, use_clusters, use_dispatch, use_game_snapshot,
    use_launcher, use_splash,
};
use crate::i18n::t;
use crate::routes::Route;
use crate::theme::{DOCK_STEP_PX, STAGE_MARGIN_PX, colors, pill, text_size, title_font};
use crate::ui::border_all_color;
use crate::utils::sort_clusters_for_home;
use crate::view::app::{folder_in_use, launch_button_state, launch_syncing};

/// Room between the picture and what is in its step
const STEP_GAP_PX: f32 = 14.;
const WORLD_PX: f32 = 52.;
const RING_PX: f32 = 64.;
const RING_WIDTH_PX: f32 = 3.;
const WORLD_GAP_PX: f32 = 4.;
const GROUP_GAP_PX: f32 = 12.;
const BUTTON_PX: f32 = 64.;
const PLAY_WIDTH_PX: f32 = 206.;
/// The versions leave at least this much of the window to the title
const TITLE_ROOM_PX: f32 = 460.;
const ICON_EDGE: u32 = 192;
const RISE_MS: u64 = 620;

/// Every version and world on Home, the last played first
pub struct HomeWorlds {
    pub list: Vec<Cluster>,
    pub active: Option<i64>,
}

impl HomeWorlds {
    pub fn get(&self, id: i64) -> Option<&Cluster> {
        self.list.iter().find(|c| c.id == id)
    }
}

pub fn use_home_worlds() -> HomeWorlds {
    let clusters = settled_or_loading(&use_clusters()).unwrap_or_default();
    let mut active_id = use_active_cluster_id();
    let list = sort_clusters_for_home(clusters);

    if active_id.read().is_none()
        && let Some(first) = list.first()
    {
        active_id.set(Some(first.id));
    }
    let active = active_id
        .read()
        .filter(|id| list.iter().any(|c| c.id == *id))
        .or_else(|| list.first().map(|c| c.id));

    HomeWorlds { list, active }
}

/// Everything but the versions: the button for all of them, the settings and Play
const FIXED_WIDTH_PX: f32 = RING_PX + 2. * GROUP_GAP_PX + BUTTON_PX + PLAY_WIDTH_PX;

fn worlds_for_width(window_width: f32, worlds: usize) -> usize {
    let free = window_width - TITLE_ROOM_PX - STAGE_MARGIN_PX - STEP_GAP_PX - FIXED_WIDTH_PX;
    let fit = (free / (RING_PX + WORLD_GAP_PX)).floor().max(1.) as usize;
    fit.min(worlds)
}

/// Width of the step in the picture on Home, none while there is nothing to play
pub fn dock_width(window_width: f32, worlds: usize) -> f32 {
    if worlds == 0 {
        return 0.;
    }
    let shown = worlds_for_width(window_width, worlds) as f32;
    STEP_GAP_PX + shown * (RING_PX + WORLD_GAP_PX) + FIXED_WIDTH_PX
}

/// The first ones that fit, with the active one always among them
fn shown_worlds(list: &[Cluster], active: Option<i64>, fit: usize) -> Vec<&Cluster> {
    let mut shown: Vec<&Cluster> = list.iter().take(fit).collect();
    if let Some(active) = list.iter().skip(fit).find(|c| Some(c.id) == active)
        && let Some(last) = shown.last_mut()
    {
        *last = active;
    }
    shown
}

/// The versions and the Play button, in the step that the picture on Home leaves free
#[derive(PartialEq)]
pub struct HomeDock;

impl Component for HomeDock {
    fn render(&self) -> impl IntoElement {
        let window = Platform::get().current_window().root_size;
        let stage = use_stage();
        let worlds = use_home_worlds();
        let count = worlds.list.len();

        let window_width = window.read().width;
        let width = dock_width(window_width, count);

        // Comes up out of the bottom once, when the launcher opens
        let splash = use_splash();
        let up = count > 0 && *splash.home_ready.read() && splash.revealed();
        let already_up =
            use_hook(|| stage.is_some_and(|stage| stage.dock.peek().1 >= DOCK_STEP_PX));
        let rise = use_animation_with_dependencies(&up, |conf, up| {
            conf.on_creation(OnCreation::Run);
            conf.on_change(OnChange::Rerun);
            AnimNum::new(0., if *up { 1. } else { 0. })
                .time(RISE_MS)
                .ease(Ease::Out)
                .function(Function::Quart)
        });
        let risen = if already_up { 1. } else { rise.get().value() };
        let height = if count == 0 { 0. } else { DOCK_STEP_PX * risen };

        use_side_effect_with_deps(&(width, height), move |&step| {
            if let Some(stage) = stage {
                let mut dock = stage.dock;
                dock.set_if_modified(step);
            }
        });

        let Some(active) = worlds.active.and_then(|id| worlds.get(id)) else {
            return rect().into_element();
        };

        rect()
            .horizontal()
            .cross_align(Alignment::Center)
            .spacing(GROUP_GAP_PX)
            .height(Size::px(DOCK_STEP_PX - STEP_GAP_PX))
            .position(
                Position::new_absolute()
                    .right(STAGE_MARGIN_PX)
                    .bottom(STAGE_MARGIN_PX),
            )
            .offset_y((1. - risen) * DOCK_STEP_PX)
            .opacity(risen)
            .child(
                rect()
                    .horizontal()
                    .spacing(WORLD_GAP_PX)
                    .children(
                        shown_worlds(
                            &worlds.list,
                            worlds.active,
                            worlds_for_width(window_width, count),
                        )
                        .into_iter()
                        .map(|cluster| World::new(cluster, cluster.id == active.id).into_element()),
                    )
                    .child(AllWorlds),
            )
            .child(settings_button(active.id))
            .child(PlayButton {
                cluster_id: active.id,
                uses_bundles: active.uses_bundles(),
            })
            .into_element()
    }
}

fn settings_button(cluster_id: i64) -> impl IntoElement {
    Button::new()
        .secondary()
        .icon()
        .width(Size::px(BUTTON_PX))
        .height(Size::px(BUTTON_PX))
        .tooltip(t("oneclient.components.active_cluster_panel.settings"))
        .tooltip_placement(TooltipPlacement::Top)
        .on_press(move |_| {
            let _ = RouterContext::get().push(Route::ClusterOverview { cluster_id });
        })
        .child(Icon::new(IconType::Settings04).size(24.))
}

#[derive(PartialEq)]
struct PlayButton {
    cluster_id: i64,
    uses_bundles: bool,
}

impl Component for PlayButton {
    fn render(&self) -> impl IntoElement {
        let cluster_id = self.cluster_id;
        let dispatch = use_dispatch();
        let game = use_game_snapshot();
        let launcher = use_launcher();
        let clusters = settled_or_loading(&use_clusters()).unwrap_or_default();

        let syncing = launch_syncing(&launcher, self.uses_bundles);
        let (folder_taken, tooltip) = folder_in_use(&game, &clusters, cluster_id);
        let (text, enabled) = launch_button_state(&game, cluster_id, syncing, folder_taken);

        Button::new()
            .primary()
            .width(Size::px(PLAY_WIDTH_PX))
            .height(Size::px(BUTTON_PX))
            .padding(Gaps::new_symmetric(0., 16.))
            .spacing(12.)
            .font_family(title_font())
            .font_size(text_size(if enabled { 21. } else { 16. }))
            .font_weight(FontWeight::BOLD)
            .enabled(enabled)
            .map(tooltip.filter(|_| !enabled), Button::tooltip)
            .tooltip_placement(TooltipPlacement::Top)
            .on_press(move |_| dispatch.launch_cluster(cluster_id))
            .maybe_child(enabled.then(|| Icon::new(IconType::PlayFilled).size(20.)))
            .text(text)
    }
}

/// A version as a round window into its world
#[derive(PartialEq)]
struct World {
    cluster_id: i64,
    label: String,
    tooltip: String,
    art: DynamicArt,
    icon: Option<std::path::PathBuf>,
    active: bool,
    menu: ClusterMenuTarget,
}

impl World {
    fn new(cluster: &Cluster, active: bool) -> Self {
        let label = if cluster.has_own_name() {
            cluster.name.clone()
        } else {
            cluster.mc_version.clone()
        };
        Self {
            cluster_id: cluster.id,
            label,
            tooltip: cluster.name.clone(),
            art: DynamicArt::for_cluster(cluster).max_edge(ART_PREVIEW_EDGE),
            icon: cluster
                .modpack_icon_file()
                .filter(|icon| cluster.linked_modpack_hash.is_some() && icon.is_file()),
            active,
            menu: ClusterMenuTarget::for_cluster(cluster, true),
        }
    }
}

impl Component for World {
    fn render(&self) -> impl IntoElement {
        let mut active_id = use_active_cluster_id();
        let menu_at = use_state(|| None::<(f32, f32)>);
        let cluster_id = self.cluster_id;

        let ring = use_animation_with_dependencies(&self.active, |conf, active| {
            conf.on_creation(OnCreation::Finish);
            conf.on_change(OnChange::Rerun);
            let (from, to) = if *active { (0., 1.) } else { (1., 0.) };
            AnimNum::new(from, to)
                .time(260)
                .ease(Ease::Out)
                .function(Function::Cubic)
        });

        let picture = match &self.icon {
            Some(icon) => LocalImage::new(icon.clone(), ICON_EDGE, false).into_element(),
            None => horizon(self.art.clone()),
        };

        rect()
            .child(Round {
                label: self.label.clone(),
                tooltip: Some(self.tooltip.clone()),
                ring: ring.get().value(),
                lit: self.active,
                on_press: (move |()| active_id.set(Some(cluster_id))).into(),
                menu_at: Some(menu_at),
                content: picture,
            })
            .child(ClusterContextMenu {
                target: self.menu.clone(),
                position: menu_at,
            })
    }
}

/// The land in the picture, without most of the sky above it
fn horizon(art: DynamicArt) -> Element {
    const HEIGHT: f32 = WORLD_PX * 1.5;
    const WIDTH: f32 = HEIGHT * 16. / 9.;
    rect()
        .width(Size::px(WIDTH))
        .height(Size::px(HEIGHT))
        .position(
            Position::new_absolute()
                .left((WORLD_PX - WIDTH) * 0.52)
                .top((WORLD_PX - HEIGHT) * 0.7),
        )
        .child(art)
        .into_element()
}

#[derive(PartialEq)]
struct AllWorlds;

impl Component for AllWorlds {
    fn render(&self) -> impl IntoElement {
        let stack = use_home_stack();

        Round {
            label: t("oneclient.clusters.page.filter.all").to_string(),
            tooltip: None,
            ring: 0.,
            lit: false,
            on_press: (move |()| match stack {
                // Slides down to the versions instead of leaving Home
                Some(stack) => stack.set_open(true),
                None => {
                    let _ = RouterContext::get().push(Route::Clusters {});
                }
            })
            .into(),
            menu_at: None,
            content: rect()
                .expanded()
                .center()
                .background(colors::ghost_overlay_hover())
                .child(
                    Icon::new(IconType::Grid)
                        .size(22.)
                        .color(colors::fg_primary()),
                )
                .into_element(),
        }
    }
}

#[derive(PartialEq)]
struct Round {
    label: String,
    tooltip: Option<String>,
    /// How far the ring around it has grown, from 0 to 1
    ring: f32,
    lit: bool,
    on_press: EventHandler<()>,
    menu_at: Option<State<Option<(f32, f32)>>>,
    content: Element,
}

impl Component for Round {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id)().is_focused();
        let tooltip = use_tooltip_anchor(
            self.tooltip.clone().map(String::into_boxed_str),
            TooltipPlacement::Top,
        );
        let on_press = self.on_press.clone();
        let hovered = *hovering.read();

        let ring = if focused { 1. } else { self.ring };
        let ring_size = WORLD_PX + (RING_PX - WORLD_PX) * ring;

        let circle = rect()
            .width(Size::px(RING_PX))
            .height(Size::px(RING_PX))
            .center()
            .child(
                rect()
                    .position(
                        Position::new_absolute()
                            .left((RING_PX - ring_size) / 2.)
                            .top((RING_PX - ring_size) / 2.),
                    )
                    .width(Size::px(ring_size))
                    .height(Size::px(ring_size))
                    .corner_radius(pill())
                    .opacity(ring)
                    .border(
                        border_all_color(RING_WIDTH_PX, colors::brand())
                            .alignment(BorderAlignment::Inner),
                    ),
            )
            .child(
                rect()
                    .width(Size::px(WORLD_PX))
                    .height(Size::px(WORLD_PX))
                    .corner_radius(pill())
                    .overflow(Overflow::Clip)
                    .child(self.content.clone())
                    .child(
                        rect()
                            .expanded()
                            .position(Position::new_absolute())
                            .layer(Layer::Relative(4))
                            .interactive(false)
                            .background(Color::WHITE.with_a(if hovered { 46 } else { 0 })),
                    ),
            );

        tooltip
            .attach(rect())
            .vertical()
            .width(Size::px(RING_PX))
            .cross_align(Alignment::Center)
            .spacing(1.)
            .cursor(CursorIcon::Pointer)
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .a11y_alt(self.tooltip.clone().unwrap_or_else(|| self.label.clone()))
            .on_pointer_over(move |_| hovering.set_if_modified(true))
            .on_pointer_out(move |_| hovering.set_if_modified(false))
            .on_press(move |_| on_press.call(()))
            .map(self.menu_at, |el, at| {
                el.on_secondary_down(open_menu_at(at))
            })
            .child(circle)
            .child(
                label()
                    .text(self.label.clone())
                    .width(Size::fill())
                    .max_lines(1)
                    .text_overflow(TextOverflow::Ellipsis)
                    .text_align(TextAlign::Center)
                    .font_size(text_size(12.))
                    .font_weight(FontWeight::SEMI_BOLD)
                    .color(if self.lit || hovered {
                        colors::fg_primary()
                    } else {
                        colors::fg_secondary()
                    }),
            )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_bigger_window_shows_more_versions() {
        assert_eq!(worlds_for_width(800., 7), 1);
        assert_eq!(worlds_for_width(1200., 7), 5);
        assert_eq!(worlds_for_width(1920., 7), 7);
        assert_eq!(worlds_for_width(1920., 3), 3);
    }

    #[test]
    fn the_versions_leave_room_for_the_title() {
        assert_eq!(dock_width(1200., 0), 0.);
        for window in [1000., 1200., 1440., 1920.] {
            let left = window - STAGE_MARGIN_PX - dock_width(window, 12);
            assert!(left >= TITLE_ROOM_PX, "{window}: {left}");
        }
    }
}
