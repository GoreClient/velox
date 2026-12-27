//! The drawing state as the game sees it. One thread only: the game's render thread.
use crate::device::*;
use crate::frame::*;
use crate::math::*;
use crate::pipes::*;
use crate::programs::Programs;
use crate::textures::*;
use crate::vk::*;
use std::collections::HashMap;
use std::sync::mpsc::{Receiver, Sender};

// What `glEnable` switches, as bits.
pub const ALPHA: u32 = 1;
pub const BLEND: u32 = 2;
pub const DEPTH: u32 = 4;
pub const CULL: u32 = 8;
pub const FOG: u32 = 16;
pub const LIGHTING: u32 = 32;
pub const LIGHT0: u32 = 64;
pub const LIGHT1: u32 = 128;
pub const MATERIAL: u32 = 256;
pub const NORMALIZE: u32 = 512;
pub const RESCALE: u32 = 1024;
pub const SCISSOR: u32 = 2048;
pub const STENCIL: u32 = 4096;
pub const BIAS_FILL: u32 = 8192;
pub const LOGIC: u32 = 1 << 14;
pub const TEX0: u32 = 1 << 15; // units 0, 1, 2 follow each other
pub const GEN0: u32 = 1 << 18; // S, T, R, Q of unit 0
pub const BIAS_LINE: u32 = 1 << 22;
pub const DEPTH_CLAMP: u32 = 1 << 23;

// What has to be worked out again before the next draw.
pub const D_PIPE: u32 = 1;
pub const D_ENV: u32 = 2;
pub const D_RECORD: u32 = 4;
pub const D_DEPTH: u32 = 8;
pub const D_RASTER: u32 = 16;
pub const D_VIEW: u32 = 32;
pub const D_MVP: u32 = 64;
pub const D_TEX: u32 = 128;
pub const D_ALL: u32 = !0;

// Current values that only matter when the vertices do not bring their own.
pub const L_COLOR: u8 = 1;
pub const L_NORMAL: u8 = 2;
pub const L_UV0: u8 = 4; // units 0, 1, 2 follow each other
pub const L_UV1: u8 = 8;

/// Everything `glPushAttrib` can keep, small enough to copy.
#[derive(Clone, Copy)]
pub struct State {
    pub on: u32,
    pub color: [f32; 4],
    pub normal: [f32; 3],
    pub uv: [[f32; 4]; 3],
    pub alpha_func: u8,
    pub alpha_ref: f32,
    pub blend: [u8; 4],
    pub blend_eq: [u8; 2],
    pub logic: u8,
    pub mask: u8,
    pub depth_func: u8,
    pub depth_write: bool,
    pub cull: u8,
    pub clockwise: bool,
    pub outline: bool,
    pub bias: [f32; 2],
    pub line: f32,
    pub viewport: Area,
    pub range: [f32; 2],
    pub scissor: Area,
    pub stencil: Stencil,
    pub clear: [f32; 4],
    pub clear_depth: f32,
    pub clear_stencil: u32,
    pub fog_mode: u8,
    pub fog: [f32; 3],
    pub fog_color: [f32; 4],
    pub fog_radial: bool,
    pub ambient: [f32; 4],
    pub lights: [[[f32; 4]; 3]; 2],
    pub unit: usize,
    pub bound: [u32; 16],
    pub env: [Unit; 3],
    pub gen_mode: [u8; 4],
    pub gen_plane: [[f32; 4]; 4],
    pub gen_eye: [[f32; 4]; 4],
    pub matrix_mode: u8,
}

#[derive(Clone, Copy, PartialEq)]
pub struct Unit {
    /// 0 modulate, 1 replace, 2 decal, 3 blend, 4 add, 5 combine.
    pub mode: u8,
    pub rgb: u8,
    pub alpha: u8,
    pub src: [u8; 6],
    pub op: [u8; 6],
    pub scale: [u8; 2],
    pub color: [f32; 4],
    /// Works out as picture times colour. The game leaves COMBINE on in that form nearly all the time.
    pub plain: bool,
}
impl Unit {
    pub fn is_plain(&self) -> bool {
        let pair = |a: u8, b: u8| matches!((a, b), (0, 2 | 3) | (2 | 3, 0));
        self.mode == 0 || self.mode == 5 && self.rgb == 1 && self.alpha == 1 && self.scale == [0, 0] && self.op[..2] == [0, 0] && self.op[3..5] == [0, 0] && pair(self.src[0], self.src[1]) && pair(self.src[3], self.src[4])
    }
    pub const NEW: Unit = Unit { mode: 0, rgb: 1, alpha: 1, src: [0, 3, 1, 0, 3, 1], op: [0, 0, 2, 0, 0, 0], scale: [0, 0], color: [0.; 4], plain: true };
}

