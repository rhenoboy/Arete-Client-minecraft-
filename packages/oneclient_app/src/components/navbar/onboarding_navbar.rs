use freya::prelude::*;

use super::{
    CAPSULE_GAP_PX, CAPSULE_MARGIN_PX, LOGO_LEFT_PX, LOGO_PX, WORDMARK_PX, capsule, close_launcher,
    logo, menu_step, status_chip::StatusChip, window_controls_with,
};
use crate::theme::{NAVBAR_HEIGHT_PX, WORDMARK_ASPECT, colors, pill};

const DOT_PX: f32 = 8.;
const OPEN_DOT_PX: f32 = 28.;

/// The logo, how far you are and the window buttons
#[derive(PartialEq)]
pub struct OnboardingNavbar {
    pub over_art: bool,
    /// Of everything but the logo, which the intro has already put there
    pub opacity: f32,
    pub step: usize,
    pub steps: usize,
}

impl OnboardingNavbar {
    /// Room for the logo in the corner of a picture behind it
    pub fn picture_step() -> (f32, f32) {
        menu_step(LOGO_LEFT_PX + LOGO_PX + 10. + WORDMARK_PX * WORDMARK_ASPECT)
    }
}

impl Component for OnboardingNavbar {
    fn render(&self) -> impl IntoElement {
        let foreground = self.over_art.then(colors::on_art);

        rect()
            .width(Size::fill())
            .height(Size::px(NAVBAR_HEIGHT_PX))
            .child(
                rect()
                    .horizontal()
                    .width(Size::fill())
                    .height(Size::fill())
                    .content(Content::Flex)
                    .cross_align(Alignment::Center)
                    .padding(Gaps::new(0., CAPSULE_MARGIN_PX, 0., LOGO_LEFT_PX))
                    .child(logo(true))
                    .child(rect().width(Size::flex(1.0)))
                    .child(
                        rect()
                            .horizontal()
                            .cross_align(Alignment::Center)
                            .spacing(CAPSULE_GAP_PX)
                            .opacity(self.opacity)
                            .child(StatusChip {
                                over_art: self.over_art,
                            })
                            .child(
                                capsule(if self.over_art { self.opacity } else { 0. })
                                    .child(window_controls_with(foreground, close_launcher)),
                            ),
                    ),
            )
            .maybe_child((!self.over_art).then(|| dots(self.step, self.steps)))
            .child(
                rect()
                    .window_drag()
                    .width(Size::window_percent(100.))
                    .height(Size::px(NAVBAR_HEIGHT_PX))
                    .position(Position::new_absolute().top(0.).left(0.).right(0.)),
            )
    }
}

fn dots(step: usize, steps: usize) -> Element {
    rect()
        .width(Size::fill())
        .height(Size::px(NAVBAR_HEIGHT_PX))
        .position(Position::new_absolute().top(0.).left(0.))
        .interactive(false)
        .center()
        .child(
            rect()
                .horizontal()
                .spacing(7.)
                .children((0..steps).map(|at| {
                    rect()
                        .width(Size::px(if at == step { OPEN_DOT_PX } else { DOT_PX }))
                        .height(Size::px(DOT_PX))
                        .corner_radius(pill())
                        .background(if at <= step {
                            colors::brand()
                        } else {
                            colors::ghost_overlay_pressed()
                        })
                        .into_element()
                })),
        )
        .into_element()
}
