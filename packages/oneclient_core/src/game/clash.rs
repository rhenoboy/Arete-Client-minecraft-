//! Works out which of the launcher's own mods have to stay out of the game,
//! because the player added a mod that can't run next to them

use std::collections::hash_map::Entry;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::iter;

use crate::bisect::{ModMeta, Predicate, Version, is_implicit};

pub(super) struct Jar {
    pub hash: String,
    /// From the launcher's own list, not added by the player
    pub bundled: bool,
    pub meta: ModMeta,
}

#[derive(Clone, Copy)]
struct LeftOut {
    /// The player's jar that can't run next to it
    by: usize,
    /// The jar the clash is about, another one when this jar only needs that one
    root: usize,
}

type LeftOutJars = BTreeMap<usize, LeftOut>;

/// Hash of each launcher mod to leave out, to the hash of the player's mod it clashes with
///
/// The player's mod always stays, and mods that need the one left out go with it.
/// When the player's own mods need it too, everything stays and the loader explains the clash
pub(super) fn clashing_bundle_mods(jars: &[Jar]) -> HashMap<String, String> {
    let mut needed = HashSet::new();
    loop {
        let left_out = leave_out(jars, &needed);
        let still_needed: Vec<usize> = lost(jars, &left_out)
            .filter(|(jar, _)| !jars[*jar].bundled)
            .map(|(_, lost)| lost.root)
            .collect();
        if still_needed.is_empty() {
            return left_out
                .into_iter()
                .map(|(jar, left)| (jars[jar].hash.clone(), jars[left.by].hash.clone()))
                .collect();
        }
        needed.extend(still_needed);
    }
}

fn leave_out(jars: &[Jar], needed: &HashSet<usize>) -> LeftOutJars {
    let mut left_out = LeftOutJars::new();
    loop {
        let before = left_out.len();
        for (one, other) in clashes(&loaded(jars, &left_out)) {
            let (root, by) = match (jars[one].bundled, jars[other].bundled) {
                (true, false) => (one, other),
                (false, true) => (other, one),
                _ => continue,
            };
            if !needed.contains(&root) {
                left_out.entry(root).or_insert(LeftOut { by, root });
            }
        }
        let dependents: Vec<(usize, LeftOut)> = lost(jars, &left_out)
            .filter(|(jar, _)| jars[*jar].bundled)
            .collect();
        left_out.extend(dependents);
        if left_out.len() == before {
            return left_out;
        }
    }
}

/// Jars that miss something they need now, with the left out jar that had it
fn lost<'a>(
    jars: &'a [Jar],
    left_out: &'a LeftOutJars,
) -> impl Iterator<Item = (usize, LeftOut)> + 'a {
    remaining(jars, left_out).filter_map(move |(index, jar)| {
        mods_in(&jar.meta)
            .flat_map(|(_, meta)| &meta.depends)
            .filter(|(dep, _)| !is_implicit(dep))
            .find_map(|(dep, wanted)| {
                let has = |jar: &Jar| {
                    mods_in(&jar.meta).any(|(_, meta)| {
                        answers_to(meta, dep) && wanted.iter().any(|want| want.test(&meta.version))
                    })
                };
                if remaining(jars, left_out).any(|(_, jar)| has(jar)) {
                    return None;
                }
                left_out
                    .iter()
                    .find(|(gone, _)| has(&jars[**gone]))
                    .map(|(_, left)| (index, *left))
            })
    })
}

fn remaining<'a>(
    jars: &'a [Jar],
    left_out: &'a LeftOutJars,
) -> impl Iterator<Item = (usize, &'a Jar)> {
    jars.iter()
        .enumerate()
        .filter(|(index, _)| !left_out.contains_key(index))
}

/// The mod itself and the ones packed inside its jar, those with `true`
pub(super) fn mods_in(meta: &ModMeta) -> impl Iterator<Item = (bool, &ModMeta)> {
    iter::once((false, meta)).chain(meta.nested.iter().map(|nested| (true, nested)))
}

pub(super) fn answers_to(meta: &ModMeta, id: &str) -> bool {
    meta.id == id || meta.provides.iter().any(|other| other == id)
}

