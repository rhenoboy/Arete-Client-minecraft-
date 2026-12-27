use std::time::{Duration, Instant};

use freya::prelude::*;
use freya::query::QueryStateData;
use freya::router::*;

use crate::Route;
use crate::components::Button;
use crate::components::{
    ART_PREVIEW_EDGE, AppNavbar, CodeBlock, CrashDialog, DynamicArt, FileDropOverlay, Icon,
    IconType, OverlayPopup, PageGlow, ParallaxArt, Picture, Steps, accept_drop, bundled_art,
    copy_button, use_home_stack, use_picture, use_provide_home_stack, use_provide_lobby,
    use_provide_stage, use_stage,
};
use crate::i18n::{t, tf};
use crate::layout::AnimatedAppOutlet;
use crate::motion::use_animations_enabled;
use crate::use_settings_snapshot;
use oneclient_core::clusters::Cluster;
use oneclient_core::images::BACKGROUND_IMAGE_EDGE;
use oneclient_db::models::ClusterId;

use crate::components::upload_mclogs::use_mclogs_feedback;
use crate::hooks::{
    ActiveClusterState, BROWSER_COMPAT_DEFAULT, BrowserCompatState, BrowserStateStore,
    BrowserTypeState, DataPackWorldState, settled_or_loading, use_active_cluster_id, use_clusters,
    use_current_account, use_dispatch, use_game_snapshot, use_launcher, use_provide_active_cluster,
    use_provide_browser_compat, use_provide_browser_state, use_provide_browser_type,
    use_provide_datapack_world, use_splash, use_upload_log,
};
use crate::theme::{self, colors, rounded, text_size};
use crate::utils::home_cluster;
use oneclient_events::LaunchStage;
use std::collections::HashMap;
use std::path::PathBuf;

#[derive(PartialEq)]
pub struct AppShell;

impl Component for AppShell {
    fn render(&self) -> impl IntoElement {
        let active_cluster = use_state(|| None::<ClusterId>);
        use_provide_active_cluster(ActiveClusterState(active_cluster));
        use_provide_lobby();
        use_provide_home_stack();
        use_provide_stage();

        let browser_compat = use_state(|| BROWSER_COMPAT_DEFAULT);
        use_provide_browser_compat(BrowserCompatState(browser_compat));

        let browser_state = use_state(HashMap::new);
        use_provide_browser_state(BrowserStateStore(browser_state));

        let browser_type = use_state(|| "mod".to_string());
        use_provide_browser_type(BrowserTypeState(browser_type));

        let datapack_world = use_state(HashMap::new);
        use_provide_datapack_world(DataPackWorldState(datapack_world));

        let mclogs_feedback = use_mclogs_feedback(use_upload_log());

        let dispatch = use_dispatch();
        if let Some(account) = settled_or_loading(&use_current_account()) {
            dispatch.sync_chat_owner(account.as_ref());
        }

        // `FileDrop` bubbles so anything a drop zone doesn't `stop_propagation()` lands here
        let mut drop_hovering = use_state(|| false);
        let drop_pending = use_state(Vec::<PathBuf>::new);
        let dropped_modpacks = use_state(Vec::<PathBuf>::new);

        let game = use_game_snapshot();

        let running_cluster = game
            .stages
            .iter()
            .find(|(_, s)| **s == LaunchStage::Running)
            .map(|(id, _)| *id);

        // Peeked so turning the setting back on mid-game doesn't yank the view
        let station = use_dispatch().station();
        use_side_effect_with_deps(&running_cluster, move |running| {
            let open_log = station.peek().settings.settings.open_game_log_on_launch;
            if let Some(cluster_id) = *running
                && open_log
            {
                spawn(async move {
                    let _ = RouterContext::get().push(Route::ProcessLogs { cluster_id });
                });
            }
        });

        rect()
            .vertical()
            .width(Size::fill())
            .height(Size::fill())
            .color(colors::fg_primary())
            .overflow(Overflow::Clip)
            .on_global_file_hover({
                let dispatch = dispatch.clone();
                move |_| {
                    dispatch.close_notification_center();
                    drop_hovering.set(true);
                }
            })
            .on_global_file_hover_cancelled(move |_| drop_hovering.set(false))
            .on_file_drop(move |e: Event<FileEventData>| {
                dispatch.close_notification_center();
                drop_hovering.set(false);
                accept_drop(&e.file_paths, drop_pending, dropped_modpacks);
            })
            .child(AppNavbar)
            .child(AppHomeBackground)
            .child(
                rect()
                    .width(Size::fill())
                    .height(Size::fill())
                    .child(AnimatedRouter::<Route>::new(AnimatedAppOutlet)),
            )
            .child(FileDropOverlay {
                hovering: drop_hovering,
                pending: drop_pending,
                modpacks: dropped_modpacks,
            })
            .maybe_child(
                game.error
                    .clone()
                    .map(|message| LaunchErrorDialog { message }.into_element()),
            )
            .maybe_child(
                game.current_crash()
                    .filter(|_| game.error.is_none())
                    .map(|crash| CrashDialog { crash }.into_element()),
            )
            .maybe_child(mclogs_feedback)
    }
}