impl State {
    pub fn new() -> State {
        State {
            on: 0,
            color: [1.; 4],
            normal: [0., 0., 1.],
            uv: [[0., 0., 0., 1.]; 3],
            alpha_func: 7,
            alpha_ref: 0.,
            blend: [1, 0, 1, 0],
            blend_eq: [0, 0],
            logic: 3,
            mask: 15,
            depth_func: 1,
            depth_write: true,
            cull: 2,
            clockwise: false,
            outline: false,
            bias: [0.; 2],
            line: 1.,
            viewport: Area::default(),
            range: [0., 1.],
            scissor: Area::default(),
            stencil: Stencil { on: false, func: 7, fail: 0, zfail: 0, pass: 0, reference: 0, read: !0, write: !0 },
            clear: [0.; 4],
            clear_depth: 1.,
            clear_stencil: 0,
            fog_mode: 2,
            fog: [0., 1., 1.],
            fog_color: [0.; 4],
            fog_radial: false,
            ambient: [0.2, 0.2, 0.2, 1.0],
            lights: [[[0., 0., 1., 0.], [1.; 4], [0., 0., 0., 1.]], [[0., 0., 1., 0.], [0., 0., 0., 1.], [0., 0., 0., 1.]]],
            unit: 0,
            bound: [0; 16],
            env: [Unit::NEW; 3],
            gen_mode: [1; 4],
            gen_plane: [[1., 0., 0., 0.], [0., 1., 0., 0.], [0.; 4], [0.; 4]],
            gen_eye: [[1., 0., 0., 0.], [0., 1., 0., 0.], [0.; 4], [0.; 4]],
            matrix_mode: 0,
        }
    }
}

pub struct Stack {
    pub top: Mat,
    pub under: Vec<Mat>,
}
impl Stack {
    fn new() -> Stack {
        Stack { top: ONE, under: Vec::with_capacity(32) }
    }
}

/// `glVertexPointer` and friends: vertex, colour, normal, texture 0, 1, 2.
#[derive(Clone, Copy, Default)]
pub struct Pointer {
    pub on: bool,
    pub size: u8,
    pub kind: u32,
    pub stride: u32,
    pub at: usize,
    pub buffer: u32,
}

/// `glGenBuffers`: the game's copy, and the card's copy made when something is drawn from it.
#[derive(Default)]
pub struct GlBuffer {
    pub data: Vec<u8>,
    pub place: Place,
    pub used: u64,
    /// Bytes the card does not have yet.
    pub changed: std::ops::Range<usize>,
}

impl GlBuffer {
    /// These bytes are new.
    pub fn touch(&mut self, r: std::ops::Range<usize>) {
        self.changed = if self.changed.is_empty() { r } else { self.changed.start.min(r.start)..self.changed.end.max(r.end) };
    }
}

/// A piece of long-lived memory on the card.
#[derive(Clone, Copy, Default)]
pub struct Place {
    pub buffer: VkBuffer,
    pub offset: u64,
    pub size: u64,
    pub block: u32,
}

/// Long-lived vertex data: display lists, buffers.
pub struct Arena {
    pub blocks: Vec<(Buffer, Ranges)>,
}
const ARENA: u64 = 16 << 20;
impl Arena {
    /// `align` may be any number, so that a vertex size divides the offset.
    pub fn take(&mut self, d: &Device, size: u64, align: u64) -> Place {
        for (i, (b, r)) in self.blocks.iter_mut().enumerate() {
            if let Some(offset) = r.take(size.max(1), align) {
                return Place { buffer: b.buffer, offset, size: size.max(1), block: i as u32 };
            }
        }
        let n = ARENA.max(size);
        let b = unsafe { d.buffer(n, false, false) };
        let new = (b, Ranges::new(n));
        // The place of a block that was given back, or one more.
        match self.blocks.iter().position(|b| b.0.size == 0) {
            Some(i) => self.blocks[i] = new,
            None => self.blocks.push(new),
        }
        self.take(d, size, align)
    }
    pub fn give(&mut self, d: &Device, p: &Place) {
        if p.size != 0 {
            let b = &mut self.blocks[p.block as usize];
            b.1.give(p.offset, p.size);
            if b.0.size > ARENA && b.1.is_empty() {
                // Made for one large thing, which is gone.
                unsafe { d.drop_buffer(&b.0) };
                *b = (Buffer::default(), Ranges::new(0));
            }
        }
    }
}

