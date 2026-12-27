//! What Java calls directly: start, end of frame, addresses.
use crate::device::*;
use crate::frame::*;
use crate::gl::*;
use crate::log;
use crate::pipes::*;
use crate::vk::*;
use core::ffi::{c_char, c_void};
use std::sync::Mutex;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering::*};
use std::sync::mpsc::channel;

type Env = *mut c_void;
type Class = *mut c_void;

/// 0 not started yet, 1 running, 2 stopped for good.
static STATE: AtomicU32 = AtomicU32::new(0);
static THREAD: Mutex<Option<std::thread::JoinHandle<()>>> = Mutex::new(None);
/// Why `check` or `start` said no, for Java's message.
static ANSWER: Mutex<Option<std::ffi::CString>> = Mutex::new(None);
/// Something inside the engine broke while starting, or it was started a second time.
const BROKEN: i32 = 4;

fn answer(r: std::thread::Result<Result<(), No>>) -> i32 {
    let No(code, text) = match r {
        Ok(Ok(())) => return 0,
        Ok(Err(e)) => e,
        Err(_) => No(BROKEN, "the engine broke while starting, see the lines above".into()),
    };
    log(&format!("Vulkan cannot be used ({code}): {text}"));
    *ANSWER.lock().unwrap_or_else(|e| e.into_inner()) = std::ffi::CString::new(text.replace('\0', " ")).ok();
    code
}
/// Test help. GORE_VK_TEST=refuse: the engine does not start although it could. =die: it stops after some seconds, as if the card were lost.
fn test(what: &str) -> bool {
    std::env::var_os("GORE_VK_TEST").is_some_and(|x| x == what)
}
fn listen() {
    static ONCE: std::sync::Once = std::sync::Once::new();
    ONCE.call_once(|| {
        std::panic::set_hook(Box::new(|p| {
            // Looking up the names takes long: the first few tell enough.
            static N: AtomicU32 = AtomicU32::new(0);
            match N.fetch_add(1, Relaxed) {
                0..5 => log(&format!("ERROR the engine broke: {p}\n{}", std::backtrace::Backtrace::force_capture())),
                5..50 => log(&format!("ERROR the engine broke: {p}")),
                _ => {}
            }
        }))
    });
}

/// Can this PC run the engine? 0 yes. Asked before the window is made.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_check(_e: Env, _c: Class) -> i32 {
    listen();
    answer(std::panic::catch_unwind(|| unsafe { Device::probe() }.map(|_| ())))
}

/// `cache` is the path of the pipeline cache file, or null. 0 when it runs, otherwise nothing is left behind that matters.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_start(_e: Env, _c: Class, hwnd: i64, cache: i64, validation: u8) -> i32 {
    listen();
    answer(std::panic::catch_unwind(|| unsafe { start(hwnd, cache, validation != 0) }))
}

unsafe fn start(hwnd: i64, cache: i64, validation: bool) -> Result<(), No> {
    unsafe {
        if STATE.load(Acquire) != 0 {
            return Err(No(BROKEN, "the engine can be started once only".into()));
        }
        let file = (cache != 0).then(|| core::ffi::CStr::from_ptr(cache as *const c_char).to_string_lossy().into_owned().into());
        let d = Device::new(validation)?;
        let surface = window_surface(&d, hwnd as *mut c_void)?;
        if test("refuse") {
            return Err(No(REFUSED, "a test asked for it".into()));
        }
        let pipes = Pipes::new(&d, file);
        let kind = VkSemaphoreTypeCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO, semaphoreType: VK_SEMAPHORE_TYPE_TIMELINE, ..Default::default() };
        let info = VkSemaphoreCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, pNext: &kind as *const _ as _, ..Default::default() };
        let mut timeline = 0;
        check(d.f.createSemaphore(d.device, &info, core::ptr::null(), &mut timeline), "frame counter");
        let s: &'static Shared = Box::leak(Box::new(Shared {
            d,
            pipes,
            timeline,
            presented: AtomicU64::new(0),
            resize: AtomicBool::new(false),
            window: [AtomicU32::new(0), AtomicU32::new(0)],
            cost: Default::default(),
            timing: std::env::var_os("GORE_VK_STATS").is_some(),
        }));
        let (work, get) = channel();
        let (give, back) = channel();
        let g = Gl::new(s, work, back);
        if let Some(w) = why() {
            return Err(No(REFUSED, w.to_string_lossy().into_owned()));
        }
        let end = Backend::new(s, surface);
        let t = std::thread::Builder::new().name("Gore Vulkan".into()).spawn(move || {
            crate::prof::watch("back");
            ahead();
            end.run(get, give)
        });
        *THREAD.lock().unwrap_or_else(|e| e.into_inner()) = Some(t.map_err(|e| No(BROKEN, format!("no thread for drawing: {e}")))?);
        crate::prof::watch("game");
        GL = Box::leak(Box::new(g));
        STATE.store(1, Release);
        Ok(())
    }
}

#[link(name = "kernel32")]
unsafe extern "system" {
    fn GetCurrentThread() -> *mut core::ffi::c_void;
    fn SetThreadPriority(thread: *mut core::ffi::c_void, priority: i32) -> i32;
}

