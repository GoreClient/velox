//! The whole engine on the real graphics card, without a window or with a tiny one that is never on the screen.
//! `cargo test -- --ignored`. With GORE_VK_VALIDATION=1 the validation layer watches, missing barriers included, and any complaint fails the test.
use crate::api::*;
use crate::device::*;
use crate::frame::*;
use crate::gl::*;
use crate::pipes::*;
use crate::programs::*;
use crate::vk::*;
use core::ffi::{c_char, c_void};
use std::ptr::null;
use std::sync::atomic::Ordering::*;
use std::sync::{Mutex, MutexGuard};

/// The engine for one test. `gl()` is one for the process, so the tests take turns.
pub struct Card {
    _turn: MutexGuard<'static, ()>,
    complaints: usize,
    broke: usize,
    back: Option<std::thread::JoinHandle<()>>,
}
impl Card {
    pub unsafe fn new(window: usize) -> Card {
        static TURN: Mutex<()> = Mutex::new(());
        let turn = TURN.lock().unwrap_or_else(|e| e.into_inner());
        let (complaints, broke) = (COMPLAINTS.load(Relaxed), crate::BROKE.load(Relaxed));
        unsafe {
            static ONCE: std::sync::Once = std::sync::Once::new();
            ONCE.call_once(|| {
                AddVectoredExceptionHandler(1, touched);
            });
            let d = Device::new(std::env::var_os("GORE_VK_VALIDATION").is_some()).unwrap_or_else(|e| panic!("{e:?}"));
            let surface = if window != 0 { window_surface(&d, window as _).unwrap_or_else(|e| panic!("{e:?}")) } else { 0 };
            let pipes = Pipes::new(&d, None);
            let kind = VkSemaphoreTypeCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO, semaphoreType: VK_SEMAPHORE_TYPE_TIMELINE, ..Default::default() };
            let info = VkSemaphoreCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, pNext: &kind as *const _ as _, ..Default::default() };
            let mut timeline = 0;
            check(d.f.createSemaphore(d.device, &info, null(), &mut timeline), "frame counter");
            let s: &'static Shared = Box::leak(Box::new(Shared { d, pipes, timeline, presented: Default::default(), resize: Default::default(), window: Default::default(), cost: Default::default(), timing: true }));
            let (work, get) = std::sync::mpsc::channel();
            let (give, back) = std::sync::mpsc::channel();
            let end = Backend::new(s, surface);
            let back_end = std::thread::spawn(move || end.run(get, give));
            GL = Box::leak(Box::new(Gl::new(s, work, back)));
            Card { _turn: turn, complaints, broke, back: Some(back_end) }
        }
    }
    pub fn swap(&self) {
        gl().submit(true);
    }
}
impl Drop for Card {
    fn drop(&mut self) {
        if std::thread::panicking() {
            return;
        }
        let g = gl();
        g.finish();
        g.work = std::sync::mpsc::channel().0;
        self.back.take().unwrap().join().unwrap();
        assert_eq!(COMPLAINTS.load(Relaxed) - self.complaints, 0, "the validation layer complained");
        assert_eq!(crate::BROKE.load(Relaxed) - self.broke, 0, "something panicked");
        if !dying() {
            assert!(!dead(), "{:?}", why());
        }
    }
}
fn dying() -> bool {
    std::env::var_os("GORE_VK_TEST_DEATH").is_some()
}

const RED: [u8; 4] = [255, 0, 0, 255];
const GREEN: [u8; 4] = [0, 255, 0, 255];
const BLUE: [u8; 4] = [0, 0, 255, 255];
const WHITE: [u8; 4] = [255; 4];
const BLACK: [u8; 4] = [0, 0, 0, 255];

pub unsafe fn picture(w: i32, h: i32, internal: i32, data: Option<&[u8]>) -> u32 {
    unsafe {
        let mut t = 0;
        glGenTextures(1, &mut t);
        glBindTexture(0xDE1, t);
        glTexParameteri(0xDE1, 0x2801, 0x2600);
        glTexParameteri(0xDE1, 0x2800, 0x2600);
        glTexImage2D(0xDE1, 0, internal, w, h, 0, 0x1908, 0x1401, data.map_or(null(), |d| d.as_ptr() as _));
        t
    }
}
unsafe fn plain(c: [u8; 4]) -> u32 {
    unsafe { picture(1, 1, 0x8058, Some(&c)) }
}
unsafe fn paint(c: [u8; 4]) {
    unsafe { glTexSubImage2D(0xDE1, 0, 0, 0, 1, 1, 0x1908, 0x1401, c.as_ptr() as _) }
}
/// A framebuffer of 64 x 64 with depth and stencil, bound, its picture not.
unsafe fn target(internal: i32) -> (u32, u32) {
    unsafe {
        let t = picture(64, 64, internal, None);
        let (mut f, mut r) = (0, 0);
        glGenFramebuffers(1, &mut f);
        glBindFramebuffer(0x8D40, f);
        glFramebufferTexture2D(0x8D40, 0x8CE0, 0xDE1, t, 0);
        glGenRenderbuffers(1, &mut r);
        glBindRenderbuffer(0x8D41, r);
        glRenderbufferStorage(0x8D41, 0x88F0, 64, 64);
        glFramebufferRenderbuffer(0x8D40, 0x821A, 0x8D41, r);
        glViewport(0, 0, 64, 64);
        glBindTexture(0xDE1, 0);
        (f, t)
    }
}
unsafe fn pixel(x: i32, y: i32) -> [u8; 4] {
    let mut b = [9u8; 4];
    unsafe { glReadPixels(x, y, 1, 1, 0x1908, 0x1401, b.as_mut_ptr() as _) };
    b
}
/// The whole view, or a part of it from -1 to 1.
unsafe fn square(x0: f32, y0: f32, x1: f32, y1: f32, z: f32) {
    unsafe {
        glBegin(7);
        for (x, y) in [(x0, y0), (x1, y0), (x1, y1), (x0, y1)] {
            glTexCoord2f(x * 0.5 + 0.5, y * 0.5 + 0.5);
            glVertex3f(x, y, z);
        }
        glEnd();
    }
}
unsafe fn full() {
    unsafe { square(-1., -1., 1., 1., 0.) }
}
unsafe fn clear(c: [f32; 4], bits: u32) {
    unsafe {
        glClearColor(c[0], c[1], c[2], c[3]);
        glClear(bits);
    }
}
fn near(a: [u8; 4], b: [u8; 4]) {
    assert!(a.iter().zip(b).all(|(a, b)| a.abs_diff(b) < 3), "{a:?} is not {b:?}");
}

/// The layer really looks for missing barriers: two copies onto one place without one.
#[test]
#[ignore]
fn the_layer_is_awake() {
    if std::env::var_os("GORE_VK_VALIDATION").is_none() {
        return;
    }
    unsafe {
        let mut c = Card::new(0);
        let d = &gl().s.d;
        let b = d.buffer(256, false, false);
        let from = gl().frame.take(d, 256, 16);
        for _ in 0..2 {
            gl().frame.cmds.push(Cmd::CopyBuffer { from: from.buffer, to: b.buffer, src: from.offset, dst: 0, size: 256 });
        }
        glFinish();
        assert!(COMPLAINTS.load(Relaxed) > c.complaints);
        c.complaints = COMPLAINTS.load(Relaxed);
    }
}

/// A picture that changes while the frame goes on: each draw sees what it had then.
#[test]
#[ignore]
fn textures_change_in_the_middle() {
    unsafe {
        let c = Card::new(0);
        for round in 0..3 {
            let _f = target(0x8058);
            glEnable(0xDE1);
            let t = plain(RED);
            square(-1., -1., 0., 0., 0.);
            paint(GREEN); // no new binding, no new state
            square(0., -1., 1., 0., 0.);
            paint(BLUE);
            square(-1., 0., 0., 1., 0.);
            // Never drawn after the last change in this frame.
            paint(WHITE);
            if round == 1 {
                c.swap();
            } else {
                glFinish();
            }
            square(0., 0., 1., 1., 0.);
            assert_eq!([pixel(8, 8), pixel(56, 8), pixel(8, 56), pixel(56, 56)], [RED, GREEN, BLUE, WHITE], "round {round}");
            // The same place twice before anything is drawn.
            paint(RED);
            paint(GREEN);
            full();
            assert_eq!(pixel(8, 8), GREEN);
            // More levels are asked for in mid frame: the picture moves.
            paint(BLUE);
            glTexParameteri(0xDE1, 0x813D, 0);
            full();
            glBindTexture(0xDE1, t);
            glTexImage2D(0xDE1, 0, 0x8058, 2, 2, 0, 0x1908, 0x1401, [WHITE; 4].as_ptr() as _);
            glTexParameteri(0xDE1, 0x813D, 1);
            glTexImage2D(0xDE1, 1, 0x8058, 1, 1, 0, 0x1908, 0x1401, RED.as_ptr() as _);
            full();
            assert_eq!(pixel(8, 8), WHITE);
            glDisable(0xDE1);
            glBindFramebuffer(0x8D40, 0);
        }
    }
}

/// A texture that was drawn into, is drawn with, and drawn into again, all bound the whole time.
#[test]
#[ignore]
fn passes_follow_each_other() {
    unsafe {
        let c = Card::new(0);
        let (a, ta) = target(0x8058);
        let (b, _) = target(0x8058);
        glEnable(0xB71);
        glDepthFunc(0x203);
        for i in 0..20 {
            glBindFramebuffer(0x8D40, a);
            clear([i as f32 / 20., 0., 0., 1.], 0x4100);
            glColor4f(0., 1., 0., 1.);
            square(-1., -1., 0., 1., 0.5);
            glBindFramebuffer(0x8D40, b);
            clear([0., 0., 1., 1.], 0x4100);
            glEnable(0xDE1);
            glBindTexture(0xDE1, ta);
            glColor4f(1., 1., 1., 1.);
            square(-1., -1., 1., 0., 0.);
            glDisable(0xDE1);
            // Back into the first one: colour and depth are still there.
            glBindFramebuffer(0x8D40, a);
            glColor4f(0., 0., 1., 1.);
            square(-1., -1., 1., 1., 0.7);
            glBindFramebuffer(0x8D40, b);
            if i % 7 == 0 {
                near(pixel(8, 8), GREEN);
                near(pixel(56, 8), [(i * 255 / 20) as u8, 0, 0, 255]);
                assert_eq!(pixel(8, 56), BLUE);
                glBindFramebuffer(0x8D40, a);
                assert_eq!([pixel(8, 8), pixel(56, 8)], [GREEN, BLUE]);
            }
            glBindFramebuffer(0x8D40, 0);
            square(-1., -1., 1., 1., 0.);
            c.swap();
        }
    }
}

