mod account;
mod bundle_picker;
mod bundles;
mod detect;
mod location;
mod migration;
mod preferences;
mod selection;
mod summary;
#[cfg(test)]
pub(crate) mod test_support;
mod welcome;

pub(crate) use selection::{
    UNCREATED_CLUSTER, bundle_plan, bundle_taken, default_selection, is_default_bundle,
    is_default_file, pkg_key, set_archive_selected,
};

pub use account::OnboardingAccount;
pub use bundle_picker::OnboardingBundlePicker;
pub use bundles::OnboardingBundles;
pub use detect::OnboardingDetect;
pub use location::OnboardingLocation;
pub use migration::OnboardingMigration;
pub(crate) use migration::matching_new_cluster_id;
pub use preferences::OnboardingPreferences;
pub use summary::OnboardingSummary;
pub use welcome::OnboardingWelcome;

use std::sync::atomic::{AtomicUsize, Ordering};

use freya::animation::*;
use freya::prelude::*;
use freya::router::{RouterContext, use_route};

use crate::components::{Button, Icon, IconType, ParallaxArt, Steps, use_picture};
use crate::hooks::{has_migration_data, use_migration, use_onboarding_selection};
use crate::i18n::t;
use crate::theme::{
    STAGE_MARGIN_PX, STAGE_ROUNDING_PX, colors, pill, soft_px, text_size, title_font,
};
use crate::ui::entrance_motion_layer;
use crate::{AppAssets, Route};

pub fn onboarding_total(has_migration: bool, picks_location: bool) -> usize {
    6 + usize::from(has_migration) + usize::from(picks_location)
}

pub fn onboarding_step_index(route: &Route, has_migration: bool, picks_location: bool) -> usize {
    let location = usize::from(picks_location);
    let shift = location + usize::from(has_migration);

    match route {
        Route::OnboardingWelcome {} => 0,
        Route::OnboardingLocation {} => 1,
        Route::OnboardingMigration {} => 1 + location,
        Route::OnboardingAccount {} => 1 + shift,
        Route::OnboardingBundlePicker {} => 2 + shift,
        Route::OnboardingBundles {} => 3 + shift,
        Route::OnboardingPreferences {} => 4 + shift,
        Route::OnboardingSummary {} => 5 + shift,
        _ => 0,
    }
}

/// Where Back leads from the first step after the welcome and folder pages
pub(crate) fn first_step_back(picks_location: bool) -> Route {
    if picks_location {
        Route::OnboardingLocation {}
    } else {
        Route::OnboardingWelcome {}
    }
}

static LAST_STEP: AtomicUsize = AtomicUsize::new(0);

const SLIDE_DISTANCE: f32 = 44.;

pub(crate) fn onboarding_slide(content: impl IntoElement) -> impl IntoElement {
    let route = use_route::<Route>();
    let migration_query = use_migration();
    let selection = use_onboarding_selection();
    let step = onboarding_step_index(
        &route,
        has_migration_data(&migration_query),
        *selection.picks_location.read(),
    );
    let reduce_motion = selection.reduce_motion;

    let direction = use_hook(|| {
        let prev = LAST_STEP.swap(step, Ordering::Relaxed);
        if step >= prev { 1.0_f32 } else { -1.0 }
    });

    let anim = use_animation(|conf| {
        conf.on_creation(OnCreation::Run);
        AnimNum::new(0., 1.)
            .time(320)
            .ease(Ease::Out)
            .function(Function::Cubic)
    });

    let anim_finished = *anim.has_run_yet().read() && !*anim.is_running().read();
    let motion = !*reduce_motion.read();

    use_side_effect_with_deps(&anim_finished, move |&finished| {
        if finished {
            Platform::get().current_window().request_redraw();
        }
    });

    let p = if anim_finished {
        1.0
    } else {
        anim.get().value()
    };
    let slide_x = if motion {
        direction * (1. - p) * SLIDE_DISTANCE
    } else {
        0.
    };
    let opacity = if motion && !anim_finished { p } else { 1. };

    rect()
        .width(Size::fill())
        .height(Size::flex(1.0))
        .child(entrance_motion_layer(slide_x, 0., opacity, content))
        .into_element()
}

const COMPACT_PAGE_WIDTH: f32 = 1100.;
const SHORT_PAGE_HEIGHT: f32 = 720.;

/// Narrow windows drop the picture column (see `onboarding_page`)
pub(crate) fn onboarding_compact() -> bool {
    Platform::get().current_window().root_size.read().width < COMPACT_PAGE_WIDTH
}

