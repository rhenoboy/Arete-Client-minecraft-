//! What plays while the launcher opens. The two bars and the dot of the logo come together in
//! the middle, the name slides out from behind it, and then both glide to their place in the
//! menu while the first page appears underneath.

use std::cell::Cell;
use std::rc::Rc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant};

use freya::prelude::*;
use freya::router::use_route;
use skia_safe::gradient::{Colors, Gradient, Interpolation, shaders};
use skia_safe::utils::parse_path;
use skia_safe::{Canvas, Color4f, Paint, Path, Rect as SkRect, Shader, TileMode};

use crate::components::navbar::{LOGO_GAP_PX, LOGO_LEFT_PX, LOGO_PX, WORDMARK_PX};
use crate::hooks::{IntroStage, use_launcher, use_overlay_claim, use_splash};
use crate::theme::{NAVBAR_HEIGHT_PX, WORDMARK_ASPECT, colors};
use crate::view::StartupStatus;
use crate::{AppAssets, Route};

/// How long one part of the logo takes to come in, and how far apart the parts start
const PART_MS: f32 = 480.;
const PART_STAGGER_MS: f32 = 70.;
/// The name starts while the last part still settles, so it stays one movement
const NAME_AT_MS: f32 = 470.;
const NAME_MS: f32 = 560.;
const NAMED_MS: f32 = NAME_AT_MS + NAME_MS;
/// At least this long before the logo leaves. The first page is built in the meantime
const REST_MS: f32 = 200.;
const FLIGHT_MS: f32 = 680.;
/// Part of the flight in which the page underneath appears. Late, so the name is over the menu and
/// not over a bright sky by the time that the picture shows
const REVEAL: (f32, f32) = (0.22, 1.);
/// Says what it is waiting for when opening takes longer than this
const PATIENCE_MS: f32 = 700.;
/// Shows the page anyway when it never says that it is ready
const FALLBACK_MS: f32 = 8000.;
/// How much faster the rest plays after a click or a key
const SKIP_SPEED: f32 = 4.;
/// A slow frame holds the movement up for a moment instead of making it jump
const LONGEST_FRAME: Duration = Duration::from_millis(34);
const IDLE_WAIT: Duration = Duration::from_millis(30);

/// Size in the middle of the window, compared to the menu
const LARGE: f32 = 2.7;
const EDGE_ROOM_PX: f32 = 60.;
/// The logo file is this many units wide and high
const MARK_UNITS: f32 = 80.;
const WORDMARK_UNITS: f32 = 32.5;
/// How far each part travels along its own direction, in units of the logo file
const PART_TRAVEL: f32 = 22.;
/// Pushes the text about what is going on below the logo
const STATUS_BELOW_PX: f32 = 230.;

static ARMED: AtomicBool = AtomicBool::new(false);

/// Lets the next window open with the intro. Only that one, so it doesn't play again when the
/// window comes back after a game
pub fn arm_intro() {
    ARMED.store(true, Ordering::Relaxed);
}

pub(crate) fn first_intro_stage() -> IntroStage {
    if ARMED.swap(false, Ordering::Relaxed) {
        IntroStage::Logo
    } else {
        IntroStage::Done
    }
}

#[derive(PartialEq)]
pub struct Intro;

impl Component for Intro {
    fn render(&self) -> impl IntoElement {
        let mut stage = use_splash().intro;
        let failed = use_launcher().error.is_some();
        // The start page takes over with what went wrong and how to fix it
        use_side_effect_with_deps(&failed, move |&failed| {
            if failed {
                stage.set_if_modified(IntroStage::Done);
            }
        });

        if failed || *stage.read() == IntroStage::Done {
            return rect().into_element();
        }
        Playing.into_element()
    }
}

#[derive(Clone, Copy, Debug, Default, PartialEq)]
struct Clock {
    /// Time since the start, without the wait for the first page
    played: f32,
    waited: f32,
    flown: f32,
}

impl Clock {
    fn advance(&mut self, ms: f32, page_ready: bool) -> IntroStage {
        if self.played < NAMED_MS {
            self.played += ms;
        } else if self.flown == 0.
            && (self.waited < REST_MS || (!page_ready && self.waited < FALLBACK_MS))
        {
            self.waited += ms;
        } else {
            self.flown += ms;
        }
        self.stage()
    }

