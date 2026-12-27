//! Minecraft pictures with round steps cut out of their corners, so the menu and the buttons fit
//! right into them. Home, the version cards and the first start all share this shape.

use std::rc::Rc;

use bytes::Bytes;
use freya::engine::prelude::{Paint, SamplingOptions, SkData, SkImage, SkPath, SkRect};
use freya::prelude::*;
use skia_safe::canvas::SrcRectConstraint;
use skia_safe::gradient::{Colors, Gradient, Interpolation, shaders};
use skia_safe::{
    Canvas, ClipOp, Color4f, CubicResampler, FilterMode, MipmapMode, PaintStyle, PathBuilder,
    RuntimeEffect, TileMode, surfaces,
};
use tokio::sync::Notify;

use crate::components::DynamicArt;
use crate::theme::colors;

/// What the picture on Home makes room for
#[derive(Clone, Copy)]
pub struct Stage {
    /// Width and height for the menu at the top left
    pub menu: State<(f32, f32)>,
    /// Width and height for the versions and the Play button at the bottom right
    pub dock: State<(f32, f32)>,
    /// How much of the picture another page covers, from 0 to 1
    pub covered: State<f32>,
}

pub fn use_provide_stage() {
    let menu = use_state(|| (0f32, 0f32));
    let dock = use_state(|| (0f32, 0f32));
    let covered = use_state(|| 0f32);
    use_hook(|| {
        provide_context(Stage {
            menu,
            dock,
            covered,
        })
    });
}

pub fn use_stage() -> Option<Stage> {
    use_hook(try_consume_context::<Stage>)
}

/// The shape of a picture
#[derive(Clone, Copy, PartialEq, Debug, Default)]
pub struct Steps {
    /// Width and height of the step in the top left corner
    pub top_left: Option<(f32, f32)>,
    /// Width and height of the step in the bottom right corner
    pub bottom_right: Option<(f32, f32)>,
    /// How round the corners that point out are
    pub outer: f32,
    /// How round the corners that point in are
    pub inner: f32,
}

impl Steps {
    fn path(&self, width: f32, height: f32) -> SkPath {
        let outer = self.outer.min(width / 2.).min(height / 2.);
        // A step that is still opening is too small for the full rounding
        let step = |size: Option<(f32, f32)>| {
            let (w, h) = size?;
            let (w, h) = (w.min(width - 2. * outer), h.min(height - 2. * outer));
            let rounding = (w.min(h) / (outer + self.inner)).min(1.);
            (w > 0. && h > 0.).then_some((w, h, outer * rounding, self.inner * rounding))
        };

        let mut corners = Vec::with_capacity(8);
        match step(self.top_left) {
            Some((w, h, out, inside)) => {
                corners.extend([((0., h), outer), ((w, h), inside), ((w, 0.), out)]);
            }
            None => corners.push(((0., 0.), outer)),
        }
        corners.push(((width, 0.), outer));
        match step(self.bottom_right) {
            Some((w, h, out, inside)) => corners.extend([
                ((width, height - h), out),
                ((width - w, height - h), inside),
                ((width - w, height), out),
            ]),
            None => corners.push(((width, height), outer)),
        }
        corners.push(((0., height), outer));
        round_polygon(&corners)
    }
}

/// Goes past every corner with a circle of its own size, starting halfway the last side
fn round_polygon(corners: &[((f32, f32), f32)]) -> SkPath {
    let mut path = PathBuilder::new();
    let (Some(&((x0, y0), _)), Some(&((x1, y1), _))) = (corners.first(), corners.last()) else {
        return path.detach();
    };
    path.move_to(((x0 + x1) / 2., (y0 + y1) / 2.));
    for (index, &(corner, radius)) in corners.iter().enumerate() {
        let (next, _) = corners[(index + 1) % corners.len()];
        path.arc_to_tangent(corner, next, radius);
    }
    path.close();
    path.detach()
}

const GLOW_WIDTH: i32 = 24;
const GLOW_HEIGHT: i32 = 14;

/// A decoded picture, with a tiny one next to it that lights up the page around it
#[derive(Clone)]
pub struct Picture {
    image: SkImage,
    glow: Option<SkImage>,
}

impl PartialEq for Picture {
    fn eq(&self, other: &Self) -> bool {
        self.image.unique_id() == other.image.unique_id()
    }
}