pub fn hides_overlay(route: &Route) -> bool {
    matches!(route, Route::Home {})
}

#[derive(PartialEq)]
struct LaunchErrorDialog {
    message: String,
}

impl Component for LaunchErrorDialog {
    fn render(&self) -> impl IntoElement {
        let dispatch = crate::hooks::use_dispatch();
        let close = dispatch.clone();
        let outside_close = dispatch.clone();
        let copy_dispatch = dispatch.clone();
        OverlayPopup::new()
            .on_close(move |_| close.dismiss_game_error())
            .child(
                rect()
                    .width(Size::window_percent(100.))
                    .height(Size::window_percent(100.))
                    .center()
                    .on_press(move |_| outside_close.dismiss_game_error())
                    .child(
                        rect()
                            .vertical()
                            .width(Size::px(560.))
                            .background(colors::page_elevated())
                            .corner_radius(rounded(16.))
                            .padding(Gaps::new_all(24.))
                            .spacing(16.)
                            .border(crate::ui::border_all_color(1., colors::component_border()))
                            .on_press(|e: Event<PressEventData>| e.stop_propagation())
                            .child(
                                rect()
                                    .horizontal()
                                    .cross_align(Alignment::Center)
                                    .spacing(10.)
                                    .child(
                                        Icon::new(IconType::AlertTriangle)
                                            .size(20.)
                                            .color(colors::danger()),
                                    )
                                    .child(
                                        label()
                                            .text(t("oneclient.layout.game_error.title"))
                                            .font_size(text_size(18.))
                                            .font_weight(FontWeight::SEMI_BOLD)
                                            .color(colors::fg_primary()),
                                    ),
                            )
                            .child(
                                label()
                                    .text(t("oneclient.layout.game_error.description"))
                                    .font_size(text_size(13.))
                                    .color(colors::fg_secondary()),
                            )
                            .child(
                                CodeBlock::new(self.message.clone())
                                    .background(colors::page())
                                    .height(260.),
                            )
                            .child(
                                rect()
                                    .horizontal()
                                    .width(Size::fill())
                                    .main_align(Alignment::End)
                                    .spacing(10.)
                                    .child(copy_button(
                                        self.message.clone(),
                                        t("oneclient.layout.game_error.copied"),
                                        copy_dispatch,
                                    ))
                                    .child(
                                        Button::new()
                                            .primary()
                                            .on_press(move |_| dispatch.dismiss_game_error())
                                            .text(t("oneclient.common.close")),
                                    ),
                            ),
                    ),
            )
    }
}

pub const HOME_BACKGROUND_ASSET: &str = "backgrounds/Home.jpg";

fn home_art(cluster: Option<&Cluster>) -> DynamicArt {
    cluster
        .map_or_else(DynamicArt::fallback, DynamicArt::for_cluster)
        .max_edge(BACKGROUND_IMAGE_EDGE)
        .preview_edge(ART_PREVIEW_EDGE)
}

/// Warms the home art at the root so its three async hops overlap startup behind the
/// splash left to Home the fallback lingers on screen after the curtain lifts
#[derive(PartialEq, Clone, Copy)]
pub struct HomeArtPrefetch;

impl Component for HomeArtPrefetch {
    fn render(&self) -> impl IntoElement {
        // Before the launcher is ready every query errors and a settled error is not
        // retried until a new subscriber mounts
        if !use_launcher().ready {
            return rect().into_element();
        }
        HomeArtWarm.into_element()
    }
}

#[derive(PartialEq, Clone, Copy)]
struct HomeArtWarm;

impl Component for HomeArtWarm {
    fn render(&self) -> impl IntoElement {
        let clusters_query = use_clusters();
        let art = {
            let reader = clusters_query.read();
            let state = reader.state();
            // No active cluster this early so this picks the same one `AppHomeBackground` will
            let clusters = state.ok().map_or(&[][..], Vec::as_slice);
            home_art(home_cluster(clusters, None))
        };
        let _ = art.use_bytes();

        rect().into_element()
    }
}

#[derive(PartialEq, Clone, Copy)]
pub struct AppHomeBackground;

