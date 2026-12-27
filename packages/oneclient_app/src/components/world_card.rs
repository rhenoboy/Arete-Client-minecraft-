use freya::animation::*;
use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_common::domain::GameLoader;
use oneclient_common::{VersionKey, parse_mc_version};
use oneclient_core::clusters::{Cluster, ClusterKind};

use crate::components::cluster_menu::open_menu_at;
use crate::components::{
    CardArt, ClusterContextMenu, ClusterMenuTarget, DynamicArt, Icon, IconType, RoundPlay, Steps,
};
use crate::hooks::use_version_metadata;
use crate::routes::Route;
use crate::theme::{colors, pill, rounded_px, soft_px, text_size, title_font};
use crate::ui::border_all_color;

pub const WORLD_CARD_HEIGHT_PX: f32 = 190.;
/// Room between the Play button and the picture around it
const STEP_GAP_PX: (f32, f32) = (12., 8.);
/// Titles longer than this no longer fit next to the Play button in the normal size
const SHORT_TITLE: usize = 9;

const ART_EDGE: u32 = 720;
const BIG_ART_EDGE: u32 = 1280;

/// A version as a piece of its own world, with its Play button in the corner
#[derive(PartialEq)]
pub struct WorldCard {
    cluster_id: i64,
    title: String,
    details: String,
    release: Option<(u32, Option<VersionKey>, GameLoader)>,
    art: DynamicArt,
    menu: ClusterMenuTarget,
    play: RoundPlay,
    big: bool,
}

impl WorldCard {
    pub fn new(cluster: &Cluster) -> Self {
        let own_name = cluster.has_own_name();
        let release = parse_mc_version(&cluster.mc_version)
            .filter(|_| !cluster.user_created || cluster.kind == ClusterKind::OneClient)
            .map(|parsed| (parsed.major, parsed.key(), cluster.mc_loader));
        Self {
            cluster_id: cluster.id,
            title: if own_name {
                cluster.name.clone()
            } else {
                cluster.mc_version.clone()
            },
            details: if own_name {
                cluster.default_name()
            } else {
                cluster.mc_loader.to_string()
            },
            release,
            art: DynamicArt::for_cluster(cluster).max_edge(ART_EDGE),
            menu: ClusterMenuTarget::for_cluster(cluster, true),
            play: RoundPlay::new(cluster, 50.),
            big: false,
        }
    }

    /// The first card takes the room of four
    pub fn big(mut self) -> Self {
        self.big = true;
        self.art = self.art.max_edge(BIG_ART_EDGE);
        self.play = self.play.size(66.);
        self
    }

    fn title_size(&self) -> f32 {
        match (self.big, self.title.chars().count() <= SHORT_TITLE) {
            (true, true) => 46.,
            (true, false) => 32.,
            (false, true) => 25.,
            (false, false) => 18.,
        }
    }
}