/// Things to free once the card has finished the frame they were last used in.
pub enum Old {
    Image(Image),
    Slot(u32),
    Place(Place),
    Buffer(Buffer),
    Shader(VkShaderModule),
    /// Pipelines of a shader program that is gone.
    Pipe(u32),
}

#[derive(Default)]
pub struct Fbo {
    /// (texture or renderbuffer, name, level)
    pub color: Option<(bool, u32)>,
    pub depth: Option<(bool, u32)>,
}

/// What the back end was last told in this frame.
pub struct Sent {
    pub pipe: u32,
    pub depth: Option<Depth>,
    pub stencil: Option<Stencil>,
    pub cull: u8,
    pub bias: Option<(bool, f32, f32)>,
    pub width: f32,
    pub topology: u8,
    pub view: Option<(Area, [f32; 2])>,
    pub scissor: Option<Option<Area>>,
    pub vertices: VkBuffer,
    pub blocks: [(VkBuffer, u64); 2],
    pub indices: VkBuffer,
}
impl Sent {
    pub fn new() -> Sent {
        Sent { pipe: !0, depth: None, stencil: None, cull: 255, bias: None, width: -1., topology: 255, view: None, scissor: None, vertices: 0, blocks: [(0, 0); 2], indices: 0 }
    }
}

/// Records grow up, environments grow down, both reached from one base address.
#[derive(Default)]
pub struct Table {
    pub map: usize,
    pub address: u64,
    pub records: u32,
    pub low: u32,
}
pub const TABLE: u64 = 512 << 10;
pub const RECORD: u64 = 128;

pub struct Gl {
    pub s: &'static Shared,
    pub work: Sender<Box<Frame>>,
    pub back: Receiver<Box<Frame>>,
    pub frame: Box<Frame>,
    pub spare: Vec<Box<Frame>>,
    pub serial: u64,
    pub vsync: bool,
    pub st: State,
    pub attrib: Vec<(u32, State)>,
    /// Mode of glColorMaterial.
    pub material: u32,
    /// Lists that are running inside each other.
    pub calls: u32,
    pub dirty: u32,
    pub mv: Stack,
    pub proj: Stack,
    pub tex: [Stack; 3],
    pub mvp: Mat,
    pub sent: Sent,
    pub table: Table,
    pub env_at: u32,
    /// The last environment written into this table.
    pub env_last: Option<Box<crate::draw::Env>>,
    pub record: u32,
    pub textures: HashMap<u32, Texture, Quick>,
    pub samplers: HashMap<Params, VkSampler, Quick>,
    pub slots: Slots,
    pub next: u32,
    pub pipes: HashMap<PipeKey, u32, Quick>,
    /// The last pipeline in short form, and the shader paths and layout number in it.
    pub last: (u64, u32),
    pub quick: HashMap<(u64, u32), u32, Quick>,
    pub layouts: HashMap<crate::draw::Layout, u16, Quick>,
    pub layout_id: u16,
    pub targets: Vec<(i32, i32)>,
    pub target: u16,
    pub flags: (u32, u32),
    pub loose: u8,
    pub order: crate::world::Order,
    /// The vignette, while the world is drawn.
    /// Terrain that clouds can cover was drawn since the last question: only then the stencil mark is needed.
    pub high: bool,
    pub models: crate::models::Models,
    pub shade: Option<crate::world::Shade>,
    /// Something in the world was drawn without it.
    pub unshaded: bool,
    /// Something was drawn since the last picture was shown.
    pub drawn: bool,
    pub sent_mv: Mat,
    pub sent_proj: Mat,
    pub arrays: [Pointer; 6],
    pub client_unit: usize,
    pub array_buffer: u32,
    pub index_buffer: u32,
    pub buffers: HashMap<u32, GlBuffer, Quick>,
    pub arena: Arena,
    pub old: std::collections::VecDeque<(u64, Old)>,
    pub lists: HashMap<u32, crate::draw::List, Quick>,
    pub next_list: u32,
    pub compiling: Option<crate::draw::Builder>,
    pub begun: Option<crate::draw::Begun>,
    /// Kept memory of `begun`.
    pub corners: Vec<u8>,
    pub quads: VkBuffer,
    pub fbos: HashMap<u32, Fbo, Quick>,
    pub renderbuffers: HashMap<u32, Texture, Quick>,
    pub fbo: u32,
    /// Drawing has started into this framebuffer in the current command stream.
    pub pass: Option<u32>,
    pub pending: Pending,
    pub unpack: Store,
    pub pack: Store,
    /// Pre-pass uploads that are still in the "being written" layout.
    pub writing: Vec<u32>,
    pub layout: crate::draw::Layout,
    pub stats: Stats,
    /// Table numbers of the pictures on units 0, 1, 2; none when the unit is off.
    pub live: [Option<u32>; 3],
    pub client_attrib: Vec<([Pointer; 6], [Pointer; 8], usize, u32, u32, Store, Store)>,
    pub generic: [Pointer; 8],
    pub generic_integer: u8,
    pub generic_normal: u8,
    pub program: u32,
    pub programs: Programs,
    pub proxy: [u32; 2],
    pub other_buffers: Vec<(u32, u32)>,
    pub vaos: HashMap<u32, ([Pointer; 6], [Pointer; 8], u8, u8, u32), Quick>,
    pub vao: u32,
    pub list_base: u32,
    pub read_fbo: u32,
    pub renderbuffer: u32,
    pub error: u32,
    pub marks: Marks,
}

