use std::collections::HashMap;
use std::path::PathBuf;

use chrono::Datelike;
use freya::prelude::*;
use oneclient_core::ScreenshotInfo;
use oneclient_core::settings::ViewLayout;

use crate::components::{
    Button, ContextMenu, Icon, IconType, LocalImage, OverlayPopup, ScreenshotViewer, ScrollArea,
    copy_screenshot, copy_screenshots, screenshot_context_menu,
};
use crate::hooks::{
    ScreenshotAction, Selection, query_is_loading, try_cluster_screenshots,
    use_cluster_screenshots, use_dispatch, use_screenshot_action, use_screenshot_folder_watch,
    use_selection, use_view_state,
};
use crate::i18n::{t, tf};
use crate::layout::cluster_content;
use crate::theme::{colors, rounded, text_size};
use crate::ui::{border_all_color, flow_grid, fmt_photo_date, grid_columns_for_width};
use crate::utils::{format_res, format_size};

use super::cluster_not_found;
use super::folder_list::{CONTROL_H, folder_button, layout_toggle};
use crate::hooks::use_cluster;

const THUMB_EDGE: u32 = 480;
const MAX_COL_W: f32 = 400.;
const GRID_GAP: f32 = 16.;
const TILE_PREVIEW_H: f32 = 168.;
/// How many show at first, and how many more every time: each one takes memory
const PAGE: usize = 60;

#[derive(PartialEq)]
pub struct ClusterScreenshots {
    pub cluster_id: i64,
}

impl Component for ClusterScreenshots {
    fn render(&self) -> impl IntoElement {
        let cluster = use_cluster(self.cluster_id);
        let folder = cluster
            .as_ref()
            .and_then(|c| c.game_dir().ok())
            .map(|d| d.join("screenshots"));

        let query = use_cluster_screenshots(self.cluster_id);
        // Otherwise a screenshot taken in game only shows up on the next visit
        use_screenshot_folder_watch(folder.clone(), query);

        if cluster.is_none() {
            return cluster_not_found();
        }

        cluster_content()
            .child(ScreenshotLibrary {
                title: None,
                shots: try_cluster_screenshots(&query).unwrap_or_default(),
                versions: HashMap::new(),
                loading: query_is_loading(&query),
                folder,
                view: "cluster.screenshots",
            })
            .into_element()
    }
}

/// Screenshots day by day, to look at, copy and delete. For one version, or for all of them
#[derive(PartialEq)]
pub(crate) struct ScreenshotLibrary {
    pub title: Option<Element>,
    pub shots: Vec<ScreenshotInfo>,
    /// The name of the version of a screenshot, only there when they come from more than one
    pub versions: HashMap<PathBuf, String>,
    pub loading: bool,
    pub folder: Option<PathBuf>,
    /// Where the choice between grid and list is kept
    pub view: &'static str,
}

