use freya::animation::*;
use freya::prelude::*;

use crate::hooks::{use_onboarding_selection, use_splash};
use crate::i18n::t;
use crate::routes::Route;
use crate::theme::{STAGE_MARGIN_PX, colors, text_size, title_font};
use crate::view::onboarding::start_button;

const SOFT_EDGE: f32 = 12.;
const TITLE_SHARE: f32 = 0.7;

#[derive(PartialEq)]
pub struct OnboardingWelcome;

impl Component for OnboardingWelcome {
    fn render(&self) -> impl IntoElement {
        let selection = use_onboarding_selection();
        let next = if *selection.picks_location.read() {
            Route::OnboardingLocation {}
        } else {
            Route::OnboardingDetect {}
        };

        let revealed = use_splash().revealed();
        let intro = use_animation_with_dependencies(&revealed, |conf, revealed| {
            conf.on_creation(OnCreation::Run);
            conf.on_change(OnChange::Rerun);
            AnimNum::new(0., if *revealed { 1. } else { 0. })
                .time(2400)
                .ease(Ease::InOut)
                .function(Function::Sine)
        });
        let progress = intro.get().value();
        let written = (progress / TITLE_SHARE).min(1.);
        let rest = ((progress - TITLE_SHARE) / (1. - TITLE_SHARE)).clamp(0., 1.);

        let mut chrome = selection.chrome_opacity;
        use_side_effect_with_deps(&rest, move |&rest| chrome.set_if_modified(rest));
        use_drop(move || chrome.set_if_modified(1.));

        rect()
            .expanded()
            .child(
                rect()
                    .vertical()
                    .position(Position::new_absolute().left(44.).bottom(62.))
                    .spacing(6.)
                    .child(
                        label()
                            .text(t("oneclient.onboarding.welcome.title"))
                            .font_size(text_size(58.))
                            .font_family(title_font())
                            .font_weight(FontWeight::BOLD)
                            .line_height(1.05)
                            .color(write_on(colors::on_art(), written)),
                    )
                    .child(
                        label()
                            .text(t("oneclient.onboarding.welcome.subtitle"))
                            .font_size(text_size(18.))
                            .font_weight(FontWeight::MEDIUM)
                            .color(colors::on_art())
                            .opacity(rest),
                    ),
            )
            .child(
                rect()
                    .position(
                        Position::new_absolute()
                            .right(STAGE_MARGIN_PX)
                            .bottom(STAGE_MARGIN_PX),
                    )
                    .opacity(rest)
                    .child(start_button(next)),
            )
    }
}

fn write_on(color: Color, written: f32) -> Fill {
    if written >= 1. {
        return color.into();
    }
    let edge = written * (100. + SOFT_EDGE);
    LinearGradient::new()
        .angle(-90.)
        .stop((color, (edge - SOFT_EDGE).max(0.)))
        .stop((colors::with_alpha(color, 0), edge.min(100.)))
        .into()
}