impl Picture {
    fn decode(bytes: &Bytes) -> Option<Self> {
        let encoded = SkImage::from_encoded(SkData::new_copy(bytes))?;
        let image = encoded.make_raster_image(None, None).unwrap_or(encoded);
        let glow = surfaces::raster_n32_premul((GLOW_WIDTH, GLOW_HEIGHT)).map(|mut surface| {
            let area = SkRect::from_iwh(GLOW_WIDTH, GLOW_HEIGHT);
            draw_cover(surface.canvas(), &image, area, 1., (0., 0.), 1.);
            surface.image_snapshot()
        });
        Some(Self { image, glow })
    }
}

/// Decodes a picture once, for as long as it is the same one
pub fn use_picture(bytes: Option<&Bytes>) -> Option<Picture> {
    let mut cache = use_state(|| None::<(Bytes, Option<Picture>)>);
    let bytes = bytes?;
    let cached = cache
        .peek()
        .as_ref()
        .filter(|(from, _)| from.as_ptr() == bytes.as_ptr() && from.len() == bytes.len())
        .map(|(_, picture)| picture.clone());

    cached.unwrap_or_else(|| {
        let picture = Picture::decode(bytes);
        cache.set(Some((bytes.clone(), picture.clone())));
        picture
    })
}

/// Fills `area` with the middle of the picture, `zoom` times closer and moved by `pan`, which goes
/// from -1 to 1
fn draw_cover(
    canvas: &Canvas,
    image: &SkImage,
    area: SkRect,
    zoom: f32,
    pan: (f32, f32),
    alpha: f32,
) {
    let (width, height) = (image.width() as f32, image.height() as f32);
    if width <= 0. || height <= 0. || area.is_empty() || alpha <= 0. {
        return;
    }

    let scale = (area.width() / width).max(area.height() / height) * zoom;
    let (crop_w, crop_h) = (area.width() / scale, area.height() / scale);
    let x = (width - crop_w) / 2. - pan.0 * width * PAN_SHARE;
    let y = (height - crop_h) / 2. - pan.1 * height * PAN_SHARE;
    let from = SkRect::from_xywh(x, y, crop_w, crop_h);

    let mut paint = Paint::default();
    paint.set_anti_alias(true).set_alpha_f(alpha);
    let sampling = if scale < 0.9 {
        SamplingOptions::new(FilterMode::Linear, MipmapMode::Linear)
    } else {
        SamplingOptions::from(CubicResampler::mitchell())
    };
    canvas.draw_image_rect_with_sampling_options(
        image,
        Some((&from, SrcRectConstraint::Strict)),
        area,
        sampling,
        &paint,
    );
}

/// How far the picture can move, as a part of its own size
const PAN_SHARE: f32 = 0.005;
/// A bit closer than needed, so there is picture left to move to
const PARALLAX_ZOOM: f32 = 1.1;

/// A picture that drifts along with the cursor
#[derive(PartialEq, Clone)]
pub struct ParallaxArt {
    pub picture: Option<Picture>,
    /// Shown underneath while the picture fades in
    pub before: Option<Picture>,
    pub fade: f32,
    pub parallax_enabled: bool,
    /// Darkens the bottom left, where the title sits
    pub shade: bool,
    pub steps: Steps,
}

impl ParallaxArt {
    pub fn new(picture: Option<Picture>) -> Self {
        Self {
            picture,
            before: None,
            fade: 1.,
            parallax_enabled: false,
            shade: false,
            steps: Steps::default(),
        }
    }
}