impl Component for ScreenshotLibrary {
    fn render(&self) -> impl IntoElement {
        let shots = self.shots.clone();
        let folder = self.folder.clone();
        let action = use_screenshot_action();
        let view_mode = use_view_state(self.view).layout;
        let mut shown = use_state(|| PAGE);
        let menu_dispatch = use_dispatch();

        let selection = use_selection::<PathBuf>();
        let mut viewing = use_state(|| None::<usize>);
        let mut confirm_delete = use_state(|| false);
        let grid_width = use_state(|| 0f32);
        let mut menu = use_state(|| None::<(f32, f32, PathBuf)>);

        let order: Vec<PathBuf> = shots.iter().map(|s| s.path.clone()).collect();
        let selected = selection.selected_in(&order);
        let editing = selection.is_active();

        let toolbar = toolbar_row(
            self.title.clone(),
            &shots,
            folder,
            view_mode,
            editing,
            selection,
            selected.clone(),
            confirm_delete,
        );

        let content: Element = if shots.is_empty() {
            empty_state(self.loading).into_element()
        } else {
            let covered = viewing.read().is_some() || menu.read().is_some();
            let mut days: Vec<(chrono::NaiveDate, Vec<Element>)> = Vec::new();
            for (idx, info) in shots.iter().enumerate().take(*shown.read()) {
                let version = self.versions.get(&info.path).cloned();
                let info = info.clone();
                let is_selected = selected.contains(&info.path);

                let activate_path = info.path.clone();
                let activate_order = order.clone();
                let on_activate = move |_| {
                    if editing || selection.modifier_held() {
                        selection.click(activate_path.clone(), &activate_order);
                    } else {
                        viewing.set(Some(idx));
                    }
                };

                let ctx_path = info.path.clone();
                let on_context: EventHandler<(f32, f32)> = (move |(x, y)| {
                    menu.set(Some((x, y, ctx_path.clone())));
                })
                .into();

                let day = info.created.with_timezone(&chrono::Local).date_naive();
                let item = match *view_mode.read() {
                    ViewLayout::Grid => ScreenshotTile {
                        info,
                        version,
                        selected: is_selected,
                        edit_mode: editing,
                        covered,
                        on_activate: on_activate.into(),
                        on_context,
                    }
                    .into_element(),

                    ViewLayout::List => ScreenshotRow {
                        info,
                        version,
                        selected: is_selected,
                        edit_mode: editing,
                        on_activate: on_activate.into(),
                        on_context,
                    }
                    .into_element(),
                };
                match days.last_mut() {
                    Some((last, items)) if *last == day => items.push(item),
                    _ => days.push((day, vec![item])),
                }
            }

            let cols = grid_columns_for_width(*grid_width.read(), MAX_COL_W, GRID_GAP);
            let mut list = rect().vertical().width(Size::fill()).spacing(10.);
            for (day, items) in days {
                list = list.child(day_heading(day)).child(match *view_mode.read() {
                    ViewLayout::Grid => flow_grid(items, cols, grid_width, GRID_GAP),
                    ViewLayout::List => rect()
                        .vertical()
                        .width(Size::fill())
                        .spacing(6.)
                        .children(items)
                        .into_element(),
                });
            }
            list.maybe_child((shots.len() > *shown.read()).then(|| {
                rect()
                    .width(Size::fill())
                    .center()
                    .padding(Gaps::new_symmetric(12., 0.))
                    .child(
                        Button::new()
                            .secondary()
                            .on_press(move |_| *shown.write() += PAGE)
                            .text(t("oneclient.photos.more")),
                    )
                    .into_element()
            }))
            .into_element()
        };

        let body = ScrollArea::new()
            .width(Size::fill())
            .height(Size::flex(1.0))
            .scrollbar_gutter(true)
            .children(vec![content]);

        let confirm_overlay = confirm_delete.read().then(|| {
            let paths = selected.clone();
            confirm_panel(paths.len(), confirm_delete, move || {
                for path in paths.iter().cloned() {
                    action.mutate(ScreenshotAction::Delete { path });
                }
                selection.exit();
                confirm_delete.clone().set(false);
            })
        });

        let menu_overlay = menu.read().clone().map(|(x, y, path)| {
            let menu_for = if !editing {
                let select_path = path.clone();
                screenshot_context_menu(
                    x,
                    y,
                    path,
                    action,
                    menu_dispatch.clone(),
                    |()| {},
                    Some((move |()| selection.toggle(select_path.clone())).into()),
                )
            } else {
                let all = order.clone();
                let every = !selected.is_empty() && selected.len() == order.len();
                let (icon, text) = if every {
                    (
                        IconType::XClose,
                        t("oneclient.cluster.package_manager.select.unselect_all"),
                    )
                } else {
                    (
                        IconType::Check,
                        t("oneclient.cluster.package_manager.select.select_all"),
                    )
                };
                let own = if selected.contains(&path) {
                    (
                        IconType::XClose,
                        t("oneclient.cluster.package_manager.select.unselect"),
                    )
                } else {
                    (
                        IconType::Check,
                        t("oneclient.cluster.package_manager.select.select"),
                    )
                };
                let mut multi = ContextMenu::new(x, y)
                    .title(tf(
                        "oneclient.cluster.package_manager.select.count",
                        &[&selected.len()],
                    ))
                    .action(own.0, own.1, move |()| selection.toggle(path.clone()))
                    .separator()
                    .action(icon, text, move |()| selection.toggle_all(&all));
                if !selected.is_empty() && !every {
                    multi = multi.action(
                        IconType::XClose,
                        t("oneclient.cluster.package_manager.select.clear"),
                        move |()| selection.clear(),
                    );
                }
                if !selected.is_empty() {
                    multi = multi.separator().danger_action(
                        IconType::Trash01,
                        tf(
                            "oneclient.cluster.package_manager.select.delete_count",
                            &[&selected.len()],
                        ),
                        move |()| confirm_delete.set(true),
                    );
                }
                multi
            };
            menu_for.on_close(move |_| menu.set(None)).into_element()
        });

        rect()
            .width(Size::fill())
            .height(Size::fill())
            .child(
                selection
                    .track_modifiers(rect())
                    .vertical()
                    .width(Size::fill())
                    .height(Size::fill())
                    .spacing(16.)
                    .child(toolbar)
                    .child(body),
            )
            .maybe_child((*viewing.read()).map(|start| {
                ScreenshotViewer::new(shots.clone(), start, move |_| viewing.clone().set(None))
                    .into_element()
            }))
            .maybe_child(confirm_overlay)
            .maybe_child(menu_overlay)
            .into_element()
    }
}