    fn stage(&self) -> IntroStage {
        if self.flown >= FLIGHT_MS {
            IntroStage::Done
        } else if self.flown > 0. {
            IntroStage::Reveal
        } else if self.played >= NAMED_MS {
            IntroStage::Named
        } else {
            IntroStage::Logo
        }
    }

    /// Nothing moves any more and only the page is awaited
    fn idle(&self) -> bool {
        self.flown == 0. && self.waited >= REST_MS
    }

    fn part(&self, index: usize) -> f32 {
        ease_out((self.played - index as f32 * PART_STAGGER_MS) / PART_MS)
    }

    fn name(&self) -> f32 {
        ease_in_out((self.played - NAME_AT_MS) / NAME_MS)
    }

    fn flight(&self) -> f32 {
        ease_in_out(self.flown / FLIGHT_MS)
    }

    fn cover(&self) -> f32 {
        let (from, to) = REVEAL;
        1. - smooth((self.flown / FLIGHT_MS - from) / (to - from))
    }

    fn status(&self) -> f32 {
        smooth((self.waited - PATIENCE_MS) / 300.) * self.cover()
    }
}

fn ease_out(t: f32) -> f32 {
    1. - (1. - t.clamp(0., 1.)).powi(4)
}

fn ease_in_out(t: f32) -> f32 {
    let t = t.clamp(0., 1.);
    if t < 0.5 {
        4. * t * t * t
    } else {
        1. - (2. - 2. * t).powi(3) / 2.
    }
}

fn smooth(t: f32) -> f32 {
    let t = t.clamp(0., 1.);
    t * t * (3. - 2. * t)
}

fn mix(from: f32, to: f32, t: f32) -> f32 {
    from + (to - from) * t
}

/// Where the logo is, and its size compared to the menu
#[derive(Clone, Copy, Debug, PartialEq)]
struct Place {
    left: f32,
    middle: f32,
    scale: f32,
}

const NAME_WIDTH_PX: f32 = WORDMARK_PX * WORDMARK_ASPECT;
const LOCKUP_WIDTH_PX: f32 = LOGO_PX + LOGO_GAP_PX + NAME_WIDTH_PX;

/// Where the middle ends up of something in the menu, which puts its pictures on whole pixels
fn menu_middle(height: f32) -> f32 {
    ((NAVBAR_HEIGHT_PX - height) / 2.).round() + height / 2.
}

fn place(clock: &Clock, width: f32, height: f32) -> Place {
    let large = LARGE
        .min((width - 2. * EDGE_ROOM_PX) / LOCKUP_WIDTH_PX)
        .max(1.);
    let alone = (width - LOGO_PX * large) / 2.;
    let named = (width - LOCKUP_WIDTH_PX * large) / 2.;
    let flight = clock.flight();
    Place {
        left: mix(mix(alone, named, clock.name()), LOGO_LEFT_PX, flight),
        middle: mix(height / 2., menu_middle(LOGO_PX), flight),
        scale: mix(large, 1., flight),
    }
}

struct LogoPart {
    path: Path,
    /// Direction it comes in from
    from: (f32, f32),
}

struct Artwork {
    parts: Vec<LogoPart>,
    name: Path,
}

impl Artwork {
    fn load() -> Self {
        // One shape each for the left bar, the right bar and the dot
        let from = [(-0.42, 0.91), (0.46, 0.89), (0., 0.7)];
        let mark = path_data("icons/icon-logo.svg");
        let parts = mark
            .split_inclusive('Z')
            .filter_map(parse_path::from_svg)
            .zip(from)
            .map(|(path, from)| LogoPart { path, from })
            .collect();

        Self {
            parts,
            name: parse_path::from_svg(path_data("logo.svg")).unwrap_or_default(),
        }
    }

    fn paint(&self, canvas: &Canvas, clock: &Clock, size: (f32, f32), inks: Inks) {
        let place = place(clock, size.0, size.1);
        canvas.draw_rect(
            SkRect::from_wh(size.0, size.1),
            &fill(inks.page, clock.cover()),
        );

        canvas.save();
        canvas.translate((place.left, place.middle));
        canvas.scale((place.scale, place.scale));
        self.paint_name(canvas, clock.name(), inks.name);
        self.paint_mark(canvas, clock, inks.brand);
        canvas.restore();
    }

