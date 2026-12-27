use freya::prelude::*;

use crate::theme::{colors, pill, text_size};
use crate::ui::border_all_color;

const INSET_PX: f32 = 4.;
const TAB_PADDING_PX: f32 = 14.;

pub struct TabItem {
    label: String,
    active: bool,
    count: Option<String>,
    accent: Option<Color>,
    on_press: Option<EventHandler<Event<PressEventData>>>,
}

impl TabItem {
    pub fn new(label: impl Into<String>, active: bool) -> Self {
        Self {
            label: label.into(),
            active,
            count: None,
            accent: None,
            on_press: None,
        }
    }

    #[allow(dead_code)]
    pub fn count_text(mut self, text: impl Into<String>) -> Self {
        self.count = Some(text.into());
        self
    }

    pub fn accent(mut self, color: Color) -> Self {
        self.accent = Some(color);
        self
    }

    pub fn on_press(mut self, handler: impl Into<EventHandler<Event<PressEventData>>>) -> Self {
        self.on_press = Some(handler.into());
        self
    }
}

/// Tabs in one round bar, where the open one is filled
pub struct TabBar {
    tabs: Vec<TabItem>,
    width: Size,
    height: Size,
    font_size: f32,
}

impl Default for TabBar {
    fn default() -> Self {
        Self::new()
    }
}

impl TabBar {
    pub fn new() -> Self {
        Self {
            tabs: Vec::new(),
            width: Size::auto(),
            height: Size::px(40.),
            font_size: 13.,
        }
    }

    pub fn tabs(mut self, tabs: impl IntoIterator<Item = TabItem>) -> Self {
        self.tabs = tabs.into_iter().collect();
        self
    }

    pub fn width(mut self, width: Size) -> Self {
        self.width = width;
        self
    }

    pub fn height(mut self, height: Size) -> Self {
        self.height = height;
        self
    }

    pub fn font_size(mut self, font_size: f32) -> Self {
        self.font_size = font_size;
        self
    }
}

impl IntoElement for TabBar {
    fn into_element(self) -> Element {
        let font_size = self.font_size;

        rect()
            .horizontal()
            .width(self.width)
            .height(self.height)
            .padding(Gaps::new_all(INSET_PX))
            .cross_align(Alignment::Center)
            .corner_radius(pill())
            .background(colors::ghost_overlay())
            .children(self.tabs.into_iter().map(|tab| {
                TabButton {
                    label: tab.label,
                    active: tab.active,
                    count: tab.count,
                    accent: tab.accent,
                    font_size,
                    on_press: tab.on_press,
                }
                .into_element()
            }))
            .into_element()
    }
}

fn count_pill(count: &str, font_size: f32) -> impl IntoElement {
    rect()
        .center()
        .padding(Gaps::new_symmetric(1., 7.))
        .corner_radius(pill())
        .background(colors::ghost_overlay_hover())
        .child(
            label()
                .text(count.to_string())
                .font_size(text_size((font_size - 2.).max(9.)))
                .color(colors::fg_secondary()),
        )
}

#[derive(PartialEq)]
struct TabButton {
    label: String,
    active: bool,
    count: Option<String>,
    accent: Option<Color>,
    font_size: f32,
    on_press: Option<EventHandler<Event<PressEventData>>>,
}

impl Component for TabButton {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let a11y_id = use_a11y();
        let focused = use_focus(a11y_id)().is_focused();

        let hovered = *hovering.read();
        let color = self.accent.unwrap_or(if self.active || hovered {
            colors::fg_primary()
        } else {
            colors::fg_secondary()
        });

        rect()
            .horizontal()
            .height(Size::fill())
            .center()
            .spacing(6.)
            .padding(Gaps::new_symmetric(0., TAB_PADDING_PX))
            .corner_radius(pill())
            .background(if self.active {
                colors::ghost_overlay_hover()
            } else if hovered {
                colors::ghost_overlay()
            } else {
                Color::TRANSPARENT
            })
            .maybe(focused, |el| {
                el.border(border_all_color(1.5, colors::brand()))
            })
            .cursor(CursorIcon::Pointer)
            .a11y_id(a11y_id)
            .a11y_focusable(true)
            .a11y_role(AccessibilityRole::Button)
            .on_pointer_over(move |_| hovering.set_if_modified(true))
            .on_pointer_out(move |_| hovering.set_if_modified(false))
            .map(self.on_press.clone(), |el, handler| {
                el.on_press(move |e| handler.call(e))
            })
            .child(
                label()
                    .text(self.label.clone())
                    .font_size(text_size(self.font_size))
                    .font_weight(FontWeight::SEMI_BOLD)
                    .max_lines(1)
                    .color(color),
            )
            .maybe_child(
                self.count
                    .as_ref()
                    .map(|c| count_pill(c, self.font_size).into_element()),
            )
    }
}