/// Narrow or short windows, where steps should tighten up to keep their choices on screen
pub(crate) fn onboarding_dense() -> bool {
    let size = *Platform::get().current_window().root_size.read();
    onboarding_needs_scroll(size.width, size.height)
}

fn onboarding_needs_scroll(width: f32, height: f32) -> bool {
    width < COMPACT_PAGE_WIDTH || height < SHORT_PAGE_HEIGHT
}

pub(crate) fn onboarding_page(
    picture: StepPicture,
    content: impl IntoElement,
    nav: impl IntoElement,
) -> impl IntoElement {
    // Below this width the picture would squeeze the step into a sliver, so it drops out
    // and the step takes the whole width, scrolling if it is still too tall
    let size = *Platform::get().current_window().root_size.read();
    let compact = size.width < COMPACT_PAGE_WIDTH;
    let scrollable = onboarding_needs_scroll(size.width, size.height);

    let body = if compact {
        ScrollView::new()
            .width(Size::fill())
            .height(Size::fill())
            .child(
                rect()
                    .vertical()
                    .width(Size::fill())
                    .padding(Gaps::new(16., 40., 20., 40.))
                    .child(content),
            )
            .into_element()
    } else {
        let content = rect()
            .vertical()
            .width(Size::fill())
            .padding(Gaps::new(48., 80., 40., 24.))
            .child(content);
        let details = if scrollable {
            ScrollView::new()
                .width(Size::flex(1.0))
                .height(Size::fill())
                .child(content)
                .into_element()
        } else {
            rect()
                .width(Size::flex(1.0))
                .height(Size::fill())
                .vertical()
                .main_align(Alignment::Center)
                .child(content)
                .into_element()
        };
        rect()
            .horizontal()
            .width(Size::fill())
            .height(Size::fill())
            .content(Content::Flex)
            .child(picture_column(picture))
            .child(details)
            .into_element()
    };

    rect()
        .vertical()
        .width(Size::fill())
        .height(Size::fill())
        .content(Content::Flex)
        .child(onboarding_slide(body))
        // Marks where scrolled content ends so it doesn't look cut off under the buttons
        .maybe_child(scrollable.then(|| {
            rect()
                .width(Size::fill())
                .height(Size::px(1.))
                .background(colors::component_border())
                .into_element()
        }))
        .child(nav)
        .into_element()
}

/// The Minecraft world shown beside a step
#[derive(PartialEq)]
pub(crate) struct StepPicture {
    file: &'static str,
    parallax: bool,
}

impl StepPicture {
    pub(crate) fn new(file: &'static str) -> Self {
        Self {
            file,
            parallax: false,
        }
    }

    pub(crate) fn parallax(mut self, parallax: bool) -> Self {
        self.parallax = parallax;
        self
    }
}

impl Component for StepPicture {
    fn render(&self) -> impl IntoElement {
        let file = self.file;
        let bytes = use_hook(|| AppAssets::get_bytes(file).unwrap_or_default());
        let picture = use_picture(Some(&bytes));

        rect().expanded().child(ParallaxArt {
            parallax_enabled: self.parallax,
            steps: Steps {
                outer: soft_px(STAGE_ROUNDING_PX),
                ..Steps::default()
            },
            ..ParallaxArt::new(picture)
        })
    }
}

pub(crate) fn picture_column(picture: StepPicture) -> impl IntoElement {
    rect()
        .width(Size::flex(1.0))
        .height(Size::fill())
        .padding(Gaps::new(0., 24., STAGE_MARGIN_PX, STAGE_MARGIN_PX))
        .child(picture)
}

/// The step in the picture on the first page for its button
pub(crate) const WELCOME_STEP: (f32, f32) = (START_WIDTH_PX + 14., START_HEIGHT_PX + 14.);
const START_WIDTH_PX: f32 = 176.;
const START_HEIGHT_PX: f32 = 60.;
const NAV_BUTTON_HEIGHT_PX: f32 = 48.;

pub(crate) fn start_button(next: Route) -> impl IntoElement {
    Button::new()
        .primary()
        .width(Size::px(START_WIDTH_PX))
        .height(Size::px(START_HEIGHT_PX))
        .spacing(10.)
        .font_family(title_font())
        .font_size(text_size(19.))
        .font_weight(FontWeight::BOLD)
        .on_press(move |_| {
            let _ = RouterContext::get().replace(next.clone());
        })
        .text(t("oneclient.common.next"))
        .child(Icon::new(IconType::ArrowRight).size(20.))
}

