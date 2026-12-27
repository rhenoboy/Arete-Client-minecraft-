use freya::prelude::*;
use oneclient_core::clusters::Cluster;

use crate::components::{ART_PREVIEW_EDGE, CardArt, DynamicArt, Steps};
use crate::theme::{colors, soft_px, text_size, title_font};

/// A version to pick, where playing it comes later
pub struct VersionCard {
    cluster_id: i64,
    art: DynamicArt,
    title: String,
    caption: String,
    selected: bool,
    on_press: EventHandler<Event<PressEventData>>,
}

impl VersionCard {
    pub fn new(
        cluster: &Cluster,
        selected: bool,
        on_press: impl Into<EventHandler<Event<PressEventData>>>,
    ) -> Self {
        let (title, caption) = if cluster.has_own_name() {
            (cluster.name.clone(), cluster.default_name())
        } else {
            (cluster.mc_version.clone(), cluster.mc_loader.to_string())
        };
        Self {
            cluster_id: cluster.id,
            art: DynamicArt::for_cluster(cluster).max_edge(ART_PREVIEW_EDGE),
            title,
            caption,
            selected,
            on_press: on_press.into(),
        }
    }
}

impl PartialEq for VersionCard {
    fn eq(&self, other: &Self) -> bool {
        self.cluster_id == other.cluster_id
            && self.art == other.art
            && self.title == other.title
            && self.caption == other.caption
            && self.selected == other.selected
    }
}

impl Component for VersionCard {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id)().is_focused();
        let on_press = self.on_press.clone();

        rect()
            .key(self.cluster_id)
            .expanded()
            .cursor(CursorIcon::Pointer)
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .on_press(move |e| on_press.call(e))
            .on_pointer_enter(move |_| hovering.set_if_modified(true))
            .on_pointer_leave(move |_| hovering.set_if_modified(false))
            .child(CardArt {
                art: self.art.clone(),
                steps: Steps {
                    outer: soft_px(24.),
                    ..Steps::default()
                },
                zoom: if *hovering.read() { 1.04 } else { 1. },
                ring: (self.selected || focused).then(colors::brand),
            })
            .child(
                rect()
                    .vertical()
                    .position(Position::new_absolute().left(0.).right(0.).bottom(0.))
                    .padding(Gaps::new(0., 16., 13., 18.))
                    .spacing(2.)
                    .interactive(false)
                    .layer(Layer::Relative(2))
                    .child(
                        label()
                            .text(self.title.clone())
                            .width(Size::fill())
                            .max_lines(1)
                            .text_overflow(TextOverflow::Ellipsis)
                            .font_size(text_size(22.))
                            .font_family(title_font())
                            .font_weight(FontWeight::BOLD)
                            .color(colors::on_media()),
                    )
                    .child(
                        label()
                            .text(self.caption.clone())
                            .width(Size::fill())
                            .max_lines(1)
                            .text_overflow(TextOverflow::Ellipsis)
                            .font_size(text_size(12.))
                            .font_weight(FontWeight::MEDIUM)
                            .color(colors::on_media().with_a(205)),
                    ),
            )
    }
}
