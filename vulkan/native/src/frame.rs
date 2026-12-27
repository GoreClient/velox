//! What the game thread hands over (`Frame`, `Cmd`) and the thread that turns it into Vulkan work, submits and presents.
use crate::device::*;
use crate::pipes::*;
use crate::vk::*;
use std::ptr::null;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering::*};
use std::sync::mpsc::{Receiver, Sender};

#[derive(Clone, Copy, PartialEq, Debug, Default)]
pub struct Area {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub struct Depth {
    pub test: bool,
    pub write: bool,
    pub func: u8,
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub struct Stencil {
    pub on: bool,
    pub func: u8,
    pub fail: u8,
    pub zfail: u8,
    pub pass: u8,
    pub reference: u32,
    pub read: u32,
    pub write: u32,
}

#[derive(Clone, Copy)]
pub struct Target {
    pub color: VkImageView,
    pub depth: VkImageView,
    pub w: u32,
    pub h: u32,
}

/// One step for the back end. The game thread only sends a state when it differs from the last one.
#[derive(Clone, Copy)]
pub enum Cmd {
    /// Draw to the window. The clears are the ones that came first in the frame.
    Window { color: Option<[f32; 4]>, depth: Option<f32>, stencil: Option<u32> },
    Offscreen { target: Target, color: Option<[f32; 4]>, depth: Option<f32>, stencil: Option<u32> },
    End,
    Clear { aspects: u32, color: [f32; 4], depth: f32, stencil: u32, area: Option<Area> },
    Pipe(u32),
    Viewport { area: Area, near: f32, far: f32 },
    Scissor(Option<Area>),
    Depth(Depth),
    Stencil(Stencil),
    Cull(u8),
    Bias { on: bool, factor: f32, units: f32 },
    Width(f32),
    Topology(u8),
    /// The table, and what the vignette needs: colour, picture, 1 / window size.
    Push { base: u64, shade: [u32; 4] },
    /// All 128 bytes of push constants, from `Frame::blocks`.
    Block(u32),
    /// The texture table takes its place again after a shader program's own set.
    Bindless,
    Vertices { slot: u32, buffer: VkBuffer, offset: u64 },
    Indices { buffer: VkBuffer, offset: u64, wide: bool },
    Draw { first: u32, count: u32, record: u32 },
    DrawIndexed { first: u32, count: u32, base: i32, record: u32 },
    Set { layout: VkPipelineLayout, set: VkDescriptorSet, dynamic: [u32; 2] },
    /// Body parts: where they are, and the record they all use.
    Model { parts: u64, record: u32 },
    Indirect { buffer: VkBuffer, offset: u64, count: u32 },
    Barrier { image: VkImage, aspects: u32, from: VkImageLayout, to: VkImageLayout },
    CopyBuffer { from: VkBuffer, to: VkBuffer, src: u64, dst: u64, size: u64 },
    /// All earlier transfer writes are visible to everything after.
    Settled,
    Upload { from: VkBuffer, offset: u64, row: u32, image: VkImage, level: u32, x: u32, y: u32, w: u32, h: u32, aspects: u32 },
    Download { image: VkImage, aspects: u32, level: u32, area: Area, row: u32, to: VkBuffer, offset: u64 },
    /// The window's picture; the area counts from the bottom like OpenGL.
    DownloadWindow { area: Area, to: VkBuffer, offset: u64 },
    CopyWindow { area: Area, image: VkImage, level: u32, x: i32, y: i32 },
    CopyImage { from: VkImage, to: VkImage, area: Area, x: i32, y: i32, from_level: u32, level: u32 },
    Shrink { image: VkImage, w: u32, h: u32, levels: u32 },
}

pub struct Chunk {
    pub b: Buffer,
    pub at: u64,
}

/// Everything one frame needs. Used again once the graphics card is done with it.
pub struct Frame {
    pub serial: u64,
    /// Runs before `cmds`: uploads into things this frame has not used yet.
    pub pre: Vec<Cmd>,
    pub cmds: Vec<Cmd>,
    pub blocks: Vec<[u32; 32]>,
    pub chunks: Vec<Chunk>,
    pub chunk: usize,
    /// Frames in a row that left a piece of the memory unused.
    idle: u32,
    /// Has the commands of the frame before in it, see `Gl::replay`.
    pub replayed: bool,
    pub present: bool,
    pub vsync: bool,
    pub sets: VkDescriptorPool,
    pub times: VkQueryPool,
    /// Test help: what the first terrain draw makes the card do.
    counts: VkQueryPool,
    pub timed: bool,
    pub parts: std::sync::Mutex<Vec<u32>>,
    pool: VkCommandPool,
    buffers: [VkCommandBuffer; 2],
    acquired: VkSemaphore,
}
unsafe impl Send for Frame {}

pub const TIMES: u32 = 256;

/// Test help, GORE_VK_PARTS=1: how long the graphics card works on each pipeline. Slower, because the draws can no longer overlap.
/// Test help, GORE_VK_COUNT=129a/263/0 (vertex, fragment, blend as in the "pipe" lines): counts corners and pixels of that pipeline (used once a frame) instead of those of the terrain.
static COUNT: std::sync::LazyLock<Option<[u32; 3]>> = std::sync::LazyLock::new(|| {
    let x = std::env::var("GORE_VK_COUNT").ok()?;
    let mut n = x.split('/').map(|x| u32::from_str_radix(x, 16).unwrap_or(0));
    Some([n.next()?, n.next()?, n.next()?])
});
pub static PARTS: std::sync::LazyLock<bool> = std::sync::LazyLock::new(|| std::env::var_os("GORE_VK_PARTS").is_some());
static PART_TIMES: std::sync::Mutex<(u32, Vec<(u32, f64, u32)>)> = std::sync::Mutex::new((0, vec![]));
const CHUNK: u64 = 16 << 20;
const COUNTED: u32 = VK_QUERY_PIPELINE_STATISTIC_VERTEX_SHADER_INVOCATIONS_BIT | VK_QUERY_PIPELINE_STATISTIC_CLIPPING_PRIMITIVES_BIT | VK_QUERY_PIPELINE_STATISTIC_FRAGMENT_SHADER_INVOCATIONS_BIT;

#[derive(Clone, Copy)]
pub struct Piece {
    pub buffer: VkBuffer,
    pub offset: u64,
    pub address: u64,
    pub map: *mut u8,
}

fn first_of(d: &Device, times: VkQueryPool) -> u64 {
    let mut first = [0u64; 1];
    unsafe { d.f.getQueryPoolResults(d.device, times, TIMES - 2, 1, 8, first.as_mut_ptr() as _, 8, VK_QUERY_RESULT_64_BIT) };
    first[0]
}

impl Frame {
    pub unsafe fn new(d: &Device) -> Box<Frame> {
        unsafe {
            let info = VkCommandPoolCreateInfo { sType: VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO, flags: VK_COMMAND_POOL_CREATE_TRANSIENT_BIT, queueFamilyIndex: d.family, ..Default::default() };
            let mut pool = 0;
            check(d.f.createCommandPool(d.device, &info, null(), &mut pool), "command pool");
            let info = VkCommandBufferAllocateInfo { sType: VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO, commandPool: pool, level: VK_COMMAND_BUFFER_LEVEL_PRIMARY, commandBufferCount: 2, ..Default::default() };
            let mut buffers = [0; 2];
            check(d.f.allocateCommandBuffers(d.device, &info, buffers.as_mut_ptr()), "command buffers");
            let sizes = [
                VkDescriptorPoolSize { kind: VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, descriptorCount: 4096 },
                VkDescriptorPoolSize { kind: VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, descriptorCount: 1024 },
            ];
            let info = VkDescriptorPoolCreateInfo { sType: VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO, maxSets: 512, poolSizeCount: 2, pPoolSizes: sizes.as_ptr(), ..Default::default() };
            let mut sets = 0;
            check(d.f.createDescriptorPool(d.device, &info, null(), &mut sets), "descriptor pool");
            let info = VkQueryPoolCreateInfo { sType: VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO, queryType: VK_QUERY_TYPE_TIMESTAMP, queryCount: TIMES, ..Default::default() };
            let mut times = 0;
            check(d.f.createQueryPool(d.device, &info, null(), &mut times), "timers");
            let info = VkQueryPoolCreateInfo { sType: VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO, queryType: VK_QUERY_TYPE_PIPELINE_STATISTICS, queryCount: 1, pipelineStatistics: COUNTED, ..Default::default() };
            let mut counts = 0;
            if *PARTS {
                check(d.f.createQueryPool(d.device, &info, null(), &mut counts), "counters");
            }
            Box::new(Frame { serial: 0, pre: Vec::with_capacity(256), cmds: Vec::with_capacity(8192), blocks: vec![], chunks: vec![], chunk: 0, idle: 0, replayed: false, present: false, vsync: false, sets, times, counts, timed: false, parts: Default::default(), pool, buffers, acquired: semaphore(d) })
        }
    }