/// `glGenQueries` and `glFenceSync`.
#[derive(Default)]
pub struct Marks {
    pub next: u32,
    pub fences: HashMap<usize, u64, Quick>,
}

#[derive(Default)]
pub struct Pending {
    pub color: Option<[f32; 4]>,
    pub depth: Option<f32>,
    pub stencil: Option<u32>,
}

#[derive(Clone, Copy, Default)]
pub struct Store {
    pub align: u32,
    pub row: u32,
    pub skip_rows: u32,
    pub skip_pixels: u32,
}

#[derive(Default, Clone, Copy)]
pub struct Stats {
    pub draws: u64,
    pub merged: u64,
    pub records: u64,
    pub envs: u64,
    pub passes: u64,
    pub wait: u64,
    pub gpu: u64,
    pub frames: u64,
}

/// A fast hash for small keys made here (names, numbers), not for foreign text.
#[derive(Default, Clone, Copy)]
pub struct Quick;
pub struct QuickHash(u64);
impl std::hash::BuildHasher for Quick {
    type Hasher = QuickHash;
    fn build_hasher(&self) -> QuickHash {
        QuickHash(0)
    }
}
impl std::hash::Hasher for QuickHash {
    fn finish(&self) -> u64 {
        self.0 ^ self.0 >> 32
    }
    fn write(&mut self, bytes: &[u8]) {
        for b in bytes.chunks(8) {
            let mut x = [0; 8];
            x[..b.len()].copy_from_slice(b);
            self.write_u64(u64::from_le_bytes(x));
        }
    }
    fn write_u64(&mut self, x: u64) {
        self.0 = (self.0.rotate_left(5) ^ x).wrapping_mul(0x517c_c1b7_2722_0a95);
    }
    fn write_u32(&mut self, x: u32) {
        self.write_u64(x as u64);
    }
    fn write_u16(&mut self, x: u16) {
        self.write_u64(x as u64);
    }
    fn write_u8(&mut self, x: u8) {
        self.write_u64(x as u64);
    }
    fn write_usize(&mut self, x: usize) {
        self.write_u64(x as u64);
    }
}

pub static mut GL: *mut Gl = std::ptr::null_mut();
#[inline(always)]
pub fn gl() -> &'static mut Gl {
    unsafe { &mut *GL }
}