    fn paint_mark(&self, canvas: &Canvas, clock: &Clock, color: Color) {
        let unit = LOGO_PX / MARK_UNITS;
        canvas.save();
        canvas.translate((0., -LOGO_PX / 2.));
        canvas.scale((unit, unit));
        for (index, part) in self.parts.iter().enumerate() {
            let shown = clock.part(index);
            let away = (1. - shown) * PART_TRAVEL;
            canvas.save();
            canvas.translate((part.from.0 * away, part.from.1 * away));
            canvas.draw_path(&part.path, &fill(color, shown));
            canvas.restore();
        }
        canvas.restore();
    }

    fn paint_name(&self, canvas: &Canvas, shown: f32, color: Color) {
        if shown <= 0. {
            return;
        }
        let unit = WORDMARK_PX / WORDMARK_UNITS;
        let hidden = LOGO_PX - NAME_WIDTH_PX;
        let left = mix(hidden, LOGO_PX + LOGO_GAP_PX, shown);

        canvas.save();
        let middle = menu_middle(WORDMARK_PX) - menu_middle(LOGO_PX);
        canvas.translate((left, middle - WORDMARK_PX / 2.));
        canvas.scale((unit, unit));
        // Comes out from behind the logo, with a soft edge as wide as the gap between the two
        let mut paint = fill(color, 1.);
        let behind = (LOGO_PX - left) / unit;
        paint.set_shader(edge_fade(color, behind, LOGO_GAP_PX / unit));
        canvas.draw_path(&self.name, &paint);
        canvas.restore();
    }
}

/// The shapes in one of our own logo files, which hold a single `<path>`
fn path_data(file: &str) -> String {
    let bytes = AppAssets::get_bytes(file).unwrap_or_default();
    String::from_utf8_lossy(&bytes)
        .split_once(" d=\"")
        .and_then(|(_, rest)| rest.split_once('"'))
        .map(|(data, _)| data.to_string())
        .unwrap_or_default()
}

fn ink(color: Color, alpha: f32) -> Color4f {
    let part = |value: u8| f32::from(value) / 255.;
    Color4f::new(
        part(color.r()),
        part(color.g()),
        part(color.b()),
        part(color.a()) * alpha.clamp(0., 1.),
    )
}

fn fill(color: Color, alpha: f32) -> Paint {
    let mut paint = Paint::new(ink(color, alpha), None);
    paint.set_anti_alias(true);
    paint
}

/// Nothing left of `at`, all of `color` once `width` further
fn edge_fade(color: Color, at: f32, width: f32) -> Option<Shader> {
    let colors = [ink(color, 0.), ink(color, 1.)];
    let gradient = Gradient::new(
        Colors::new_evenly_spaced(&colors, TileMode::Clamp, None),
        Interpolation::default(),
    );
    shaders::linear_gradient(((at, 0.), (at + width, 0.)), &gradient, None)
}

#[derive(Clone, Copy, PartialEq)]
struct Inks {
    page: Color,
    brand: Color,
    name: Color,
}

#[derive(PartialEq)]
struct Playing;

