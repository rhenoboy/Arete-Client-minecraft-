use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_core::clusters::Cluster;

use crate::components::cluster_menu::open_menu_at;
use crate::components::{
    ART_PREVIEW_EDGE, ClusterContextMenu, ClusterMenuTarget, DynamicArt, RoundPlay,
};
use crate::routes::Route;
use crate::theme::{colors, rounded, text_size};
use crate::ui::{border_all_color, last_played_label};

const THUMB_PX: f32 = 44.;

/// A version on one line, with its own Play button
#[derive(PartialEq)]
pub struct InstanceRow {
    cluster_id: i64,
    title: String,
    subtitle: String,
    played: String,
    art: DynamicArt,
    menu: ClusterMenuTarget,
    play: RoundPlay,
}

impl InstanceRow {
    pub fn new(cluster: &Cluster) -> Self {
        let (title, subtitle) = if cluster.has_own_name() {
            (cluster.name.clone(), cluster.default_name())
        } else {
            (cluster.mc_version.clone(), cluster.mc_loader.to_string())
        };
        Self {
            cluster_id: cluster.id,
            title,
            subtitle,
            played: last_played_label(cluster.last_played),
            art: DynamicArt::for_cluster(cluster).max_edge(ART_PREVIEW_EDGE),
            menu: ClusterMenuTarget::for_cluster(cluster, true),
            play: RoundPlay::new(cluster, 40.),
        }
    }
}

impl Component for InstanceRow {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let menu_at = use_state(|| None::<(f32, f32)>);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id)().is_focused();
        let cluster_id = self.cluster_id;

        rect()
            .key(cluster_id)
            .horizontal()
            .expanded()
            .padding(Gaps::new(0., 10., 0., 8.))
            .spacing(14.)
            .cross_align(Alignment::Center)
            .content(Content::Flex)
            .corner_radius(rounded(12.))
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
            .on_press(move |_| {
                let _ = RouterContext::get().push(Route::ClusterOverview { cluster_id });
            })
            .on_secondary_down(open_menu_at(menu_at))
            .on_pointer_enter(move |_| hovering.set_if_modified(true))
            .on_pointer_leave(move |_| hovering.set_if_modified(false))
            .child(ClusterContextMenu {
                target: self.menu.clone(),
                position: menu_at,
            })
            .child(
                rect()
                    .width(Size::px(THUMB_PX))
                    .height(Size::px(THUMB_PX))
                    .corner_radius(rounded(8.))
                    .overflow(Overflow::Clip)
                    .child(self.art.clone()),
            )
            .child(
                rect()
                    .vertical()
                    .width(Size::flex(1.0))
                    .spacing(2.)
                    .child(
                        label()
                            .text(self.title.clone())
                            .font_size(text_size(15.))
                            .font_weight(FontWeight::SEMI_BOLD)
                            .max_lines(1)
                            .text_overflow(TextOverflow::Ellipsis)
                            .color(colors::fg_primary()),
                    )
                    .child(
                        label()
                            .text(self.subtitle.clone())
                            .font_size(text_size(12.))
                            .max_lines(1)
                            .text_overflow(TextOverflow::Ellipsis)
                            .color(colors::fg_secondary()),
                    ),
            )
            .child(
                label()
                    .text(self.played.clone())
                    .font_size(text_size(12.))
                    .max_lines(1)
                    .color(colors::fg_secondary()),
            )
            .child(self.play.clone())
    }
}