impl Gl {
    pub unsafe fn new(s: &'static Shared, work: Sender<Box<Frame>>, back: Receiver<Box<Frame>>) -> Gl {
        unsafe {
            let mut frame = Frame::new(&s.d);
            frame.serial = 1;
            let spare = (0..3).map(|_| Frame::new(&s.d)).collect();
            // Two triangles per four corners; the corner OpenGL calls "provoking" (the last) comes first.
            let quads = s.d.buffer(16384 * 12, true, false);
            let q = std::slice::from_raw_parts_mut(quads.map as *mut u16, 16384 * 6);
            for i in 0..16384 {
                for (k, v) in [3u32, 0, 2, 0, 1, 2].into_iter().enumerate() {
                    q[i * 6 + k] = (i as u32 * 4 + v) as u16;
                }
            }
            let mut g = Gl {
                s,
                work,
                back,
                frame,
                spare,
                serial: 1,
                vsync: false,
                st: State::new(),
                attrib: vec![],
                material: 0x1602,
                calls: 0,
                dirty: D_ALL,
                mv: Stack::new(),
                proj: Stack::new(),
                tex: [Stack::new(), Stack::new(), Stack::new()],
                mvp: ONE,
                sent: Sent::new(),
                table: Table::default(),
                env_at: 0,
                env_last: None,
                record: 0,
                textures: HashMap::default(),
                samplers: HashMap::default(),
                slots: Slots::new(s.d.limits.max_textures),
                next: 1,
                pipes: HashMap::default(),
                last: (!0, !0),
                quick: HashMap::default(),
                layouts: HashMap::default(),
                layout_id: 0,
                targets: vec![],
                target: 0,
                flags: (0, 0),
                loose: !0,
                order: Default::default(),
                high: false,
                models: Default::default(),
                shade: None,
                unshaded: false,
                drawn: false,
                sent_mv: ONE,
                sent_proj: ONE,
                arrays: Default::default(),
                client_unit: 0,
                array_buffer: 0,
                index_buffer: 0,
                buffers: HashMap::default(),
                arena: Arena { blocks: vec![] },
                old: Default::default(),
                lists: HashMap::default(),
                next_list: 1,
                compiling: None,
                begun: None,
                corners: vec![],
                quads: quads.buffer,
                fbos: HashMap::default(),
                renderbuffers: HashMap::default(),
                fbo: 0,
                pass: None,
                pending: Pending::default(),
                unpack: Store { align: 4, ..Default::default() },
                pack: Store { align: 4, ..Default::default() },
                writing: vec![],
                layout: Default::default(),
                stats: Stats::default(),
                live: [None; 3],
                client_attrib: vec![],
                generic: Default::default(),
                generic_integer: 0,
                generic_normal: 0,
                program: 0,
                programs: Programs::default(),
                proxy: [0; 2],
                other_buffers: vec![],
                vaos: HashMap::default(),
                vao: 0,
                list_base: 0,
                read_fbo: 0,
                renderbuffer: 0,
                error: 0,
                marks: Marks::default(),
            };
            g.textures.insert(0, Texture::new(0));
            g
        }
    }

    /// Hands the recorded work over. `present` ends the frame, otherwise the same picture goes on.
    pub fn submit(&mut self, present: bool) {
        if self.pass.is_none() {
            self.flush_clear();
        }
        self.end_pass();
        self.written();
        let f = &mut self.frame;
        f.serial = self.serial;
        f.present = present;
        f.vsync = self.vsync;
        self.serial += 1;
        let next = self.free_frame();
        let full = std::mem::replace(&mut self.frame, next);
        if let Err(e) = self.work.send(full) {
            // After `stop`, or the thread broke. Nothing is drawn any more, but the game may go on calling.
            fail("the drawing thread has stopped");
            self.spare.push(e.0);
        }
        self.sent = Sent::new();
        self.table = Table::default();
        self.dirty = D_ALL;
        self.stats.frames += present as u64;
        self.drawn &= !present;
        self.clean();
    }

    /// Textures filled before this frame's drawing become readable.
    fn written(&mut self) {
        for t in std::mem::take(&mut self.writing) {
            // One that was drawn with and then written again got its last bytes in `cmds`: the next frame sees to it.
            if let Some(t) = self.textures.get_mut(&t)
                && t.layout == VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL
                && t.used != self.serial
            {
                self.frame.pre.push(Cmd::Barrier { image: t.image.image, aspects: aspects(t.image.format), from: t.layout, to: VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL });
                t.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                t.fresh.clear();
            }
        }
    }