/// One step above normal, so that chunk builders and other programs do not push this thread off its core in the middle of a frame.
/// Left alone with fewer than four cores: the rest of the game needs its turn there.
fn ahead() {
    if std::thread::available_parallelism().is_ok_and(|n| n.get() >= 4) && std::env::var_os("GORE_VK_NORMAL").is_none() {
        unsafe { SetThreadPriority(GetCurrentThread(), 1) };
    }
}

/// Text for the last answer that was not 0: of `swap` when the engine died, else of `check` or `start`.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_problem(_e: Env, _c: Class) -> i64 {
    match why() {
        Some(w) => w.as_ptr() as i64,
        // Kept until the next answer, which never comes while Java reads.
        None => ANSWER.lock().unwrap_or_else(|e| e.into_inner()).as_ref().map_or(0, |a| a.as_ptr() as i64),
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_address(_e: Env, _c: Class, name: i64) -> i64 {
    let name = unsafe { core::ffi::CStr::from_ptr(name as *const c_char) };
    crate::api::proc(&name.to_string_lossy()) as i64
}

/// The end of a frame. Not 0: the engine is dead and Java has to end the game with a report (`problem`).
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_swap(_e: Env, _c: Class) -> i32 {
    if STATE.load(Relaxed) != 1 {
        return 0;
    }
    let r = std::panic::catch_unwind(|| {
        let g = gl();
        g.submit(true);
        if g.serial == 2000 && test("die") {
            fail("a test asked for it");
        }
        report(g);
        keep(g);
    });
    if r.is_err() {
        fail("the engine broke at the end of a frame, see the lines above");
    }
    dead() as i32
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_vsync(_e: Env, _c: Class, on: u8) {
    if STATE.load(Relaxed) == 1 {
        gl().vsync = on != 0;
    }
}

/// Before the window goes away. Also after a failure, so nothing in here may wait for ever.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Engine_stop(_e: Env, _c: Class) {
    if STATE.swap(2, AcqRel) != 1 {
        return;
    }
    let _ = std::panic::catch_unwind(|| unsafe {
        let g = gl();
        if !dead() {
            g.finish();
        }
        // The thread ends when nobody can send it work any more, and closes the window's pictures behind itself.
        g.work = channel().0;
        let Some(t) = THREAD.lock().unwrap_or_else(|e| e.into_inner()).take() else { return };
        for _ in 0..300 {
            if t.is_finished() {
                break;
            }
            answer_window();
            std::thread::sleep(std::time::Duration::from_millis(10));
        }
        if !t.is_finished() {
            log("the drawing thread does not end; leaving it behind");
        } else if t.join().is_ok() && !dead() {
            g.s.pipes.save(&g.s.d);
        }
        log("stopped");
    });
}

/// Saves the compiled pipelines once no new one has appeared for some seconds, so a game that is killed or crashes later
/// does not have to compile them all again at its next start.
fn keep(g: &Gl) {
    static mut SEEN: Option<(u32, u32, std::time::Instant)> = None; // seen, saved, since when
    let now = g.s.pipes.made.load(Relaxed);
    unsafe {
        let (seen, saved, since) = SEEN.get_or_insert_with(|| (0, 0, std::time::Instant::now()));
        if now != *seen {
            *seen = now;
            *since = std::time::Instant::now();
        } else if seen != saved && since.elapsed().as_secs() >= 5 {
            *saved = now;
            let s = g.s;
            let _ = std::thread::Builder::new().name("gore-vk save".into()).spawn(move || {
                if !dead() {
                    s.pipes.save(&s.d)
                }
            });
        }
    }
}

/// A line of numbers every few seconds, when GORE_VK_STATS is set.
fn report(g: &mut Gl) {
    static mut LAST: Option<(std::time::Instant, bool)> = None;
    unsafe {
        let (t, on) = LAST.get_or_insert_with(|| (std::time::Instant::now(), std::env::var_os("GORE_VK_STATS").is_some()));
        if !*on || t.elapsed().as_secs() < 5 {
            return;
        }
        let n = g.stats.frames.max(1);
        let s = &g.stats;
        let c: Vec<f64> = g.s.cost.iter().map(|x| x.swap(0, Relaxed) as f64 / n as f64 / 1000.).collect();
        log(&format!(
            "{:.0} fps; per frame: {} draws ({} joined), {} records, {} environments, {} passes, waited {:.0} us; back end: record {:.0}, submit {:.0}, present {:.0} us; card {:.0} us; {} pipelines, {} MB of images",
            n as f64 / t.elapsed().as_secs_f64(),
            s.draws / n,
            s.merged / n,
            s.records / n,
            s.envs / n,
            s.passes / n,
            s.wait as f64 / n as f64 / 1000.,
            c[0],
            c[1],
            c[2],
            s.gpu as f64 / n as f64 / 1000.,
            g.s.pipes.count(),
            g.s.d.heaps.lock().unwrap().bytes >> 20
        ));
        g.stats = Stats::default();
        *t = std::time::Instant::now();
    }
}
