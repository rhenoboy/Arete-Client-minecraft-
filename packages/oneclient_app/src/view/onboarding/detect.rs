use std::time::Duration;

use freya::prelude::*;
use freya::query::QueryStateData;
use freya::router::RouterContext;

use crate::Route;
use crate::hooks::{has_migration_data, use_launcher, use_migration};
use crate::i18n::t;
use crate::theme::{colors, text_size};

/// Looking for other launchers never holds setup up for longer than this
const PATIENCE: Duration = Duration::from_secs(4);

/// Waits for the scan of other launchers, then opens the first real step
#[derive(PartialEq)]
pub struct OnboardingDetect;

impl Component for OnboardingDetect {
    fn render(&self) -> impl IntoElement {
        let ready = use_launcher().ready;
        let query = use_migration();
        let settled = ready && matches!(&*query.read().state(), QueryStateData::Settled { .. });
        let mut waited = use_state(|| false);

        use_hook(move || {
            spawn(async move {
                tokio::time::sleep(PATIENCE).await;
                waited.set(true);
            });
        });

        if settled || *waited.read() {
            let next = if has_migration_data(&query) {
                Route::OnboardingMigration {}
            } else {
                Route::OnboardingAccount {}
            };
            let _ = RouterContext::get().replace(next);
            return rect().into_element();
        }

        rect()
            .width(Size::fill())
            .height(Size::fill())
            .center()
            .child(
                label()
                    .text(t("oneclient.startup.fetching"))
                    .font_size(text_size(14.))
                    .color(colors::fg_secondary()),
            )
            .into_element()
    }
}