pub(crate) fn onboarding_nav(
    back: Option<Route>,
    next: Route,
    next_enabled: bool,
) -> impl IntoElement {
    onboarding_nav_action(back, t("oneclient.common.next"), next_enabled, move |()| {
        let _ = RouterContext::get().replace(next.clone());
    })
}

pub(crate) fn onboarding_nav_action(
    back: Option<Route>,
    next_label: &str,
    next_enabled: bool,
    on_next: impl FnMut(()) + 'static,
) -> impl IntoElement {
    let mut on_next = on_next;

    nav_row()
        .maybe_child(back.map(back_button))
        .child(
            nav_button()
                .primary()
                .enabled(next_enabled)
                .on_press(move |_| on_next(()))
                .text(next_label.to_string())
                .child(Icon::new(IconType::ArrowRight).size(17.)),
        )
        .into_element()
}

/// The row with the buttons at the bottom of a step
pub(crate) fn nav_row() -> Rect {
    rect()
        .horizontal()
        .width(Size::fill())
        .main_align(Alignment::End)
        .cross_align(Alignment::Center)
        .spacing(10.)
        .padding(Gaps::new(4., STAGE_MARGIN_PX, STAGE_MARGIN_PX, 40.))
}

pub(crate) fn nav_button() -> Button {
    Button::new()
        .height(Size::px(NAV_BUTTON_HEIGHT_PX))
        .padding(Gaps::new_symmetric(0., 30.))
        .spacing(8.)
        .font_size(text_size(15.))
        .font_weight(FontWeight::SEMI_BOLD)
}

pub(crate) fn back_button(to: Route) -> Button {
    nav_button()
        .secondary()
        .on_press(move |_| {
            let _ = RouterContext::get().replace(to.clone());
        })
        .text(t("oneclient.common.back"))
}

pub(crate) fn version_chip(
    text: &str,
    active: bool,
    on_press: impl FnMut(()) + 'static,
) -> Element {
    let mut on_press = on_press;

    rect()
        .horizontal()
        .height(Size::px(34.))
        .center()
        .padding(Gaps::new_symmetric(0., 16.))
        .corner_radius(pill())
        .background(colors::choice_bg(active, false))
        .a11y_role(AccessibilityRole::Button)
        .cursor(CursorIcon::Pointer)
        .on_press(move |_| on_press(()))
        .child(
            label()
                .text(text.to_string())
                .font_size(text_size(13.))
                .font_weight(FontWeight::MEDIUM)
                .color(if active {
                    colors::fg_primary()
                } else {
                    colors::fg_secondary()
                }),
        )
        .into_element()
}

pub(crate) fn step_heading(title: &str, subtitle: &str) -> impl IntoElement {
    rect()
        .vertical()
        .width(Size::fill())
        .spacing(8.)
        .child(
            label()
                .text(title.to_string())
                .font_size(text_size(36.))
                .font_family(title_font())
                .font_weight(FontWeight::BOLD)
                .color(colors::fg_primary()),
        )
        .child(
            label()
                .text(subtitle.to_string())
                .font_size(text_size(16.))
                .color(colors::fg_secondary()),
        )
        .into_element()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn onboarding_keeps_content_scrollable_in_wide_short_windows() {
        assert!(onboarding_needs_scroll(1240., 600.));
        assert!(onboarding_needs_scroll(820., 900.));
        assert!(!onboarding_needs_scroll(1240., 900.));
    }

    fn flow(has_migration: bool, picks_location: bool) -> Vec<Route> {
        let mut routes = vec![Route::OnboardingWelcome {}];

        if picks_location {
            routes.push(Route::OnboardingLocation {});
        }

        if has_migration {
            routes.push(Route::OnboardingMigration {});
        }

        routes.extend([
            Route::OnboardingAccount {},
            Route::OnboardingBundlePicker {},
            Route::OnboardingBundles {},
            Route::OnboardingPreferences {},
            Route::OnboardingSummary {},
        ]);

        routes
    }

    #[test]
    fn every_run_numbers_its_steps_one_after_another() {
        for has_migration in [false, true] {
            for picks_location in [false, true] {
                let routes = flow(has_migration, picks_location);
                let total = onboarding_total(has_migration, picks_location);

                assert_eq!(
                    routes.len(),
                    total,
                    "the bar is drawn out of {total} but the run has {} steps \
                     (migration: {has_migration}, folder: {picks_location})",
                    routes.len()
                );

                for (position, route) in routes.iter().enumerate() {
                    assert_eq!(
                        onboarding_step_index(route, has_migration, picks_location),
                        position,
                        "{route:?} is numbered off its place in the run \
                         (migration: {has_migration}, folder: {picks_location})"
                    );
                }
            }
        }
    }
}