#[test]
#[ignore]
fn clears() {
    unsafe {
        let _c = Card::new(0);
        let (_, t) = target(0x8058);
        // Only what the colour mask lets through.
        clear([1., 1., 1., 1.], 0x4000);
        glColorMask(0, 1, 0, 1);
        clear([0., 0., 0., 1.], 0x4000);
        glColorMask(1, 1, 1, 1);
        assert_eq!(pixel(5, 5), [255, 0, 255, 255], "glClear and the colour mask");
        // Stencil: value, and on its own.
        glClearStencil(5);
        clear([0., 0., 0., 1.], 0x4500);
        glEnable(0xB90);
        glStencilFunc(0x202, 5, 255);
        glColor4f(1., 0., 0., 1.);
        full();
        assert_eq!(pixel(5, 5), RED, "stencil cleared to 5");
        glFinish();
        glClearStencil(7);
        glClear(0x400);
        glFinish();
        glStencilFunc(0x202, 7, 255);
        glColor4f(0., 1., 0., 1.);
        full();
        assert_eq!(pixel(5, 5), GREEN, "stencil alone cleared to 7");
        glDisable(0xB90);
        // A clear nobody drew after is seen by whoever reads or copies.
        clear([0., 0., 1., 1.], 0x4000);
        assert_eq!(pixel(5, 5), BLUE, "clear, then read");
        clear([1., 0., 0., 1.], 0x4000);
        let copy = picture(64, 64, 0x8058, None);
        glCopyTexSubImage2D(0xDE1, 0, 0, 0, 0, 0, 64, 64);
        let mut b = [0u8; 64 * 64 * 4];
        glGetTexImage(0xDE1, 0, 0x1908, 0x1401, b.as_mut_ptr() as _);
        assert_eq!(b[..4], RED, "clear, then copy");
        clear([0., 1., 0., 1.], 0x4000);
        glBindTexture(0xDE1, t);
        glGetTexImage(0xDE1, 0, 0x1908, 0x1401, b.as_mut_ptr() as _);
        assert_eq!(b[..4], GREEN, "clear, then the texture");
        // The clear belongs to the picture of that moment.
        clear([0., 0., 0., 1.], 0x4000);
        glFramebufferTexture2D(0x8D40, 0x8CE0, 0xDE1, copy, 0);
        assert_eq!(pixel(5, 5), RED, "clear, then another picture");
        // The window too, in two parts.
        glBindFramebuffer(0x8D40, 0);
        clear([1., 0., 0., 1.], 0x4100);
        glFinish();
        glScissor(0, 0, 32, 32);
        glEnable(0xC11);
        clear([0., 1., 0., 1.], 0x4000);
        glDisable(0xC11);
        assert_eq!([pixel(5, 5), pixel(40, 40)], [GREEN, RED]);
        glFinish();
        glBindTexture(0xDE1, copy);
        clear([0., 0., 1., 1.], 0x4000);
        glCopyTexSubImage2D(0xDE1, 0, 0, 0, 0, 0, 64, 64);
        glGetTexImage(0xDE1, 0, 0x1908, 0x1401, b.as_mut_ptr() as _);
        assert_eq!(b[..4], BLUE, "window cleared, then copied");
    }
}

/// Parts of a picture outside of it, in every way the game could ask.
#[test]
#[ignore]
fn copies_outside() {
    unsafe {
        let _c = Card::new(0);
        let small = picture(16, 16, 0x8058, Some(&[255; 1024]));
        for window in [true, false] {
            if !window {
                target(0x8058);
            }
            clear([0., 0., 1., 1.], 0x4000);
            glScissor(0, 0, 8, 64);
            glEnable(0xC11);
            clear([1., 0., 0., 1.], 0x4000);
            glDisable(0xC11);
            glBindTexture(0xDE1, small);
            glTexSubImage2D(0xDE1, 0, 0, 0, 16, 16, 0x1908, 0x1401, [255u8; 1024].as_ptr() as _);
            // The left half of the area is outside: the rest lands where it belongs.
            glCopyTexSubImage2D(0xDE1, 0, 0, 0, -8, 0, 16, 16);
            let mut b = [[0u8; 4]; 256];
            glGetTexImage(0xDE1, 0, 0x1908, 0x1401, b.as_mut_ptr() as _);
            assert_eq!(b[12], RED, "window {window}");
            for (x, y, sx, sy, w, h) in [(-4, -4, 0, 0, 16, 16), (8, 8, 60, 60, 16, 16), (0, 0, 100, 0, 16, 16), (0, 0, 0, 0, -5, 4), (20, 0, 0, 0, 4, 4), (0, 0, i32::MIN, i32::MAX, i32::MAX, i32::MAX), (0, 0, 0, 0, 100, 100)] {
                glCopyTexSubImage2D(0xDE1, 0, x, y, sx, sy, w, h);
            }
            glCopyTexSubImage2D(0xDE1, 9, 0, 0, 0, 0, 4, 4);
            let mut big = vec![7u8; 100 * 100 * 4];
            glReadPixels(-10, -10, 100, 100, 0x1908, 0x1401, big.as_mut_ptr());
            let at = |x: usize, y: usize| -> [u8; 4] { big[(y * 100 + x) * 4..][..4].try_into().unwrap() };
            assert_eq!([at(12, 50), at(30, 50)], [RED, BLUE], "window {window}");
            glReadPixels(1000, 1000, 10, 10, 0x1908, 0x1401, big.as_mut_ptr());
            glReadPixels(0, 0, -1, 10, 0x1908, 0x1401, big.as_mut_ptr());
        }
        // A picture into itself, and a target that is being drawn with.
        let (_, t) = target(0x8058);
        glBindTexture(0xDE1, t);
        glCopyTexSubImage2D(0xDE1, 0, 0, 0, 0, 0, 32, 32);
        glEnable(0xDE1);
        full();
        assert_eq!(pixel(1, 1).len(), 4);
    }
}

#[test]
#[ignore]
fn float_pictures() {
    unsafe {
        let _c = Card::new(0);
        for internal in [0x881A, 0x8814, 0x8C3A, 0x8058, 0x8C43] {
            target(internal);
            clear([0., 0., 1., 1.], 0x4000);
            near(pixel(3, 3), BLUE);
            let t = picture(2, 2, internal, Some(&[RED, GREEN, BLUE, WHITE].concat()));
            let mut b = [[0u8; 4]; 4];
            glGetTexImage(0xDE1, 0, 0x1908, 0x1401, b.as_mut_ptr() as _);
            assert_eq!(b, [RED, GREEN, BLUE, WHITE], "{internal:#x}");
            glTexImage2D(0xDE1, 0, internal, 2, 2, 0, 0x1908, 0x1406, [0.5f32; 16].as_ptr() as _);
            glEnable(0xDE1);
            glColor4f(1., 1., 1., 1.);
            full();
            let p = pixel(8, 8);
            assert!(p[0].abs_diff(128) < 3 && p[2].abs_diff(128) < 3, "{internal:#x} {p:?}");
            glDisable(0xDE1);
            glDeleteTextures(1, &t);
        }
        // Red alone, sixteen bits a colour, five-six-five: whatever comes, nothing is read past its end.
        for (format, kind, size) in [(0x1903, 0x1401, 1), (0x1908, 0x1403, 8), (0x1907, 0x8363, 2), (0x1908, 0x8033, 2), (0x1902, 0x1406, 4), (0x1234, 0x1401, 1)] {
            picture(4, 4, 0x8058, None);
            let v = vec![255u8; size * 16];
            glPixelStorei(0xCF5, 1);
            glTexImage2D(0xDE1, 0, 0x8058, 4, 4, 0, format, kind, v.as_ptr());
        }
    }
}

/// Current values that come back after the vertices brought their own.
#[test]
#[ignore]
fn current_values() {
    unsafe {
        let _c = Card::new(0);
        target(0x8058);
        clear([0.; 4], 0x4000);
        let p: [f32; 8] = [-1., -1., 1., -1., 1., 1., -1., 1.];
        let uv: [f32; 8] = [0.25; 8];
        glVertexPointer(2, 0x1406, 0, p.as_ptr() as _);
        glEnableClientState(0x8074);
        glEnable(0xDE1);
        picture(2, 1, 0x8058, Some(&[RED, GREEN].concat()));
        // From memory of its own: the texture coordinate is the current one.
        glTexCoord2f(0.75, 0.5);
        glDrawArrays(7, 0, 4);
        assert_eq!(pixel(8, 8), GREEN);
        glTexCoordPointer(2, 0x1406, 0, uv.as_ptr() as _);
        glEnableClientState(0x8078);
        glEnable(0xB60);
        glFogf(0xB62, 0.);
        glFogfv(0xB66, [0f32, 0., 1., 1.].as_ptr()); // another environment, without that coordinate
        glDrawArrays(7, 0, 4);
        glDisable(0xB60);
        glDisableClientState(0x8078);
        glDrawArrays(7, 0, 4);
        assert_eq!(pixel(8, 8), GREEN, "the current texture coordinate is still set");
        // Coordinates made by the card, switched on last.
        for (i, plane) in [[0f32, 0., 0., 0.25], [0., 0., 0., 0.5], [0.; 4], [0., 0., 0., 1.]].iter().enumerate() {
            glTexGeni(0x2000 + i as u32, 0x2500, 0x2401);
            glTexGenfv(0x2000 + i as u32, 0x2501, plane.as_ptr());
        }
        glDrawArrays(7, 0, 4);
        for i in 0..4 {
            glEnable(0xC60 + i);
        }
        glDrawArrays(7, 0, 4);
        assert_eq!(pixel(8, 8), RED, "texture coordinates by plane");
        for i in 0..4 {
            glDisable(0xC60 + i);
        }
        glDisable(0xDE1);
        // The current normal, after another environment was written without light.
        glEnable(0xB50);
        glEnable(0x4000);
        glEnable(0xB57);
        glLightModelfv(0xB53, [0f32, 0., 0., 1.].as_ptr());
        glLightfv(0x4000, 0x1203, [0f32, 0., 1., 0.].as_ptr());
        glNormal3f(0., 0., 1.);
        glColor4f(1., 1., 1., 1.);
        glDrawArrays(7, 0, 4);
        near(pixel(8, 8), WHITE);
        glDisable(0xB50);
        glFogfv(0xB66, [0f32, 1., 1., 1.].as_ptr());
        glDrawArrays(7, 0, 4);
        glEnable(0xB50);
        glDrawArrays(7, 0, 4);
        near(pixel(8, 8), WHITE);
        glDisable(0xB50);
        // The light map comes along when the arrays lie apart and when an index list is used.
        let light: [i16; 8] = [240, 0, 240, 0, 240, 0, 240, 0];
        glActiveTexture(0x84C1);
        picture(16, 1, 0x8058, Some(&[[BLACK; 14].concat(), [GREEN; 2].concat()].concat()));
        glEnable(0xDE1);
        glMatrixMode(0x1702);
        glScalef(1. / 256., 1. / 256., 1.);
        glMultiTexCoord2f(0x84C1, 0., 0.);
        glClientActiveTexture(0x84C1);
        glTexCoordPointer(2, 0x1402, 0, light.as_ptr() as _);
        glEnableClientState(0x8078);
        glDrawArrays(7, 0, 4);
        assert_eq!(pixel(8, 8), GREEN, "light map from an array of its own");
        clear([0.; 4], 0x4000);
        glDrawElements(7, 4, 0x1403, [0u16, 1, 2, 3].as_ptr() as _);
        assert_eq!(pixel(8, 8), GREEN, "light map with an index list");
    }
}

