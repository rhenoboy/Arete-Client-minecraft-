use std::collections::HashMap;
use std::path::PathBuf;

use freya::prelude::*;
use oneclient_core::ScreenshotInfo;

use crate::components::page_title;
use crate::hooks::{
    query_is_loading, settled_or_loading, use_all_screenshots, use_clusters,
    use_screenshot_folder_watch,
};
use crate::i18n::t;
use crate::theme::PAGE_PADDING_PX;
use crate::view::app::cluster::ScreenshotLibrary;

/// The screenshots of every version together
#[derive(PartialEq)]
pub struct Photos;

impl Component for Photos {
    fn render(&self) -> impl IntoElement {
        let query = use_all_screenshots();
        let found = settled_or_loading(&query).unwrap_or_default();
        let clusters = settled_or_loading(&use_clusters()).unwrap_or_default();

        let versions: HashMap<PathBuf, String> = found
            .iter()
            .filter_map(|(shot, version)| Some((shot.path.clone(), version.clone()?)))
            .collect();
        let shots: Vec<ScreenshotInfo> = found.into_iter().map(|(shot, _)| shot).collect();

        let mut folders: Vec<PathBuf> = clusters
            .iter()
            .filter_map(|cluster| cluster.game_dir().ok())
            // A version that was never played has no folder yet, and watching would make one
            .filter(|dir| dir.is_dir())
            .map(|dir| dir.join("screenshots"))
            .collect();
        folders.sort();
        folders.dedup();

        rect()
            .vertical()
            .width(Size::fill())
            .height(Size::fill())
            .padding(Gaps::new(4., PAGE_PADDING_PX, 0., PAGE_PADDING_PX))
            .children(
                folders
                    .into_iter()
                    .map(|folder| FolderWatch { folder }.into_element())
                    .collect::<Vec<_>>(),
            )
            .child(ScreenshotLibrary {
                title: Some(page_title(t("oneclient.photos.title")).into_element()),
                loading: query_is_loading(&query),
                shots,
                versions,
                folder: None,
                view: "photos",
            })
    }
}

/// Draws nothing. Looks again when a photo comes or goes in this folder
#[derive(PartialEq)]
struct FolderWatch {
    folder: PathBuf,
}

impl Component for FolderWatch {
    fn render(&self) -> impl IntoElement {
        use_screenshot_folder_watch(Some(self.folder.clone()), use_all_screenshots());
        rect()
    }

    fn render_key(&self) -> DiffKey {
        DiffKey::from(&self.folder)
    }
}