    /// At most two frames wait for the card, so what you see stays close to what you do.
    fn free_frame(&mut self) -> Box<Frame> {
        while let Ok(f) = self.back.try_recv() {
            self.spare.push(f);
        }
        let mut waited = None;
        if self.spare.is_empty() && dead() {
            return unsafe { Frame::new(&self.s.d) };
        }
        if self.spare.is_empty() {
            waited = Some(std::time::Instant::now());
            for _ in 0..20000 {
                if let Ok(f) = self.back.try_recv() {
                    self.spare.push(f);
                    break;
                }
                std::hint::spin_loop();
            }
            if self.spare.is_empty() {
                match receive(&self.back) {
                    Ok(f) => self.spare.push(f),
                    Err(_) => {
                        fail("the drawing thread has stopped");
                        return unsafe { Frame::new(&self.s.d) };
                    }
                }
            }
        }
        let i = (0..self.spare.len()).min_by_key(|&i| self.spare[i].serial).unwrap();
        let mut f = self.spare.swap_remove(i);
        if f.serial != 0 {
            if self.s.done() < f.serial {
                waited.get_or_insert_with(std::time::Instant::now);
            }
            self.s.wait(f.serial);
        }
        if let Some(t) = waited {
            self.stats.wait += t.elapsed().as_nanos() as u64;
        }
        self.stats.gpu += f.duration(&self.s.d);
        unsafe { f.reset(&self.s.d) };
        f
    }

    /// Draws the picture that was shown last again. The game takes its screenshots after showing a picture, and what is
    /// in the window's pictures then belongs to the screen.
    pub fn replay(&mut self) {
        self.written();
        let last = self.serial - 1;
        self.drawn = true;
        if last == 0 {
            return;
        }
        while !self.spare.iter().any(|f| f.serial == last) {
            match receive(&self.back) {
                Ok(f) => self.spare.push(f),
                Err(_) => return,
            }
        }
        let old = self.spare.iter_mut().find(|f| f.serial == last).unwrap();
        if old.replayed {
            return; // its commands need the memory of a frame before it, which may be in use again
        }
        // Its memory is needed until this frame is finished, and so is everything thrown away since.
        old.serial = self.serial;
        for o in self.old.iter_mut().rev().take_while(|o| o.0 >= last) {
            o.0 = self.serial;
        }
        let f = &mut self.frame;
        f.replayed = true;
        let more = f.blocks.len() as u32;
        f.blocks.extend_from_slice(&old.blocks);
        // The old commands expect every image as it was when their frame began, and what comes next as it is now.
        struct Image {
            image: VkImage,
            aspects: u32,
            first: VkImageLayout,
            then: VkImageLayout,
            now: VkImageLayout,
        }
        let mut images: Vec<Image> = vec![];
        for (new, c) in old.cmds.iter().map(|c| (false, c)).chain(f.pre.iter().chain(&f.cmds).map(|c| (true, c))) {
            let Cmd::Barrier { image, aspects, from, to } = *c else { continue };
            match images.iter_mut().find(|x| x.image == image) {
                Some(x) => {
                    x.now = to;
                    if !new {
                        x.then = to;
                    }
                }
                None if new && from == VK_IMAGE_LAYOUT_UNDEFINED => {}
                None => images.push(Image { image, aspects, first: from, then: if new { from } else { to }, now: to }),
            }
        }
        f.cmds.extend(images.iter().filter(|x| x.now != x.first && x.first != VK_IMAGE_LAYOUT_UNDEFINED).map(|x| Cmd::Barrier { image: x.image, aspects: x.aspects, from: x.now, to: x.first }));
        f.cmds.push(Cmd::Bindless);
        f.cmds.extend(old.cmds.iter().filter_map(|c| match *c {
            // What was read then went to memory that is gone, and what was copied is in place.
            Cmd::Download { .. } | Cmd::DownloadWindow { .. } | Cmd::CopyBuffer { .. } => None,
            Cmd::Block(i) => Some(Cmd::Block(i + more)),
            c => Some(c),
        }));
        f.cmds.extend(images.iter().filter(|x| x.now != x.then).map(|x| Cmd::Barrier { image: x.image, aspects: x.aspects, from: x.then, to: x.now }));
        self.sent = Sent::new();
        self.table = Table::default();
        self.dirty = D_ALL;
        self.last = (!0, !0);
    }

    /// Everything so far is finished by the card when this returns.
    pub fn finish(&mut self) {
        let serial = self.serial;
        self.submit(false);
        self.s.wait(serial);
    }

    pub fn later(&mut self, o: Old) {
        self.old.push_back((self.serial, o));
    }