/// The same numbers every time.
struct Dice(u64);
impl Dice {
    fn roll(&mut self) -> u32 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        (self.0 >> 16) as u32
    }
    fn to(&mut self, n: u32) -> u32 {
        self.roll() % n
    }
    fn of<T: Copy>(&mut self, v: &[T]) -> T {
        v[self.to(v.len() as u32) as usize]
    }
    /// Mostly sensible, sometimes not at all.
    fn size(&mut self) -> i32 {
        match self.to(40) {
            0 => -1,
            1 => 0,
            2 => i32::MAX,
            3 => i32::MIN,
            4 => 20000,
            _ => 1 << self.to(8),
        }
    }
    fn f(&mut self) -> f32 {
        match self.to(60) {
            0 => f32::NAN,
            1 => f32::INFINITY,
            2 => -1e30,
            _ => self.to(4000) as f32 / 1000. - 2.,
        }
    }
}

const VERTEX: &str = "#version 120\nvarying vec2 uv; void main() { gl_Position = ftransform(); gl_FrontColor = gl_Color; uv = gl_MultiTexCoord0.xy; }";
const FRAGMENT: &str = "#version 120\nvarying vec2 uv; uniform sampler2D t; uniform float k; void main() { gl_FragColor = texture2D(t, uv) * gl_Color + vec4(k); }";
unsafe fn program(broken: bool) -> u32 {
    unsafe {
        let p = glCreateProgram();
        for (kind, text) in [(0x8B31, VERTEX), (0x8B30, if broken { "void main() { nonsense }" } else { FRAGMENT })] {
            let s = glCreateShader(kind);
            let (at, n) = (text.as_ptr() as *const c_char, text.len() as i32);
            glShaderSource(s, 1, &at as *const _ as _, &n);
            glCompileShader(s);
            glAttachShader(p, s);
            glDeleteShader(s);
        }
        glLinkProgram(p);
        p
    }
}

/// Whatever the game or a mod does, right or wrong: no crash, no broken frame, no complaint of the validation layer.
/// Not in here: pointers to memory that is not there, which end the process on every driver.
unsafe fn anything(c: &Card, seed: u64, steps: u32) {
    let mut d = Dice(seed.wrapping_mul(0x9E37_79B9_7F4A_7C15) | 1);
    // Stays: the next round may still have its arrays in here.
    let memory: &mut [u8] = vec![0u8; 1 << 20].leak();
    for b in memory.iter_mut() {
        *b = d.to(64) as u8;
    }
    let any = memory.as_ptr();
    let mut t = vec![0u32, 999_999];
    let mut b = vec![0u32, 999_998];
    let mut l = vec![0u32, 999_997];
    let mut f = vec![0u32];
    let mut r = vec![0u32];
    let mut p = vec![0u32, 999_996];
    let mut inside = false;
    unsafe {
        for _ in 0..steps {
            let what = d.to(74);
            // Between glBegin and glEnd only corners make sense; a few other calls come all the same.
            if inside && what < 60 && d.to(20) != 0 {
                match d.to(5) {
                    0 => glColor4f(d.f(), d.f(), d.f(), 1.),
                    1 => glTexCoord2f(d.f(), d.f()),
                    2 => glNormal3f(0., 1., d.f()),
                    _ => glVertex3f(d.f(), d.f(), d.f()),
                }
                if d.to(12) == 0 {
                    glEnd();
                    inside = false;
                }
                continue;
            }
            match what {
                0..=3 => {
                    let mut x = 0;
                    glGenTextures(1, &mut x);
                    t.push(x);
                    glBindTexture(0xDE1, x);
                    let format = d.of(&[0x1908, 0x80E1, 0x1907, 0x1909, 0x1903, 0x1902, 7]);
                    let data = if d.to(3) == 0 { null() } else { any };
                    glTexImage2D(0xDE1, d.of(&[0, 0, 0, 0, 1, 3, 20, -1]), d.of(&[0x8058, 0x8058, 0x1908, 0x881A, 0x8814, 0x8C3A, 0x81A6, 3]), d.size().min(20000), d.size().min(20000), 0, format, d.of(&[0x1401, 0x1401, 0x8367, 0x1403, 0x1406, 0x8363]), if d.to(9) == 0 { null() } else { data });
                }
                4..=8 => {
                    let unit = d.of(&[0x84C0, 0x84C0, 0x84C1, 0x84C2, 0x84C7, 5]);
                    glActiveTexture(unit);
                    glBindTexture(0xDE1, d.of(&t));
                }
                9..=11 => glTexSubImage2D(0xDE1, d.of(&[0, 0, 0, 1, 2, 16]), d.size().min(300) / 2, d.size().min(300) / 2, d.size().min(256), d.size().min(256), d.of(&[0x1908, 0x80E1, 0x1909]), d.of(&[0x1401, 0x8367, 0x8035]), any),
                12 => glCopyTexSubImage2D(0xDE1, d.of(&[0, 0, 1, 40]), d.size(), d.size(), d.size(), d.size(), d.size(), d.size()),
                13 => glCopyTexImage2D(0xDE1, 0, 0x8058, d.size(), d.size(), d.size().min(512), d.size().min(512), 0),
                14 => glGenerateMipmap(0xDE1),
                15..=16 => glTexParameteri(0xDE1, d.of(&[0x2800, 0x2801, 0x2802, 0x2803, 0x813D, 0x813A, 0x813B, 0x84FE]), d.of(&[0x2600, 0x2601, 0x2703, 0x2901, 0x812F, 0, 1, 4, -5, 1000])),
                17 => {
                    let i = d.to(t.len() as u32) as usize;
                    glDeleteTextures(1, &t[i]);
                    if i > 1 && d.to(4) != 0 {
                        t.swap_remove(i);
                    }
                }
                18..=19 => {
                    let mut x = 0;
                    glGenBuffers(1, &mut x);
                    b.push(x);
                    glBindBuffer(d.of(&[0x8892, 0x8892, 0x8893, 0x88EC]), x);
                }
                20..=21 => glBindBuffer(d.of(&[0x8892, 0x8892, 0x8893, 0x88EC, 0x88EB]), if d.to(2) == 0 { 0 } else { d.of(&b) }),
                22..=23 => {
                    let n = d.of(&[0, 100, 4000, 100_000, 1_000_000, -7, isize::MAX]);
                    glBufferData(d.of(&[0x8892, 0x8893, 0x88EC]), n, if n > 1 << 20 { null() } else { any }, 0x88E4);
                }
                24 => glBufferSubData(d.of(&[0x8892, 0x8893]), d.of(&[0, 16, 5000, -1, isize::MAX]), d.of(&[0, 64, 3000, -1, isize::MAX]), any),
                25 => {
                    let i = d.to(b.len() as u32) as usize;
                    glDeleteBuffers(1, &b[i]);
                    if i > 1 {
                        b.swap_remove(i);
                    }
                }
                26 => {
                    let q = glMapBufferRange(0x8892, d.of(&[0, 8, -1]), d.of(&[0, 16, 5000, isize::MAX]), 2);
                    if !q.is_null() {
                        *(q as *mut u8) = 1;
                    }
                    glUnmapBuffer(0x8892);
                }
                27..=30 => {
                    // Client memory has room for all of these.
                    let kind = d.of(&[0x1406, 0x1406, 0x1406, 0x1402, 0x1401, 0x140A, 99]);
                    let at = if gl().array_buffer != 0 || d.to(12) == 0 { d.of(&[0usize, 4, 12, 1000, 60000]) as *const c_void } else { any.add(d.of(&[0, 12, 20, 3])) as _ };
                    let stride = d.of(&[0, 0, 24, 32, 36, 28, 4000]);
                    match d.to(4) {
                        0 => glVertexPointer(d.of(&[2, 3, 4]), kind, stride, at),
                        1 => glColorPointer(d.of(&[3, 4]), d.of(&[0x1401, 0x1406]), stride, at),
                        2 => glNormalPointer(d.of(&[0x1400, 0x1406]), stride, at),
                        _ => {
                            glClientActiveTexture(d.of(&[0x84C0, 0x84C1, 0x84C2, 0x84C9]));
                            glTexCoordPointer(2, kind, stride, at);
                        }
                    }
                }
                31..=33 => {
                    let cap = d.of(&[0x8074, 0x8074, 0x8074, 0x8076, 0x8075, 0x8078]);
                    if d.to(3) == 0 { glDisableClientState(cap) } else { glEnableClientState(cap) }
                }
                34..=39 => glDrawArrays(d.to(11), d.of(&[0, 0, 0, 4, 100, 100_000]) * (gl().array_buffer != 0 && gl().arrays.iter().all(|a| a.buffer != 0)) as i32, d.of(&[4, 4, 24, 100, 3, 1, 0, -4])),
                40..=41 => {
                    // Numbers in memory stay below 64 * 257, which client arrays have room for up to a stride of 36.
                    if gl().arrays.iter().all(|a| a.stride < 60) || gl().arrays.iter().all(|a| a.buffer != 0) {
                        let at = if gl().index_buffer != 0 { d.of(&[0usize, 6, 1001, usize::MAX]) as *const c_void } else { any as _ };
                        glDrawElements(d.to(10), d.of(&[6, 60, 3, 0]), d.of(&[0x1401, 0x1403, 0x1403, 77]), at);
                    }
                }
                42..=43 => {
                    if d.to(3) == 0 {
                        glNewList(d.of(&l), 0x1300 + d.to(2));
                    } else {
                        let x = glGenLists(d.of(&[1, 1, 3, 0, -1, i32::MAX]));
                        if x != 0 {
                            l.push(x);
                            glNewList(x, 0x1300);
                        }
                    }
                }
                44..=46 => glEndList(),
                47..=49 => {
                    // Lists that call themselves twice take for ever on every driver.
                    let x = d.of(&l);
                    if gl().compiling.as_ref().is_none_or(|b| b.id > x && b.ops.len() < 300) {
                        glCallList(x);
                    }
                }
                50 => glDeleteLists(d.of(&l), d.of(&[1, 2, 0, -1, i32::MAX - 5])),
                51 => {
                    let mut x = 0;
                    glGenFramebuffers(1, &mut x);
                    f.push(x);
                    glBindFramebuffer(0x8D40, x);
                    glFramebufferTexture2D(0x8D40, d.of(&[0x8CE0, 0x8CE0, 0x8D00, 0x9999]), 0xDE1, d.of(&t), 0);
                }
                52..=53 => glBindFramebuffer(0x8D40, d.of(&f)),
                54 => {
                    let mut x = 0;
                    glGenRenderbuffers(1, &mut x);
                    r.push(x);
                    glBindRenderbuffer(0x8D41, x);
                    glRenderbufferStorage(0x8D41, d.of(&[0x88F0, 0x81A6, 0x8058]), d.size().min(20000), d.size().min(20000));
                    glFramebufferRenderbuffer(0x8D40, d.of(&[0x8D00, 0x821A, 0x8CE0]), 0x8D41, x);
                }
                55 => {
                    let i = d.to(f.len() as u32) as usize;
                    glDeleteFramebuffers(1, &f[i]);
                    let j = d.to(r.len() as u32) as usize;
                    glDeleteRenderbuffers(1, &r[j]);
                }
                56 => {
                    let mut out = vec![0u8; 130 * 130 * 16];
                    let (w, h) = (d.size().min(128), d.size().min(128));
                    glBindBuffer(0x88EB, 0);
                    glReadPixels(d.size(), d.size(), w, h, d.of(&[0x1908, 0x80E1, 0x1907, 0x1902]), d.of(&[0x1401, 0x8367, 0x1406]), out.as_mut_ptr());
                }
                57 => {
                    glPixelStorei(d.of(&[0xCF5, 0xD05]), d.of(&[1, 2, 4, 8]));
                    glPixelStorei(0xCF2, d.of(&[0, 0, 0, 300]));
                }
                58 => {
                    let n = p.len();
                    if n < 12 {
                        p.push(program(d.to(4) == 0));
                    } else {
                        glDeleteProgram(p.swap_remove(2));
                    }
                }
                59 => glUseProgram(if d.to(2) == 0 { 0 } else { d.of(&p) }),
                60 => {
                    if !inside {
                        glBegin(d.to(11));
                        inside = true;
                    }
                }
                61..=63 => {
                    let cap = d.of(&[0xBC0, 0xBE2, 0xB71, 0xB44, 0xB60, 0xB50, 0x4000, 0x4001, 0xB57, 0xBA1, 0x803A, 0xC11, 0xB90, 0x8037, 0xBF2, 0xDE1, 0xDE1, 0xC60, 0xC61, 0xC63, 1]);
                    if d.to(2) == 0 { glEnable(cap) } else { glDisable(cap) }
                }
                64 => {
                    glBlendFunc(d.of(&[0, 1, 0x302, 0x304, 0x306, 0x8001]), d.of(&[0, 1, 0x303, 0x301]));
                    glColorMask(d.to(2) as u8, 1, d.to(2) as u8, d.to(2) as u8);
                    glDepthMask(d.to(2) as u8);
                    glAlphaFunc(0x200 + d.to(8), d.f());
                }
                65 => {
                    glStencilFunc(0x200 + d.to(8), d.size(), 255);
                    glStencilOp(0x1E00, d.of(&[0x1E01, 0x1E02, 0]), 0x1E01);
                    glStencilMask(d.of(&[0, 255]));
                    glPolygonMode(0x408, d.of(&[0x1B01, 0x1B02]));
                    glLineWidth(d.f());
                    glPolygonOffset(d.f(), d.f());
                }
                66 => {
                    glViewport(d.size(), d.size(), d.size(), d.size());
                    glScissor(d.size(), d.size(), d.size(), d.size());
                }
                67 => {
                    glClearColor(d.f(), d.f(), d.f(), d.f());
                    glClearStencil(d.size());
                    glClear(d.of(&[0x4000, 0x4100, 0x4500, 0x100, 0x400, 0]));
                }
                68 => {
                    glMatrixMode(d.of(&[0x1700, 0x1700, 0x1701, 0x1702, 3]));
                    glLoadIdentity();
                    glScalef(d.f(), d.f(), d.f());
                    glRotatef(d.f() * 90., 0., d.f(), 1.);
                }
                69 => if d.to(2) == 0 { glPushMatrix() } else { glPopMatrix() },
                70 => if d.to(2) == 0 { glPushAttrib(d.of(&[0xFFFFF, 0x4000, 0x40000, 1])) } else { glPopAttrib() },
                71 => if d.to(2) == 0 { glPushClientAttrib(!0) } else { glPopClientAttrib() },
                72 => {
                    glTexEnvi(0x2300, d.of(&[0x2200, 0x8571, 0x8580, 0x8590]), d.of(&[0x2100, 0x8570, 0x1E01, 0x8576, 0x300]));
                    glFogi(0xB65, d.of(&[0x2601, 0x800, 0x801]));
                    let i = glFenceSync(0x9117, 0);
                    glClientWaitSync(i, 1, if d.to(4) == 0 { u64::MAX } else { 0 });
                    glDeleteSync(i);
                }
                _ => {
                    if inside {
                        glEnd();
                        inside = false;
                    }
                    if d.to(3) == 0 { glFinish() } else { c.swap() }
                }
            }
        }
        glEnd();
        glEndList();
        glBindFramebuffer(0x8D40, 0);
        for (n, v) in [(0, &t), (1, &b)] {
            let f = if n == 0 { glDeleteTextures } else { glDeleteBuffers };
            f(v.len() as i32, v.as_ptr());
        }
    }
}