impl Component for AppHomeBackground {
    fn render(&self) -> impl IntoElement {
        let parallax_enabled = use_settings_snapshot().settings.dynamic_background_enabled;
        let clusters_query = use_clusters();
        let active_id = use_active_cluster_id();
        let launcher = use_launcher();
        let splash = use_splash();

        // The home view is populated once these settle which releases the splash curtain
        let clusters_settled = matches!(
            &*clusters_query.read().state(),
            QueryStateData::Settled { .. }
        );
        let home_ready = clusters_settled && !launcher.fetching;
        use_side_effect_with_deps(&home_ready, move |&ready| {
            if ready {
                let mut flag = splash.home_ready;
                if !*flag.peek() {
                    flag.set(true);
                }
            }
        });

        let (art, cluster_id) = {
            let reader = clusters_query.read();
            let state = reader.state();
            let clusters = state.ok().map_or(&[][..], Vec::as_slice);
            let chosen = home_cluster(clusters, *active_id.read());
            (home_art(chosen), chosen.map(|c| c.id))
        };
        let Shown {
            now, before, fade, ..
        } = use_shown_art(&art, cluster_id);

        let stage = use_stage();
        let home_stack = use_home_stack();
        let (scroll, progress) = home_stack.map_or((0., 0.), |stack| {
            (*stack.scroll.read(), *stack.progress.read())
        });
        // Home scrolls away together with its picture, which is gone once the versions are there
        let visible = (1. - stage.map_or(0., |stage| *stage.covered.read()))
            * (1. - ((progress - 0.5) / 0.45).clamp(0., 1.));
        let steps = Steps {
            top_left: stage.map(|stage| *stage.menu.read()),
            bottom_right: stage.map(|stage| *stage.dock.read()),
            outer: theme::soft_px(theme::STAGE_ROUNDING_PX),
            inner: theme::soft_px(theme::STAGE_ROUNDING_PX - 4.),
        };

        rect()
            .expanded()
            .position(Position::new_absolute())
            .interactive(false)
            .child(PageGlow {
                picture: now.clone(),
                before: before.clone(),
                fade,
            })
            .maybe_child((visible > 0.001).then(|| {
                rect()
                    .expanded()
                    .position(Position::new_absolute())
                    .padding(theme::STAGE_MARGIN_PX)
                    .offset_y(-scroll)
                    .opacity(visible)
                    .child(ParallaxArt {
                        picture: now,
                        before,
                        fade,
                        parallax_enabled,
                        shade: true,
                        steps,
                    })
                    .into_element()
            }))
    }
}

/// The picture on screen, and the one it is replacing
#[derive(Clone, Default)]
struct Shown {
    now: Option<Picture>,
    before: Option<Picture>,
    fade: f32,
    /// Where `now` came from, whatever its size
    source: String,
}

/// How long to wait for the picture of a version before showing the default one
const ART_PATIENCE: Duration = Duration::from_millis(1500);
const ART_FADE: Duration = Duration::from_millis(420);

/// Blends from picture to picture. The one before stays until the next one is really there
fn use_shown_art(art: &DynamicArt, cluster_id: Option<ClusterId>) -> Shown {
    let ticker = use_hook(RenderingTicker::get);
    let animations = use_animations_enabled();
    let mut shown = use_state(Shown::default);
    let mut fading = use_state(|| None::<OwnedTaskHandle>);

    let mut waited_for = use_state(|| None::<Option<ClusterId>>);
    let mut waiting = use_state(|| None::<OwnedTaskHandle>);
    use_side_effect_with_deps(&cluster_id, move |&cluster_id| {
        let patience = spawn(async move {
            tokio::time::sleep(ART_PATIENCE).await;
            waited_for.set(Some(cluster_id));
        });
        waiting.set(Some(patience.owned()));
    });

    let loaded = art.use_loaded_bytes();
    let gave_up = *waited_for.read() == Some(cluster_id);
    let wanted = loaded.or_else(|| {
        (gave_up || shown.peek().now.is_none()).then(|| (String::new(), bundled_art()))
    });
    let picture = use_picture(wanted.as_ref().map(|(_, bytes)| bytes));
    let source = wanted.map(|(key, _)| {
        // The key starts with the size, and a sharper version of the same picture isn't a new one
        key.split_once('|')
            .map_or(key.clone(), |(_, url)| url.to_string())
    });

    let next = source.zip(picture);
    use_side_effect_with_deps(&(next, animations), move |(next, animations)| {
        let Some((source, picture)) = next.clone() else {
            return;
        };
        let current = shown.peek().clone();
        if current.source == source || current.now.is_none() || !animations {
            let same = current.source == source;
            shown.set(Shown {
                now: Some(picture),
                before: current.before.filter(|_| same),
                fade: if same { current.fade } else { 1. },
                source,
            });
            return;
        }

        shown.set(Shown {
            now: Some(picture),
            before: current.now,
            fade: 0.,
            source,
        });
        let ticker = ticker.clone();
        let fade = spawn(async move {
            let window = Platform::get().current_window();
            let started = Instant::now();
            loop {
                window.request_redraw();
                ticker.tick().await;
                let at = (started.elapsed().as_secs_f32() / ART_FADE.as_secs_f32()).min(1.);
                let mut shown = shown.write();
                shown.fade = 1. - (1. - at).powi(3);
                if at >= 1. {
                    shown.before = None;
                    break;
                }
            }
        });
        fading.set(Some(fade.owned()));
    });

    shown.read().clone()
}

pub(crate) fn navigate_back(at_home: bool) {
    let router = RouterContext::get();
    if router.can_go_back() {
        router.go_back();
    } else if !at_home {
        let _ = router.push(Route::Home {});
    }
}

pub(crate) fn back_button(destination: &str) -> impl IntoElement {
    Button::new()
        .ghost()
        .small()
        .on_press(|_| {
            // Only rendered off home so the history-empty fallback is reachable
            navigate_back(false);
        })
        .margin(Gaps::new(0., 0., 6., 20.))
        .child(Icon::new(IconType::ArrowLeft).size(12.))
        .text(tf("oneclient.layout.back_to", &[&destination]))
}
