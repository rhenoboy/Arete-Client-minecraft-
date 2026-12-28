use freya::{
    animation::*,
    prelude::*,
    router::{RouterContext, use_route},
};

use super::{
    CAPSULE_GAP_PX, CAPSULE_MARGIN_PX, LOGO_LEFT_PX, capsule, logo, menu_step,
    status_chip::StatusChip,
};
use crate::theme::text_size;
use crate::ui::border_all_color;
use crate::{
    Route,
    components::{Avatar, HomeStack, Icon, IconType, use_home_stack, use_stage},
    hooks::{
        settled_or_loading, try_default_account, use_active_cluster_id, use_browser_type,
        use_chat_allowed, use_chat_unread, use_clusters, use_current_account, use_dispatch,
        use_notifications_snapshot,
    },
    i18n::t,
    theme,
    utils::default_cluster,
};

const NAVBAR_INTRO_MS: u64 = 460;
const WORDMARK_MIN_WIDTH_PX: f32 = 740.;
const NAV_LINK_HEIGHT_PX: f32 = 40.;
const AVATAR_PX: f32 = 32.;

#[derive(PartialEq)]
pub struct Navbar;

impl Component for Navbar {
    fn render(&self) -> impl IntoElement {
        let mut navbar_width = use_state(|| 0f32);
        let intro = use_animation(|conf| {
            conf.on_creation(OnCreation::Run);
            AnimNum::new(0., 1.)
                .time(NAVBAR_INTRO_MS)
                .ease(Ease::Out)
                .function(Function::Cubic)
        });
        let eased = intro.get().value();
        let slide = (1.0 - eased) * -theme::NAVBAR_HEIGHT_PX;

        let stage = use_stage();
        let measured = *navbar_width.read();
        let show_wordmark = measured <= 0. || measured > WORDMARK_MIN_WIDTH_PX;

        rect()
            .width(Size::fill())
            .height(Size::px(theme::NAVBAR_HEIGHT_PX))
            .position(Position::new_absolute().top(0.).left(0.))
            .layer(Layer::OverlayLevel(2))
            .child(
                rect()
                    .width(Size::fill())
                    .height(Size::fill())
                    .horizontal()
                    .content(Content::Flex)
                    .cross_align(Alignment::Center)
                    .padding(Gaps::new(0., CAPSULE_MARGIN_PX, 0., LOGO_LEFT_PX))
                    .offset_y(slide)
                    .opacity(eased)
                    .on_sized(move |event: Event<SizedEventData>| {
                        let next = event.data().area.width();
                        if (*navbar_width.peek() - next).abs() > 0.5 {
                            navbar_width.set(next);
                        }
                    })
                    .child(
                        rect()
                            .horizontal()
                            .cross_align(Alignment::Center)
                            .on_sized(move |event: Event<SizedEventData>| {
                                // The picture on Home leaves this much out of its corner
                                if let Some(stage) = stage {
                                    let mut menu = stage.menu;
                                    let width = event.data().area.width();
                                    menu.set_if_modified(menu_step(LOGO_LEFT_PX + width));
                                }
                            })
                            .spacing(22.)
                            .child(logo(show_wordmark))
                            .child(navbar_links()),
                    )
                    .child(NavbarRight),
            )
            .child(
                rect()
                    .window_drag()
                    .width(Size::window_percent(100.))
                    .height(Size::px(theme::NAVBAR_HEIGHT_PX))
                    .position(Position::new_absolute().top(0.).left(0.).right(0.)),
            )
    }
}