#[test]
#[ignore]
fn anything_goes() {
    unsafe {
        let c = Card::new(0);
        let (first, n) = std::env::var("GORE_VK_SEEDS").ok().and_then(|s| s.split_once('+').map(|(a, b)| (a.parse().unwrap(), b.parse().unwrap()))).unwrap_or((1u64, 20u64));
        let complaints = c.complaints;
        for seed in first..first + n {
            anything(&c, seed, 4000);
            c.swap();
            glFinish();
            println!("seed {seed}: holds {:?}", held());
            assert_eq!(COMPLAINTS.load(Relaxed), complaints, "seed {seed}");
            assert_eq!(crate::BROKE.load(Relaxed), c.broke, "seed {seed}");
            assert!(!dead(), "seed {seed}: {:?}", why());
        }
    }
}

/// What the engine holds: bytes on the card, blocks, free table entries, pieces of frame memory, pipelines.
fn held() -> [u64; 5] {
    let g = gl();
    [g.s.d.heaps.lock().unwrap().bytes, g.arena.blocks.len() as u64, g.slots.free.len() as u64, g.spare.iter().map(|f| f.chunks.len() as u64).sum(), g.s.pipes.count() as u64]
}

/// Everything is made and thrown away again, for 1200 frames. Nothing may be left.
#[test]
#[ignore]
fn made_and_thrown_away() {
    unsafe {
        let c = Card::new(0);
        glEnable(0xDE1);
        let data = vec![200u8; 256 * 256 * 4];
        let mut then = [0; 5];
        for frame in 0..1200u32 {
            let mut x = [0u32; 8];
            for (i, x) in x.iter_mut().enumerate() {
                *x = picture(16 << (i % 5), 32, 0x8058, Some(&data));
                full();
                // Settings that change all the time.
                glTexParameterf(0xDE1, 0x813B, frame as f32 * 0.01 + i as f32);
                full();
            }
            let mut b = [0u32; 4];
            glGenBuffers(4, b.as_mut_ptr());
            glEnableClientState(0x8074);
            for (i, &b) in b.iter().enumerate() {
                glBindBuffer(0x8892, b);
                glBufferData(0x8892, 1000 << (i * 3), null(), 0x88E4);
                glVertexPointer(3, 0x1406, 0, null());
                glDrawArrays(7, 0, 80);
            }
            glBindBuffer(0x8892, 0);
            let l = glGenLists(4);
            for i in 0..4 {
                glNewList(l + i, 0x1300);
                for _ in 0..50 * i {
                    full();
                }
                glEndList();
                glCallList(l + i);
            }
            let (mut f, mut r) = (0, 0);
            glGenFramebuffers(1, &mut f);
            glBindFramebuffer(0x8D40, f);
            glFramebufferTexture2D(0x8D40, 0x8CE0, 0xDE1, x[1], 0);
            glGenRenderbuffers(1, &mut r);
            glBindRenderbuffer(0x8D41, r);
            glRenderbufferStorage(0x8D41, 0x88F0, 64, 64);
            glFramebufferRenderbuffer(0x8D40, 0x821A, 0x8D41, r);
            full();
            glBindFramebuffer(0x8D40, 0);
            full();
            glDeleteFramebuffers(1, &f);
            glDeleteRenderbuffers(1, &r);
            if frame % 8 == 0 {
                let p = program(false);
                glUseProgram(p);
                full();
                glUseProgram(0);
                glDeleteProgram(p);
            }
            if frame == 500 {
                // One busy moment.
                let big = vec![9u8; 4096 * 1024 * 4];
                for _ in 0..12 {
                    let t = picture(4096, 1024, 0x8058, Some(&big));
                    full();
                    glDeleteTextures(1, &t);
                }
            }
            glDeleteTextures(8, x.as_ptr());
            glDeleteBuffers(4, b.as_ptr());
            glDeleteLists(l, 4);
            c.swap();
            if frame == 400 {
                then = held();
            }
        }
        let now = held();
        println!("held after 400 frames {then:?}, after 1200 {now:?}, {} waiting to be freed, {} samplers", gl().old.len(), gl().samplers.len());
        assert!(now[0] <= then[0] + (32 << 20) && now[1] <= then[1] + 1 && now[2] + 40 >= then[2] && now[3] <= then[3] + 2 && now[4] <= then[4] + 2);
    }
}