    pub unsafe fn reset(&mut self, d: &Device) {
        self.pre.clear();
        self.cmds.clear();
        self.blocks.clear();
        self.replayed = false;
        // One busy moment (loading, a new world) must not keep its memory for ever.
        self.idle = if self.chunk + 1 < self.chunks.len() { self.idle + 1 } else { 0 };
        if self.idle >= 200 || self.chunks.len() > 16 && self.idle > 0 {
            for c in self.chunks.drain(self.chunk + 1..) {
                unsafe { d.drop_buffer(&c.b) };
            }
        }
        self.chunk = 0;
        // Oversized pieces are for one-off uploads; keep the normal ones.
        self.chunks.retain(|c| {
            let keep = c.b.size == CHUNK;
            if !keep {
                unsafe { d.drop_buffer(&c.b) };
            }
            keep
        });
        for c in &mut self.chunks {
            c.at = 0;
        }
        unsafe {
            d.f.resetCommandPool(d.device, self.pool, 0);
            d.f.resetDescriptorPool(d.device, self.sets, 0);
        }
    }

    /// Nanoseconds the graphics card needed, once the frame is finished.
    pub fn duration(&self, d: &Device) -> u64 {
        let mut t = [0u64; 2];
        let parts = std::mem::take(&mut *self.parts.lock().unwrap());
        if !parts.is_empty() && self.timed {
            let mut q = [0u64; TIMES as usize];
            let n = parts.len();
            unsafe { d.f.getQueryPoolResults(d.device, self.times, 0, n as u32, n * 8, q.as_mut_ptr() as _, 8, VK_QUERY_RESULT_64_BIT) };
            unsafe { d.f.getQueryPoolResults(d.device, self.times, TIMES - 1, 1, 8, q.as_mut_ptr().add(n) as _, 8, VK_QUERY_RESULT_64_BIT) };
            let mut all = PART_TIMES.lock().unwrap();
            all.0 += 1;
            for i in 0..n {
                let t = q[i + 1].saturating_sub(q[i]) as f64 * d.limits.tick as f64 / 1000.;
                match all.1.iter_mut().find(|x| x.0 == parts[i]) {
                    Some(x) => (x.1, x.2) = (x.1 + t, x.2 + 1),
                    None => all.1.push((parts[i], t, 1)),
                }
            }
            if all.0 % 500 == 7 {
                let s = first_of(d, self.times);
                let u = |x: u64| x.saturating_sub(s) as f64 * d.limits.tick as f64 / 1000.;
                crate::log(&format!("order {}", (0..n).map(|i| format!("{}:{:.0}+{:.1}", parts[i], u(q[i]), u(q[i + 1]) - u(q[i]))).collect::<Vec<_>>().join(" ")));
            }
            // From the start of the frame to its first draw, as "pipe 99999".
            let mut first = [0u64; 1];
            unsafe { d.f.getQueryPoolResults(d.device, self.times, TIMES - 2, 1, 8, first.as_mut_ptr() as _, 8, VK_QUERY_RESULT_64_BIT) };
            let before = q[0].saturating_sub(first[0]) as f64 * d.limits.tick as f64 / 1000.;
            match all.1.iter_mut().find(|x| x.0 == 99999) {
                Some(x) => (x.1, x.2) = (x.1 + before, x.2 + 1),
                None => all.1.push((99999, before, 1)),
            }
            if all.0 == 2000 {
                let mut v = std::mem::take(&mut all.1);
                all.0 = 0;
                let mut n = [0u64; 3];
                if unsafe { d.f.getQueryPoolResults(d.device, self.counts, 0, 1, 24, n.as_mut_ptr() as _, 24, VK_QUERY_RESULT_64_BIT) } == VK_SUCCESS {
                    crate::log(&format!("counted: {} vertices, {} triangles on screen, {} pixels shaded", n[0], n[1], n[2]));
                }
                v.sort_by(|a, b| b.1.total_cmp(&a.1));
                crate::log(&v.iter().take(48).map(|x| format!("part: pipe {} {:.1} us, {:.1} times", x.0, x.1 / 2000., x.2 as f64 / 2000.)).collect::<Vec<_>>().join("\n"));
            }
        }
        if !self.timed || unsafe { d.f.getQueryPoolResults(d.device, self.times, TIMES - 2, 2, 16, t.as_mut_ptr() as _, 8, VK_QUERY_RESULT_64_BIT) } != VK_SUCCESS {
            return 0;
        }
        (t[1].saturating_sub(t[0]) as f64 * d.limits.tick as f64) as u64
    }