impl Component for ParallaxArt {
    fn render(&self) -> impl IntoElement {
        let mut size = use_state(|| (0f32, 0f32));
        let mut target = use_state(|| (0f32, 0f32));
        let mut current = use_state(|| (0f32, 0f32));

        let target_changed = use_hook(|| Rc::new(Notify::new()));
        let wake_animation = target_changed.clone();
        let mut anim_task = use_state(|| None::<OwnedTaskHandle>);
        use_side_effect_with_deps(&self.parallax_enabled, move |enabled| {
            if *enabled {
                let target_changed = target_changed.clone();
                let handle = spawn(async move {
                    let window = Platform::get().current_window();

                    const FRAME: std::time::Duration = std::time::Duration::from_millis(33);
                    const STEP: f32 = 0.12;
                    const SETTLE: f32 = 0.002;

                    loop {
                        let (tx, ty) = *target.peek();
                        let (cx, cy) = *current.peek();

                        let is_moving = (tx - cx).abs() > SETTLE || (ty - cy).abs() > SETTLE;
                        if !is_moving {
                            target_changed.notified().await;
                            continue;
                        }

                        current.set((cx + (tx - cx) * STEP, cy + (ty - cy) * STEP));
                        window.request_redraw();
                        tokio::time::sleep(FRAME).await;
                    }
                });
                anim_task.set(Some(handle.owned()));
            } else {
                anim_task.set(None);
                target.set((0.0, 0.0));
                current.set((0.0, 0.0));
            }
        });

        let shader = use_hook(|| {
            RuntimeEffect::make_for_shader(TITLE_SHADE, None)
                .expect("Failed to compile the title shade shader")
        });

        let parallax_enabled = self.parallax_enabled;
        let art = self.clone();
        let backdrop = colors::art_backdrop();
        let draw = RenderCallback::new(move |ctx: &mut FillRenderContext| {
            let RenderTarget::Background { canvas, .. } = &ctx.target else {
                return;
            };
            let (width, height) = (ctx.size.width, ctx.size.height);
            if width <= 0. || height <= 0. {
                return;
            }
            let area = SkRect::from_wh(width, height);
            let pan = if parallax_enabled {
                *current.peek()
            } else {
                (0., 0.)
            };

            canvas.save();
            canvas.clip_path(&art.steps.path(width, height), ClipOp::Intersect, true);
            if art.picture.is_none() {
                canvas.draw_color(
                    skia_safe::Color::from_argb(255, backdrop.r(), backdrop.g(), backdrop.b()),
                    None,
                );
            }
            if let Some(before) = art.before.as_ref().filter(|_| art.fade < 1.) {
                draw_cover(canvas, &before.image, area, PARALLAX_ZOOM, pan, 1.);
            }
            if let Some(picture) = &art.picture {
                draw_cover(canvas, &picture.image, area, PARALLAX_ZOOM, pan, art.fade);
            }
            if art.shade {
                let size: Vec<u8> = [width, height]
                    .iter()
                    .flat_map(|v| v.to_ne_bytes())
                    .collect();
                let mut paint = Paint::default();
                paint.set_shader(shader.make_shader(SkData::new_copy(&size), &[], None));
                canvas.draw_rect(area, &paint);
            }
            canvas.restore();
        });
        // Every step of the drift draws again
        let _ = current.read();

        rect()
            .expanded()
            .interactive(false)
            .background(draw)
            .on_sized(move |e: Event<SizedEventData>| {
                let (sw, sh) = (e.area.width(), e.area.height());
                let (pw, ph) = *size.peek();
                if (pw - sw).abs() > 0.5 || (ph - sh).abs() > 0.5 {
                    size.set((sw, sh));
                }
            })
            .maybe(parallax_enabled, |el| {
                el.on_capture_global_pointer_move(move |e: Event<PointerEventData>| {
                    let (sw, sh) = *size.peek();
                    if sw > 0.0 && sh > 0.0 {
                        let loc = e.global_location();
                        target.set((
                            (loc.x as f32 / sw) * 2.0 - 1.0,
                            (loc.y as f32 / sh) * 2.0 - 1.0,
                        ));
                        wake_animation.notify_one();
                    }
                })
            })
    }
}

const TITLE_SHADE: &str = r#"
uniform float2 size;

half4 main(float2 at) {
    float2 uv = at / size;
    float title = (1.0 - smoothstep(0.0, 0.62, uv.x)) * smoothstep(0.5, 0.95, uv.y);
    float bottom = smoothstep(0.62, 1.0, uv.y);
    float dark = 1.0 - (1.0 - 0.66 * title) * (1.0 - 0.3 * bottom);
    return half4(0.03 * dark, 0.03 * dark, 0.045 * dark, dark);
}
"#;

/// How much of the picture's light reaches the page
const GLOW_DARK: f32 = 0.11;
const GLOW_LIGHT: f32 = 0.2;

/// The page itself, in the theme's color with a little of the picture's own light in it
#[derive(PartialEq, Clone)]
pub struct PageGlow {
    pub picture: Option<Picture>,
    pub before: Option<Picture>,
    pub fade: f32,
}

impl PageGlow {
    pub fn new(picture: Option<Picture>) -> Self {
        Self {
            picture,
            before: None,
            fade: 1.,
        }
    }
}

impl Component for PageGlow {
    fn render(&self) -> impl IntoElement {
        let glow = self.clone();
        let page = colors::page();
        let strength = if colors::is_light() {
            GLOW_LIGHT
        } else {
            GLOW_DARK
        };

        rect()
            .expanded()
            .position(Position::new_absolute())
            .interactive(false)
            .background(RenderCallback::new(move |ctx: &mut FillRenderContext| {
                let RenderTarget::Background { canvas, .. } = &ctx.target else {
                    return;
                };
                let area = SkRect::from_wh(ctx.size.width, ctx.size.height);
                let mut paint = Paint::default();
                paint.set_argb(255, page.r(), page.g(), page.b());
                canvas.draw_rect(area, &paint);

                // Leaves out the outermost half pixel, where there is nothing left to blend with
                let from = SkRect::from_iwh(GLOW_WIDTH, GLOW_HEIGHT).with_inset((0.5, 0.5));
                for (picture, share) in [(&glow.before, 1. - glow.fade), (&glow.picture, glow.fade)]
                {
                    let Some(light) = picture.as_ref().and_then(|p| p.glow.as_ref()) else {
                        continue;
                    };
                    let mut paint = Paint::default();
                    paint.set_dither(true).set_alpha_f(strength * share);
                    canvas.draw_image_rect_with_sampling_options(
                        light,
                        Some((&from, SrcRectConstraint::Strict)),
                        area,
                        // The softest one there is, so the tiny picture turns into a glow
                        SamplingOptions::from(CubicResampler { b: 1., c: 0. }),
                        &paint,
                    );
                }
            }))
    }
}