#[test]
#[ignore]
fn huge_draws() {
    unsafe {
        let c = Card::new(0);
        target(0x8058);
        glClearColor(0., 0., 0., 1.);
        // A million corners from the game's memory, twice as many from a buffer, the last square red.
        let n = 1 << 20;
        let mut v = vec![[2f32, 2., 0.]; n];
        v[n - 4..].copy_from_slice(&[[-1., -1., 0.], [1., -1., 0.], [1., 1., 0.], [-1., 1., 0.]]);
        glColor4f(1., 0., 0., 1.);
        glEnableClientState(0x8074);
        glVertexPointer(3, 0x1406, 0, v.as_ptr() as _);
        for round in 0..4 {
            glClear(0x4000);
            glDrawArrays(7, 0, n as i32);
            assert_eq!(pixel(9, 9), RED, "round {round}");
        }
        let mut b = 0;
        glGenBuffers(1, &mut b);
        glBindBuffer(0x8892, b);
        glBufferData(0x8892, (n * 24) as isize, null(), 0x88E4);
        glBufferSubData(0x8892, (n * 12) as isize, (n * 12) as isize, v.as_ptr() as _);
        glVertexPointer(3, 0x1406, 0, null());
        glClear(0x4000);
        glDrawArrays(7, 0, 2 * n as i32);
        assert_eq!(pixel(9, 9), RED);
        // Longer than the buffer: OpenGL does not say what comes, only the game must live.
        glDrawArrays(7, 0, 2 * n as i32 + 400);
        glDrawArrays(7, i32::MAX - 100, 400);
        glDrawArrays(4, -5, 30);
        glBindBuffer(0x8892, 0);
        // Many small ones: more records than one table holds.
        glBegin(7);
        for _ in 0..300_000 {
            glVertex3f(3., 3., 0.);
        }
        glEnd();
        for i in 0..50_000 {
            glLoadIdentity();
            glTranslatef(i as f32 * 1e-5, 0., 0.);
            glColor4f(0., (i & 255) as f32 / 255., 1., 1.);
            full();
        }
        near(pixel(60, 60), [0, (49_999 & 255) as u8, 255, 255]);
        c.swap();
    }
}

/// Armour glint: vertices in one part of a buffer, their texture coordinates in another with its own stride.
#[test]
#[ignore]
fn two_blocks_of_arrays() {
    unsafe {
        let c = Card::new(0);
        target(0x8058);
        let t = picture(2, 1, 0x8058, Some(&[255, 0, 0, 255, 0, 255, 0, 255]));
        glBindTexture(0xDE1, t);
        glEnable(0xDE1);
        // Six squares of 32 bytes a vertex: the first two outside, then left and right half, twice. Behind an odd start.
        let head = 20usize;
        let mut v = vec![0f32; head / 4];
        let half = |x: f32| [[x, -1.], [x + 1., -1.], [x + 1., 1.], [x, 1.]];
        for x in [5., 5., -1., 0., -1., 0.] {
            for [x, y] in half(x) {
                v.extend([x, y, 0., 9., 9., 9., 9., 9.]);
            }
        }
        let more = v.len() * 4;
        for s in 0..6 {
            for _ in 0..4 {
                let u = if s % 2 == 0 { 0.25 } else { 0.75 };
                v.extend([u, 0.5, 1. - u, 0.5]); // the second pair picks the other colour
            }
        }
        let mut b = 0;
        glGenBuffers(1, &mut b);
        glBindBuffer(0x8892, b);
        glBufferData(0x8892, (v.len() * 4) as isize, v.as_ptr() as _, 0x88E0);
        glEnableClientState(0x8074);
        glEnableClientState(0x8078);
        glVertexPointer(3, 0x1406, 32, head as _);
        for (pass, left, right) in [(0, RED, [0, 255, 0, 255]), (1, [0, 255, 0, 255], RED)] {
            clear([0., 0., 1., 1.], 0x4000);
            glTexCoordPointer(2, 0x1406, 16, (more + pass * 8) as _);
            glMultiDrawArrays(7, [0, 8, 20].as_ptr(), [4, 4, 4].as_ptr(), 3);
            assert!(gl().sent.vertices == !0, "read in place");
            assert_eq!((pixel(9, 9), pixel(50, 9)), (left, right), "pass {pass}");
            // Something from another place in between, then the blocks again.
            glDisableClientState(0x8078);
            glTexCoord2f(if pass == 0 { 0.25 } else { 0.75 }, 0.5);
            glBindBuffer(0x8892, 0);
            full();
            glBindBuffer(0x8892, b);
            glEnableClientState(0x8078);
            glDrawArrays(7, 12, 4);
            assert_eq!(pixel(50, 9), right);
        }
        // Past the end of the second block: not in place, and nothing breaks.
        glTexCoordPointer(2, 0x1406, 16, (more + 200) as _);
        glDrawArrays(7, 0, 24);
        c.swap();
    }
}