fn toolbar_row(
    title: Option<Element>,
    shots: &[ScreenshotInfo],
    folder: Option<PathBuf>,
    view_mode: State<ViewLayout>,
    editing: bool,
    selection: Selection<PathBuf>,
    selected: Vec<PathBuf>,
    mut confirm_delete: State<bool>,
) -> impl IntoElement {
    let count = selected.len();
    let all_paths: Vec<PathBuf> = shots.iter().map(|s| s.path.clone()).collect();

    let mut right = rect()
        .horizontal()
        .cross_align(Alignment::Center)
        .spacing(8.);

    if editing {
        let every = count > 0 && count == all_paths.len();
        right = right
            .child(
                label()
                    .text(tf(
                        "oneclient.cluster.package_manager.select.count",
                        &[&count],
                    ))
                    .font_size(text_size(12.))
                    .color(colors::fg_secondary()),
            )
            .child(
                Button::new()
                    .secondary()
                    .height(Size::px(CONTROL_H))
                    .on_press(move |_| selection.toggle_all(&all_paths))
                    .text(if every {
                        t("oneclient.cluster.package_manager.select.unselect_all")
                    } else {
                        t("oneclient.cluster.package_manager.select.select_all")
                    }),
            )
            .maybe_child((count > 0 && !every).then(|| {
                Button::new()
                    .ghost()
                    .height(Size::px(CONTROL_H))
                    .enabled(count > 0)
                    .on_press(move |_| selection.clear())
                    .text(t("oneclient.cluster.screenshots.deselect_all"))
                    .into_element()
            }))
            .child(CopySelected { paths: selected })
            .child(
                Button::new()
                    .danger()
                    .height(Size::px(CONTROL_H))
                    .enabled(count > 0)
                    .on_press(move |_| confirm_delete.set(true))
                    .child(Icon::new(IconType::Trash01).size(14.))
                    .text(tf(
                        "oneclient.cluster.package_manager.select.delete",
                        &[&count],
                    )),
            )
            .child(
                Button::new()
                    .ghost()
                    .height(Size::px(CONTROL_H))
                    .on_press(move |_| selection.exit())
                    .text(t("oneclient.common.cancel")),
            );
    } else {
        right = right
            .child(layout_toggle(view_mode))
            .maybe_child(folder.map(folder_button))
            .child(
                Button::new()
                    .secondary()
                    .height(Size::px(CONTROL_H))
                    .enabled(!shots.is_empty())
                    .on_press(move |_| selection.enter())
                    .text(t("oneclient.cluster.package_manager.select.select")),
            );
    }

    rect()
        .horizontal()
        .width(Size::fill())
        .content(Content::Flex)
        .cross_align(Alignment::Center)
        .child(
            rect()
                .horizontal()
                .width(Size::flex(1.0))
                .cross_align(Alignment::End)
                .spacing(12.)
                .maybe_child(title)
                .maybe_child((!shots.is_empty()).then(|| {
                    label()
                        .text(if shots.len() == 1 {
                            t("oneclient.photos.count.one").to_string()
                        } else {
                            tf("oneclient.photos.count.other", &[&shots.len()])
                        })
                        .font_size(text_size(13.))
                        .max_lines(1)
                        .color(colors::fg_secondary())
                        .into_element()
                })),
        )
        .child(right)
        .into_element()
}