fn navbar_links() -> impl IntoElement {
    let route = use_route::<Route>();
    let at_home = matches!(route, Route::Home {});
    let versions_open = use_home_stack().is_some_and(|stack| *stack.on_versions.read());
    let browse_target = browse_target();

    rect()
        .horizontal()
        .cross_align(Alignment::Center)
        .spacing(2.)
        .child(NavLink {
            active: at_home && !versions_open,
            target: NavTarget::Home,
            nav_label: t("oneclient.components.navbar.home"),
        })
        .child(NavLink {
            active: route == Route::Clusters {} || (at_home && versions_open),
            target: NavTarget::Versions,
            nav_label: t("oneclient.components.navbar.versions"),
        })
        .child(NavLink {
            active: matches!(
                route,
                Route::Browser {
                    pick_cluster: true,
                    ..
                }
            ),
            target: NavTarget::Route(browse_target),
            nav_label: t("oneclient.components.navbar.browse"),
        })
        .child(NavLink {
            active: route == Route::Photos {},
            target: NavTarget::Route(Route::Photos {}),
            nav_label: t("oneclient.components.navbar.photos"),
        })
}

/// Falls back active cluster then most recently played then Versions when none exist
fn browse_target() -> Route {
    let clusters = settled_or_loading(&use_clusters()).unwrap_or_default();
    let active = *use_active_cluster_id().read();
    let package_type = use_browser_type().read().clone();

    match default_cluster(clusters, active) {
        Some(cluster) => Route::Browser {
            cluster_id: cluster.id,
            package_type: crate::view::app::browser::browsable_type(&package_type, &cluster),
            pick_cluster: true,
        },
        None => Route::Clusters {},
    }
}

#[derive(PartialEq, Clone)]
enum NavTarget {
    Route(Route),
    /// Home's page, scrolled back up to the top if it was on the versions page
    Home,
    Versions,
}

#[derive(PartialEq)]
struct NavLink {
    active: bool,
    target: NavTarget,
    nav_label: &'static str,
}

impl Component for NavLink {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id);

        let active = self.active;
        let target = self.target.clone();
        let stack = use_home_stack();
        let at_home = matches!(use_route::<Route>(), Route::Home {});
        let nav_label = self.nav_label;

        let lit = active || hovering() || focused().is_focused();

        rect()
            .horizontal()
            .height(Size::px(NAV_LINK_HEIGHT_PX))
            .center()
            .padding(Gaps::new_symmetric(0., 18.))
            .corner_radius(theme::pill())
            .background(if active {
                theme::colors::ghost_overlay_hover()
            } else if hovering() {
                theme::colors::ghost_overlay()
            } else {
                Color::TRANSPARENT
            })
            .maybe(focused().is_focused(), |el| {
                el.border(border_all_color(1.5, theme::colors::brand()))
            })
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .on_press(move |e: Event<PressEventData>| {
                e.prevent_default();
                match &target {
                    NavTarget::Route(_) if active => {}
                    NavTarget::Route(route) => {
                        let _ = RouterContext::get().push(route.clone());
                    }
                    NavTarget::Home => {
                        if let Some(stack) = stack {
                            stack.set_open(false);
                        }
                        if !at_home {
                            let _ = RouterContext::get().push(Route::Home {});
                        }
                    }
                    NavTarget::Versions => match stack {
                        Some(stack) => {
                            stack.set_open(true);
                            if !at_home {
                                let _ = RouterContext::get().push(Route::Home {});
                            }
                        }
                        None => {
                            let _ = RouterContext::get().push(Route::Clusters {});
                        }
                    },
                }
            })
            .on_pointer_over(move |_| hovering.set(true))
            .on_pointer_out(move |_| hovering.set(false))
            .cursor(CursorIcon::Pointer)
            .child(
                label()
                    .text(nav_label)
                    .font_size(text_size(15.))
                    .font_weight(FontWeight::SEMI_BOLD)
                    .color(if lit {
                        theme::colors::fg_primary()
                    } else {
                        theme::colors::fg_secondary()
                    }),
            )
    }
}

/// How much of the picture on Home is behind the window buttons, from 0 to 1
fn art_behind(route: &Route, stack: Option<HomeStack>) -> f32 {
    if !matches!(route, Route::Home {}) {
        return 0.;
    }
    let scrolled = stack.map_or(0., |stack| *stack.progress.read());
    1. - (scrolled * 2.).min(1.)
}

