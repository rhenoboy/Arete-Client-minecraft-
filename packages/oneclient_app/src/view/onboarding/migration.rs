use freya::prelude::*;
use freya::router::RouterContext;
use oneclient_core::{MigrationDetection, MigrationSource, SourceInstance};

use crate::components::{ChoiceRow, ScrollArea};
use crate::hooks::{
    ClusterBundles, migration_detection, onboarding_bundles_items, use_migration,
    use_onboarding_bundles, use_onboarding_selection,
};
use crate::i18n::{t, tf};
use crate::routes::Route;
use crate::theme::{colors, text_size};
use crate::view::onboarding::{
    StepPicture, first_step_back, onboarding_nav_action, onboarding_slide, picture_column,
    step_heading,
};

fn migrated_categories(source: &[SourceInstance]) -> Vec<String> {
    let mut categories: Vec<String> = Vec::new();
    for instance in source {
        for category in &instance.categories {
            if !categories.iter().any(|c| c.eq_ignore_ascii_case(category)) {
                categories.push(category.clone());
            }
        }
    }
    categories
}

/// Needed for the "dedicated dir" import option to have a target
pub(crate) fn matching_new_cluster_id(
    instance: &SourceInstance,
    new: &[ClusterBundles],
) -> Option<i64> {
    let want = instance.import_version();
    let loader = instance.import_loader();
    new.iter()
        .find(|cb| cb.cluster.mc_version == want && cb.cluster.mc_loader == loader)
        .map(|cb| cb.cluster.id)
}

#[derive(PartialEq)]
pub struct OnboardingMigration;

impl Component for OnboardingMigration {
    fn render(&self) -> impl IntoElement {
        let migration_query = use_migration();
        let bundles_query = use_onboarding_bundles();
        let selection = use_onboarding_selection();
        let mut categories = selection.migrated_categories;
        // Shared across the flow the file import is dispatched later on Setup
        let mut import_folder = selection.import_folder;
        let import_dedicated = selection.import_dedicated;

        // The shell only routes here when a source was detected so this is transient
        let Some(detection) = migration_detection(&migration_query) else {
            return rect()
                .width(Size::fill())
                .height(Size::fill())
                .into_element();
        };
        let source_name = detection.source.display_name();
        let is_vanilla = detection.source == MigrationSource::Vanilla;
        let new_clusters = onboarding_bundles_items(&bundles_query).unwrap_or_default();
        let bundles_loaded = onboarding_bundles_items(&bundles_query).is_some();

        let chosen_folder = import_folder.read().clone();
        let any_importable = detection.instances.iter().any(|c| c.has_game_dir);

        let (title, subtitle) = if is_vanilla {
            (
                t("oneclient.onboarding.migration.vanilla.title"),
                t("oneclient.onboarding.migration.vanilla.subtitle").to_string(),
            )
        } else {
            (
                t("oneclient.onboarding.migration.title"),
                tf("oneclient.onboarding.migration.subtitle", &[&source_name]),
            )
        };
        let heading = step_heading(title, &subtitle);

        let content = rect()
            .vertical()
            .width(Size::fill())
            .spacing(16.)
            .child(heading)
            // "Don't import files" is the default choice pinned above the list
            .maybe_child(any_importable.then(|| {
                ChoiceRow::new(
                    t("oneclient.onboarding.migration.skip.title"),
                    chosen_folder.is_none(),
                )
                .detail(if is_vanilla {
                    t("oneclient.onboarding.migration.skip.vanilla")
                } else {
                    t("oneclient.onboarding.migration.skip.description")
                })
                .on_press(move |()| import_folder.set(None))
            }))
            .child(import_body(
                &detection,
                is_vanilla,
                chosen_folder.as_deref(),
                &new_clusters,
                import_folder,
                import_dedicated,
            ))
            .into_element();

        rect()
            .vertical()
            .width(Size::fill())
            .height(Size::fill())
            .content(Content::Flex)
            .child(onboarding_slide(
                rect()
                    .horizontal()
                    .width(Size::fill())
                    .height(Size::fill())
                    .content(Content::Flex)
                    .child(picture_column(StepPicture::new("backgrounds/autumn.jpg")))
                    .child(
                        rect()
                            .vertical()
                            .width(Size::flex(1.0))
                            .height(Size::fill())
                            .content(Content::Flex)
                            .padding(Gaps::new(48., 80., 24., 24.))
                            .child(
                                ScrollArea::new()
                                    .width(Size::fill())
                                    .height(Size::flex(1.0))
                                    .child(content),
                            ),
                    ),
            ))
            .child(onboarding_nav_action(
                Some(first_step_back(*selection.picks_location.read())),
                t("oneclient.common.next"),
                bundles_loaded,
                move |()| {
                    categories.set(Some(migrated_categories(&detection.instances)));

                    let _ = RouterContext::get().replace(Route::OnboardingAccount {});
                },
            ))
            .into_element()
    }
}

