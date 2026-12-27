use freya::prelude::*;
use oneclient_core::clusters::Cluster;

use crate::components::{Button, Icon, IconType, Spinner, TooltipPlacement};
use crate::hooks::{use_active_cluster_id, use_dispatch, use_game_snapshot, use_launcher};
use crate::theme::colors;
use crate::view::app::{launch_button_state, launch_syncing, use_shared_dir_taken};

/// Starts one version, wherever that version is shown
#[derive(PartialEq, Clone)]
pub struct RoundPlay {
    cluster_id: i64,
    uses_bundles: bool,
    size: f32,
}

impl RoundPlay {
    pub fn new(cluster: &Cluster, size: f32) -> Self {
        Self {
            cluster_id: cluster.id,
            uses_bundles: cluster.uses_bundles(),
            size,
        }
    }

    pub fn size(mut self, size: f32) -> Self {
        self.size = size;
        self
    }
}

impl Component for RoundPlay {
    fn render(&self) -> impl IntoElement {
        let mut active_id = use_active_cluster_id();
        let dispatch = use_dispatch();
        let game = use_game_snapshot();
        let launcher = use_launcher();

        let cluster_id = self.cluster_id;
        let syncing = launch_syncing(&launcher, self.uses_bundles);
        let (folder_taken, why) = use_shared_dir_taken(cluster_id);
        let (text, enabled) = launch_button_state(&game, cluster_id, syncing, folder_taken);
        let busy = !enabled && !folder_taken && !game.is_running(cluster_id);

        let button = Button::new()
            .primary()
            .icon()
            .width(Size::px(self.size))
            .height(Size::px(self.size))
            .enabled(enabled)
            .alt(text)
            .tooltip_placement(TooltipPlacement::Top)
            .on_press(move |e: Event<PressEventData>| {
                // The card underneath opens the version instead
                e.stop_propagation();
                active_id.set(Some(cluster_id));
                dispatch.launch_cluster(cluster_id);
            })
            .child(if busy {
                Spinner::new(self.size * 0.4)
                    .color(colors::on_brand_disabled())
                    .into_element()
            } else {
                Icon::new(IconType::PlayFilled)
                    .size((self.size * 0.4).round())
                    .into_element()
            });

        if enabled {
            button
        } else {
            button.tooltip(why.unwrap_or_else(|| text.to_string()))
        }
    }
}
