use freya::animation::*;
use freya::prelude::*;
use oneclient_common::parse_mc_version;
use oneclient_core::clusters::{Cluster, ClusterKind};

use crate::components::LobbyHeroChip;
use crate::components::home_dock::{dock_width, use_home_worlds};
use crate::hooks::use_version_metadata;
use crate::i18n::t;
use crate::theme::{STAGE_MARGIN_PX, colors, text_size, title_font};

const LEFT_PX: f32 = 44.;
const BOTTOM_PX: f32 = 40.;
/// Room between the title and the versions next to it
const GAP_PX: f32 = 40.;
const TITLE_PX: f32 = 78.;
const MIN_TITLE_PX: f32 = 34.;

/// The version you play next, big in the corner of the picture
#[derive(PartialEq)]
pub struct HomeTitle;

impl Component for HomeTitle {
    fn render(&self) -> impl IntoElement {
        let window = Platform::get().current_window().root_size;
        let worlds = use_home_worlds();
        let active = worlds.active.and_then(|id| worlds.get(id)).cloned();

        let intro = use_animation_with_dependencies(&worlds.active, |conf, _| {
            conf.on_creation(OnCreation::Run);
            conf.on_change(OnChange::Rerun);
            AnimNum::new(0., 1.)
                .time(440)
                .ease(Ease::Out)
                .function(Function::Cubic)
        });
        let shown = intro.get().value();

        let parsed = active
            .as_ref()
            .and_then(|c| parse_mc_version(&c.mc_version));
        let metadata = use_version_metadata(
            parsed.as_ref().map(|p| p.major),
            parsed.and_then(|p| p.key()),
            active.as_ref().map(|c| c.mc_loader),
        );

        let window_width = window.read().width;
        let dock = dock_width(window_width, worlds.list.len());
        let room = window_width - LEFT_PX - STAGE_MARGIN_PX - dock - GAP_PX;

        let title = match &active {
            Some(cluster) => {
                let release = metadata
                    .filter(|_| !cluster.user_created || cluster.kind == ClusterKind::OneClient)
                    .map(|m| m.name);
                title(cluster, release, room)
            }
            None => label()
                .text(t("oneclient.components.active_cluster_panel.empty"))
                .font_size(text_size(26.))
                .font_family(title_font())
                .color(colors::on_art_secondary())
                .into_element(),
        };

        rect()
            .vertical()
            .width(Size::px(room.max(0.)))
            .position(Position::new_absolute().left(LEFT_PX).bottom(BOTTOM_PX))
            .offset_x((shown - 1.) * 32.)
            .opacity(shown)
            .child(LobbyHeroChip)
            .child(title)
    }
}

fn title(cluster: &Cluster, release: Option<String>, room: f32) -> Element {
    let (name, version) = if cluster.has_own_name() {
        (cluster.name.clone(), cluster.default_name())
    } else {
        (cluster.mc_version.clone(), cluster.mc_loader.to_string())
    };
    let size = title_size(&name, room);

    rect()
        .vertical()
        .width(Size::fill())
        .spacing(6.)
        .child(
            label()
                .text(name)
                .width(Size::fill())
                .max_lines(2)
                .text_overflow(TextOverflow::Ellipsis)
                .font_size(text_size(size))
                .font_family(title_font())
                .font_weight(FontWeight::BOLD)
                .line_height(1.05)
                .color(colors::on_art()),
        )
        .child(
            rect()
                .horizontal()
                .spacing(12.)
                .font_size(text_size(18.))
                .font_weight(FontWeight::SEMI_BOLD)
                .maybe_child(
                    release.map(|name| label().text(name).color(colors::on_art()).into_element()),
                )
                .child(label().text(version).color(colors::on_art().with_a(170))),
        )
        .into_element()
}

/// Big for a version number, smaller for a long name so it stays next to the versions
fn title_size(name: &str, room: f32) -> f32 {
    let ems: f32 = name
        .chars()
        .map(|c| match c {
            '.' | ',' | ' ' | 'i' | 'l' | 'j' | '1' | '-' | '\'' => 0.42,
            _ => 0.76,
        })
        .sum();
    (room / ems.max(1.)).clamp(MIN_TITLE_PX, TITLE_PX)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_numbers_get_the_big_title_and_long_names_a_small_one() {
        assert_eq!(title_size("26.4.1", 420.), TITLE_PX);
        assert_eq!(title_size("1.21.11", 420.), TITLE_PX);
        let long = title_size("My survival world with friends", 420.);
        assert_eq!(long, MIN_TITLE_PX);
        let middle = title_size("Skyblock", 420.);
        assert!(middle > MIN_TITLE_PX && middle < TITLE_PX, "{middle}");
    }
}