/// Body parts turned by the card look like the same parts turned here and sent as corners; the glow lands exactly on them.
#[test]
#[ignore]
fn body_parts() {
    unsafe {
        let c = Card::new(0);
        target(0x8058);
        let dots: Vec<u8> = (0..64).flat_map(|i| [i * 3 + 40, 255 - i * 2, (i % 8) * 30, 255]).collect();
        let t = picture(8, 8, 0x8058, Some(&dots));
        // A box: position, picture, direction.
        let mut quads: Vec<[([f32; 3], [f32; 2], [f32; 3]); 4]> = vec![];
        for axis in 0..3 {
            for side in [-1f32, 1.] {
                quads.push(std::array::from_fn(|i| {
                    let (a, b) = ([-1f32, 1., 1., -1.][i], [-1f32, -1., 1., 1.][i]);
                    let (mut p, mut n) = ([0f32; 3], [0f32; 3]);
                    (p[axis], p[(axis + 1) % 3], p[(axis + 2) % 3], n[axis]) = (side, a, b * 1.5, side);
                    (p, [a * 0.4 + 0.5, b * 0.4 + 0.5], n)
                }));
            }
        }
        let mut b: Vec<u8> = vec![];
        for (p, u, n) in quads.iter().flatten() {
            p.iter().chain(u).for_each(|x| b.extend(x.to_ne_bytes()));
            b.extend(n.map(|x| (x * 127.) as i8 as u8));
            b.push(0);
        }
        let corners = b.clone();
        // More than the first buffer holds, so that it has to grow in the middle.
        let first = gl().mesh(&b);
        for i in 1..600 {
            assert_eq!(gl().mesh(&b), first + i);
        }
        let mesh = (first as u32 + 599) as u32;
        assert_eq!(gl().mesh(&b[..90]), -1);
        let turn = |a: f32, b: f32, s: f32, at: [f32; 3]| {
            let m = crate::math::mul(&crate::math::rotation(a, 0.3, 1., 0.2), &crate::math::rotation(b, 1., 0., 0.4));
            [[m[0] * s, m[4] * s, m[8] * s, at[0]], [m[1] * s, m[5] * s, m[9] * s, at[1]], [m[2] * s, m[6] * s, m[10] * s, at[2]]]
        };
        let places = [(turn(30., 50., 0.25, [-0.4, 0.3, 0.1]), 0xff80c0ffu32, 0x0030_0070u32), (turn(100., -20., 0.3, [0.35, -0.3, -0.2]), 0xffffffff, 0x00f0_00a0)];
        let mut data = vec![];
        for (rows, colour, light) in &places {
            rows.iter().flatten().for_each(|x| data.extend(x.to_ne_bytes()));
            data.extend(colour.to_ne_bytes());
            data.extend(light.to_ne_bytes());
            data.extend(1234.5f32.to_ne_bytes());
            data.extend([0; 4]);
        }
        let lightmap = picture(2, 2, 0x8058, Some(&[255, 200, 100, 255, 90, 255, 255, 255, 200, 90, 255, 255, 255, 255, 255, 255]));
        glActiveTexture(0x84C1);
        glBindTexture(0xDE1, lightmap);
        glEnable(0xDE1);
        glMatrixMode(0x1702);
        glScalef(1. / 256., 1. / 256., 1.);
        glMatrixMode(0x1700);
        glActiveTexture(0x84C0);
        glEnable(0xDE1);
        glEnable(0xB71);
        glEnable(0xB50);
        glEnable(0x4000);
        glLightfv(0x4000, 0x1203, [0.3f32, 0.8, 0.5, 0.].as_ptr());
        glLightfv(0x4000, 0x1201, [0.6f32, 0.6, 0.6, 1.].as_ptr());
        glEnable(0xB57);
        glColorMaterial(0x408, 0x1602);
        glEnable(0x803A);
        glDepthFunc(0x203);
        let normal = |r: &[[f32; 4]; 3], n: &[f32; 3]| {
            let v: [f32; 3] = std::array::from_fn(|i| r[i][0] * n[0] + r[i][1] * n[1] + r[i][2] * n[2]);
            let l = (v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).sqrt();
            v.map(|x| x / l)
        };
        let whole = || {
            let mut v = vec![0u8; 64 * 64 * 4];
            glReadPixels(0, 0, 64, 64, 0x1908, 0x1401, v.as_mut_ptr() as _);
            v
        };
        let mut seen = vec![];
        for native in [false, true] {
            glBindTexture(0xDE1, t);
            glClearDepth(1.);
            clear([0.1, 0.1, 0.1, 1.], 0x4100);
            let old_way = |glow: Option<usize>| {
                for (r, colour, light) in &places {
                    glMultiTexCoord2f(0x84C1, (light & 0xffff) as f32, (light >> 16) as f32);
                    glBegin(7);
                    if glow.is_none() {
                        let x = colour.to_le_bytes();
                        glColor4f(x[0] as f32 / 255., x[1] as f32 / 255., x[2] as f32 / 255., 1.);
                    }
                    for (p, u, n) in quads.iter().flatten() {
                        let n = normal(r, n);
                        glNormal3f(n[0], n[1], n[2]);
                        match glow {
                            None => glTexCoord2f(u[0], u[1]),
                            Some(pass) => {
                                let a = (30f64 - pass as f64 * 60.).to_radians();
                                let (x, y) = (u[0] as f64, u[1] as f64 + 1234.5 * (0.001 + pass as f64 * 0.003) * 20.);
                                glTexCoord2f(((a.cos() * x - a.sin() * y) / 3.) as f32, ((a.sin() * x + a.cos() * y) / 3.) as f32)
                            }
                        }
                        let q: [f32; 3] = std::array::from_fn(|i| r[i][0] * p[0] + r[i][1] * p[1] + r[i][2] * p[2] + r[i][3]);
                        glVertex3f(q[0], q[1], q[2]);
                    }
                    glEnd();
                }
            };
            if native {
                gl().parts(&data);
                gl().draw_parts(&[[0, mesh], [1, mesh]], 1, 0, 0);
            } else {
                old_way(None);
            }
            seen.push(whole());
            glDepthFunc(0x202);
            glDepthMask(0);
            glDisable(0xB50);
            glEnable(0xBE2);
            glBlendFunc(1, 1);
            glColor4f(0.5, 0.4, 0.6, 1.);
            for pass in 0..2 {
                if native {
                    gl().parts(&data); // reading the picture ended the frame
                    gl().draw_parts(&[[0, mesh], [1, mesh]], 2 + pass as u8, 0, 0);
                } else {
                    old_way(Some(pass));
                }
            }
            glDisable(0xBE2);
            glEnable(0xB50);
            glDepthMask(1);
            glDepthFunc(0x203);
            seen.push(whole());
        }
        // One part again, with the colour, light and place the game has set (mode 4) against its own.
        let far = |a: &[u8], b: &[u8]| a.chunks(4).zip(b.chunks(4)).filter(|(a, b)| a.iter().zip(*b).any(|(a, b)| a.abs_diff(*b) > 3)).count();
        let one = |mode: u8, tint: u32| {
            clear([0.1, 0.1, 0.1, 1.], 0x4100);
            let mut d = data[..64].to_vec();
            if mode == 4 {
                d[48..64].fill(0);
                glMultiTexCoord2f(0x84C1, 0x70 as f32, 0x30 as f32);
            }
            if mode == 6 {
                d[48..52].fill(0);
                glMultiTexCoord2f(0x84C1, 0., 0.);
            }
            if mode != 1 {
                glColor4ub(0xff, 0xc0, 0x80, 0xff);
            }
            d[60..64].copy_from_slice(&tint.to_le_bytes());
            glMatrixMode(0x1700);
            glPushMatrix();
            glTranslatef(0.2, -0.1, 0.05);
            gl().parts(&d);
            gl().draw_parts(&[[0, mesh]], mode, 0, 0);
            glPopMatrix();
            whole()
        };
        let (a, b) = (one(1, 0), one(4, 0));
        assert!(a == one(6, 0), "colour from the game's state, light of the part");
        assert!(a == one(4, 0x4c0000ff) && a == one(6, 0x4c0000ff), "only mode 1 is tinted");
        let (half, full) = (one(1, 0x800000ff), one(1, 0xff0000ff));
        // The game leaves the combiner on after a hurt mob, set to do the same as without.
        for t in [0x84C0, 0x84C1] {
            glActiveTexture(t);
            glTexEnvi(0x2300, 0x2200, 0x8570);
            glTexEnvi(0x2300, 0x8571, 0x2100);
            glTexEnvi(0x2300, 0x8580, 0x1702);
            glTexEnvi(0x2300, 0x8581, 0x8578);
            glTexEnvi(0x2300, 0x8572, 0x2100);
            glTexEnvi(0x2300, 0x8588, 0x1702);
            glTexEnvi(0x2300, 0x8589, 0x8578);
        }
        let combined = [one(1, 0), one(1, 0x800000ff)];
        for t in [0x84C1, 0x84C0] {
            glActiveTexture(t);
            glTexEnvi(0x2300, 0x2200, 0x2100);
        }
        assert!(combined[0] == a, "the combiner that changes nothing");
        assert!(combined[1] == half, "a hurt part while the combiner is on");
        assert!(far(&a, &full) > 300, "a hurt part is red");
        for ((a, h), f) in a.iter().zip(&half).zip(&full) {
            assert!((*h as f32 - (*a as f32 * 127. + *f as f32 * 128.) / 255.).abs() < 2.5, "{a} {h} {f}");
        }
        if let Some(d) = std::env::var_os("GORE_VK_DUMP") {
            [&a, &b].iter().enumerate().for_each(|(i, s)| std::fs::write(std::path::Path::new(&d).join(format!("one{i}.rgba")), s).unwrap());
        }
        assert!(a == b, "colour and light from the game's state");
        // All parts one by one, white and fully lit, with a change of state in between, against the list.
        let several = |single: bool| {
            clear([0.1, 0.1, 0.1, 1.], 0x4100);
            glColor4f(1., 1., 1., 1.);
            glMultiTexCoord2f(0x84C1, 240., 240.);
            let n = data.len() / 64;
            let mut list = vec![];
            for (i, d) in data.chunks_exact(64).enumerate() {
                if i == n / 2 {
                    if !single {
                        gl().parts(&data);
                        gl().draw_parts(&list, 4, 0, 0);
                        list.clear();
                    }
                    glColor4f(0.5, 1., 0.5, 1.);
                }
                if single {
                    let rows = core::array::from_fn(|k| f32::from_ne_bytes(d[k * 4..k * 4 + 4].try_into().unwrap()));
                    assert!(gl().part(mesh, rows));
                } else {
                    list.push([i as u32, mesh]);
                }
            }
            if !single {
                gl().parts(&data);
                gl().draw_parts(&list, 4, 0, 0);
            }
            whole()
        };
        assert!(several(false) == several(true), "parts one by one");
        assert!(!gl().part(12345, [0.; 12]), "a part that does not exist");
        let list = glGenLists(1);
        glNewList(list, 0x1300);
        assert!(!gl().part(mesh, [0.; 12]), "not inside a display list");
        glEndList();
        assert!(seen[0].chunks(4).filter(|x| x[..3] != seen[0][..3]).count() > 500, "something is drawn");
        assert!(far(&seen[0], &seen[1]) > 500, "and it glows");
        // The edges and the picture's dots may move by a hair.
        let (plain, glow) = (far(&seen[0], &seen[2]), far(&seen[1], &seen[3]));
        if let Some(d) = std::env::var_os("GORE_VK_DUMP") {
            seen.iter().enumerate().for_each(|(i, s)| std::fs::write(std::path::Path::new(&d).join(format!("parts{i}.rgba")), s).unwrap());
        }
        assert!(plain < 25 && glow < 60, "{plain} and {glow} of 4096 pixels are different");
        println!("different pixels: {plain} plain, {glow} with glow");
        // Faces cut to what the picture shows, and solid boxes on their own, against the same picture that came in two pieces,
        // of which the engine knows nothing.
        let mut turned: Vec<u8> = vec![];
        for (i, q) in corners.chunks_exact(96).enumerate() {
            let order = if i % 2 == 0 { [3, 2, 1, 0] } else { [0, 1, 2, 3] };
            for c in order {
                // The box above is no closed one: every pair of its sides has its own size.
                (0..3).for_each(|k| turned.extend(f32::from_ne_bytes(q[c * 24 + k * 4..][..4].try_into().unwrap()).signum().to_ne_bytes()));
                turned.extend(&q[c * 24 + 12..][..12]);
            }
        }
        let boxed = gl().mesh(&turned) as u32;
        for (kind, towards) in [(2, 1.), (0, 1.), (1, 1.), (2, -1.), (0, -1.)] {
            // Both ways round: OpenGL's usual cameras look along -z.
            glMatrixMode(0x1701);
            glPushMatrix();
            glScalef(1., 1., towards);
            glMatrixMode(0x1700);
            let mut dots = dots.clone();
            for i in 0..64 {
                let hole = match kind {
                    0 => i / 8 < 4 || i % 8 == 6,
                    1 => true,
                    _ => false,
                };
                if hole {
                    dots[i * 4 + 3] = 0;
                }
            }
            let known = picture(8, 8, 0x8058, Some(&dots));
            let unknown = picture(8, 8, 0x8058, None);
            glTexSubImage2D(0xDE1, 0, 0, 0, 8, 4, 0x1908, 0x1401, dots.as_ptr() as _);
            glTexSubImage2D(0xDE1, 0, 0, 4, 8, 4, 0x1908, 0x1401, dots[128..].as_ptr() as _);
            glEnable(0xBC0);
            glAlphaFunc(0x204, 0.1);
            let list = [[0, boxed], [1, boxed]];
            let draw = |texture: u32, cut: bool| {
                clear([0.1, 0.1, 0.1, 1.], 0x4100);
                glBindTexture(0xDE1, texture);
                gl().parts(&data);
                if cut {
                    gl().draw_parts(&list, 1, 1, 0xffffff);
                    gl().draw_parts(&list, 1, 2, 0xffffff);
                } else {
                    gl().draw_parts(&list, 1, 0, 0);
                }
                glDepthFunc(0x202);
                glDepthMask(0);
                glDisable(0xB50);
                glEnable(0xBE2);
                glBlendFunc(1, 1);
                glColor4f(0.5, 0.4, 0.6, 1.);
                glBindTexture(0xDE1, t);
                gl().draw_parts(&list, 2, 0, if cut { texture } else { 0 });
                glDisable(0xBE2);
                glEnable(0xB50);
                glDepthMask(1);
                glDepthFunc(0x203);
                whole()
            };
            let (old, new) = (draw(unknown, false), draw(known, true));
            let count = |x: &[u8]| x.chunks(4).filter(|p| p[..3] != x[..3]).count();
            let drawn = count(&old);
            println!("kind {kind}: {drawn} and {} pixels, first {:?}, {} apart", count(&new), &old[..4], far(&old, &new));
            assert!(if kind == 1 { drawn == 0 } else { drawn > 200 }, "{drawn} pixels of kind {kind}");
            assert!(far(&old, &new) < 12, "kind {kind}: {} of {drawn} pixels are different", far(&old, &new));
            let h = gl().textures[&known].holes.as_ref().expect("the picture is known");
            assert!(h.solid.get(boxed as usize) == Some(&if kind == 2 { 1 } else if kind == 1 { 0 } else { 2 }) || kind == 1, "solid or not");
            assert!(kind != 0 || h.left[1][boxed as usize] != boxed, "something was cut");
            assert!(gl().textures[&unknown].holes.is_none());
            // Written to in part: nothing is known any more.
            glBindTexture(0xDE1, known);
            glTexSubImage2D(0xDE1, 0, 1, 1, 2, 2, 0x1908, 0x1401, dots.as_ptr() as _);
            assert!(gl().textures[&known].holes.is_none());
            glMatrixMode(0x1701);
            glPopMatrix();
            glMatrixMode(0x1700);
        }
        glDisable(0xBC0);
        glBindTexture(0xDE1, t);
        // Nonsense is refused, the rest goes on.
        gl().draw_parts(&[[2, mesh]], 1, 0, 0);
        gl().draw_parts(&[[0, 99999]], 1, 0, 0);
        gl().draw_parts(&[[0, mesh]], 7, 0, 0);
        gl().parts(&[]);
        gl().draw_parts(&[[0, mesh]], 1, 0, 0);
        c.swap();
        gl().draw_parts(&[[0, mesh]], 1, 0, 0); // the parts of the frame before are gone
        while gl().mesh(&b) >= 0 {} // until it is full
        c.swap();
    }
}