struct Loaded<'a> {
    jar: usize,
    nested: bool,
    meta: &'a ModMeta,
}

impl Loaded<'_> {
    /// A jar beats a mod packed inside another jar, then the newest version counts
    fn beats(&self, other: &Self) -> bool {
        other
            .nested
            .cmp(&self.nested)
            .then_with(|| self.meta.version.compare(&other.meta.version))
            .is_gt()
    }
}

/// The one copy of every mod that the loader picks
fn loaded<'a>(jars: &'a [Jar], left_out: &LeftOutJars) -> Vec<Loaded<'a>> {
    let mut picked: HashMap<&str, Loaded> = HashMap::new();
    for (index, jar) in jars.iter().enumerate() {
        if left_out.contains_key(&index) {
            continue;
        }
        for (nested, meta) in mods_in(&jar.meta) {
            let copy = Loaded {
                jar: index,
                nested,
                meta,
            };
            match picked.entry(&meta.id) {
                Entry::Vacant(free) => {
                    free.insert(copy);
                }
                Entry::Occupied(mut taken) if copy.beats(taken.get()) => {
                    taken.insert(copy);
                }
                Entry::Occupied(_) => {}
            }
        }
    }

    // A packed mod that nothing asks for is dropped by the loader when it's in the way
    let asked_for: HashSet<&str> = picked
        .values()
        .flat_map(|copy| copy.meta.depends.keys())
        .map(String::as_str)
        .collect();
    let mut loaded: Vec<Loaded> = picked
        .into_values()
        .filter(|copy| {
            !copy.nested
                || iter::once(&copy.meta.id)
                    .chain(&copy.meta.provides)
                    .any(|id| asked_for.contains(id.as_str()))
        })
        .collect();
    loaded.sort_by_key(|copy| copy.jar);
    loaded
}

