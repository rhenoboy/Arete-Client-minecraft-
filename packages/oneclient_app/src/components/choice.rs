//! Things you pick from a short list, like the folder and the import step of the first start

use freya::prelude::*;

use super::{Icon, IconType};
use crate::theme::{colors, rounded, text_size};

const MARK_SIZE: f32 = 22.;
const ROW_RADIUS: f32 = 11.;

/// The round mark that says whether a choice is taken
pub fn check_mark(selected: bool) -> Element {
    rect()
        .width(Size::px(MARK_SIZE))
        .height(Size::px(MARK_SIZE))
        .center()
        .corner_radius(rounded(999.))
        .background(if selected {
            colors::brand()
        } else {
            colors::ghost_overlay_hover()
        })
        .maybe_child(selected.then(|| {
            Icon::new(IconType::Check)
                .size(14.)
                .color(colors::on_brand())
        }))
        .into_element()
}

#[derive(PartialEq)]
pub struct ChoiceRow {
    title: String,
    details: Vec<String>,
    selected: bool,
    /// None for a row that only shows something
    on_press: Option<EventHandler<()>>,
    /// Extra settings under the row while it is picked
    more: Vec<Element>,
}

impl ChoiceRow {
    pub fn new(title: impl Into<String>, selected: bool) -> Self {
        Self {
            title: title.into(),
            details: Vec::new(),
            selected,
            on_press: None,
            more: Vec::new(),
        }
    }

    /// A quieter line under the title
    pub fn detail(mut self, detail: impl Into<String>) -> Self {
        self.details.push(detail.into());
        self
    }

    pub fn on_press(mut self, on_press: impl Into<EventHandler<()>>) -> Self {
        self.on_press = Some(on_press.into());
        self
    }

    pub fn more(mut self, more: impl IntoElement) -> Self {
        self.more.push(more.into_element());
        self
    }
}

impl Component for ChoiceRow {
    fn render(&self) -> impl IntoElement {
        let mut hovering = use_state(|| false);
        let hovered = self.on_press.is_some() && *hovering.read();
        let has_more = !self.more.is_empty();

        rect()
            .vertical()
            .width(Size::fill())
            .spacing(12.)
            .padding(Gaps::new_symmetric(14., 18.))
            .corner_radius(rounded(ROW_RADIUS))
            .background(colors::choice_bg(self.selected, hovered && !has_more))
            .on_pointer_enter(move |_| hovering.set(true))
            .on_pointer_leave(move |_| hovering.set(false))
            .map(self.on_press.clone(), |el, on_press| {
                el.a11y_role(AccessibilityRole::Button)
                    .cursor(CursorIcon::Pointer)
                    .on_press(move |_| on_press.call(()))
            })
            .child(
                rect()
                    .horizontal()
                    .width(Size::fill())
                    .content(Content::Flex)
                    .cross_align(Alignment::Center)
                    .spacing(14.)
                    .child(
                        rect()
                            .vertical()
                            .width(Size::flex(1.0))
                            .spacing(3.)
                            .child(
                                label()
                                    .text(self.title.clone())
                                    .font_size(text_size(15.))
                                    .font_weight(FontWeight::MEDIUM)
                                    .color(colors::fg_primary()),
                            )
                            .children(self.details.iter().map(|detail| {
                                label()
                                    .text(detail.clone())
                                    .font_size(text_size(12.))
                                    .color(colors::fg_secondary())
                                    .into_element()
                            })),
                    )
                    .maybe_child(self.on_press.is_some().then(|| check_mark(self.selected))),
            )
            .children(self.more.clone())
    }
}