/// Copies everything that is selected: one screenshot as a picture, more of them as files
#[derive(PartialEq)]
struct CopySelected {
    paths: Vec<PathBuf>,
}

impl Component for CopySelected {
    fn render(&self) -> impl IntoElement {
        let dispatch = use_dispatch();
        let paths = self.paths.clone();

        Button::new()
            .secondary()
            .height(Size::px(CONTROL_H))
            .enabled(!paths.is_empty())
            .on_press(move |_| copy_screenshots(&dispatch, paths.clone()))
            .child(Icon::new(IconType::Copy01).size(14.))
            .text(t("oneclient.common.copy"))
    }
}

fn day_heading(day: chrono::NaiveDate) -> impl IntoElement {
    let today = chrono::Local::now().date_naive();
    label()
        .text(match (today - day).num_days() {
            0 => t("oneclient.photos.today").to_string(),
            1 => t("oneclient.photos.yesterday").to_string(),
            _ if day.year() == today.year() => day.format("%-d %B").to_string(),
            _ => day.format("%-d %B %Y").to_string(),
        })
        .font_size(text_size(14.))
        .font_weight(FontWeight::SEMI_BOLD)
        .margin(Gaps::new(8., 0., 0., 4.))
        .color(colors::fg_secondary())
}

fn empty_state(loading: bool) -> impl IntoElement {
    rect()
        .width(Size::fill())
        .height(Size::flex(1.0))
        .center()
        .child(
            label()
                .text(if loading {
                    t("oneclient.cluster.screenshots.loading")
                } else {
                    t("oneclient.cluster.screenshots.empty")
                })
                .font_size(text_size(13.))
                .color(colors::fg_secondary()),
        )
        .into_element()
}

fn confirm_panel(
    count: usize,
    confirm: State<bool>,
    mut on_confirm: impl FnMut() + 'static,
) -> impl IntoElement {
    let mut cancel = confirm;

    OverlayPopup::new()
        .on_close(move |_| confirm.clone().set(false))
        .child(
            rect()
                .width(Size::window_percent(100.))
                .height(Size::window_percent(100.))
                .center()
                .child(
                    rect()
                        .vertical()
                        .width(Size::px(400.))
                        .max_width(Size::window_percent(90.))
                        .spacing(14.)
                        .padding(Gaps::new_all(20.))
                        .corner_radius(rounded(16.))
                        .background(colors::card())
                        .border(border_all_color(1., colors::component_border()))
                        .child(
                            label()
                                .text(if count == 1 {
                                    tf("oneclient.cluster.screenshots.delete.title.one", &[&count])
                                } else {
                                    tf(
                                        "oneclient.cluster.screenshots.delete.title.other",
                                        &[&count],
                                    )
                                })
                                .font_size(text_size(16.))
                                .font_weight(FontWeight::SEMI_BOLD)
                                .color(colors::fg_primary()),
                        )
                        .child(
                            label()
                                .text(t("oneclient.cluster.screenshots.delete.body"))
                                .font_size(text_size(12.))
                                .color(colors::fg_secondary()),
                        )
                        .child(
                            rect()
                                .horizontal()
                                .width(Size::fill())
                                .main_align(Alignment::End)
                                .spacing(8.)
                                .child(
                                    Button::new()
                                        .secondary()
                                        .on_press(move |_| cancel.set(false))
                                        .text(t("oneclient.common.cancel")),
                                )
                                .child(
                                    Button::new()
                                        .danger()
                                        .on_press(move |_| on_confirm())
                                        .child(Icon::new(IconType::Trash01).size(14.))
                                        .text(t("oneclient.common.delete")),
                                ),
                        ),
                ),
        )
        .into_element()
}

fn res_badge(res: Option<(u32, u32)>) -> Option<Element> {
    res.map(format_res).map(|text| {
        rect()
            .position(Position::new_absolute().bottom(7.).right(7.))
            .height(Size::px(CHIP_H))
            .padding(Gaps::new_symmetric(0., 8.))
            .main_align(Alignment::Center)
            .corner_radius(rounded(6.))
            .background(Color::from_argb(170, 0, 0, 0))
            .layer(Layer::Relative(3))
            .child(
                label()
                    .text(text)
                    .font_size(text_size(11.))
                    .color(Color::WHITE),
            )
            .into_element()
    })
}