/// Pairs of jars of which one says it can't run next to the other
fn clashes<'a>(loaded: &'a [Loaded<'a>]) -> impl Iterator<Item = (usize, usize)> + 'a {
    loaded.iter().flat_map(move |one| {
        one.meta.breaks.iter().flat_map(move |(id, versions)| {
            loaded
                .iter()
                .filter(move |other| {
                    other.jar != one.jar
                        && answers_to(other.meta, id)
                        && covers(versions, &other.meta.version)
                })
                .map(move |other| (one.jar, other.jar))
        })
    })
}

fn covers(versions: &[Predicate], version: &Version) -> bool {
    versions
        .iter()
        .any(|range| range.is_any() || (*version != Version::Unknown && range.test(version)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::bisect::parse_fabric_meta;

    fn meta(json: &str) -> ModMeta {
        parse_fabric_meta(json).expect("a readable fabric.mod.json")
    }

    fn launcher(hash: &str, json: &str) -> Jar {
        Jar {
            hash: hash.into(),
            bundled: true,
            meta: meta(json),
        }
    }

    fn player(hash: &str, json: &str) -> Jar {
        Jar {
            bundled: false,
            ..launcher(hash, json)
        }
    }

    fn packed(mut jar: Jar, json: &str) -> Jar {
        jar.meta.nested.push(meta(json));
        jar
    }

    fn left_out(jars: &[Jar]) -> Vec<(String, String)> {
        let mut found: Vec<_> = clashing_bundle_mods(jars).into_iter().collect();
        found.sort();
        found
    }

    fn pairs(expected: &[(&str, &str)]) -> Vec<(String, String)> {
        expected
            .iter()
            .map(|(ours, theirs)| ((*ours).into(), (*theirs).into()))
            .collect()
    }

    #[test]
    fn the_players_mod_stays_when_the_launchers_mod_refuses_it() {
        let jars = [
            launcher(
                "leaves",
                r#"{"id":"cull-fewer-leaves","version":"1.1.3","breaks":{"moreculling":"*"}}"#,
            ),
            launcher("sodium", r#"{"id":"sodium","version":"0.8.3"}"#),
            player("more", r#"{"id":"moreculling","version":"1.9.2"}"#),
        ];

        assert_eq!(left_out(&jars), pairs(&[("leaves", "more")]));
        assert_eq!(left_out(&jars[..2]), pairs(&[]));
    }

    #[test]
    fn mods_that_need_the_one_left_out_go_with_it() {
        let jars = [
            launcher("sodium", r#"{"id":"sodium","version":"0.8.3"}"#),
            launcher(
                "extra",
                r#"{"id":"sodium-extra","version":"0.7","depends":{"sodium":">=0.8"}}"#,
            ),
            launcher(
                "options",
                r#"{"id":"extra-options","version":"1.0","depends":{"sodium-extra":"*"}}"#,
            ),
            launcher(
                "lithium",
                r#"{"id":"lithium","version":"0.15","depends":{"minecraft":"*"}}"#,
            ),
            player(
                "optifabric",
                r#"{"id":"optifabric","version":"1.14","breaks":{"sodium":"*"}}"#,
            ),
        ];

        assert_eq!(
            left_out(&jars),
            pairs(&[
                ("extra", "optifabric"),
                ("options", "optifabric"),
                ("sodium", "optifabric"),
            ])
        );
    }

    #[test]
    fn nothing_is_left_out_that_the_players_mods_need() {
        let jars = [
            launcher("sodium", r#"{"id":"sodium","version":"0.5.0"}"#),
            player(
                "addon",
                r#"{"id":"addon","version":"1.0","depends":{"sodium":"*"},
                    "breaks":{"sodium":"<0.6"}}"#,
            ),
        ];

        assert_eq!(left_out(&jars), pairs(&[]));
    }

    #[test]
    fn only_the_versions_it_names_clash() {
        let breaks = r#"{"id":"iris","version":"1.9","breaks":{"sodium":["<0.6","0.7.0"]}}"#;
        let with = |version: &str| {
            left_out(&[
                launcher(
                    "sodium",
                    &format!(r#"{{"id":"sodium","version":"{version}"}}"#),
                ),
                player("iris", breaks),
            ])
        };

        assert_eq!(with("0.5.8"), pairs(&[("sodium", "iris")]));
        assert_eq!(with("0.7.0"), pairs(&[("sodium", "iris")]));
        assert_eq!(with("0.8.3"), pairs(&[]));
    }

    #[test]
    fn mods_from_the_same_side_are_not_ours_to_judge() {
        let one = r#"{"id":"one","version":"1.0","breaks":{"two":"*"}}"#;
        let two = r#"{"id":"two","version":"1.0"}"#;

        assert_eq!(
            left_out(&[player("one", one), player("two", two)]),
            pairs(&[])
        );
        assert_eq!(
            left_out(&[launcher("one", one), launcher("two", two)]),
            pairs(&[])
        );
    }

    #[test]
    fn a_packed_mod_counts_when_something_asks_for_it() {
        let picky = r#"{"id":"picky","version":"1.0","breaks":{"library":"*"}}"#;
        let library = r#"{"id":"library","version":"2.0"}"#;

        let asked = packed(
            launcher(
                "host",
                r#"{"id":"host","version":"1.0","depends":{"library":"*"}}"#,
            ),
            library,
        );
        assert_eq!(
            left_out(&[asked, player("picky", picky)]),
            pairs(&[("host", "picky")])
        );

        let spare = packed(
            launcher("host", r#"{"id":"host","version":"1.0"}"#),
            library,
        );
        assert_eq!(left_out(&[spare, player("picky", picky)]), pairs(&[]));
    }

    #[test]
    fn only_the_copy_the_loader_picks_can_clash() {
        let jars = [
            packed(
                launcher(
                    "host",
                    r#"{"id":"host","version":"1.0","depends":{"library":"*"}}"#,
                ),
                r#"{"id":"library","version":"1.0"}"#,
            ),
            launcher("library", r#"{"id":"library","version":"2.0"}"#),
            player(
                "picky",
                r#"{"id":"picky","version":"1.0","breaks":{"library":"<2"}}"#,
            ),
        ];

        assert_eq!(left_out(&jars), pairs(&[]));
    }
}