impl Component for WorldCard {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let menu_at = use_state(|| None::<(f32, f32)>);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id)().is_focused();

        let hovered = *hovering.read();
        let closer = use_animation_with_dependencies(&hovered, |conf, hovered| {
            conf.on_creation(OnCreation::Finish);
            conf.on_change(OnChange::Rerun);
            let (from, to) = if *hovered { (1., 1.05) } else { (1.05, 1.) };
            AnimNum::new(from, to)
                .time(320)
                .ease(Ease::Out)
                .function(Function::Cubic)
        });

        let (major, key, loader) = match self.release {
            Some((major, key, loader)) => (Some(major), key, Some(loader)),
            None => (None, None, None),
        };
        let caption = use_version_metadata(major, key, loader)
            .map_or_else(|| self.details.clone(), |release| release.name);

        let (button, left, bottom, caption_size) = if self.big {
            (66., 24., 20., 15.)
        } else {
            (50., 20., 15., 13.)
        };
        let step = (button + STEP_GAP_PX.0, button + STEP_GAP_PX.1);
        let cluster_id = self.cluster_id;

        rect()
            .expanded()
            .cursor(CursorIcon::Pointer)
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .a11y_alt(self.title.clone())
            .on_pointer_enter(move |_| hovering.set_if_modified(true))
            .on_pointer_leave(move |_| hovering.set_if_modified(false))
            .on_press(move |_| {
                let _ = RouterContext::get().push(Route::ClusterOverview { cluster_id });
            })
            .on_secondary_down(open_menu_at(menu_at))
            .child(ClusterContextMenu {
                target: self.menu.clone(),
                position: menu_at,
            })
            .child(CardArt {
                art: self.art.clone(),
                steps: Steps {
                    top_left: None,
                    bottom_right: Some(step),
                    outer: soft_px(if self.big { 30. } else { 26. }),
                    inner: soft_px(if self.big { 20. } else { 18. }),
                },
                zoom: closer.get().value(),
                ring: focused.then(colors::brand),
            })
            .child(
                rect()
                    .vertical()
                    .position(Position::new_absolute().left(0.).bottom(0.).right(step.0))
                    .padding(Gaps::new(0., 6., bottom, left))
                    .spacing(3.)
                    .interactive(false)
                    .layer(Layer::Relative(2))
                    .child(
                        label()
                            .text(self.title.clone())
                            .width(Size::fill())
                            .font_size(text_size(self.title_size()))
                            .font_family(title_font())
                            .font_weight(FontWeight::BOLD)
                            .line_height(1.1)
                            .max_lines(2)
                            .text_overflow(TextOverflow::Ellipsis)
                            .color(colors::on_media()),
                    )
                    .child(
                        label()
                            .text(caption)
                            .width(Size::fill())
                            .font_size(text_size(caption_size))
                            .font_weight(FontWeight::MEDIUM)
                            .max_lines(1)
                            .text_overflow(TextOverflow::Ellipsis)
                            .color(colors::on_media().with_a(205)),
                    ),
            )
            .child(
                rect()
                    .position(Position::new_absolute().right(0.).bottom(0.))
                    .layer(Layer::Relative(3))
                    .child(self.play.clone()),
            )
    }
}

/// Something to add, in the same shape as the versions around it
#[derive(PartialEq)]
pub struct AddTile {
    pub icon: IconType,
    pub title: &'static str,
    pub caption: &'static str,
    /// On one line, for the list
    pub flat: bool,
    pub on_press: EventHandler<()>,
}

impl Component for AddTile {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id)().is_focused();
        let on_press = self.on_press.clone();
        let flat = self.flat;

        let icon_size = if flat { 38. } else { 46. };
        let icon = rect()
            .width(Size::px(icon_size))
            .height(Size::px(icon_size))
            .center()
            .corner_radius(pill())
            .background(colors::ghost_overlay_hover())
            .child(
                Icon::new(self.icon)
                    .size(if flat { 18. } else { 22. })
                    .color(colors::fg_primary()),
            );
        let text = rect()
            .vertical()
            .spacing(3.)
            .child(
                label()
                    .text(self.title)
                    .font_size(text_size(if flat { 14. } else { 17. }))
                    .font_weight(FontWeight::SEMI_BOLD)
                    .color(colors::fg_primary()),
            )
            .child(
                label()
                    .text(self.caption)
                    .font_size(text_size(if flat { 12. } else { 13. }))
                    .color(colors::fg_secondary()),
            );

        rect()
            .expanded()
            .content(Content::Flex)
            .corner_radius(if flat { rounded_px(12.) } else { soft_px(26.) })
            .background(if *hovering.read() {
                colors::ghost_overlay_hover()
            } else {
                colors::ghost_overlay()
            })
            .maybe(focused, |el| {
                el.border(border_all_color(2., colors::brand()))
            })
            .cursor(CursorIcon::Pointer)
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .on_pointer_enter(move |_| hovering.set_if_modified(true))
            .on_pointer_leave(move |_| hovering.set_if_modified(false))
            .on_press(move |_| on_press.call(()))
            .map(flat.then_some(()), |el, ()| {
                el.horizontal()
                    .cross_align(Alignment::Center)
                    .spacing(14.)
                    .padding(Gaps::new_symmetric(0., 10.))
            })
            .maybe(!flat, |el| {
                el.vertical().padding(Gaps::new(20., 20., 18., 20.))
            })
            .child(icon)
            .maybe_child((!flat).then(|| rect().height(Size::flex(1.))))
            .child(text)
    }
}