/// The picture of a version in the shape of a card, dark at the bottom for its title
#[derive(PartialEq, Clone)]
pub struct CardArt {
    pub art: DynamicArt,
    pub steps: Steps,
    pub zoom: f32,
    /// Drawn around the card, for keyboard focus
    pub ring: Option<Color>,
}

impl Component for CardArt {
    fn render(&self) -> impl IntoElement {
        let (_, bytes) = self.art.use_bytes();
        let picture = use_picture(Some(&bytes));
        let Self {
            steps, zoom, ring, ..
        } = self.clone();
        let empty = colors::component_bg();

        rect()
            .expanded()
            .position(Position::new_absolute())
            .interactive(false)
            .background(RenderCallback::new(move |ctx: &mut FillRenderContext| {
                let RenderTarget::Background { canvas, .. } = &ctx.target else {
                    return;
                };
                let (width, height) = (ctx.size.width, ctx.size.height);
                if width <= 0. || height <= 0. {
                    return;
                }
                let area = SkRect::from_wh(width, height);
                let path = steps.path(width, height);

                canvas.save();
                canvas.clip_path(&path, ClipOp::Intersect, true);
                match &picture {
                    Some(picture) => draw_cover(canvas, &picture.image, area, zoom, (0., 0.), 1.),
                    None => {
                        let mut paint = Paint::default();
                        paint.set_argb(255, empty.r(), empty.g(), empty.b());
                        canvas.draw_rect(area, &paint);
                    }
                }
                let dark = |alpha: f32| Color4f::new(0.05, 0.047, 0.07, alpha);
                let shade = [dark(0.8), dark(0.)];
                let mut paint = Paint::default();
                paint.set_shader(shaders::linear_gradient(
                    ((0., height), (0., height * 0.35)),
                    &Gradient::new(
                        Colors::new_evenly_spaced(&shade, TileMode::Clamp, None),
                        Interpolation::default(),
                    ),
                    None,
                ));
                canvas.draw_rect(area, &paint);
                canvas.restore();

                if let Some(ring) = ring {
                    let mut paint = Paint::default();
                    paint
                        .set_anti_alias(true)
                        .set_argb(ring.a(), ring.r(), ring.g(), ring.b())
                        .set_style(PaintStyle::Stroke)
                        .set_stroke_width(2.5);
                    canvas.draw_path(&path, &paint);
                }
            }))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const ROUND: Steps = Steps {
        top_left: Some((200., 60.)),
        bottom_right: Some((300., 100.)),
        outer: 28.,
        inner: 24.,
    };

    #[test]
    fn steps_are_cut_out_of_their_corners() {
        let path = ROUND.path(1000., 600.);
        // Inside the picture, also right next to the steps
        for point in [
            (500., 300.),
            (10., 300.),
            (230., 30.),
            (670., 560.),
            (990., 480.),
        ] {
            assert!(path.contains(point), "{point:?} is picture");
        }
        // The menu and the dock
        for point in [
            (100., 30.),
            (190., 50.),
            (850., 550.),
            (710., 590.),
            (2., 2.),
            (998., 598.),
        ] {
            assert!(!path.contains(point), "{point:?} is a step");
        }
    }

    #[test]
    fn without_steps_only_the_corners_are_round() {
        let path = Steps {
            outer: 28.,
            ..Steps::default()
        }
        .path(400., 300.);
        for corner in [(2., 2.), (398., 2.), (2., 298.), (398., 298.)] {
            assert!(!path.contains(corner), "{corner:?} is outside");
        }
        assert!(path.contains((200., 1.)) && path.contains((1., 150.)));
    }

    #[test]
    fn steps_never_get_bigger_than_the_picture() {
        let path = ROUND.path(180., 120.);
        let bounds = path.bounds();
        assert!(bounds.width() <= 180.5 && bounds.height() <= 120.5);
    }
}
