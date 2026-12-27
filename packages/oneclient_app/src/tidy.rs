//! Hands video memory back once a window has come to rest, so the game can have it.
//!
//! Skia keeps the pictures and layers of every page the player has seen until its limit is full.
//! While the launcher is in use that makes going back to a page smooth, so nothing changes then.

use std::collections::HashMap;
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Duration;

use freya::winit::window::WindowId;
use freya_core::user_event::UserEvent;
use freya_winit::plugins::{FreyaPlugin, PluginEvent, PluginHandle};
use freya_winit::renderer::{NativeEvent, NativeWindowEvent, NativeWindowEventAction};
use tokio::task::JoinHandle;

/// How long nothing may have been drawn before the window counts as at rest
const REST: Duration = Duration::from_secs(30);

#[derive(Default)]
pub struct TidyPlugin {
    windows: HashMap<WindowId, Activity>,
}

#[derive(Default)]
struct Activity {
    frames: Arc<AtomicU64>,
    /// Runs while the window is in use, and asks for one more frame when that is over
    rest: Option<JoinHandle<()>>,
}

impl FreyaPlugin for TidyPlugin {
    fn plugin_id(&self) -> &'static str {
        "arete-tidy"
    }

    fn on_event(&mut self, event: &mut PluginEvent, handle: PluginHandle) {
        match event {
            PluginEvent::AfterRender { window, canvas, .. } => {
                let window_id = window.id();
                let activity = self.windows.entry(window_id).or_default();
                activity.frames.fetch_add(1, Ordering::Relaxed);

                match &activity.rest {
                    None => {
                        let frames = activity.frames.clone();
                        activity.rest = Some(tokio::spawn(async move {
                            wait_for_rest(&frames).await;
                            handle.send_event_loop_event(NativeEvent::Window(NativeWindowEvent {
                                window_id,
                                action: NativeWindowEventAction::User(UserEvent::RequestRedraw),
                            }));
                        }));
                    }
                    Some(rest) if rest.is_finished() => {
                        activity.rest = None;
                        if let Some(mut context) = canvas.direct_context() {
                            context.perform_deferred_cleanup(REST, None);
                        }
                    }
                    Some(_) => {}
                }
            }
            PluginEvent::WindowClosed { window, .. } => {
                if let Some(rest) = self
                    .windows
                    .remove(&window.id())
                    .and_then(|activity| activity.rest)
                {
                    rest.abort();
                }
            }
            _ => {}
        }
    }
}

/// Returns once no frame was counted for [`REST`]
async fn wait_for_rest(frames: &AtomicU64) {
    loop {
        let seen = frames.load(Ordering::Relaxed);
        tokio::time::sleep(REST).await;
        if frames.load(Ordering::Relaxed) == seen {
            return;
        }
    }
}

#[cfg(test)]
mod tests {
    use tokio::time::Instant;

    use super::*;

    #[tokio::test(start_paused = true)]
    async fn rest_starts_after_the_last_frame() {
        let frames = Arc::new(AtomicU64::new(1));
        let start = Instant::now();
        let busy = REST * 4;

        let drawing = frames.clone();
        tokio::spawn(async move {
            while start.elapsed() < busy {
                tokio::time::sleep(REST / 3).await;
                drawing.fetch_add(1, Ordering::Relaxed);
            }
        });
        wait_for_rest(&frames).await;

        assert!(start.elapsed() >= busy + REST / 3);
        assert!(start.elapsed() <= busy + REST * 3);
    }
}