const CHIP_H: f32 = 26.;

/// The preview's actions in its bottom-left corner, across from the resolution badge.
fn action_chips(visible: bool, chips: Vec<Element>) -> Element {
    rect()
        .position(Position::new_absolute().bottom(7.).left(7.))
        .layer(Layer::Relative(3))
        .horizontal()
        .spacing(4.)
        .opacity(if visible { 1. } else { 0. })
        .children(chips)
        .into_element()
}

fn action_chip(
    icon: IconType,
    alt: &'static str,
    mut hovered: State<bool>,
    mut on_press: impl FnMut() + 'static,
) -> Element {
    rect()
        .width(Size::px(CHIP_H))
        .height(Size::px(CHIP_H))
        .center()
        .corner_radius(rounded(6.))
        .background(Color::from_argb(
            if *hovered.read() { 220 } else { 170 },
            0,
            0,
            0,
        ))
        .cursor(CursorIcon::Pointer)
        .a11y_role(AccessibilityRole::Button)
        .a11y_alt(alt)
        .on_pointer_enter(move |_| hovered.set(true))
        .on_pointer_leave(move |_| hovered.set(false))
        // The tile behind opens the screenshot on press
        .on_press(move |e: Event<PressEventData>| {
            e.stop_propagation();
            on_press();
        })
        .child(Icon::new(icon).size(14.).color(Color::WHITE))
        .into_element()
}

fn preview_box(
    path: PathBuf,
    height: f32,
    res: Option<(u32, u32)>,
    overlay: Option<Element>,
) -> impl IntoElement {
    rect()
        .width(Size::fill())
        .height(Size::px(height))
        .overflow(Overflow::Clip)
        .corner_radius(rounded(10.))
        .background(colors::component_bg())
        .child(
            LocalImage::new(path, THUMB_EDGE, true)
                .skeleton(true)
                .retained(true),
        )
        .maybe_child(res_badge(res))
        .maybe_child(overlay)
        .margin(1.)
        .into_element()
}

#[derive(PartialEq)]
struct ScreenshotTile {
    info: ScreenshotInfo,
    version: Option<String>,
    selected: bool,
    edit_mode: bool,
    /// The viewer or a menu is on top, so the pointer isn't really over the tile
    covered: bool,
    on_activate: EventHandler<()>,
    on_context: EventHandler<(f32, f32)>,
}

impl Component for ScreenshotTile {
    fn render(&self) -> impl IntoElement {
        let info = self.info.clone();
        let mut hovered = use_state(|| false);
        let dispatch = use_dispatch();
        // Tracked by position: enter and leave flicker as the copy button comes and goes
        let mut area = use_state(Area::default);
        let mut over = use_state(|| false);
        let show_copy = *over.read() && !self.covered;
        let copy_hover = use_state(|| false);
        let folder_hover = use_state(|| false);
        let folder_path = info.path.clone();
        let can_copy = !self.edit_mode;
        let copy_path = info.path.clone();

        let selected = self.selected;
        let on_activate = self.on_activate.clone();
        let on_context = self.on_context.clone();

        rect()
            .vertical()
            .width(Size::flex(1.0))
            .max_width(Size::px(MAX_COL_W))
            .corner_radius(rounded(12.))
            .background(colors::choice_bg(selected, *hovered.read()))
            .overflow(Overflow::Clip)
            .cursor(CursorIcon::Pointer)
            .on_pointer_enter(move |_| hovered.set(true))
            .on_pointer_leave(move |_| hovered.set(false))
            .on_sized(move |e: Event<SizedEventData>| area.set_if_modified(e.area))
            .on_global_pointer_move(move |e: Event<PointerEventData>| {
                let at = e.global_location();
                let a = *area.peek();
                let inside = (a.min_x()..=a.max_x()).contains(&(at.x as f32))
                    && (a.min_y()..=a.max_y()).contains(&(at.y as f32));
                over.set_if_modified(inside);
            })
            .on_press(move |_| on_activate.call(()))
            .on_secondary_down(move |e: Event<PressEventData>| {
                if let PressEventData::Mouse(m) = e.data() {
                    on_context.call((m.global_location.x as f32, m.global_location.y as f32));
                }
            })
            .child(preview_box(
                info.path.clone(),
                TILE_PREVIEW_H,
                info.resolution,
                can_copy.then(|| {
                    action_chips(
                        show_copy,
                        vec![
                            action_chip(
                                IconType::Copy01,
                                t("oneclient.common.copy"),
                                copy_hover,
                                move || copy_screenshot(&dispatch, copy_path.clone()),
                            ),
                            action_chip(
                                IconType::Folder,
                                t("oneclient.components.screenshot_viewer.open_in_folder"),
                                folder_hover,
                                move || crate::platform::reveal_file(folder_path.clone()),
                            ),
                        ],
                    )
                }),
            ))
            .child(
                rect()
                    .vertical()
                    .width(Size::fill())
                    .padding(Gaps::new_all(12.))
                    .spacing(6.)
                    .child(
                        label()
                            .text(self.version.clone().unwrap_or_else(|| info.name.clone()))
                            .font_size(text_size(16.))
                            .font_weight(FontWeight::MEDIUM)
                            .max_lines(1)
                            .width(Size::fill())
                            .color(colors::fg_primary()),
                    )
                    .child(
                        label()
                            .text(format!(
                                "{} • {}",
                                format_size(info.size_bytes),
                                fmt_photo_date(info.created)
                            ))
                            .font_size(text_size(11.))
                            .color(colors::fg_secondary()),
                    ),
            )
    }
}

