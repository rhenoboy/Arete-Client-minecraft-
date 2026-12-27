use freya::prelude::*;

use crate::components::{Icon, IconType, TabBar, TabItem, TextInput};
use crate::theme::{colors, text_size, title_font};

pub const PAGE_HEADER_HEIGHT_PX: f32 = 46.;
const TITLE_PX: f32 = 34.;
const SEARCH_WIDTH_PX: f32 = 250.;
const NARROW_SEARCH_WIDTH_PX: f32 = 190.;
/// Below this the tabs go on a line of their own
const ONE_LINE_PX: f32 = 960.;

pub fn page_title(text: impl Into<String>) -> Label {
    label()
        .text(text.into())
        .font_size(text_size(TITLE_PX))
        .font_family(title_font())
        .font_weight(FontWeight::BOLD)
        .max_lines(1)
        .color(colors::fg_primary())
}

pub fn search_field(
    query: State<String>,
    placeholder: &'static str,
    width: Size,
    height: f32,
) -> TextInput {
    TextInput::new(query)
        .search()
        .clearable()
        .width(width)
        .height(Size::px(height))
        .placeholder(placeholder)
        .leading(
            Icon::new(IconType::SearchMd)
                .size(16.)
                .color(colors::fg_secondary())
                .into_element(),
        )
}

/// The title of a page with its tabs next to it, and a search box and other controls at the end
pub struct PageHeader {
    title: &'static str,
    tabs: Vec<TabItem>,
    search: (State<String>, &'static str),
    controls: Vec<Element>,
    width: f32,
}

impl PageHeader {
    /// `width` is the room there is for it
    pub fn new(
        title: &'static str,
        query: State<String>,
        placeholder: &'static str,
        width: f32,
    ) -> Self {
        Self {
            title,
            tabs: Vec::new(),
            search: (query, placeholder),
            controls: Vec::new(),
            width,
        }
    }

    pub fn tabs(mut self, tabs: impl IntoIterator<Item = TabItem>) -> Self {
        self.tabs = tabs.into_iter().collect();
        self
    }

    pub fn control(mut self, control: impl IntoElement) -> Self {
        self.controls.push(control.into_element());
        self
    }
}

impl IntoElement for PageHeader {
    fn into_element(self) -> Element {
        let one_line = self.width >= ONE_LINE_PX;
        let (query, placeholder) = self.search;
        let search = search_field(
            query,
            placeholder,
            Size::px(if one_line {
                SEARCH_WIDTH_PX
            } else {
                NARROW_SEARCH_WIDTH_PX
            }),
            PAGE_HEADER_HEIGHT_PX,
        );
        let tabs = (!self.tabs.is_empty()).then(|| {
            TabBar::new()
                .height(Size::px(PAGE_HEADER_HEIGHT_PX))
                .font_size(14.)
                .tabs(self.tabs)
                .into_element()
        });
        let (beside, below) = if one_line { (tabs, None) } else { (None, tabs) };

        rect()
            .vertical()
            .width(Size::fill())
            .spacing(12.)
            .child(
                rect()
                    .horizontal()
                    .width(Size::fill())
                    .height(Size::px(PAGE_HEADER_HEIGHT_PX))
                    .cross_align(Alignment::Center)
                    .content(Content::Flex)
                    .spacing(10.)
                    .child(page_title(self.title))
                    .maybe_child(
                        beside.map(|tabs| rect().margin(Gaps::new(0., 0., 0., 16.)).child(tabs)),
                    )
                    .child(rect().width(Size::flex(1.)))
                    .child(search)
                    .children(self.controls),
            )
            .maybe_child(below)
            .into_element()
    }
}