    /// Test help: from here on the card's time counts for `i`, a pipeline or a number from 99997 up (tools/parts.py).
    #[inline]
    unsafe fn part(&self, v: &Fns, c: VkCommandBuffer, i: u32) {
        if *PARTS {
            let mut p = self.parts.lock().unwrap();
            if p.len() < TIMES as usize - 2 {
                unsafe { v.cmdWriteTimestamp2(c, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, self.times, p.len() as u32) };
                p.push(i);
            }
        }
    }

    /// Mapped memory that lives until the graphics card has finished this frame.
    #[inline]
    pub fn take(&mut self, d: &Device, size: u64, align: u64) -> Piece {
        loop {
            if let Some(c) = self.chunks.get_mut(self.chunk) {
                let at = c.at.next_multiple_of(align);
                if at + size <= c.b.size {
                    c.at = at + size;
                    return Piece { buffer: c.b.buffer, offset: at, address: c.b.address + at, map: unsafe { c.b.map.add(at as usize) } };
                }
                self.chunk += 1;
                continue;
            }
            let b = unsafe { d.buffer(CHUNK.max(size + align), true, false) };
            self.chunks.push(Chunk { b, at: 0 });
        }
    }
}

/// Shared by both threads.
pub struct Shared {
    pub d: Device,
    pub pipes: Pipes,
    pub timeline: VkSemaphore,
    pub presented: AtomicU64,
    pub resize: AtomicBool,
    pub window: [AtomicU32; 2],
    /// Back-end nanoseconds: recording, submit, present (since the last report).
    pub cost: [AtomicU64; 3],
    /// Measure how long the graphics card works on each frame.
    pub timing: bool,
}

#[link(name = "user32")]
unsafe extern "system" {
    fn PeekMessageW(message: *mut [u64; 6], window: usize, first: u32, last: u32, how: u32) -> i32;
}

/// Lets Windows deliver what other threads have sent to this thread's window; everything else stays in the queue.
/// Showing a picture and making the window's pictures may send the window a message and wait for its answer. That happens
/// on the drawing thread, so a game thread that waits for the drawing thread has to answer, or both wait for ever.
pub fn answer_window() {
    const PM_QS_SENDMESSAGE: u32 = 0x40 << 16;
    unsafe { PeekMessageW(&mut [0; 6], 0, 0, 0, PM_QS_SENDMESSAGE) };
}

/// `recv` for the game thread, which has to go on answering its window.
pub fn receive<T>(from: &Receiver<T>) -> Result<T, std::sync::mpsc::RecvError> {
    loop {
        match from.recv_timeout(std::time::Duration::from_millis(2)) {
            Ok(x) => return Ok(x),
            Err(std::sync::mpsc::RecvTimeoutError::Timeout) => answer_window(),
            Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => return Err(std::sync::mpsc::RecvError),
        }
    }
}

impl Shared {
    pub fn done(&self) -> u64 {
        // A lost card never finishes anything; nobody may wait for it.
        if dead() {
            return u64::MAX;
        }
        let mut v = 0;
        check(unsafe { self.d.f.getSemaphoreCounterValue(self.d.device, self.timeline, &mut v) }, "frame counter");
        if dead() { u64::MAX } else { v }
    }
    pub fn wait(&self, serial: u64) {
        for _ in 0..200 {
            if self.done() >= serial {
                return;
            }
            std::hint::spin_loop();
        }
        let info = VkSemaphoreWaitInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_WAIT_INFO, semaphoreCount: 1, pSemaphores: &self.timeline, pValues: &serial, ..Default::default() };
        // Windows restarts a stuck driver after some seconds. Making pipelines for a new scene can take long as well.
        let start = std::time::Instant::now();
        while start.elapsed().as_secs() < 30 {
            if dead() {
                return;
            }
            let r = unsafe { self.d.f.waitSemaphores(self.d.device, &info, 2_000_000) };
            check(r, "waiting for the graphics card");
            if r == VK_SUCCESS || r < 0 {
                return;
            }
            answer_window();
        }
        fail(&format!("the graphics card did not finish frame {serial} in 30 seconds"));
    }
}

pub struct Backend {
    pub s: &'static Shared,
    pub swap: Swapchain,
    pub depth: Image,
    /// Stands in for the window while it is minimised.
    spare: Image,
    current: Option<u32>,
    drawn: bool,
    /// The depth picture has its layout.
    settled: bool,
    window: bool,
    size: (u32, u32),
    acquired: VkSemaphore,
}
unsafe impl Send for Backend {}

impl Backend {
    pub fn new(s: &'static Shared, surface: VkSurfaceKHR) -> Backend {
        Backend { s, swap: Swapchain { surface, ..Default::default() }, depth: Image::default(), spare: Image::default(), current: None, drawn: false, settled: false, window: false, size: (1, 1), acquired: 0 }
    }