#[derive(PartialEq)]
struct ScreenshotRow {
    info: ScreenshotInfo,
    version: Option<String>,
    selected: bool,
    edit_mode: bool,
    on_activate: EventHandler<()>,
    on_context: EventHandler<(f32, f32)>,
}

impl Component for ScreenshotRow {
    fn render(&self) -> impl IntoElement {
        let info = self.info.clone();
        let mut hovered = use_state(|| false);

        let selected = self.selected;
        let on_activate = self.on_activate.clone();
        let on_context = self.on_context.clone();

        let thumb = rect()
            .width(Size::px(64.))
            .height(Size::px(40.))
            .corner_radius(rounded(6.))
            .overflow(Overflow::Clip)
            .background(colors::component_bg())
            .child(
                LocalImage::new(info.path.clone(), THUMB_EDGE, true)
                    .skeleton(true)
                    .retained(true),
            );

        rect()
            .horizontal()
            .width(Size::fill())
            .content(Content::Flex)
            .cross_align(Alignment::Center)
            .spacing(12.)
            .padding(Gaps::new_symmetric(8., 10.))
            .corner_radius(rounded(10.))
            .background(colors::choice_bg(selected, *hovered.read()))
            .cursor(CursorIcon::Pointer)
            .on_pointer_enter(move |_| hovered.set(true))
            .on_pointer_leave(move |_| hovered.set(false))
            .on_press(move |_| on_activate.call(()))
            .on_secondary_down(move |e: Event<PressEventData>| {
                if let PressEventData::Mouse(m) = e.data() {
                    on_context.call((m.global_location.x as f32, m.global_location.y as f32));
                }
            })
            .child(thumb)
            .child(
                rect().width(Size::flex(1.0)).child(
                    label()
                        .text(info.name.clone())
                        .font_size(text_size(13.))
                        .max_lines(1)
                        .width(Size::fill())
                        .color(colors::fg_primary()),
                ),
            )
            .maybe_child(self.version.clone().map(|version| {
                label()
                    .text(version)
                    .font_size(text_size(11.))
                    .color(colors::fg_secondary())
                    .into_element()
            }))
            .maybe_child(info.resolution.map(|res| {
                label()
                    .text(format_res(res))
                    .font_size(text_size(11.))
                    .color(colors::fg_secondary())
                    .into_element()
            }))
            .child(
                label()
                    .text(format_size(info.size_bytes))
                    .font_size(text_size(11.))
                    .color(colors::fg_secondary()),
            )
            .child(
                label()
                    .text(fmt_photo_date(info.created))
                    .font_size(text_size(11.))
                    .color(colors::fg_secondary()),
            )
    }
}