/// Endless pushing, lists that call themselves, everything deleted while it is bound.
#[test]
#[ignore]
fn careless_calls() {
    unsafe {
        let c = Card::new(0);
        for _ in 0..100_000 {
            glPushMatrix();
            glPushAttrib(!0);
            glPushClientAttrib(!0);
        }
        assert!(gl().mv.under.len() <= 1024 && gl().attrib.len() <= 256 && gl().client_attrib.len() <= 256);
        // Those that belong together still find each other.
        glTranslatef(0.5, 0., 0.);
        glPushMatrix();
        glTranslatef(9., 0., 0.);
        glPopMatrix();
        assert_eq!(gl().mv.top[12], 0.5);
        glLoadIdentity();
        let l = glGenLists(2);
        glNewList(l, 0x1300);
        full();
        glCallList(l + 1);
        glEndList();
        glNewList(l + 1, 0x1301);
        glCallList(l);
        glEndList();
        glCallList(l);
        glNewList(l, 0x1300);
        glNewList(l + 1, 0x1300); // refused
        glColor4f(0., 1., 0., 1.);
        full();
        glEndList();
        glEndList();
        assert_eq!(gl().st.color, [1.; 4], "making a list leaves the colour alone");
        glEnable(0xDE1);
        let t = plain(RED);
        full();
        glDeleteTextures(1, &t);
        full();
        glTexSubImage2D(0xDE1, 0, 0, 0, 1, 1, 0x1908, 0x1401, RED.as_ptr());
        let mut b = 0;
        glGenBuffers(1, &mut b);
        glBindBuffer(0x8892, b);
        glBufferData(0x8892, 480, null(), 0x88E4);
        glVertexPointer(3, 0x1406, 0, null());
        glEnableClientState(0x8074);
        glDrawArrays(7, 0, 40);
        glDeleteBuffers(1, &b);
        glDrawArrays(7, 0, 40);
        glDrawElements(7, 40, 0x1403, null());
        glVertexPointer(3, 0x1406, 0, null());
        glDrawArrays(7, 0, 40);
        glEnd();
        glEndList();
        glPopAttrib();
        glVertex3f(0., 0., 0.);
        glGetError();
        glBegin(7);
        c.swap();
        glEnd();
    }
}

/// Reading the window after it was shown gives that picture again (the game's own screenshots).
#[test]
#[ignore]
fn shown_picture_again() {
    unsafe {
        let c = Card::new(0);
        glViewport(0, 0, 64, 64);
        let t = plain(GREEN);
        for i in 0..6 {
            glEnable(0xDE1);
            let mine = plain(RED);
            clear([0., 0., 1., 1.], 0x4100);
            square(-1., -1., 0., 1., 0.);
            glBindTexture(0xDE1, t);
            square(0., -1., 1., 1., 0.);
            glDeleteTextures(1, &mine);
            c.swap();
            if i % 2 == 0 {
                assert_eq!([pixel(5, 5), pixel(50, 5)], [RED, GREEN]);
                assert_eq!([pixel(5, 5), pixel(50, 5)], [RED, GREEN]);
            }
        }
    }
}

#[link(name = "kernel32")]
unsafe extern "system" {
    fn AddVectoredExceptionHandler(first: u32, f: unsafe extern "system" fn(*const *const u32) -> i32) -> usize;
}
/// Says where memory was touched that is not ours.
unsafe extern "system" fn touched(e: *const *const u32) -> i32 {
    if unsafe { **e } == 0xC000_0005 {
        println!("ACCESS VIOLATION\n{}", std::backtrace::Backtrace::force_capture());
    }
    0
}

#[link(name = "user32")]
unsafe extern "system" {
    fn CreateWindowExA(ex: u32, class: *const c_char, name: *const c_char, style: u32, x: i32, y: i32, w: i32, h: i32, parent: usize, menu: usize, module: usize, more: usize) -> usize;
    fn SetWindowPos(w: usize, after: usize, x: i32, y: i32, cx: i32, cy: i32, flags: u32) -> i32;
    fn DestroyWindow(w: usize) -> i32;
}
/// Never shown: it has a size and pictures all the same.
unsafe fn hidden() -> usize {
    let w = unsafe { CreateWindowExA(0, c"STATIC".as_ptr(), c"gore test".as_ptr(), 0x8000_0000, 0, 0, 320, 200, 0, 0, 0, 0) };
    assert!(w != 0);
    w
}

/// Made larger, smaller, to nothing (what minimising does), with and without waiting for the screen.
#[test]
#[ignore]
fn window_sizes() {
    unsafe {
        let w = hidden();
        let c = Card::new(w);
        let mut d = Dice(77);
        for i in 0..240 {
            if i % 3 == 0 {
                let (x, y) = d.of(&[(320, 200), (1, 1), (0, 0), (1920, 1080), (500, 3), (64, 700), (0, 50)]);
                SetWindowPos(w, 0, 0, 0, x, y, 0x16);
                gl().s.resize.store(true, Relaxed); // the driver says so too, but not always
            }
            gl().vsync = i / 40 % 2 == 1;
            glViewport(0, 0, 320, 200);
            clear([0., 0., 1., 1.], 0x4100);
            full();
            if i % 7 == 0 {
                glFinish(); // the same picture goes on
                SetWindowPos(w, 0, 0, 0, 200 + i, 100, 0x16);
                gl().s.resize.store(true, Relaxed);
                full();
            }
            if i % 11 == 0 {
                pixel(3, 3);
            }
            if i % 13 != 0 {
                full();
            }
            c.swap();
            if i % 17 == 0 {
                pixel(3, 3);
                c.swap(); // nothing drawn
            }
        }
        glFinish();
        drop(c);
        DestroyWindow(w);
    }
}

/// The window goes away while the engine still draws.
#[test]
#[ignore]
fn window_gone() {
    unsafe {
        let w = hidden();
        let c = Card::new(w);
        for i in 0..60 {
            clear([1., 0., 0., 1.], 0x4100);
            full();
            c.swap();
            if i == 20 {
                DestroyWindow(w);
            }
        }
    }
}

/// The card is lost: every call still returns, and quickly. For a process of its own: GORE_VK_TEST_DEATH=1.
#[test]
#[ignore]
fn life_after_death() {
    if !dying() {
        return;
    }
    unsafe {
        let c = Card::new(0);
        anything(&c, 5, 1000);
        fail("this is a test");
        let t = std::time::Instant::now();
        anything(&c, 6, 4000);
        glBindFramebuffer(0x8D40, 0);
        pixel(1, 1);
        glFinish();
        println!("{:?} for 4000 calls after the end", t.elapsed());
        assert!(t.elapsed().as_secs() < 20);
    }
}

/// Not a check: prints what a call costs, through its address as Java does it.
#[test]
#[ignore]
fn speed_of_calls() {
    unsafe {
        let c = Card::new(0);
        let at = |n: &str| crate::api::proc(n);
        let vertex: unsafe extern "system" fn(f32, f32, f32) = core::mem::transmute(at("glVertex3f"));
        let color: unsafe extern "system" fn(f32, f32, f32, f32) = core::mem::transmute(at("glColor4f"));
        let uv: unsafe extern "system" fn(f32, f32) = core::mem::transmute(at("glTexCoord2f"));
        let push: unsafe extern "system" fn() = core::mem::transmute(at("glPushMatrix"));
        let pop: unsafe extern "system" fn() = core::mem::transmute(at("glPopMatrix"));
        let mut best = [f64::MAX; 3];
        for _ in 0..60 {
            let t = std::time::Instant::now();
            glBegin(7);
            for i in 0..100_000 {
                uv(i as f32, 0.);
                color(1., 1., 1., 1.);
                vertex(i as f32, 0., 5.);
            }
            best[0] = best[0].min(t.elapsed().as_nanos() as f64 / 300_000.);
            glEnd();
            let t = std::time::Instant::now();
            for _ in 0..100_000 {
                push();
                pop();
            }
            best[1] = best[1].min(t.elapsed().as_nanos() as f64 / 200_000.);
            let t = std::time::Instant::now();
            for i in 0..2000 {
                push();
                glTranslatef(i as f32, 0., 9.);
                full();
                pop();
            }
            best[2] = best[2].min(t.elapsed().as_nanos() as f64 / 2000.);
            c.swap();
        }
        println!("held: corner calls {:.2} ns, push/pop {:.2} ns, a small draw {:.0} ns", best[0], best[1], best[2]);
    }
}

/// Worlds are entered and left; the terrain's buffers grow while frames still draw from the old ones.
#[test]
#[ignore]
fn terrain_comes_and_goes() {
    use crate::terrain::*;
    unsafe {
        let c = Card::new(0);
        let n = core::ptr::null_mut();
        let mut bytes = 0;
        for world in 0..30u32 {
            target(0x8058);
            clear([0., 0., 0., 1.], 0x4100);
            let atlas = plain(GREEN);
            glActiveTexture(0x84C1);
            plain(WHITE);
            glActiveTexture(0x84C0);
            glBindTexture(0xDE1, atlas);
            let t = Java_org_taumc_velox_vulkan_VkTerrain_create(n, n, 64 << 10, 8 << 10, 4, 256);
            assert!(t != 0);
            // One square in front of everything: place, colour, texture place, light and section, normal.
            let mut v = vec![];
            for (x, y) in [(-1f32, -1f32), (1., -1.), (1., 1.), (-1., 1.)] {
                [x, y, 0.].iter().for_each(|f| v.extend_from_slice(&f.to_le_bytes()));
                v.extend_from_slice(&[255; 4]);
                [0.5f32, 0.5].iter().for_each(|f| v.extend_from_slice(&f.to_le_bytes()));
                v.extend_from_slice(&[0; 8]);
            }
            Java_org_taumc_velox_vulkan_VkTerrain_upload(n, n, t, 0, 0, v.as_ptr() as i64, v.len() as i64);
            Java_org_taumc_velox_vulkan_VkTerrain_region(n, n, t, 0, [0u8; 1040].as_ptr() as i64);
            let command = [6u32, 1, 0, 0, 0];
            let mut size = 64i64 << 10;
            for i in 0..12 {
                if i % 3 != 2 {
                    Java_org_taumc_velox_vulkan_VkTerrain_commands(n, n, t, 0, command.as_ptr() as i64, 1);
                }
                Java_org_taumc_velox_vulkan_VkTerrain_draw(n, n, t, 0, 0, 0, 0, 0, 0., 0., 0., 0., 0., 0., 0, 0);
                if i % 4 == 0 {
                    size *= 2;
                    Java_org_taumc_velox_vulkan_VkTerrain_grow(n, n, t, 0, size);
                    Java_org_taumc_velox_vulkan_VkTerrain_grow(n, n, t, 0, 1 << 10); // refused
                }
                Java_org_taumc_velox_vulkan_VkTerrain_region(n, n, t, 0, [0u8; 1040].as_ptr() as i64);
                Java_org_taumc_velox_vulkan_VkTerrain_region(n, n, t, 0, [0u8; 1040].as_ptr() as i64);
                Java_org_taumc_velox_vulkan_VkTerrain_upload(n, n, t, 0, size - 16, v.as_ptr() as i64, 128); // outside
                Java_org_taumc_velox_vulkan_VkTerrain_draw(n, n, t, 0, 0, 0, 0, 0, 0., 0., 0., 0., 0., 0., 0, 0);
                assert!(i != 7 || pixel(30, 30)[1] > 0, "the terrain is there");
                c.swap();
            }
            Java_org_taumc_velox_vulkan_VkTerrain_destroy(n, n, t);
            glFinish();
            glFinish();
            if world == 3 {
                bytes = held()[0];
            }
        }
        // Three textures and a depth buffer per round stay, on purpose.
        println!("held after 4 worlds {bytes}, after 30 {}", held()[0]);
        assert!(held()[0] < bytes + (8 << 20));
    }
}