impl Component for Playing {
    fn render(&self) -> impl IntoElement {
        let splash = use_splash();
        let mut clock = use_state(Clock::default);
        let art = use_hook(|| Rc::new(Artwork::load()));
        let skipping = use_hook(|| Rc::new(Cell::new(false)));

        // Keys belong to the intro as long as the page is not there yet
        use_overlay_claim();

        let opened = match use_route::<Route>() {
            Route::Startup { .. } => false,
            Route::Home { .. } => *splash.home_ready.read(),
            _ => true,
        };
        let page_ready = use_hook(|| Rc::new(Cell::new(false)));
        page_ready.set(opened);

        use_hook({
            let skipping = skipping.clone();
            move || {
                let mut stage = splash.intro;
                let ticker = RenderingTicker::get();
                let window = Platform::get().current_window();
                spawn(async move {
                    window.request_redraw();
                    ticker.tick().await;
                    let mut last = Instant::now();
                    loop {
                        if clock.peek().idle() && !page_ready.get() {
                            tokio::time::sleep(IDLE_WAIT).await;
                        }
                        window.request_redraw();
                        ticker.tick().await;
                        let frame = last.elapsed().min(LONGEST_FRAME).as_secs_f32() * 1000.;
                        last = Instant::now();

                        let speed = if skipping.get() { SKIP_SPEED } else { 1. };
                        let mut next = *clock.peek();
                        let reached = next.advance(frame * speed, page_ready.get());
                        clock.set(next);
                        stage.set_if_modified(reached);
                        if reached == IntroStage::Done {
                            break;
                        }
                    }
                });
            }
        });

        let now = *clock.read();
        let inks = Inks {
            page: colors::page(),
            brand: colors::brand(),
            name: colors::fg_primary(),
        };
        let picture = RenderCallback::new(move |ctx: &mut FillRenderContext| {
            let size = (ctx.size.width, ctx.size.height);
            if let RenderTarget::Background { canvas, .. } = &ctx.target {
                art.paint(canvas, &now, size, inks);
            }
        });

        let skip = {
            let skipping = skipping.clone();
            move |_| skipping.set(true)
        };
        let status = now.status();

        rect()
            .width(Size::window_percent(100.))
            .height(Size::window_percent(100.))
            .position(Position::new_global().top(0.).left(0.))
            .layer(Layer::OverlayLevel(16))
            .background(picture)
            .on_pointer_down(skip)
            .on_global_key_down(move |_| skipping.set(true))
            .maybe_child((status > 0.).then(|| {
                rect()
                    .expanded()
                    .center()
                    .opacity(status)
                    .padding(Gaps::new(STATUS_BELOW_PX, 0., 0., 0.))
                    .child(StartupStatus)
            }))
            // The window can still be moved by its top edge
            .child(
                rect()
                    .window_drag()
                    .position(Position::new_absolute().top(0.).left(0.))
                    .width(Size::window_percent(100.))
                    .height(Size::px(NAVBAR_HEIGHT_PX)),
            )
            .into_element()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const FRAME: f32 = 1000. / 60.;

    fn play(until: IntroStage, page_ready: bool) -> (Clock, usize) {
        let mut clock = Clock::default();
        for frame in 1..2000 {
            if clock.advance(FRAME, page_ready) == until {
                return (clock, frame);
            }
        }
        panic!("never got to {until:?}: {clock:?}");
    }

    #[test]
    fn is_over_within_two_seconds_when_the_page_is_ready() {
        let (_, frames) = play(IntroStage::Done, true);
        assert!(frames as f32 * FRAME < 2000., "{frames} frames");
    }

    #[test]
    fn waits_for_the_page_with_the_name_in_view() {
        let (mut clock, _) = play(IntroStage::Named, false);
        for _ in 0..120 {
            assert_eq!(clock.advance(FRAME, false), IntroStage::Named);
        }
        assert!(clock.idle());
        assert_eq!((clock.name(), clock.cover(), clock.status()), (1., 1., 1.));
        assert_eq!(clock.advance(FRAME, true), IntroStage::Reveal);
        assert!(!clock.idle());
    }

    #[test]
    fn opens_anyway_when_the_page_never_reports_back() {
        let (_, frames) = play(IntroStage::Reveal, false);
        assert!(frames as f32 * FRAME < NAMED_MS + FALLBACK_MS + 100.);
    }

    #[test]
    fn lands_on_the_logo_of_the_menu() {
        let (clock, _) = play(IntroStage::Done, true);
        let place = place(&clock, 1280., 800.);
        assert_eq!((place.left, place.scale), (LOGO_LEFT_PX, 1.));
        assert_eq!(place.middle - LOGO_PX / 2., 25.);
        assert_eq!(clock.cover(), 0.);
    }

    #[test]
    fn stays_in_the_middle_and_fits_in_a_small_window() {
        let (clock, _) = play(IntroStage::Named, true);
        for width in [1280., 800., 360.] {
            let place = place(&clock, width, 600.);
            let right = place.left + LOCKUP_WIDTH_PX * place.scale;
            assert!((place.left - (width - right)).abs() < 0.01);
            assert!(place.left >= EDGE_ROOM_PX - 0.01);
        }
    }

    #[test]
    fn reads_the_logo_files() {
        let art = Artwork::load();
        assert_eq!(art.parts.len(), 3);
        assert!(!art.name.is_empty());
    }

    #[test]
    fn plays_once() {
        arm_intro();
        assert_eq!(first_intro_stage(), IntroStage::Logo);
        assert_eq!(first_intro_stage(), IntroStage::Done);
    }
}
