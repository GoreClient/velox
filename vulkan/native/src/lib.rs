//! Gore Vulkan: draws Minecraft with Vulkan. Java's LWJGL calls land in `api`, `gl` keeps the drawing state, `frame` talks to the card.
#![allow(clippy::missing_safety_doc, clippy::too_many_arguments, static_mut_refs, non_upper_case_globals)]
mod api;
mod device;
mod draw;
mod frame;
mod gl;
mod java;
mod math;
mod models;
mod pipes;
mod prof;
mod programs;
mod terrain;
#[cfg(test)]
mod tests;
mod textures;
mod vk;
mod world;

use std::io::Write;
use std::sync::Mutex;
static LOG: Mutex<Option<std::fs::File>> = Mutex::new(None);

/// Panics that were caught at the border to Java.
pub static BROKE: std::sync::atomic::AtomicUsize = std::sync::atomic::AtomicUsize::new(0);
/// A panic must not run into Java: the process would end without a word. The call is given up, the game goes on, and the log has the place.
#[inline(always)]
pub fn guard<R>(f: impl FnOnce() -> R) -> R {
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)) {
        Ok(r) => r,
        Err(_) => broke(),
    }
}
/// Only for functions that return plain numbers, pointers or nothing.
#[cold]
fn broke<R>() -> R {
    if BROKE.fetch_add(1, std::sync::atomic::Ordering::Relaxed) == 1000 {
        device::fail("the engine breaks again and again, see the first messages");
    }
    unsafe { core::mem::zeroed() }
}

pub fn log(text: &str) {
    // A message in every frame must not fill the disk.
    static LINES: std::sync::atomic::AtomicUsize = std::sync::atomic::AtomicUsize::new(0);
    let n = LINES.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    if n >= 20000 && !text.starts_with("FATAL") {
        return;
    }
    if let Ok(mut l) = LOG.lock() {
        if l.is_none() {
            *l = std::env::var_os("GORE_VK_LOG").and_then(|p| std::fs::File::create(p).ok());
        }
        if let Some(f) = l.as_mut() {
            let _ = writeln!(f, "{text}");
        }
    }
    // Not eprintln: that one panics when nobody reads the other end any more.
    let _ = writeln!(std::io::stderr(), "[gore-vk] {text}");
}