fn import_body(
    detection: &MigrationDetection,
    is_vanilla: bool,
    chosen_folder: Option<&str>,
    new_clusters: &[ClusterBundles],
    mut import_folder: State<Option<String>>,
    import_dedicated: State<bool>,
) -> Element {
    if is_vanilla {
        let folder = detection
            .instances
            .first()
            .map(|instance| instance.folder_name.clone())
            .unwrap_or_default();

        return ChoiceRow::new(
            t("oneclient.onboarding.migration.vanilla.copy.title"),
            chosen_folder.is_some(),
        )
        .detail(t("oneclient.onboarding.migration.vanilla.copy.description"))
        .on_press(move |()| import_folder.set(Some(folder.clone())))
        .into_element();
    }

    let mut version_cards: Vec<Element> = Vec::new();
    for instance in &detection.instances {
        let selected_import = chosen_folder == Some(instance.folder_name.as_str());
        let dedicated_available = matching_new_cluster_id(instance, new_clusters).is_some();

        version_cards.push(version_card(
            instance,
            selected_import,
            *import_dedicated.read(),
            dedicated_available,
            import_dedicated,
            {
                let folder = instance.folder_name.clone();
                move |_| import_folder.set(Some(folder.clone()))
            },
        ));
    }

    rect()
        .vertical()
        .width(Size::fill())
        .spacing(10.)
        .child(
            label()
                .text(t("oneclient.onboarding.migration.detected_versions"))
                .font_size(text_size(13.))
                .font_weight(FontWeight::MEDIUM)
                .color(colors::fg_secondary()),
        )
        .child(
            rect()
                .vertical()
                .width(Size::fill())
                .spacing(8.)
                .children(version_cards),
        )
        .into_element()
}

/// When the instance has a game dir it also acts as the file-import selector and exposes the shared/dedicated target choice
fn version_card(
    instance: &SourceInstance,
    selected: bool,
    dedicated: bool,
    dedicated_available: bool,
    mut import_dedicated: State<bool>,
    on_select: impl FnMut(()) + 'static,
) -> Element {
    let categories = if instance.categories.is_empty() {
        t("oneclient.onboarding.migration.no_categories").to_string()
    } else {
        instance.categories.join(", ")
    };

    let mut row = ChoiceRow::new(instance.folder_name.clone(), selected)
        .detail(format!("{} {}", instance.mc_version, instance.mc_loader))
        .detail(categories);

    // Without files there is nothing to pick
    if instance.has_game_dir {
        row = row.on_press(on_select);
    }

    if selected {
        row = row.more(
            rect()
                .vertical()
                .width(Size::fill())
                .spacing(8.)
                .child(
                    label()
                        .text(t("oneclient.onboarding.migration.target.title"))
                        .font_size(text_size(12.))
                        .color(colors::fg_secondary()),
                )
                .child(
                    ChoiceRow::new(
                        t("oneclient.onboarding.migration.target.shared.title"),
                        !dedicated,
                    )
                    .detail(t(
                        "oneclient.onboarding.migration.target.shared.description",
                    ))
                    .on_press(move |()| import_dedicated.set(false)),
                )
                .maybe_child(dedicated_available.then(|| {
                    ChoiceRow::new(
                        t("oneclient.onboarding.migration.target.dedicated.title"),
                        dedicated,
                    )
                    .detail(t(
                        "oneclient.onboarding.migration.target.dedicated.description",
                    ))
                    .on_press(move |()| import_dedicated.set(true))
                })),
        );
    }

    row.into_element()
}