    fn clean(&mut self) {
        if self.old.front().is_none_or(|o| o.0 >= self.serial.saturating_sub(1)) {
            return;
        }
        let done = self.s.done();
        while let Some((s, _)) = self.old.front()
            && *s <= done
            // `replay` may still draw the last frame again.
            && *s + 1 < self.serial
        {
            let (_, o) = self.old.pop_front().unwrap();
            unsafe {
                match o {
                    Old::Image(i) => self.s.d.drop_image(&i),
                    Old::Slot(i) => self.slots.free.push(i),
                    Old::Place(p) => self.arena.give(&self.s.d, &p),
                    Old::Buffer(b) => self.s.d.drop_buffer(&b),
                    Old::Pipe(i) => self.s.pipes.remove(&self.s.d, i),
                    Old::Shader(m) => self.s.d.f.destroyShaderModule(self.s.d.device, m, std::ptr::null()),
                }
            }
        }
    }

    pub fn end_pass(&mut self) {
        if self.pass.take().is_some() {
            self.frame.cmds.push(Cmd::End);
        }
    }

    /// Formats of the framebuffer that is bound: colour, depth.
    pub fn target_formats(&self) -> (i32, i32) {
        if self.fbo == 0 {
            return (WINDOW_FORMAT, self.s.d.depth_format);
        }
        let (color, depth) = self.attached();
        (self.format_of(color), self.format_of(depth))
    }

    /// The format an attachment has, or will have once its picture is made. 0 when there is none.
    fn format_of(&self, x: Option<(bool, u32)>) -> i32 {
        let t = x.and_then(|(t, n)| if t { self.textures.get(&n) } else { self.renderbuffers.get(&n) });
        t.map_or(0, |t| {
            let real = t.levels.first().is_some_and(|l| l.0 != 0 && l.1 != 0);
            if t.image.image != 0 { t.image.format } else if real { image_format(t.internal, self.s.d.depth_format) } else { 0 }
        })
    }
    /// Colour and depth of the framebuffer that is bound, without what cannot be drawn to in that role.
    fn attached(&self) -> (Option<(bool, u32)>, Option<(bool, u32)>) {
        let Some(f) = self.fbos.get(&self.fbo) else { return (None, None) };
        let fits = |x: Option<(bool, u32)>, want: bool| x.filter(|_| self.format_of(x) != 0 && depth_format(self.format_of(x)) == want);
        (fits(f.color, false), fits(f.depth, true))
    }

    /// Does the clears that still wait for a first draw.
    pub fn flush_clear(&mut self) {
        if self.pass != Some(self.fbo) && (self.pending.color.is_some() || self.pending.depth.is_some() || self.pending.stencil.is_some()) {
            self.begin_pass();
        }
    }

    pub fn begin_pass(&mut self) {
        if self.pass == Some(self.fbo) {
            return;
        }
        self.end_pass();
        self.stats.passes += 1;
        let p = std::mem::take(&mut self.pending);
        if self.fbo == 0 {
            self.drawn = true;
            self.frame.cmds.push(Cmd::Window { color: p.color, depth: p.depth, stencil: p.stencil });
        } else {
            let (color, depth) = self.attached();
            let mut t = Target { color: 0, depth: 0, w: !0, h: !0 };
            for (what, is_depth) in [(depth, true), (color, false)] {
                let Some((texture, name)) = what else { continue };
                let serial = self.serial;
                self.settle(texture, name, if is_depth { VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL } else { VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL });
                let x = if texture { self.textures.get_mut(&name) } else { self.renderbuffers.get_mut(&name) };
                let Some(x) = x else { continue };
                x.used = serial;
                *(if is_depth { &mut t.depth } else { &mut t.color }) = x.image.target;
                // Only what both have may be drawn to.
                (t.w, t.h) = (t.w.min(x.image.w.max(1)), t.h.min(x.image.h.max(1)));
            }
            if t.w == !0 {
                (t.w, t.h) = (1, 1);
            }
            self.frame.cmds.push(Cmd::Offscreen { target: t, color: p.color, depth: p.depth, stencil: p.stencil });
        }
        self.pass = Some(self.fbo);
        let f = self.target_formats();
        self.target = self.targets.iter().position(|x| *x == f).unwrap_or_else(|| {
            self.targets.push(f);
            self.targets.len() - 1
        }) as u16;
        // Viewport and scissor depend on the size and direction of the target.
        self.sent.view = None;
        self.sent.scissor = None;
        self.sent.cull = 255;
        self.dirty |= D_VIEW | D_RASTER | D_PIPE;
    }