/// Letters handed over as whole lines against the same letters one corner at a time.
#[test]
#[ignore = "needs a card"]
fn text_lines() {
    unsafe {
        let c = Card::new(0);
        target(0x8058);
        let dots: Vec<u8> = (0..64).flat_map(|i| [255, 255 - i * 3, 200, if i % 3 == 0 { 0 } else { 255 }]).collect();
        let t = picture(8, 8, 0x8058, Some(&dots));
        glEnable(0xDE1);
        glEnable(0xBC0);
        glAlphaFunc(0x204, 0.1);
        glEnable(0xBE2);
        glBlendFunc(0x302, 0x303);
        // Left, top, width, picture (or none), colour.
        let quads: Vec<(f32, f32, f32, Option<f32>, [u8; 4])> = (0..12)
            .map(|i| (-0.9 + i as f32 * 0.14, -0.3 + (i % 5) as f32 * 0.11, 0.17, (i % 4 != 3).then_some((i % 7) as f32 / 8.), [255 - i as u8 * 11, 40 + i as u8 * 17, 90, if i % 2 == 0 { 255 } else { 120 }]))
            .collect();
        let corners = |q: &(f32, f32, f32, Option<f32>, [u8; 4])| {
            let u = q.3.unwrap_or(-1.);
            let w = if q.3.is_some() { 0.25 } else { 0. };
            [[q.0, q.1, u, 0.], [q.0, q.1 + 0.3, u, 1.], [q.0 + q.2, q.1 + 0.3, u + w, 1.], [q.0 + q.2, q.1, u + w, 0.]]
        };
        let mut data = vec![];
        for q in &quads {
            for v in corners(q) {
                [v[0], v[1], 0., v[2], v[3]].iter().for_each(|x: &f32| data.extend(x.to_ne_bytes()));
                data.extend(q.4);
            }
        }
        let whole = || {
            let mut v = vec![0u8; 64 * 64 * 4];
            glReadPixels(0, 0, 64, 64, 0x1908, 0x1401, v.as_mut_ptr() as _);
            v
        };
        let place = [[1f32, 0., 0., 0.05, 0., 1., 0., -0.1, 0., 0., 1., 0.], [0.9, 0.1, 0., 0.1, -0.1, 0.8, 0., 0.3, 0., 0., 1., 0.2]];
        let draw = |whole_lines: bool| {
            clear([0.2, 0.3, 0.4, 1.], 0x4100);
            for (n, m) in place.iter().enumerate() {
                if whole_lines {
                    if n == 0 {
                        // In two steps: the second joins the first.
                        assert!(gl().text(&data[..5 * 96], *m) && gl().text(&data[5 * 96..], *m));
                    } else {
                        assert!(gl().text(&data, *m));
                    }
                    continue;
                }
                for q in &quads {
                    if q.3.is_none() {
                        glDisable(0xDE1);
                    }
                    glColor4ub(q.4[0], q.4[1], q.4[2], q.4[3]);
                    glBegin(7);
                    for v in corners(q) {
                        glTexCoord2f(v[2], v[3]);
                        glVertex3f(m[0] * v[0] + m[1] * v[1] + m[3], m[4] * v[0] + m[5] * v[1] + m[7], m[8] * v[0] + m[9] * v[1] + m[11]);
                    }
                    glEnd();
                    glEnable(0xDE1);
                }
            }
            whole()
        };
        // Vertices of the game's own buffer class: arrays against one call.
        let mut own: Vec<u8> = vec![];
        for (i, v) in data.chunks_exact(24).enumerate() {
            own.extend(&v[..20]);
            own.extend(&v[20..24]);
            own.extend([0u8, 0, 127, 0]);
            own.extend([(i as i16 % 16) * 16, 240].iter().flat_map(|x: &i16| x.to_ne_bytes()));
        }
        let class = |one: bool, mode: u32| {
            clear([0.2, 0.3, 0.4, 1.], 0x4100);
            let n = own.len() as i32 / 32;
            if one {
                assert!(gl().stream(mode, own.as_ptr(), n as u32, 32, 1 | (3 | 20 << 4) << 12 | (2 | 12 << 4) << 24 | (5 | 28 << 4) << 36 | (4 | 24 << 4) << 48));
            } else {
                let p = own.as_ptr();
                glEnableClientState(0x8074);
                glVertexPointer(3, 0x1406, 32, p as _);
                glEnableClientState(0x8076);
                glColorPointer(4, 0x1401, 32, p.add(20) as _);
                glEnableClientState(0x8075);
                glNormalPointer(0x1400, 32, p.add(24) as _);
                glEnableClientState(0x8078);
                glTexCoordPointer(2, 0x1406, 32, p.add(12) as _);
                glClientActiveTexture(0x84C1);
                glEnableClientState(0x8078);
                glTexCoordPointer(2, 0x1402, 32, p.add(28) as _);
                glDrawArrays(mode, 0, n);
                glDisableClientState(0x8078);
                glClientActiveTexture(0x84C0);
                for a in [0x8074, 0x8075, 0x8076, 0x8078] {
                    glDisableClientState(a);
                }
            }
            whole()
        };
        for mode in [7, 4, 5, 6, 1, 3] {
            assert!(class(false, mode) == class(true, mode), "mode {mode}");
        }
        assert!(!gl().stream(2, own.as_ptr(), 8, 32, 1), "a closed line goes the usual way");
        assert!(!gl().stream(7, own.as_ptr(), 8, 16, 1 | (2 | 12 << 4) << 24), "outside the vertex");
        let (a, b) = (draw(false), draw(true));
        let far = a.iter().zip(&b).filter(|(a, b)| a.abs_diff(**b) > 1).count();
        println!("different values: {far}, drawn {}", a.chunks_exact(4).filter(|x| x[..3] != a[..3]).count());
        assert!(far == 0);
        glDeleteTextures(1, &t);
        drop(c);
    }
}

#[link(name = "user32")]
unsafe extern "system" {
    fn SendMessageTimeoutA(window: usize, message: u32, w: usize, l: usize, how: u32, millis: u32, answer: *mut usize) -> usize;
}

/// The driver may ask the window something while the game thread waits for the drawing thread. With a plain `recv` both wait for ever.
#[test]
fn window_answers_while_waiting() {
    let window = unsafe { CreateWindowExA(0, c"STATIC".as_ptr().cast(), c"".as_ptr().cast(), 0, 0, 0, 8, 8, 0, 0, 0, 0) };
    assert_ne!(window, 0);
    let (give, get) = std::sync::mpsc::channel();
    let t = std::thread::spawn(move || {
        for _ in 0..3 {
            let mut answer = 0;
            give.send(unsafe { SendMessageTimeoutA(window, 0, 0, 0, 0, 3000, &mut answer) }).unwrap();
        }
    });
    for _ in 0..3 {
        assert_ne!(crate::frame::receive(&get).unwrap(), 0, "the window did not answer");
    }
    assert!(crate::frame::receive(&get).is_err());
    t.join().unwrap();
    unsafe { DestroyWindow(window) };
}

/// The quick way of reading gives what the careful one does, also past the edges, and into a buffer.
#[test]
#[ignore]
fn quick_reads_are_right() {
    unsafe {
        let _g = Card::new(0);
        let data: Vec<u8> = (0..64 * 64 * 4u32).map(|i| (i.wrapping_mul(2654435761) >> 13) as u8).collect();
        for internal in [0x8058, 0x881A] {
            let (_f, _) = target(internal);
            let t = picture(64, 64, internal, Some(&data));
            glFramebufferTexture2D(0x8D40, 0x8CE0, 0xDE1, t, 0);
            for (x, y, w, h) in [(0, 0, 64, 64), (5, 9, 31, 17), (-3, -2, 20, 20), (50, 60, 30, 9), (200, 0, 4, 4)] {
                let n = (w * h) as usize;
                for format in [0x1908, 0x80E1] {
                    let (mut quick, mut careful) = (vec![7u8; n * 4], vec![7u8; n * 8]);
                    glReadPixels(x, y, w, h, format, 0x1401, quick.as_mut_ptr());
                    glReadPixels(x, y, w, h, format, 0x1403, careful.as_mut_ptr());
                    assert!((0..n * 4).all(|i| quick[i] == careful[i * 2]), "{internal:x} {format:x} {x} {y} {w} {h}");
                    if format == 0x1908 {
                        for j in 0..h {
                            for i in 0..w {
                                let (a, b) = (x + i, y + j);
                                let want = if (0..64).contains(&a) && (0..64).contains(&b) { let k = (b * 64 + a) as usize * 4; [data[k], data[k + 1], data[k + 2], data[k + 3]] } else { [0; 4] };
                                let k = (j * w + i) as usize * 4;
                                assert_eq!(quick[k..k + 4], want, "{internal:x} at {a} {b}");
                            }
                        }
                    }
                    let mut b = 0;
                    glGenBuffers(1, &mut b);
                    glBindBuffer(0x88EB, b);
                    glBufferData(0x88EB, n as isize * 4, null(), 0x88E1);
                    glReadPixels(x, y, w, h, format, 0x1401, core::ptr::null_mut());
                    let fence = glFenceSync(0x9117, 0);
                    let began = std::time::Instant::now();
                    while glClientWaitSync(fence, 1, 0) == 0x911B {
                        assert!(began.elapsed().as_secs() < 5, "asking never ends");
                    }
                    glDeleteSync(fence);
                    let mut kept = vec![1u8; n * 4];
                    glGetBufferSubData(0x88EB, 0, n as isize * 4, kept.as_mut_ptr());
                    glBindBuffer(0x88EB, 0);
                    assert!(kept == quick, "through a buffer");
                }
            }
        }
    }
}