    pub fn run(mut self, work: Receiver<Box<Frame>>, back: Sender<Box<Frame>>) {
        loop {
            // A frame usually follows within a fraction of a millisecond; sleeping and waking costs more than looking again.
            let mut next = None;
            for _ in 0..2000 {
                if let Ok(f) = work.try_recv() {
                    next = Some(f);
                    break;
                }
                std::hint::spin_loop();
            }
            let Some(mut f) = next.or_else(|| work.recv().ok()) else { break };
            if !dead() && std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| unsafe { self.frame(&mut f) })).is_err() {
                fail("the drawing thread broke, see the lines above");
            }
            if back.send(f).is_err() {
                break;
            }
        }
        // The game is closing: the window's pictures go before the window does.
        unsafe {
            let d = &self.s.d;
            let _q = d.queue_lock.lock().unwrap_or_else(|e| e.into_inner());
            d.f.deviceWaitIdle(d.device);
            self.swap.close(d);
        }
    }

    unsafe fn rebuild(&mut self, vsync: bool) -> bool {
        unsafe {
            let d = &self.s.d;
            {
                let _q = d.queue_lock.lock().unwrap();
                d.f.queueWaitIdle(d.queue);
            }
            self.s.resize.store(false, Relaxed);
            if !self.swap.build(d, vsync) {
                return false;
            }
            self.s.window[0].store(self.swap.w, Relaxed);
            self.s.window[1].store(self.swap.h, Relaxed);
            true
        }
    }

    unsafe fn room(&mut self, w: u32, h: u32) {
        unsafe {
            let d = &self.s.d;
            if (self.depth.w, self.depth.h) != (w, h) {
                let _q = d.queue_lock.lock().unwrap();
                d.f.queueWaitIdle(d.queue);
                if self.depth.w != 0 {
                    d.drop_image(&self.depth);
                }
                self.settled = false;
                self.depth = d.image(d.depth_format, w, h, 1, VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
            }
        }
    }

    /// Gets the next picture of the window, the first time a frame draws to it.
    unsafe fn acquire(&mut self, c: VkCommandBuffer, f: &Frame) -> bool {
        unsafe {
            let d = &self.s.d;
            if self.current.is_none() && !self.drawn {
                let mut ready = self.swap.chain != 0 && self.swap.vsync == f.vsync && !self.s.resize.load(Relaxed) || self.rebuild(f.vsync);
                for _ in 0..3 {
                    if !ready {
                        break;
                    }
                    let mut i = 0;
                    let r = d.f.acquireNextImageKHR(d.device, self.swap.chain, 2_000_000_000, f.acquired, 0, &mut i);
                    if r == VK_SUCCESS || r == VK_SUBOPTIMAL_KHR {
                        self.current = Some(i);
                        self.acquired = f.acquired;
                        break;
                    }
                    ready = self.rebuild(f.vsync);
                }
            }
            let first = !self.drawn;
            self.drawn = true;
            if self.current.is_some() {
                self.size = (self.swap.w, self.swap.h);
            } else {
                self.size = (self.swap.w.max(64), self.swap.h.max(64));
                if (self.spare.w, self.spare.h) != self.size {
                    if self.spare.w != 0 {
                        let _q = d.queue_lock.lock().unwrap();
                        d.f.queueWaitIdle(d.queue);
                        d.drop_image(&self.spare);
                    }
                    self.spare = d.image(d.window_format.load(Relaxed), self.size.0, self.size.1, 1, VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT);
                }
            }
            self.room(self.size.0, self.size.1);
            if first {
                // Saying that the old content does not matter (UNDEFINED) sounds cheap, but makes the driver start the whole
                // picture afresh: 54 us for the window and 11 us for the depth at 1920x1080 on a GTX 1060.
                let known = self.current.is_some_and(|i| self.swap.shown[i as usize]);
                barrier(d, c, self.picture(), VK_IMAGE_ASPECT_COLOR_BIT, if known { VK_IMAGE_LAYOUT_PRESENT_SRC_KHR } else { VK_IMAGE_LAYOUT_UNDEFINED }, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
                let known = std::mem::replace(&mut self.settled, true);
                barrier(d, c, self.depth.image, aspects(self.depth.format), if known { VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL } else { VK_IMAGE_LAYOUT_UNDEFINED }, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);
            }
            first
        }
    }

    fn picture(&self) -> VkImage {
        self.current.map_or(self.spare.image, |i| self.swap.images[i as usize])
    }

    unsafe fn frame(&mut self, f: &mut Frame) {
        unsafe {
            let start = std::time::Instant::now();
            let s = self.s;
            let d = &s.d;
            let begin = VkCommandBufferBeginInfo { sType: VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO, flags: VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT, ..Default::default() };
            let mut used = [VkCommandBufferSubmitInfo { sType: VK_STRUCTURE_TYPE_COMMAND_BUFFER_SUBMIT_INFO, ..Default::default() }; 2];
            let mut n = 0;
            f.timed = s.timing;
            if s.timing {
                d.f.resetQueryPool(d.device, f.times, 0, TIMES);
                if *PARTS {
                    d.f.resetQueryPool(d.device, f.counts, 0, 1);
                }
            }
            if !f.pre.is_empty() {
                d.f.beginCommandBuffer(f.buffers[0], &begin);
                // A freed piece of memory may be filled again while the last frame still draws from it.
                earlier(d, f.buffers[0]);
                self.record(f.buffers[0], f, true);
                settled(d, f.buffers[0]);
                check(d.f.endCommandBuffer(f.buffers[0]), "record uploads");
                used[n].commandBuffer = f.buffers[0];
                n += 1;
            }
            if dead() {
                return;
            }
            let c = f.buffers[1];
            d.f.beginCommandBuffer(c, &begin);
            if s.timing {
                d.f.cmdWriteTimestamp2(c, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, f.times, TIMES - 2);
            }
            self.record(c, f, false);
            // Something could not be made (`fail` said what): half a frame is not worth a crash in the driver.
            if dead() {
                return;
            }
            if s.timing {
                d.f.cmdWriteTimestamp2(c, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, f.times, TIMES - 1);
            }
            if f.present && self.drawn && self.current.is_some() {
                barrier(d, c, self.picture(), VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
                self.swap.shown[self.current.unwrap() as usize] = true;
            }
            check(d.f.endCommandBuffer(c), "record frame");
            used[n].commandBuffer = c;
            n += 1;
            let recorded = start.elapsed();
            let wait = VkSemaphoreSubmitInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_SUBMIT_INFO, semaphore: self.acquired, stageMask: VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, ..Default::default() };
            let show = if f.present { self.current } else { None };
            let mut signal = [VkSemaphoreSubmitInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_SUBMIT_INFO, semaphore: s.timeline, value: f.serial, stageMask: VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, ..Default::default() }; 2];
            if let Some(i) = show {
                signal[1].semaphore = self.swap.done[i as usize];
                signal[1].value = 0;
            }
            let info = VkSubmitInfo2 {
                sType: VK_STRUCTURE_TYPE_SUBMIT_INFO_2,
                waitSemaphoreInfoCount: (self.acquired != 0) as u32,
                pWaitSemaphoreInfos: &wait,
                commandBufferInfoCount: n as u32,
                pCommandBufferInfos: used.as_ptr(),
                signalSemaphoreInfoCount: 1 + show.is_some() as u32,
                pSignalSemaphoreInfos: signal.as_ptr(),
                ..Default::default()
            };
            self.acquired = 0;
            let q = d.queue_lock.lock().unwrap();
            check(d.f.queueSubmit2(d.queue, 1, &info, 0), "sending a frame to the graphics card");
            if dead() {
                return;
            }
            let submitted = start.elapsed();
            if let Some(i) = show {
                let info = VkPresentInfoKHR {
                    sType: VK_STRUCTURE_TYPE_PRESENT_INFO_KHR,
                    waitSemaphoreCount: 1,
                    pWaitSemaphores: &self.swap.done[i as usize],
                    swapchainCount: 1,
                    pSwapchains: &self.swap.chain,
                    pImageIndices: &i,
                    ..Default::default()
                };
                let r = d.f.queuePresentKHR(d.queue, &info);
                if r != VK_SUCCESS {
                    s.resize.store(true, Relaxed);
                }
                if r == VK_ERROR_DEVICE_LOST {
                    check(r, "showing a frame");
                }
            }
            drop(q);
            if f.present {
                self.current = None;
                self.drawn = false;
                s.presented.fetch_add(1, Relaxed);
            }
            let end = start.elapsed();
            s.cost[0].fetch_add(recorded.as_nanos() as u64, Relaxed);
            s.cost[1].fetch_add((submitted - recorded).as_nanos() as u64, Relaxed);
            s.cost[2].fetch_add((end - submitted).as_nanos() as u64, Relaxed);
        }
    }

    fn flip(&self, a: Area) -> VkRect2D {
        // OpenGL counts rows from the bottom of the window, Vulkan from the top. Outside parts are cut off.
        let (w, h) = (self.size.0 as i64, self.size.1 as i64);
        let (x, y, aw, ah) = (a.x as i64, a.y as i64, a.w as i64, a.h as i64);
        let y = if self.window { h - y - ah } else { y };
        let (x0, y0) = (x.clamp(0, w), y.clamp(0, h));
        let (x1, y1) = ((x + aw).clamp(x0, w), (y + ah).clamp(y0, h));
        let (x0, y0, x1, y1) = (x0 as i32, y0 as i32, x1 as i32, y1 as i32);
        VkRect2D { offset: VkOffset2D { x: x0, y: y0 }, extent: VkExtent2D { width: (x1 - x0) as u32, height: (y1 - y0) as u32 } }
    }

    unsafe fn begin(&mut self, c: VkCommandBuffer, t: Target, color: Option<[f32; 4]>, depth: Option<f32>, stencil: Option<u32>, fresh: bool) {
        unsafe {
            // A pass may go on where an earlier one stopped: in this frame, or in the part of it that was sent before.
            again(&self.s.d, c);
            // A window picture nobody has drawn to holds nothing worth loading.
            let load = |x: bool| if x || fresh { VK_ATTACHMENT_LOAD_OP_CLEAR } else { VK_ATTACHMENT_LOAD_OP_LOAD };
            let mut a = VkRenderingAttachmentInfo { sType: VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO, imageView: t.color, imageLayout: VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, loadOp: load(color.is_some()), storeOp: VK_ATTACHMENT_STORE_OP_STORE, ..Default::default() };
            a.clearValue.color.float32 = color.unwrap_or_default();
            // OpenGL promises nothing about a new picture that the game does not clear either, and clearing costs 50 us.
            if fresh && color.is_none() {
                a.loadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
            }
            let mut z = VkRenderingAttachmentInfo { imageView: t.depth, imageLayout: VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, loadOp: load(depth.is_some()), ..a };
            z.clearValue.depthStencil = VkClearDepthStencilValue { depth: depth.unwrap_or(1.0), stencil: stencil.unwrap_or(0) };
            let st = VkRenderingAttachmentInfo { loadOp: load(stencil.is_some()), ..z };
            let info = VkRenderingInfo {
                sType: VK_STRUCTURE_TYPE_RENDERING_INFO,
                renderArea: VkRect2D { extent: VkExtent2D { width: t.w, height: t.h }, ..Default::default() },
                layerCount: 1,
                colorAttachmentCount: (t.color != 0) as u32,
                pColorAttachments: &a,
                pDepthAttachment: if t.depth != 0 { &z } else { null() },
                pStencilAttachment: if t.depth != 0 { &st } else { null() },
                ..Default::default()
            };
            self.s.d.f.cmdBeginRendering(c, &info);
            self.size = (t.w, t.h);
        }
    }

    unsafe fn record(&mut self, c: VkCommandBuffer, f: &Frame, pre: bool) {
        unsafe {
            let s = self.s;
            let d = &s.d;
            let v = &d.f;
            let set = s.pipes.textures;
            v.cmdBindDescriptorSets(c, VK_PIPELINE_BIND_POINT_GRAPHICS, s.pipes.layout, 0, 1, &set, 0, null());
            v.cmdSetPrimitiveRestartEnable(c, 0);
            v.cmdSetRasterizerDiscardEnable(c, 0);
            v.cmdSetDepthBoundsTestEnable(c, 0);
            let zero = [0u64; 1];
            v.cmdBindVertexBuffers(c, ZERO_SLOT, 1, &s.pipes.zero.buffer, zero.as_ptr());
            let mut counted = pre || COUNT.is_some();
            let mut open = false;
            let mut skip = false;
            for cmd in if pre { &f.pre } else { &f.cmds } {
                match *cmd {
                    // The driver refused this pipeline: these draws are missing, the rest goes on.
                    Cmd::Draw { .. } | Cmd::DrawIndexed { .. } | Cmd::Indirect { .. } if skip => {}
                    Cmd::Window { color, depth, stencil } => {
                        self.window = true;
                        let fresh = self.acquire(c, f);
                        f.part(v, c, 99998);
                        let t = Target { color: self.current.map_or(self.spare.target, |i| self.swap.views[i as usize]), depth: self.depth.target, w: self.size.0, h: self.size.1 };
                        self.begin(c, t, color, depth, stencil, fresh);
                        f.part(v, c, 99997);
                    }
                    Cmd::Offscreen { target, color, depth, stencil } => {
                        self.window = false;
                        self.begin(c, target, color, depth, stencil, false);
                    }
                    Cmd::End => v.cmdEndRendering(c),
                    Cmd::Clear { aspects, color, depth, stencil, area } => {
                        let mut a = [VkClearAttachment::default(); 2];
                        let mut n = 0;
                        if aspects & VK_IMAGE_ASPECT_COLOR_BIT != 0 {
                            a[n].aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
                            a[n].clearValue.color.float32 = color;
                            n += 1;
                        }
                        if aspects & !VK_IMAGE_ASPECT_COLOR_BIT != 0 {
                            a[n].aspectMask = aspects & !VK_IMAGE_ASPECT_COLOR_BIT;
                            a[n].clearValue.depthStencil = VkClearDepthStencilValue { depth, stencil };
                            n += 1;
                        }
                        let rect = VkClearRect { rect: self.flip(area.unwrap_or(Area { x: 0, y: 0, w: self.size.0 as i32, h: self.size.1 as i32 })), baseArrayLayer: 0, layerCount: 1 };
                        if rect.rect.extent.width > 0 && rect.rect.extent.height > 0 {
                            v.cmdClearAttachments(c, n as u32, a.as_ptr(), 1, &rect);
                        }
                    }
                    Cmd::Pipe(i) => {
                        if !pre {
                            if std::mem::take(&mut open) {
                                v.cmdEndQuery(c, f.counts, 0);
                            }
                            f.part(v, c, i);
                            if *PARTS && COUNT.is_some_and(|x| x == s.pipes.kind(i)) {
                                v.cmdBeginQuery(c, f.counts, 0, 0);
                                open = true;
                            }
                        }
                        let p = s.pipes.get(d, i, d.window_format.load(Relaxed));
                        if p == 0 {
                            return;
                        }
                        skip = p == NO_PIPE;
                        if !skip {
                            v.cmdBindPipeline(c, VK_PIPELINE_BIND_POINT_GRAPHICS, p);
                        }
                    }
                    Cmd::Viewport { area: a, near, far } => {
                        let h = self.size.1 as f32;
                        let most = d.limits.max_size as i32;
                        let a = Area { x: a.x.clamp(-most, most - 1), y: a.y.clamp(1 - most, most - 1), w: a.w.clamp(1, most), h: a.h.clamp(1, most) };
                        let p = if self.window {
                            VkViewport { x: a.x as f32, y: h - a.y as f32, width: a.w.max(1) as f32, height: -(a.h.max(1) as f32), minDepth: near, maxDepth: far }
                        } else {
                            VkViewport { x: a.x as f32, y: a.y as f32, width: a.w.max(1) as f32, height: a.h.max(1) as f32, minDepth: near, maxDepth: far }
                        };
                        v.cmdSetViewport(c, 0, 1, &p);
                    }
                    Cmd::Scissor(a) => {
                        let r = self.flip(a.unwrap_or(Area { x: 0, y: 0, w: self.size.0 as i32, h: self.size.1 as i32 }));
                        v.cmdSetScissor(c, 0, 1, &r);
                    }
                    Cmd::Depth(x) => {
                        v.cmdSetDepthTestEnable(c, x.test as u32);
                        v.cmdSetDepthWriteEnable(c, x.write as u32);
                        v.cmdSetDepthCompareOp(c, x.func as i32);
                    }
                    Cmd::Stencil(x) => {
                        v.cmdSetStencilTestEnable(c, x.on as u32);
                        let both = VK_STENCIL_FACE_FRONT_BIT | VK_STENCIL_FACE_BACK_BIT;
                        v.cmdSetStencilOp(c, both, x.fail as i32, x.pass as i32, x.zfail as i32, x.func as i32);
                        v.cmdSetStencilReference(c, both, x.reference);
                        v.cmdSetStencilCompareMask(c, both, x.read);
                        v.cmdSetStencilWriteMask(c, both, x.write);
                    }
                    Cmd::Cull(x) => {
                        // bits 0-1 what to cull, bit 2 OpenGL's front is clockwise. Textures are drawn upside down compared with the window.
                        v.cmdSetCullMode(c, x as u32 & 3);
                        let clockwise = (x & 4 != 0) != !self.window;
                        v.cmdSetFrontFace(c, if clockwise { VK_FRONT_FACE_CLOCKWISE } else { VK_FRONT_FACE_COUNTER_CLOCKWISE });
                    }
                    Cmd::Bias { on, factor, units } => {
                        v.cmdSetDepthBiasEnable(c, on as u32);
                        v.cmdSetDepthBias(c, units, 0.0, factor);
                    }
                    Cmd::Width(w) => v.cmdSetLineWidth(c, w),
                    Cmd::Topology(t) => v.cmdSetPrimitiveTopology(c, t as i32),
                    Cmd::Push { base, shade } => {
                        let b = [base as u32, (base >> 32) as u32, shade[0], shade[1], shade[2], shade[3]];
                        v.cmdPushConstants(c, s.pipes.layout, VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, 0, 24, b.as_ptr() as _)
                    }
                    Cmd::Model { parts, record } => {
                        let b = [parts as u32, (parts >> 32) as u32, record];
                        v.cmdPushConstants(c, s.pipes.layout, VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, 24, 12, b.as_ptr() as _)
                    }
                    Cmd::Block(i) => v.cmdPushConstants(c, s.pipes.layout, VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, 0, 128, f.blocks[i as usize].as_ptr() as _),
                    Cmd::Bindless => v.cmdBindDescriptorSets(c, VK_PIPELINE_BIND_POINT_GRAPHICS, s.pipes.layout, 0, 1, &set, 0, null()),
                    Cmd::Vertices { slot, buffer, offset } => v.cmdBindVertexBuffers(c, slot, 1, &buffer, &offset),
                    Cmd::Indices { buffer, offset, wide } => v.cmdBindIndexBuffer(c, buffer, offset, if wide { VK_INDEX_TYPE_UINT32 } else { VK_INDEX_TYPE_UINT16 }),
                    Cmd::Draw { first, count, record } => v.cmdDraw(c, count, 1, first, record),
                    Cmd::DrawIndexed { first, count, base, record } => v.cmdDrawIndexed(c, count, 1, first, base, record),
                    Cmd::Set { layout, set, dynamic } => v.cmdBindDescriptorSets(c, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, 0, 1, &set, 2, dynamic.as_ptr()),
                    Cmd::Indirect { buffer, offset, count } => {
                        let counting = *PARTS && !std::mem::replace(&mut counted, true);
                        // Test help: GORE_VK_TERRAIN=1 leaves out all pixels after the vertices, 2 after the triangles.
                        static ONLY: std::sync::LazyLock<u32> = std::sync::LazyLock::new(|| std::env::var("GORE_VK_TERRAIN").ok().and_then(|x| x.parse().ok()).unwrap_or(0));
                        match *ONLY {
                            1 => v.cmdSetRasterizerDiscardEnable(c, 1),
                            2 => v.cmdSetScissor(c, 0, 1, &VkRect2D { extent: VkExtent2D { width: 1, height: 1 }, ..Default::default() }),
                            _ => {}
                        }
                        if counting {
                            v.cmdBeginQuery(c, f.counts, 0, 0);
                        }
                        v.cmdDrawIndexedIndirect(c, buffer, offset, count, 20);
                        if counting {
                            v.cmdEndQuery(c, f.counts, 0);
                        }
                        match *ONLY {
                            1 => v.cmdSetRasterizerDiscardEnable(c, 0),
                            2 => v.cmdSetScissor(c, 0, 1, &VkRect2D { extent: VkExtent2D { width: self.size.0, height: self.size.1 }, ..Default::default() }),
                            _ => {}
                        }
                    }
                    Cmd::Barrier { image, aspects, from, to } => barrier(d, c, image, aspects, from, to),
                    Cmd::CopyBuffer { from, to, src, dst, size } => v.cmdCopyBuffer(c, from, to, 1, &VkBufferCopy { srcOffset: src, dstOffset: dst, size }),
                    Cmd::Settled => settled(d, c),
                    Cmd::Upload { from, offset, row, image, level, x, y, w, h, aspects } => {
                        let r = VkBufferImageCopy {
                            bufferOffset: offset,
                            bufferRowLength: row,
                            imageSubresource: VkImageSubresourceLayers { aspectMask: aspects, mipLevel: level, layerCount: 1, ..Default::default() },
                            imageOffset: VkOffset3D { x: x as i32, y: y as i32, z: 0 },
                            imageExtent: VkExtent3D { width: w, height: h, depth: 1 },
                            ..Default::default()
                        };
                        v.cmdCopyBufferToImage(c, from, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &r);
                    }
                    Cmd::Download { image, aspects, level, area, row, to, offset } => {
                        let r = VkBufferImageCopy {
                            bufferOffset: offset,
                            bufferRowLength: row,
                            imageSubresource: VkImageSubresourceLayers { aspectMask: aspects, mipLevel: level, layerCount: 1, ..Default::default() },
                            imageOffset: VkOffset3D { x: area.x, y: area.y, z: 0 },
                            imageExtent: VkExtent3D { width: area.w as u32, height: area.h as u32, depth: 1 },
                            ..Default::default()
                        };
                        v.cmdCopyImageToBuffer(c, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, to, 1, &r);
                    }
                    Cmd::DownloadWindow { area, to, offset } => {
                        self.window = true;
                        self.acquire(c, f);
                        let (p, rest) = (self.picture(), VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
                        self.size = if self.swap.w != 0 { (self.swap.w, self.swap.h) } else { self.size };
                        barrier(d, c, p, VK_IMAGE_ASPECT_COLOR_BIT, rest, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
                        let r = self.flip(area);
                        // The rows arrive top first; the game thread turns them round and knows the size it asked for.
                        // What lies outside of the window keeps its place in the buffer.
                        let skip = (r.offset.y as i64 - (self.size.1 as i64 - area.y as i64 - area.h as i64)) * area.w as i64 + r.offset.x as i64 - area.x as i64;
                        let r = VkBufferImageCopy {
                            bufferOffset: offset + skip.max(0) as u64 * 4,
                            bufferRowLength: area.w as u32,
                            bufferImageHeight: area.h as u32,
                            imageSubresource: VkImageSubresourceLayers { aspectMask: VK_IMAGE_ASPECT_COLOR_BIT, layerCount: 1, ..Default::default() },
                            imageOffset: VkOffset3D { x: r.offset.x, y: r.offset.y, z: 0 },
                            imageExtent: VkExtent3D { width: r.extent.width, height: r.extent.height, depth: 1 },
                            ..Default::default()
                        };
                        if r.imageExtent.width > 0 && r.imageExtent.height > 0 {
                            v.cmdCopyImageToBuffer(c, p, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, to, 1, &r);
                        }
                        barrier(d, c, p, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, rest);
                    }
                    Cmd::CopyWindow { area, image, level, x, y } => {
                        self.window = true;
                        self.acquire(c, f);
                        let p = self.picture();
                        barrier(d, c, p, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
                        let r = self.flip(area);
                        let layers = VkImageSubresourceLayers { aspectMask: VK_IMAGE_ASPECT_COLOR_BIT, layerCount: 1, ..Default::default() };
                        let (x0, y0, w, h) = (r.offset.x, r.offset.y, r.extent.width as i32, r.extent.height as i32);
                        // Cut off on the left or below: the rest still goes where it belongs.
                        let (x, y) = if w > 0 && h > 0 { (x + (x0 - area.x), y + (self.size.1 as i32 - y0 - h - area.y)) } else { (x, y) };
                        // A blit, because the rows must be turned round.
                        let b = VkImageBlit {
                            srcSubresource: layers,
                            srcOffsets: [VkOffset3D { x: x0, y: y0 + h, z: 0 }, VkOffset3D { x: x0 + w, y: y0, z: 1 }],
                            dstSubresource: VkImageSubresourceLayers { mipLevel: level, ..layers },
                            dstOffsets: [VkOffset3D { x, y, z: 0 }, VkOffset3D { x: x + w, y: y + h, z: 1 }],
                        };
                        if w > 0 && h > 0 {
                            v.cmdBlitImage(c, p, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &b, VK_FILTER_NEAREST);
                        }
                        barrier(d, c, p, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
                    }
                    Cmd::CopyImage { from, to, area, x, y, from_level, level } => {
                        let layers = |l| VkImageSubresourceLayers { aspectMask: VK_IMAGE_ASPECT_COLOR_BIT, mipLevel: l, layerCount: 1, ..Default::default() };
                        let r = VkImageBlit {
                            srcSubresource: layers(from_level),
                            srcOffsets: [VkOffset3D { x: area.x, y: area.y, z: 0 }, VkOffset3D { x: area.x + area.w, y: area.y + area.h, z: 1 }],
                            dstSubresource: layers(level),
                            dstOffsets: [VkOffset3D { x, y, z: 0 }, VkOffset3D { x: x + area.w, y: y + area.h, z: 1 }],
                        };
                        v.cmdBlitImage(c, from, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, to, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &r, VK_FILTER_NEAREST);
                    }
                    Cmd::Shrink { image, w, h, levels } => {
                        for l in 1..levels {
                            level_barrier(d, c, image, l - 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
                            let size = |l: u32| VkOffset3D { x: (w >> l).max(1) as i32, y: (h >> l).max(1) as i32, z: 1 };
                            let layers = |l| VkImageSubresourceLayers { aspectMask: VK_IMAGE_ASPECT_COLOR_BIT, mipLevel: l, layerCount: 1, ..Default::default() };
                            let r = VkImageBlit { srcSubresource: layers(l - 1), srcOffsets: [VkOffset3D::default(), size(l - 1)], dstSubresource: layers(l), dstOffsets: [VkOffset3D::default(), size(l)] };
                            v.cmdBlitImage(c, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &r, VK_FILTER_LINEAR);
                            level_barrier(d, c, image, l - 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
                        }
                    }
                }
            }
        }
    }
}

const STAGE_SHADERS: u64 = VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT;
fn scope(l: VkImageLayout) -> (u64, u64) {
    match l {
        VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL => (VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT, VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT),
        VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL => (
            VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT,
            VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
        ),
        VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL => (STAGE_SHADERS, VK_ACCESS_2_SHADER_SAMPLED_READ_BIT),
        VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL => (VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT),
        VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL => (VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT),
        VK_IMAGE_LAYOUT_PRESENT_SRC_KHR => (VK_PIPELINE_STAGE_2_NONE, 0),
        _ => (VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT),
    }
}

unsafe fn image_barrier(d: &Device, c: VkCommandBuffer, image: VkImage, aspects: u32, level: u32, levels: u32, from: VkImageLayout, to: VkImageLayout) {
    unsafe {
        let (mut ss, sa) = scope(from);
        let (ds, da) = scope(to);
        if from == VK_IMAGE_LAYOUT_UNDEFINED || from == VK_IMAGE_LAYOUT_PRESENT_SRC_KHR {
            // The window's picture: wait where the acquire semaphore does. Our own pictures: whatever used them last.
            ss = ds | VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT;
        }
        let b = VkImageMemoryBarrier2 {
            sType: VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER_2,
            srcStageMask: ss,
            srcAccessMask: if from == VK_IMAGE_LAYOUT_UNDEFINED { da & (VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT | VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT) } else { sa },
            dstStageMask: ds,
            dstAccessMask: da,
            oldLayout: from,
            newLayout: to,
            srcQueueFamilyIndex: !0,
            dstQueueFamilyIndex: !0,
            image,
            subresourceRange: VkImageSubresourceRange { aspectMask: aspects, baseMipLevel: level, levelCount: levels, baseArrayLayer: 0, layerCount: 1 },
            ..Default::default()
        };
        let i = VkDependencyInfo { sType: VK_STRUCTURE_TYPE_DEPENDENCY_INFO, imageMemoryBarrierCount: 1, pImageMemoryBarriers: &b, ..Default::default() };
        d.f.cmdPipelineBarrier2(c, &i);
    }
}
unsafe fn barrier(d: &Device, c: VkCommandBuffer, image: VkImage, aspects: u32, from: VkImageLayout, to: VkImageLayout) {
    unsafe { image_barrier(d, c, image, aspects, 0, !0, from, to) }
}
unsafe fn level_barrier(d: &Device, c: VkCommandBuffer, image: VkImage, level: u32, from: VkImageLayout, to: VkImageLayout) {
    unsafe { image_barrier(d, c, image, VK_IMAGE_ASPECT_COLOR_BIT, level, 1, from, to) }
}
unsafe fn settled(d: &Device, c: VkCommandBuffer) {
    unsafe {
        let b = VkMemoryBarrier2 {
            sType: VK_STRUCTURE_TYPE_MEMORY_BARRIER_2,
            srcStageMask: VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
            srcAccessMask: VK_ACCESS_2_TRANSFER_WRITE_BIT,
            dstStageMask: VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
            dstAccessMask: VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT,
            ..Default::default()
        };
        let i = VkDependencyInfo { sType: VK_STRUCTURE_TYPE_DEPENDENCY_INFO, memoryBarrierCount: 1, pMemoryBarriers: &b, ..Default::default() };
        d.f.cmdPipelineBarrier2(c, &i);
    }
}
/// Colour and depth of the pass before are there for the next one.
unsafe fn again(d: &Device, c: VkCommandBuffer) {
    unsafe {
        let stages = VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT;
        let writes = VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
        let b = VkMemoryBarrier2 {
            sType: VK_STRUCTURE_TYPE_MEMORY_BARRIER_2,
            srcStageMask: stages,
            srcAccessMask: writes,
            dstStageMask: stages,
            dstAccessMask: writes | VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT,
            ..Default::default()
        };
        let i = VkDependencyInfo { sType: VK_STRUCTURE_TYPE_DEPENDENCY_INFO, memoryBarrierCount: 1, pMemoryBarriers: &b, ..Default::default() };
        d.f.cmdPipelineBarrier2(c, &i);
    }
}
unsafe fn earlier(d: &Device, c: VkCommandBuffer) {
    unsafe {
        let b = VkMemoryBarrier2 {
            sType: VK_STRUCTURE_TYPE_MEMORY_BARRIER_2,
            srcStageMask: VK_PIPELINE_STAGE_2_VERTEX_INPUT_BIT | VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT | STAGE_SHADERS | VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
            srcAccessMask: VK_ACCESS_2_TRANSFER_WRITE_BIT,
            dstStageMask: VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
            dstAccessMask: VK_ACCESS_2_TRANSFER_READ_BIT | VK_ACCESS_2_TRANSFER_WRITE_BIT,
            ..Default::default()
        };
        let i = VkDependencyInfo { sType: VK_STRUCTURE_TYPE_DEPENDENCY_INFO, memoryBarrierCount: 1, pMemoryBarriers: &b, ..Default::default() };
        d.f.cmdPipelineBarrier2(c, &i);
    }
}