#[derive(PartialEq)]
struct NavbarRight;

impl Component for NavbarRight {
    fn render(&self) -> impl IntoElement {
        let over_art = art_behind(&use_route::<Route>(), use_home_stack());
        let foreground = (over_art > 0.5).then(theme::colors::on_art);
        let current_account = use_current_account();
        let dispatch = use_dispatch();
        let unread = use_notifications_snapshot().unread_count();
        let unread_chats = use_chat_unread();
        let chat_allowed = use_chat_allowed();

        let has_account = settled_or_loading(&current_account)
            .is_none_or(|account| account.is_some_and(|account| account.is_microsoft()));

        let account_uuid = try_default_account(&current_account)
            .map(|account| account.id.to_string())
            .unwrap_or_else(|| uuid::Uuid::nil().to_string());

        let social_dispatch = dispatch.clone();
        let toggle_social = move |_| {
            if crate::view::chat::is_chat_window_open() {
                crate::view::chat::open_chat_window();
            } else {
                social_dispatch.toggle_social();
            }
        };

        let notif_dispatch = dispatch.clone();
        let open_notifications = move |_| {
            notif_dispatch.toggle_notification_center();
        };

        let open_control_center = move |_| {
            dispatch.toggle_control_center();
        };

        let buttons = capsule(over_art)
            .maybe_child(chat_allowed.then(|| {
                super::navbar_button(foreground)
                    .tooltip(t("oneclient.components.navbar.social"))
                    .enabled(has_account)
                    .child(social_icon(unread_chats))
                    .on_press(toggle_social)
            }))
            .child(
                super::navbar_button(foreground)
                    .tooltip(t("oneclient.components.navbar.notifications"))
                    .child(notification_bell(unread))
                    .on_press(open_notifications),
            )
            .child(rect().width(Size::px(4.)))
            .child(
                super::navbar_button(foreground)
                    .overflow(Overflow::None)
                    .tooltip(t("oneclient.components.navbar.control_center"))
                    .padding(0.0)
                    .on_press(open_control_center)
                    .child(Avatar::new(account_uuid).size(AVATAR_PX)),
            )
            .child(rect().width(Size::px(8.)))
            .child(super::window_controls_with(
                foreground,
                super::close_launcher,
            ));

        rect()
            .horizontal()
            .width(Size::flex(1.0))
            .main_align(Alignment::End)
            .cross_align(Alignment::Center)
            .spacing(CAPSULE_GAP_PX)
            .child(StatusChip {
                over_art: over_art > 0.5,
            })
            .child(buttons)
    }
}

fn social_icon(unread: bool) -> impl IntoElement {
    rect()
        .width(Size::px(20.))
        .height(Size::px(20.))
        .child(Icon::new(IconType::Users01).size(20.))
        .maybe_child(unread.then(|| {
            rect()
                .position(Position::new_absolute().top(-2.).right(-2.))
                .width(Size::px(8.))
                .height(Size::px(8.))
                .corner_radius(theme::pill())
                .background(theme::colors::brand())
                .layer(Layer::Relative(3))
                .into_element()
        }))
}

fn notification_bell(unread: usize) -> impl IntoElement {
    rect()
        .width(Size::px(20.))
        .height(Size::px(20.))
        .child(Icon::new(IconType::Bell01).size(20.))
        .maybe_child((unread > 0).then(|| {
            rect()
                .position(Position::new_absolute().top(-4.).right(-4.))
                .width(Size::px(16.))
                .height(Size::px(16.))
                .corner_radius(theme::pill())
                .background(theme::colors::danger())
                .layer(Layer::Relative(3))
                .center()
                .child(
                    label()
                        .text(if unread > 9 {
                            "9+".to_string()
                        } else {
                            unread.to_string()
                        })
                        .font_size(text_size(10.))
                        .font_weight(FontWeight::SEMI_BOLD)
                        .color(theme::colors::fg_primary()),
                )
                .into_element()
        }))
}
