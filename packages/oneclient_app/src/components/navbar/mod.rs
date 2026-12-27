mod app_navbar;
mod onboarding_navbar;
mod status_chip;

pub use app_navbar::Navbar as AppNavbar;
pub use onboarding_navbar::OnboardingNavbar;

use freya::prelude::*;

use crate::components::{Button, Icon, IconType};
use crate::hooks::use_logo_landed;
use crate::i18n::t;
use crate::theme::{self, STAGE_MARGIN_PX, colors, pill};

/// Lines the logo up with the pages below
pub(crate) const LOGO_LEFT_PX: f32 = 26.;
pub(crate) const LOGO_PX: f32 = 31.;
pub(crate) const LOGO_GAP_PX: f32 = 10.;
pub(crate) const WORDMARK_PX: f32 = 18.;
/// Room between the menu and the picture next to it
const MENU_GAP_PX: f32 = 36.;
/// Between the edge of the window and the round bar with the window buttons. The bar has the
/// same middle as the corner of the picture behind it
const CAPSULE_MARGIN_PX: f32 = STAGE_MARGIN_PX + 8.;
const CAPSULE_HEIGHT_PX: f32 = 40.;
const CAPSULE_GAP_PX: f32 = 8.;
const CAPSULE_INSET_PX: f32 = 3.;
const CAPSULE: Color = Color::from_argb(150, 21, 21, 26);
const NAVBAR_BUTTON_PX: f32 = 34.;

fn logo(wordmark: bool) -> impl IntoElement {
    rect()
        .horizontal()
        .cross_align(Alignment::Center)
        .spacing(LOGO_GAP_PX)
        .opacity(if use_logo_landed() { 1. } else { 0. })
        .child(
            Icon::new(IconType::IconLogo)
                .size(LOGO_PX)
                .color(colors::brand()),
        )
        .maybe_child(wordmark.then(|| theme::wordmark(WORDMARK_PX, colors::fg_primary())))
}

/// Width of the step in the picture for a menu that ends at `end`
fn menu_step(end: f32) -> (f32, f32) {
    (
        (end + MENU_GAP_PX - STAGE_MARGIN_PX).round(),
        theme::MENU_STEP_PX,
    )
}

/// Holds the buttons at the top right. `over_art` goes from 0 to 1, and gives it a dark
/// background to stand out from a picture behind it
fn capsule(over_art: f32) -> Rect {
    rect()
        .horizontal()
        .height(Size::px(CAPSULE_HEIGHT_PX))
        .cross_align(Alignment::Center)
        .spacing(2.)
        .padding(Gaps::new_symmetric(0., CAPSULE_INSET_PX))
        .corner_radius(pill())
        .background(CAPSULE.with_a((f32::from(CAPSULE.a()) * over_art) as u8))
        .maybe(over_art > 0., |el| el.backdrop_blur(18. * over_art))
}

pub(crate) fn navbar_button(foreground: Option<Color>) -> Button {
    Button::new()
        .ghost()
        .foreground(foreground)
        .icon()
        .width(Size::px(NAVBAR_BUTTON_PX))
        .height(Size::px(NAVBAR_BUTTON_PX))
}

pub(crate) fn close_launcher() {
    crate::view::chat::close_chat_window();
    crate::platform::close();
}

pub fn window_controls_with(foreground: Option<Color>, on_close: fn()) -> impl IntoElement {
    let minimize = |_| {
        Platform::get().with_window(Platform::window_id(), |win| {
            win.set_minimized(true);
        });
    };

    let maximize = |_| {
        Platform::get().with_window(Platform::window_id(), |win| {
            win.set_maximized(!win.is_maximized());
        });
    };

    let close = move |_| on_close();

    rect()
        .horizontal()
        .main_align(Alignment::End)
        .cross_align(Alignment::Center)
        .spacing(2.)
        .layer(Layer::OverlayLevel(15))
        .child(
            navbar_button(foreground)
                .tooltip(t("oneclient.components.navbar.minimize"))
                .child(Icon::new(IconType::Minus).size(18.))
                .on_press(minimize),
        )
        .child(
            navbar_button(foreground)
                .tooltip(t("oneclient.components.navbar.maximize"))
                .child(Icon::new(IconType::Square).size(16.))
                .on_press(maximize),
        )
        .child(
            navbar_button(foreground)
                .tooltip(t("oneclient.common.close"))
                .child(Icon::new(IconType::X).size(18.))
                .on_press(close),
        )
}
