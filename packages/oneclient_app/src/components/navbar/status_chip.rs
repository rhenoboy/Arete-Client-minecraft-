use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_net::status;

use super::{CAPSULE, CAPSULE_HEIGHT_PX};
use crate::components::{Icon, IconType, TooltipPlacement, use_tooltip_anchor};
use crate::hooks::{try_default_account, use_current_account};
use crate::i18n::{t, tf};
use crate::routes::Route;
use crate::theme::{colors, pill, text_size};

/// Narrower windows only show the icon
const TEXT_MIN_WINDOW_PX: f32 = 1000.;

#[derive(Clone, PartialEq)]
enum Issue {
    NoInternet,
    SignedOut(String),
    McAuthDown,
}

impl Issue {
    fn text(&self) -> &'static str {
        match self {
            Self::NoInternet => t("oneclient.components.status.no_internet"),
            Self::SignedOut(_) => t("oneclient.components.status.signed_out"),
            Self::McAuthDown => t("oneclient.components.status.mc_auth_down"),
        }
    }

    fn details(&self) -> String {
        match self {
            Self::NoInternet => t("oneclient.components.status.no_internet.details").to_string(),
            Self::SignedOut(name) => tf("oneclient.components.status.signed_out.details", &[name]),
            Self::McAuthDown => t("oneclient.components.status.mc_auth_down.details").to_string(),
        }
    }

    fn icon(&self) -> IconType {
        match self {
            Self::NoInternet => IconType::Globe01,
            Self::SignedOut(_) => IconType::Users01,
            Self::McAuthDown => IconType::AlertTriangle,
        }
    }

    fn color(&self) -> Color {
        match self {
            Self::NoInternet | Self::SignedOut(_) => colors::danger(),
            Self::McAuthDown => colors::code_warn(),
        }
    }

    fn act(&self) {
        match self {
            Self::SignedOut(_) => {
                let _ = RouterContext::get().push(Route::SettingsAccounts {});
            }
            Self::NoInternet | Self::McAuthDown => status::request_recheck(),
        }
    }
}

/// Says in the top bar what keeps you from playing. Pressing it takes you to the fix, or checks
/// the connection again
#[derive(PartialEq)]
pub(super) struct StatusChip {
    pub(super) over_art: bool,
}

impl Component for StatusChip {
    fn render(&self) -> impl IntoElement {
        let mut status = use_state(status::current);
        let mut hovering = use_state(|| false);
        let current_account = use_current_account();
        let a11y_id = use_a11y();

        use_hook(move || {
            status::request_recheck();
            let mut rx = status::subscribe();
            spawn(async move {
                while rx.changed().await.is_ok() {
                    status.set(*rx.borrow());
                }
            });
        });

        let signed_out = try_default_account(&current_account)
            .filter(|account| account.needs_sign_in())
            .map(|account| Issue::SignedOut(account.username));
        let service = *status.read();
        let issue = if !service.online {
            Some(Issue::NoInternet)
        } else if signed_out.is_some() {
            signed_out
        } else {
            (!service.mc_auth_up).then_some(Issue::McAuthDown)
        };
        let anchor = use_tooltip_anchor(
            issue.as_ref().map(|issue| issue.details().into()),
            TooltipPlacement::Bottom,
        );
        let Some(issue) = issue else {
            return rect().into_element();
        };

        let roomy = Platform::get().current_window().root_size.read().width >= TEXT_MIN_WINDOW_PX;
        let text_color = if self.over_art {
            colors::on_art()
        } else {
            colors::fg_primary()
        };
        let hovered = *hovering.read();
        let icon = Icon::new(issue.icon()).size(17.).color(issue.color());
        let text = issue.text();

        let chip = rect()
            .horizontal()
            .height(Size::px(CAPSULE_HEIGHT_PX))
            .center()
            .spacing(8.)
            .padding(Gaps::new_symmetric(0., if roomy { 16. } else { 11.5 }))
            .corner_radius(pill())
            .background(match (self.over_art, hovered) {
                (true, false) => CAPSULE,
                (true, true) => CAPSULE.with_a(200),
                (false, hovered) => issue.color().with_a(if hovered { 60 } else { 38 }),
            })
            .maybe(self.over_art, |el| el.backdrop_blur(18.))
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .a11y_alt(issue.details())
            .cursor(CursorIcon::Pointer)
            .on_pointer_enter(move |_| hovering.set(true))
            .on_pointer_leave(move |_| hovering.set(false))
            .on_press(move |_| issue.act())
            .child(icon)
            .maybe_child(roomy.then(|| {
                label()
                    .text(text)
                    .font_size(text_size(13.))
                    .font_weight(FontWeight::MEDIUM)
                    .max_lines(1)
                    .color(text_color)
            }));

        anchor.attach(chip).into_element()
    }
}