    pub fn clear(&mut self, bits: u32) {
        let st = &self.st;
        let color = bits & 0x4000 != 0 && st.mask != 0;
        let depth = bits & 0x100 != 0 && st.depth_write;
        let stencil = bits & 0x400 != 0 && st.stencil.write & 255 != 0;
        if !color && !depth && !stencil {
            return;
        }
        let part = st.on & SCISSOR != 0;
        if self.pass != Some(self.fbo) && !part && (st.mask == 15 || !color) {
            if color {
                self.pending.color = Some(st.clear);
            }
            if depth {
                self.pending.depth = Some(st.clear_depth);
            }
            if stencil {
                self.pending.stencil = Some(st.clear_stencil);
            }
            if self.pass.is_some() {
                // The other framebuffer is finished; the clear itself waits for the first draw.
                self.end_pass();
            }
            return;
        }
        let (c, z, s, area) = (st.clear, st.clear_depth, st.clear_stencil, part.then_some(st.scissor));
        self.begin_pass();
        let (cf, df) = self.target_formats();
        let mut a = 0;
        if color && cf != 0 {
            if self.st.mask != 15 {
                self.clear_some();
                self.begin_pass();
            } else {
                a |= VK_IMAGE_ASPECT_COLOR_BIT;
            }
        }
        if depth && df != 0 {
            a |= VK_IMAGE_ASPECT_DEPTH_BIT;
        }
        if stencil {
            a |= aspects(df) & VK_IMAGE_ASPECT_STENCIL_BIT;
        }
        if a != 0 {
            self.frame.cmds.push(Cmd::Clear { aspects: a, color: c, depth: z, stencil: s, area });
        }
    }

    /// Vulkan clears all colours or none. With a colour mask the clear is a square of that colour.
    #[cold]
    fn clear_some(&mut self) {
        let old = self.st;
        let program = std::mem::take(&mut self.program);
        let (mv, proj) = (std::mem::replace(&mut self.mv.top, ONE), std::mem::replace(&mut self.proj.top, ONE));
        self.st.on &= SCISSOR;
        self.st.outline = false;
        self.st.viewport = Area { x: 0, y: 0, w: self.s.d.limits.max_size as i32, h: self.s.d.limits.max_size as i32 };
        self.st.color = old.clear;
        self.dirty = D_ALL;
        self.loose = !0;
        self.begin(7);
        for (x, y) in [(-1., -1.), (1., -1.), (1., 1.), (-1., 1.)] {
            self.vertex(x, y, 0.);
        }
        self.end();
        self.st = old;
        self.program = program;
        (self.mv.top, self.proj.top) = (mv, proj);
        self.dirty = D_ALL;
        self.loose = !0;
    }

    /// Another framebuffer: a clear nobody drew after still has to happen.
    pub fn bind_fbo(&mut self, id: u32) {
        if id == self.fbo {
            return;
        }
        self.flush_clear();
        self.fbo = id;
        self.dirty |= D_PIPE | D_VIEW | D_RASTER;
    }

    /// Where the card finds a buffer's bytes. New bytes go to a new place when this frame has already drawn from the old one.
    pub fn gl_buffer(&mut self, id: u32) -> Option<(VkBuffer, u64)> {
        let serial = self.serial;
        let b = self.buffers.get_mut(&id)?;
        if b.data.is_empty() {
            return None;
        }
        if !b.changed.is_empty() || b.place.buffer == 0 {
            let mut range = std::mem::take(&mut b.changed);
            let size = b.data.len() as u64;
            let mut place = b.place;
            let mut old = None;
            if place.buffer == 0 || place.size < size || b.used == serial {
                if place.buffer != 0 {
                    old = Some(place);
                }
                place = self.arena.take(&self.s.d, size, 256);
                range = 0..b.data.len();
            }
            b.place = place;
            let data = b.data[range.clone()].as_ptr();
            let n = range.len();
            self.send(&place, range.start as u64, unsafe { std::slice::from_raw_parts(data, n) });
            if let Some(o) = old {
                self.later(Old::Place(o));
            }
        }
        let b = self.buffers.get_mut(&id)?;
        b.used = serial;
        Some((b.place.buffer, b.place.offset))
    }

    pub fn stack(&mut self) -> &mut Stack {
        match self.st.matrix_mode {
            0 => {
                self.dirty |= D_MVP;
                &mut self.mv
            }
            1 => {
                self.dirty |= D_MVP;
                &mut self.proj
            }
            _ => {
                self.dirty |= D_ENV | D_RECORD | D_PIPE;
                &mut self.tex[self.st.unit.min(2)]
            }
        }
    }
}
