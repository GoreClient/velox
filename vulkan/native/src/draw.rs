//! Drawing: vertex data in, small draw commands out. Neighbouring draws with the same state become one.
use crate::frame::*;
use crate::gl::*;
use crate::math::*;
use crate::pipes::*;
use crate::vk::*;

/// Where the five fixed-function inputs are inside one vertex: position, colour, uv 0, uv 1, normal.
#[derive(Clone, Copy, PartialEq, Eq, Hash, Default, Debug)]
pub struct Layout {
    pub attrs: [Attr; 5],
    pub stride: u16,
    /// Distance between vertices in a second block of arrays (slot 1); 0 = there is none.
    pub more: u16,
    /// Body parts, see `models`: which way of drawing them, else 0.
    pub model: u8,
}

/// Immediate mode: position, uv, colour, normal.
pub const IMMEDIATE: u16 = 28;
fn immediate(color: bool, uv: bool, normal: bool) -> Layout {
    let a = |format: i32, offset: u16, on: bool| Attr { format: format as u16, offset, slot: 0, on };
    Layout {
        attrs: [a(VK_FORMAT_R32G32B32_SFLOAT, 0, true), a(VK_FORMAT_R8G8B8A8_UNORM, 20, color), a(VK_FORMAT_R32G32_SFLOAT, 12, uv), Attr::default(), a(VK_FORMAT_R8G8B8A8_SNORM, 24, normal)],
        stride: IMMEDIATE,
        more: 0,
        model: 0,
    }
}

/// In `Sent::vertices`: `Sent::blocks` are bound instead of one buffer.
const BLOCKS: VkBuffer = !0;

/// How corners become triangles, lines or points.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Shape {
    Quads,
    /// A Vulkan topology drawn straight from the vertices.
    Plain(u8),
}

pub struct Begun {
    mode: u32,
    data: Vec<u8>,
    count: u32,
    pub color: bool,
    pub uv: bool,
    pub normal: bool,
    pub color_bits: u32,
    pub normal_bits: u32,
}

/// One step of a display list.
pub enum Op {
    /// Any call that is not worth a form of its own.
    Do(Box<dyn Fn()>),
    Push,
    Pop,
    Multiply(Box<Mat>),
    Translate([f32; 3]),
    Scale([f32; 3]),
    Color([f32; 4]),
    Bind(u32),
    Enable(u32, bool),
    Call(u32),
    Draw { layout: Layout, shape: Shape, first: u32, count: u32, place: u32 },
}

#[derive(Default)]
pub struct List {
    pub ops: Vec<Op>,
    pub places: Vec<Place>,
}

pub struct Builder {
    pub id: u32,
    pub run: bool,
    pub ops: Vec<Op>,
    /// Vertices per layout stride: they are stored together so that draws with the same layout share a buffer.
    pub parts: Vec<(Layout, Vec<u8>)>,
    /// Colour, normal and texture coordinates from before: making a list does not change them.
    kept: ([f32; 4], [f32; 3], [[f32; 4]; 3]),
}
impl Builder {
    pub fn push(&mut self, o: Op) {
        match (&o, self.ops.last_mut()) {
            // Movement and turning between two parts of a model: one matrix is cheaper than several.
            (Op::Multiply(b), Some(Op::Multiply(a))) => {
                **a = mul(a, b);
                return;
            }
            (Op::Draw { layout, shape, first, count, place }, Some(Op::Draw { layout: l, shape: s, first: f, count: c, place: p })) if layout == l && shape == s && place == p && *f + *c == *first && joins(*shape) => {
                *c += count;
                return;
            }
            _ => {}
        }
        self.ops.push(o);
    }
    fn draw(&mut self, layout: Layout, shape: Shape, data: &[u8]) {
        let place = self.parts.iter().position(|p| p.0 == layout).unwrap_or_else(|| {
            self.parts.push((layout, vec![]));
            self.parts.len() - 1
        });
        let part = &mut self.parts[place].1;
        let stride = layout.stride as usize;
        let first = (part.len() / stride) as u32;
        part.extend_from_slice(data);
        self.push(Op::Draw { layout, shape, first, count: (data.len() / stride) as u32, place: place as u32 });
    }
}

/// Lists of separate triangles, lines, points or quads can follow each other in one draw.
fn joins(s: Shape) -> bool {
    match s {
        Shape::Quads => true,
        Shape::Plain(t) => matches!(t as i32, VK_PRIMITIVE_TOPOLOGY_POINT_LIST | VK_PRIMITIVE_TOPOLOGY_LINE_LIST | VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST),
    }
}

/// OpenGL mode and vertex count to a shape. The last field says that the first vertex must be repeated at the end.
fn shape(mode: u32, n: u32) -> Option<(Shape, u32, bool)> {
    let p = |t: i32| Shape::Plain(t as u8);
    Some(match mode {
        0 => (p(VK_PRIMITIVE_TOPOLOGY_POINT_LIST), n, false),
        1 => (p(VK_PRIMITIVE_TOPOLOGY_LINE_LIST), n & !1, false),
        2 if n >= 2 => (p(VK_PRIMITIVE_TOPOLOGY_LINE_STRIP), n, true),
        3 if n >= 2 => (p(VK_PRIMITIVE_TOPOLOGY_LINE_STRIP), n, false),
        4 => (p(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST), n - n % 3, false),
        5 | 8 if n >= 3 => (p(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP), n, false),
        6 | 9 if n >= 3 => (p(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN), n, false),
        7 => (Shape::Quads, n & !3, false),
        _ => return None,
    })
    .filter(|x| x.1 > 0)
}

fn attribute(p: &Pointer, what: usize) -> Option<i32> {
    Some(match (what, p.kind, p.size) {
        (_, 0x1406, 2) => VK_FORMAT_R32G32_SFLOAT,
        (_, 0x1406, 3) => VK_FORMAT_R32G32B32_SFLOAT,
        (_, 0x1406, 4) => VK_FORMAT_R32G32B32A32_SFLOAT,
        (_, 0x1406, 1) => VK_FORMAT_R32_SFLOAT,
        (1, 0x1401, 4) => VK_FORMAT_R8G8B8A8_UNORM,
        (2, 0x1400, _) => VK_FORMAT_R8G8B8A8_SNORM,
        (2, 0x1402, _) => VK_FORMAT_R16G16B16A16_SNORM,
        (_, 0x1402, 2) => VK_FORMAT_R16G16_SSCALED,
        (0, 0x1402, 3) => VK_FORMAT_R16G16B16A16_SSCALED,
        _ => return None,
    })
}
fn bytes(p: &Pointer) -> u32 {
    p.size as u32
        * match p.kind {
            0x1400 | 0x1401 => 1,
            0x1402 | 0x1403 => 2,
            0x140A => 8,
            _ => 4,
        }
}

impl Gl {
    // ---- immediate mode

    pub fn begin(&mut self, mode: u32) {
        let data = std::mem::take(&mut self.corners);
        self.begun = Some(Begun { mode, data, count: 0, color: false, uv: false, normal: false, color_bits: unorm(self.st.color), normal_bits: snorm(self.st.normal) });
    }
    #[inline]
    pub fn vertex(&mut self, x: f32, y: f32, z: f32) {
        let Some(b) = &mut self.begun else { return };
        let uv = &self.st.uv[0];
        let v = [x.to_bits(), y.to_bits(), z.to_bits(), uv[0].to_bits(), uv[1].to_bits(), b.color_bits, b.normal_bits];
        let n = b.data.len();
        if b.data.capacity() - n < IMMEDIATE as usize {
            b.data.reserve(4096);
        }
        unsafe {
            (b.data.as_mut_ptr().add(n) as *mut [u32; 7]).write_unaligned(v);
            b.data.set_len(n + IMMEDIATE as usize);
        }
        b.count += 1;
    }
    pub fn end(&mut self) {
        let Some(mut b) = self.begun.take() else { return };
        let mut mode = b.mode;
        let n = IMMEDIATE as usize;
        if b.count == 4 && matches!(mode, 5 | 6 | 8 | 9) {
            // The font draws each letter as a strip of four corners. As quads they can be joined.
            if mode == 5 || mode == 8 {
                b.data[..3 * n].rotate_right(n); // 2, 0, 1, 3: the same two triangles as a strip, cut from 1 to 2
            }
            mode = 7;
        }
        if let Some((s, count, close)) = shape(mode, b.count) {
            let listed = self.compiling.is_some();
            let layout = if listed { immediate(b.color, b.uv, b.normal) } else { immediate(true, true, true) };
            b.data.truncate(count as usize * n);
            if close {
                b.data.extend_from_within(..n);
            }
            if self.program != 0 && !listed {
                // A shader program reads the corners as if they came from the old vertex arrays.
                let at = b.data.as_ptr() as usize;
                let p = |size: u8, kind: u32, more: usize| Pointer { on: true, size, kind, stride: IMMEDIATE as u32, at: at + more, buffer: 0 };
                let old = std::mem::replace(&mut self.arrays, [p(3, 0x1406, 0), p(4, 0x1401, 20), p(4, 0x1400, 24), p(2, 0x1406, 12), Pointer::default(), Pointer::default()]);
                self.draw_program(mode, 0, count, None);
                self.arrays = old;
            } else {
                self.vertices(layout, s, b.data.as_ptr(), count + close as u32);
            }
        }
        if b.color && let Some(l) = &mut self.compiling {
            // The last colour of the list stays set for what comes after.
            l.push(Op::Color(self.st.color));
        }
        b.data.clear();
        self.corners = b.data;
    }

    // ---- vertex arrays

    /// The arrays the game has switched on, as one interleaved vertex. None: they must be put together first.
    fn arrays(&self) -> Option<(Layout, usize, u32)> {
        let on = |i: usize| self.arrays[i].on;
        let list = [(0, 0), (1, 1), (3, 2), (4, 3), (2, 4)];
        let mut low = usize::MAX;
        let (mut stride, mut buffer) = (0, 0);
        for (a, _) in list {
            if on(a) {
                let p = &self.arrays[a];
                let s = if p.stride == 0 { bytes(p) } else { p.stride };
                if low != usize::MAX && (s != stride || p.buffer != buffer) {
                    return None;
                }
                (stride, buffer) = (s, p.buffer);
                low = low.min(p.at);
            }
        }
        if stride > 2048 {
            return None; // more than every card allows
        }
        let mut l = Layout { stride: stride as u16, ..Default::default() };
        for (a, to) in list {
            if on(a) {
                let p = &self.arrays[a];
                let kind = if a >= 3 { 3 } else { a };
                let format = attribute(p, kind)?;
                if matches!(format, VK_FORMAT_R16G16_SSCALED | VK_FORMAT_R16G16B16A16_SSCALED) && !self.s.d.limits.scaled {
                    return None;
                }
                let offset = p.at - low;
                if offset + bytes(p) as usize > stride as usize {
                    return None;
                }
                l.attrs[to] = Attr { format: format as u16, offset: offset as u16, slot: 0, on: true };
            }
        }
        // Three-component formats of small numbers are read as four: the extra one must still be inside the vertex.
        for a in &l.attrs {
            let four = matches!(a.format as i32, VK_FORMAT_R8G8B8A8_SNORM | VK_FORMAT_R16G16B16A16_SNORM | VK_FORMAT_R16G16B16A16_SSCALED);
            let size = if a.format as i32 == VK_FORMAT_R8G8B8A8_SNORM { 4 } else { 8 };
            if a.on && four && a.offset + size > l.stride {
                return None;
            }
        }
        Some((l, low, buffer))
    }

    /// Arrays in buffers that form two blocks, each interleaved: the card reads both, nothing is copied. Armour glint has
    /// its own texture coordinates next to the vertices of the armour, for example.
    fn blocks(&self) -> Option<(Layout, [(usize, u32); 2])> {
        let mut l = Layout::default();
        let mut found = [(0u32, 0u32, 0usize); 2]; // stride, buffer, lowest place
        let mut n = 0;
        let list = [(0, 0), (1, 1), (3, 2), (4, 3), (2, 4)];
        for (a, to) in list {
            let p = &self.arrays[a];
            if !p.on {
                continue;
            }
            let format = attribute(p, if a >= 3 { 3 } else { a })?;
            if p.buffer == 0 || matches!(format, VK_FORMAT_R16G16_SSCALED | VK_FORMAT_R16G16B16A16_SSCALED) && !self.s.d.limits.scaled {
                return None;
            }
            let stride = if p.stride == 0 { bytes(p) } else { p.stride };
            if stride > 2048 || stride % 4 != 0 || p.at % 4 != 0 {
                return None;
            }
            let g = match (0..n).find(|&i| found[i].0 == stride && found[i].1 == p.buffer && p.at.abs_diff(found[i].2) < stride as usize) {
                Some(i) => i,
                None if n < 2 => {
                    found[n] = (stride, p.buffer, p.at);
                    n += 1;
                    n - 1
                }
                None => return None,
            };
            found[g].2 = found[g].2.min(p.at);
            l.attrs[to] = Attr { format: format as u16, offset: 0, slot: g as u8, on: true };
        }
        for (a, to) in list {
            let x = &mut l.attrs[to];
            if x.on {
                let g = found[x.slot as usize];
                let offset = self.arrays[a].at - g.2;
                // Three-component formats of small numbers are read as four.
                let size = match x.format as i32 {
                    VK_FORMAT_R8G8B8A8_SNORM => 4,
                    VK_FORMAT_R16G16B16A16_SNORM | VK_FORMAT_R16G16B16A16_SSCALED => 8,
                    _ => bytes(&self.arrays[a]) as usize,
                };
                if offset + size > g.0 as usize {
                    return None;
                }
                x.offset = offset as u16;
            }
        }
        (l.stride, l.more) = (found[0].0 as u16, found[1].0 as u16);
        Some((l, [(found[0].2, found[0].1), (found[1].2, found[1].1)]))
    }

    /// Draws from the blocks in place. False: that is not possible here.
    fn draw_blocks(&mut self, s: Shape, first: u32, n: u32) -> bool {
        if self.compiling.is_some() {
            return false;
        }
        let Some((layout, at)) = self.blocks() else { return false };
        let mut from = [(0, 0); 2];
        for (i, stride) in [layout.stride, layout.more].into_iter().enumerate() {
            if stride != 0 {
                let end = layout.attrs.iter().filter(|a| a.on && a.slot as usize == i).map(|a| a.offset as usize + if a.format as i32 == VK_FORMAT_R32G32B32A32_SFLOAT { 16 } else if a.format as i32 == VK_FORMAT_R32G32B32_SFLOAT { 12 } else { 8 }).max().unwrap_or(0);
                if !self.holds(at[i].1, at[i].0, stride as usize, first, n, end.min(stride as usize)) {
                    return false;
                }
                let Some((vk, offset)) = self.gl_buffer(at[i].1) else { return false };
                from[i] = (vk, offset + at[i].0 as u64);
            }
        }
        self.sync(&layout, s);
        if self.sent.vertices != BLOCKS || self.sent.blocks != from {
            for (i, (buffer, offset)) in from.into_iter().enumerate() {
                if buffer != 0 {
                    self.frame.cmds.push(Cmd::Vertices { slot: i as u32, buffer, offset });
                }
            }
            (self.sent.vertices, self.sent.blocks) = (BLOCKS, from);
        }
        self.emit(s, first, n);
        true
    }

    /// `glDrawArrays`
    pub fn draw_arrays(&mut self, mode: u32, first: u32, count: u32) {
        if self.program != 0 || !self.arrays[0].on {
            self.draw_program(mode, first, count, None);
            return;
        }
        let Some((s, n, close)) = shape(mode, count) else { return };
        let first_index = first;
        let Some((layout, at, buffer)) = self.arrays() else {
            if !close && self.draw_blocks(s, first, n) {
                return;
            }
            let (l, v) = self.gather(&|i| first_index.wrapping_add(i), n, close);
            self.vertices(l, s, v.as_ptr(), n + close as u32);
            return;
        };
        let stride = layout.stride as usize;
        if buffer != 0 {
            if at % stride != 0 && !close && self.draw_blocks(s, first, n) {
                return;
            }
            if close || self.compiling.is_some() || at % stride != 0 || !self.holds(buffer, at, stride, first, n, layout.attrs.iter().filter(|a| a.on).map(|a| a.offset as usize + 4).max().unwrap_or(0)) {
                let (l, v) = self.gather(&|i| first_index.wrapping_add(i), n, close);
                self.vertices(l, s, v.as_ptr(), n + close as u32);
                return;
            }
            let Some((vk, offset)) = self.gl_buffer(buffer) else { return };
            self.sync(&layout, s);
            if vk != self.sent.vertices || offset != 0 {
                self.frame.cmds.push(Cmd::Vertices { slot: 0, buffer: vk, offset });
                self.sent.vertices = if offset == 0 { vk } else { 0 };
            }
            self.emit(s, (at / stride) as u32 + first, n);
            return;
        }
        if at < 1 << 16 {
            crate::api::once("drawing from a null pointer");
            return;
        }
        let from = at.wrapping_add((first as i32 as isize).wrapping_mul(stride as isize) as usize) as *const u8;
        if close {
            let mut v = unsafe { std::slice::from_raw_parts(from, n as usize * stride) }.to_vec();
            v.extend_from_within(..stride);
            self.vertices(layout, s, v.as_ptr(), n + 1);
        } else {
            self.vertices(layout, s, from, n);
        }
    }

    /// Are all these vertices inside the buffer? `end` is where the last of them needs bytes up to.
    /// Whole vertices from the game's own buffer class, drawn or put into the list being made without going through the
    /// vertex arrays. `what` has 12 bits for each of position, colour, uv 0, uv 1 and normal: kind (4) and offset (8).
    /// False: not drawn, and nothing changed.
    pub fn stream(&mut self, mode: u32, from: *const u8, count: u32, stride: u16, what: u64) -> bool {
        let mut layout = Layout { stride, ..Default::default() };
        for (i, a) in layout.attrs.iter_mut().enumerate() {
            let x = what >> (i * 12);
            let (format, size) = match x & 15 {
                0 => continue,
                1 => (VK_FORMAT_R32G32B32_SFLOAT, 12),
                2 => (VK_FORMAT_R32G32_SFLOAT, 8),
                3 => (VK_FORMAT_R8G8B8A8_UNORM, 4),
                4 => (VK_FORMAT_R8G8B8A8_SNORM, 4),
                5 if self.s.d.limits.scaled => (VK_FORMAT_R16G16_SSCALED, 4),
                _ => return false,
            };
            let offset = (x >> 4 & 255) as u16;
            if offset + size > stride {
                return false;
            }
            *a = Attr { format: format as u16, offset, slot: 0, on: true };
        }
        if self.program != 0 || !layout.attrs[0].on {
            return false;
        }
        match shape(mode, count) {
            Some((_, _, true)) => false,
            Some((s, n, _)) => {
                self.vertices(layout, s, from, n);
                true
            }
            None => true,
        }
    }

    fn holds(&self, buffer: u32, at: usize, stride: usize, first: u32, n: u32, end: usize) -> bool {
        let last = at as u128 + (first as u128 + n as u128 - 1) * stride as u128 + end as u128;
        let ok = self.buffers.get(&buffer).is_some_and(|b| last <= b.data.len() as u128);
        if !ok {
            crate::api::once("drawing more than a vertex buffer holds");
        }
        ok
    }

    /// `glDrawElements` with ordinary arrays: rare, so the corners are simply written out.
    pub fn draw_elements(&mut self, mode: u32, count: u32, kind: u32, at: usize, base: i32) {
        if self.program != 0 || !self.arrays[0].on {
            self.draw_program(mode, 0, count, Some((kind, at, base)));
            return;
        }
        let Some((s, n, close)) = shape(mode, count) else { return };
        let Some(p) = self.indices(kind, at, n) else { return };
        let index = |i: u32| unsafe {
            (match kind {
                0x1401 => *p.add(i as usize) as i32,
                0x1403 => (p as *const u16).add(i as usize).read_unaligned() as i32,
                _ => (p as *const i32).add(i as usize).read_unaligned(),
            })
            .wrapping_add(base) as u32
        };
        let (l, v) = self.gather(&index, n, close);
        self.vertices(l, s, v.as_ptr(), n + close as u32);
    }

    /// Where the processor can read `n` indices; none when they are not all there.
    fn indices(&self, kind: u32, at: usize, n: u32) -> Option<*const u8> {
        let size = match kind {
            0x1401 => 1,
            0x1403 => 2,
            0x1405 => 4,
            _ => return None,
        };
        let p = if self.index_buffer != 0 {
            let b = self.buffers.get(&self.index_buffer)?;
            if at.checked_add(n as usize * size)? > b.data.len() {
                crate::api::once("drawing more than an index buffer holds");
                return None;
            }
            unsafe { b.data.as_ptr().add(at) }
        } else {
            at as *const u8
        };
        (p as usize >= 1 << 16).then_some(p)
    }

    /// Reads separate arrays vertex by vertex into the immediate-mode form.
    fn gather(&self, index: &dyn Fn(u32) -> u32, n: u32, close: bool) -> (Layout, Vec<u8>) {
        let mut layout = immediate(true, true, true);
        let light = self.arrays[4].on;
        if light {
            layout.attrs[3] = Attr { format: VK_FORMAT_R32G32_SFLOAT as u16, offset: IMMEDIATE, slot: 0, on: true };
            layout.stride += 8;
        }
        let mut out = Vec::with_capacity((n as usize + 1) * layout.stride as usize);
        let read = |a: usize, v: u32, normal: [f32; 4], unit: bool| -> [f32; 4] {
            let p = &self.arrays[a];
            if !p.on {
                return normal;
            }
            let stride = if p.stride == 0 { bytes(p) } else { p.stride } as usize;
            let mut r = [0., 0., 0., 1.];
            let q = if p.buffer != 0 {
                // Vertices that are not in the buffer all land on one point.
                let from = (v as usize).checked_mul(stride).and_then(|x| x.checked_add(p.at));
                let data = self.buffers.get(&p.buffer).map_or(&[][..], |b| &b.data);
                match from.and_then(|x| data.get(x..x.checked_add(bytes(p) as usize)?)) {
                    Some(x) => x.as_ptr(),
                    None => return normal,
                }
            } else if p.at < 1 << 16 {
                return normal;
            } else {
                p.at.wrapping_add((v as i32 as isize).wrapping_mul(stride as isize) as usize) as *const u8
            };
            unsafe {
                for (i, r) in r.iter_mut().enumerate().take(p.size as usize) {
                    *r = match p.kind {
                        0x1406 => (q as *const f32).add(i).read_unaligned(),
                        0x140A => (q as *const f64).add(i).read_unaligned() as f32,
                        0x1401 => *q.add(i) as f32 / if unit { 255. } else { 1. },
                        0x1400 => *(q as *const i8).add(i) as f32 / if unit { 127. } else { 1. },
                        0x1402 => (q as *const i16).add(i).read_unaligned() as f32 / if unit { 32767. } else { 1. },
                        0x1403 => (q as *const u16).add(i).read_unaligned() as f32 / if unit { 65535. } else { 1. },
                        _ => (q as *const i32).add(i).read_unaligned() as f32,
                    };
                }
            }
            r
        };
        for i in (0..n).chain(close.then_some(0)) {
            let v = index(i);
            let p = read(0, v, [0., 0., 0., 1.], false);
            let c = read(1, v, self.st.color, true);
            let m = read(2, v, [self.st.normal[0], self.st.normal[1], self.st.normal[2], 0.], true);
            let t = read(3, v, self.st.uv[0], false);
            for f in [p[0], p[1], p[2], t[0], t[1]] {
                out.extend_from_slice(&f.to_le_bytes());
            }
            out.extend_from_slice(&unorm(c).to_le_bytes());
            out.extend_from_slice(&[(m[0] * 127.) as i8 as u8, (m[1] * 127.) as i8 as u8, (m[2] * 127.) as i8 as u8, 0]);
            if light {
                let t = read(4, v, self.st.uv[1], false);
                out.extend_from_slice(&t[0].to_le_bytes());
                out.extend_from_slice(&t[1].to_le_bytes());
            }
        }
        (layout, out)
    }

    // ---- lists

    pub fn new_list(&mut self, id: u32, run: bool) {
        if self.compiling.is_some() || id == 0 {
            self.error = 0x502;
            return;
        }
        self.compiling = Some(Builder { id, run, ops: vec![], parts: vec![], kept: (self.st.color, self.st.normal, self.st.uv) });
    }
    pub fn end_list(&mut self) {
        let Some(b) = self.compiling.take() else { return };
        (self.st.color, self.st.normal, self.st.uv) = b.kept;
        self.loose = !0;
        let mut l = List { ops: b.ops, places: vec![] };
        for (layout, data) in &b.parts {
            let p = self.arena.take(&self.s.d, data.len() as u64, layout.stride as u64);
            self.send(&p, 0, data);
            l.places.push(p);
        }
        l.ops.shrink_to_fit();
        if let Some(old) = self.lists.insert(b.id, l) {
            for p in old.places {
                self.later(Old::Place(p));
            }
        }
        if b.run {
            self.call_list(b.id);
        }
    }
    pub fn delete_lists(&mut self, first: u32, n: u32) {
        let end = first.saturating_add(n);
        // A game may name far more than there are.
        let ids: Vec<u32> = if n as usize > self.lists.len() { self.lists.keys().copied().filter(|i| (first..end).contains(i)).collect() } else { (first..end).collect() };
        for id in ids {
            if let Some(l) = self.lists.remove(&id) {
                for p in l.places {
                    self.later(Old::Place(p));
                }
            }
        }
    }
    /// Copies bytes into card memory before this frame's drawing.
    pub fn send(&mut self, to: &Place, at: u64, data: &[u8]) {
        if data.is_empty() {
            return;
        }
        let p = self.frame.take(&self.s.d, data.len() as u64, 16);
        unsafe { std::ptr::copy_nonoverlapping(data.as_ptr(), p.map, data.len()) };
        self.frame.pre.push(Cmd::CopyBuffer { from: p.buffer, to: to.buffer, src: p.offset, dst: to.offset + at, size: data.len() as u64 });
    }

    pub fn call_list(&mut self, id: u32) {
        // OpenGL's own limit. A list may call itself.
        if self.calls >= 64 {
            return;
        }
        self.calls += 1;
        self.run_list(id);
        self.calls -= 1;
    }
    fn run_list(&mut self, id: u32) {
        let Some(l) = self.lists.get(&id) else { return };
        // The list may not change while it runs, and nothing in it can delete lists.
        let l: &List = unsafe { &*(l as *const List) };
        for o in &l.ops {
            match o {
                Op::Draw { layout, shape, first, count, place } => {
                    let p = &l.places[*place as usize];
                    self.sync(layout, *shape);
                    if p.buffer != self.sent.vertices {
                        self.frame.cmds.push(Cmd::Vertices { slot: 0, buffer: p.buffer, offset: 0 });
                        self.sent.vertices = p.buffer;
                    }
                    self.emit(*shape, (p.offset / layout.stride as u64) as u32 + first, *count);
                }
                Op::Push => self.push_matrix(),
                Op::Pop => self.pop_matrix(),
                Op::Multiply(m) => {
                    let s = self.stack();
                    s.top = mul(&s.top, m);
                }
                Op::Translate(v) => translate(&mut self.stack().top, v[0], v[1], v[2]),
                Op::Scale(v) => scale(&mut self.stack().top, v[0], v[1], v[2]),
                Op::Color(c) => self.color(*c),
                Op::Bind(t) => self.bind_texture(*t),
                Op::Enable(b, on) => self.enable(*b, *on),
                Op::Call(i) => self.call_list(*i),
                Op::Do(f) => f(),
            }
        }
    }

    pub fn push_matrix(&mut self) {
        let s = match self.st.matrix_mode {
            0 => &mut self.mv,
            1 => &mut self.proj,
            _ => &mut self.tex[self.st.unit.min(2)],
        };
        if s.under.len() >= 1024 {
            // Somebody pushes and never pops. The oldest ones are never asked for again.
            s.under.drain(..512);
        }
        s.under.push(s.top);
    }
    pub fn pop_matrix(&mut self) {
        let s = self.stack();
        if let Some(m) = s.under.pop() {
            s.top = m;
        }
    }
    #[inline]
    pub fn color(&mut self, c: [f32; 4]) {
        if self.st.color != c {
            self.st.color = c;
            self.loose |= L_COLOR;
        }
    }
    #[inline]
    pub fn bind_texture(&mut self, id: u32) {
        let u = self.st.unit;
        if self.st.bound[u] != id {
            self.st.bound[u] = id;
            self.dirty |= D_TEX;
        }
    }
    #[inline]
    pub fn enable(&mut self, bits: u32, on: bool) {
        let new = if on { self.st.on | bits } else { self.st.on & !bits };
        let changed = new ^ self.st.on;
        if changed != 0 {
            self.st.on = new;
            if changed & (DEPTH | STENCIL) != 0 {
                self.dirty |= D_DEPTH;
            }
            if changed & (CULL | BIAS_FILL | BIAS_LINE) != 0 {
                self.dirty |= D_RASTER;
            }
            if changed & SCISSOR != 0 {
                self.dirty |= D_VIEW;
            }
            if changed & (LIGHT0 | LIGHT1 | GEN0 * 15) != 0 {
                self.dirty |= D_ENV;
            }
            if changed & !(DEPTH | STENCIL | CULL | BIAS_FILL | BIAS_LINE | SCISSOR | LIGHT0 | LIGHT1) != 0 {
                self.dirty |= D_PIPE;
            }
            if changed & (TEX0 | TEX0 << 1 | TEX0 << 2) != 0 {
                self.dirty |= D_TEX;
            }
        }
    }

    // ---- state to back end

    /// Vertices from the game's memory: into the list being made, or drawn now.
    fn vertices(&mut self, layout: Layout, shape: Shape, from: *const u8, count: u32) {
        let stride = layout.stride as u64;
        let size = count as u64 * stride;
        if (from as usize) < 1 << 16 {
            return; // a null pointer, perhaps with an offset
        }
        if let Some(b) = &mut self.compiling {
            b.draw(layout, shape, unsafe { std::slice::from_raw_parts(from, size as usize) });
            return;
        }
        if self.darkens_nothing(&layout) {
            return;
        }
        self.sync(&layout, shape);
        let p = self.frame.take(&self.s.d, size, stride);
        unsafe { std::ptr::copy_nonoverlapping(from, p.map, size as usize) };
        if p.buffer != self.sent.vertices {
            self.frame.cmds.push(Cmd::Vertices { slot: 0, buffer: p.buffer, offset: 0 });
            self.sent.vertices = p.buffer;
        }
        self.emit(shape, (p.offset / stride) as u32, count);
    }

    /// The game draws its vignette over the whole window even when its colour has faded to black, by day and outside.
    /// Then window * (1 - colour) is the same picture again.
    #[inline]
    fn darkens_nothing(&self, l: &Layout) -> bool {
        let s = &self.st;
        self.fbo == 0 && s.on & (BLEND | DEPTH | LOGIC | STENCIL) == BLEND && s.blend[0] == 0 && s.blend[1] == 3 && s.blend_eq[0] == 0 && !l.attrs[1].on && s.on & LIGHTING == 0 && s.color[..3].iter().all(|x| *x < 0.0015)
    }

    fn emit(&mut self, shape: Shape, first: u32, count: u32) {
        self.stats.draws += 1;
        let record = self.record;
        match shape {
            Shape::Quads => {
                if self.sent.indices != self.quads {
                    self.frame.cmds.push(Cmd::Indices { buffer: self.quads, offset: 0, wide: false });
                    self.sent.indices = self.quads;
                }
                if let Some(Cmd::DrawIndexed { count: c, base, record: r, first: 0 }) = self.frame.cmds.last_mut()
                    && *r == record
                    && *base as u32 + *c / 6 * 4 == first
                    && *c / 6 + count / 4 <= 16384
                {
                    *c += count / 4 * 6;
                    self.stats.merged += 1;
                    return;
                }
                let (mut first, mut left) = (first, count);
                while left > 0 {
                    let n = left.min(65536);
                    self.frame.cmds.push(Cmd::DrawIndexed { first: 0, count: n / 4 * 6, base: first as i32, record });
                    first += n;
                    left -= n;
                }
            }
            Shape::Plain(_) => {
                if joins(shape)
                    && let Some(Cmd::Draw { first: f, count: c, record: r }) = self.frame.cmds.last_mut()
                    && *r == record
                    && *f + *c == first
                {
                    *c += count;
                    self.stats.merged += 1;
                    return;
                }
                self.frame.cmds.push(Cmd::Draw { first, count, record });
            }
        }
    }

    /// Depth, stencil, culling, offset, viewport and scissor, where they differ from what the back end knows.
    pub fn sync_dynamic(&mut self) {
        let st = &self.st;
        let c = &mut self.frame.cmds;
        let sent = &mut self.sent;
        if self.dirty & D_DEPTH != 0 {
            let on = st.on & DEPTH != 0;
            let d = Depth { test: on, write: on && st.depth_write, func: st.depth_func };
            if sent.depth != Some(d) {
                sent.depth = Some(d);
                c.push(Cmd::Depth(d));
            }
            let s = Stencil { on: st.on & STENCIL != 0, ..st.stencil };
            if sent.stencil.is_none_or(|o| o != s && (o.on || s.on)) {
                sent.stencil = Some(s);
                c.push(Cmd::Stencil(s));
            }
        }
        if self.dirty & D_RASTER != 0 {
            let cull = if st.on & CULL != 0 { st.cull } else { 0 } | (st.clockwise as u8) << 2;
            if sent.cull != cull {
                sent.cull = cull;
                c.push(Cmd::Cull(cull));
            }
            let on = st.on & if st.outline { BIAS_LINE } else { BIAS_FILL } != 0;
            let b = if on { (true, st.bias[0], st.bias[1]) } else { (false, 0., 0.) };
            if sent.bias != Some(b) {
                sent.bias = Some(b);
                c.push(Cmd::Bias { on: b.0, factor: b.1, units: b.2 });
            }
            let l = self.s.d.limits;
            let w = if l.wide_lines { st.line.clamp(l.line_width[0], l.line_width[1]) } else { 1. };
            if sent.width != w {
                sent.width = w;
                c.push(Cmd::Width(w));
            }
        }
        if self.dirty & D_VIEW != 0 {
            let v = (st.viewport, st.range);
            if sent.view != Some(v) {
                sent.view = Some(v);
                c.push(Cmd::Viewport { area: st.viewport, near: st.range[0], far: st.range[1] });
            }
            let s = (st.on & SCISSOR != 0).then_some(st.scissor);
            if sent.scissor != Some(s) {
                sent.scissor = Some(s);
                c.push(Cmd::Scissor(s));
            }
        }
        self.dirty &= !(D_DEPTH | D_RASTER | D_VIEW);
    }

    pub fn pipe_for(&mut self, key: PipeKey, modules: [VkShaderModule; 2], layout: VkPipelineLayout) -> u32 {
        if let Some(&i) = self.pipes.get(&key) {
            return i;
        }
        let i = self.s.pipes.add(key, modules, layout);
        self.pipes.insert(key, i);
        i
    }

    fn blend_word(&self) -> u32 {
        let st = &self.st;
        if st.on & BLEND == 0 || st.on & LOGIC != 0 {
            return 0;
        }
        let b = st.blend.map(|x| x as u32);
        1 | b[0] << 1 | b[1] << 6 | b[2] << 11 | b[3] << 16 | (st.blend_eq[0] as u32) << 21 | (st.blend_eq[1] as u32) << 24
    }

    /// Blending, colour mask, formats: what every kind of pipeline shares.
    pub fn base_key(&self) -> PipeKey {
        let st = &self.st;
        let (color, depth) = self.target_formats();
        let mut k = PipeKey { color, depth, mask: if color == 0 { 0 } else { st.mask }, ..Default::default() };
        k.blend = self.blend_word();
        if st.on & LOGIC != 0 {
            k.logic = 1 + st.logic;
        }
        k
    }

    fn class(shape: Shape) -> (u8, u8) {
        let t = match shape {
            Shape::Quads => VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST as u8,
            Shape::Plain(t) => t,
        };
        (t, if t == 0 { 0 } else if t < 3 { 1 } else { 2 })
    }

    pub fn sync(&mut self, layout: &Layout, shape: Shape) {
        if self.pass != Some(self.fbo) {
            self.begin_pass();
        }
        if self.order.open && self.order.colour == 0 {
            self.cloud_draw();
        }
        let (topology, class) = Gl::class(shape);
        if self.dirty & D_TEX != 0 || self.sent.pipe == !0 {
            self.sync_textures();
        }
        if self.dirty & D_PIPE != 0 || *layout != self.layout || class as u64 != self.last.0 >> 22 & 3 {
            if *layout != self.layout || self.layout_id == 0 {
                self.layout = *layout;
                if self.layouts.len() >= 60000 {
                    self.layouts.clear();
                    self.quick.clear();
                    self.last = (!0, !0);
                }
                let next = self.layouts.len() as u16 + 1;
                self.layout_id = *self.layouts.entry(*layout).or_insert(next);
            }
            let st = &self.st;
            let (v, f) = self.variant(layout);
            // The environment holds the current normal and texture coordinate only while a shader path asks for them.
            let asks = |(v, f): (u32, u32)| (v & 24 == 16, f & 1 != 0 && v & 2 == 0);
            if asks((v, f)) != asks(self.flags) {
                self.dirty |= D_ENV;
            }
            self.flags = (v, f);
            let logic = if st.on & LOGIC != 0 { 1 + st.logic } else { 0 };
            let key = (
                v as u64 | (f as u64 & 1023) << 12 | (class as u64) << 22 | ((st.outline && class == 2) as u64) << 24 | (st.mask as u64) << 25 | (logic as u64) << 29 | (self.layout_id as u64) << 34 | (self.target as u64) << 50,
                self.blend_word() | (f >> 10) << 28,
            );
            if key != self.last || self.sent.pipe == !0 {
                self.last = key;
                let i = match self.quick.get(&key) {
                    Some(&i) => i,
                    None => self.new_pipe(layout, class, key),
                };
                if self.sent.pipe != i {
                    self.sent.pipe = i;
                    self.frame.cmds.push(Cmd::Pipe(i));
                }
            }
            self.dirty &= !D_PIPE;
        }
        if self.loose != 0 {
            let (v, f) = self.flags;
            let need = if v & 1 == 0 { L_COLOR } else { 0 } | if v & 24 == 16 { L_NORMAL } else { 0 } | if f & 1 != 0 && v & 2 == 0 { L_UV0 } else { 0 } | if f & 6 != 0 && v & 4 == 0 { L_UV1 } else { 0 };
            let hit = self.loose & need;
            if hit & (L_COLOR | L_UV1) != 0 {
                self.dirty |= D_RECORD;
            }
            if hit & (L_NORMAL | L_UV0) != 0 {
                self.dirty |= D_ENV;
            }
            self.loose &= !hit;
        }
        if self.sent.topology != topology {
            self.sent.topology = topology;
            self.frame.cmds.push(Cmd::Topology(topology));
        }
        if self.dirty & (D_DEPTH | D_RASTER | D_VIEW) != 0 {
            self.sync_dynamic();
        }
        if self.dirty & (D_ENV | D_RECORD | D_MVP) != 0 {
            self.sync_record();
        }
    }

    #[cold]
    fn new_pipe(&mut self, layout: &Layout, class: u8, key: (u64, u32)) -> u32 {
        let mut k = self.base_key();
        k.class = class;
        k.outline = self.st.outline && class == 2;
        (k.vertex, k.fragment) = self.flags;
        k.strides[0] = layout.stride;
        k.strides[1] = layout.more;
        for i in 0..5 {
            k.attrs[i] = layout.attrs[i];
        }
        // Things the shader will not look at do not make another pipeline.
        for (bit, i) in [(1, 1), (2, 2), (4, 3), (8, 4)] {
            if k.vertex & bit == 0 {
                k.attrs[i] = Attr::default();
            }
        }
        k.vertex |= (layout.model as u32) << 12;
        let i = self.pipe_for(k, self.s.pipes.fixed, self.s.pipes.layout);
        self.quick.insert(key, i);
        i
    }

    /// Which of the ready-made shader paths this state needs.
    fn variant(&self, l: &Layout) -> (u32, u32) {
        let st = &self.st;
        let on = |b: u32| st.on & b != 0;
        let tex = |i: u32| self.live[i as usize].is_some();
        let (mut v, mut f) = (0, 0);
        if l.attrs[1].on {
            v |= 1;
        }
        let gen0 = tex(0) && st.on >> 18 & 15 != 0;
        if tex(0) {
            f |= 1;
            if l.attrs[2].on {
                v |= 2;
            }
            if self.tex[0].top != ONE {
                v |= 32;
            }
            if gen0 {
                v |= 64;
            }
            if self.tex[0].top[3] != 0. || self.tex[0].top[7] != 0. || self.tex[0].top[11] != 0. || self.tex[0].top[15] != 1. || gen0 && st.on >> 18 & 8 != 0 {
                v |= 2048;
            }
        }
        if tex(1) || tex(2) {
            f |= if tex(1) { 2 } else { 0 } | if tex(2) { 4 } else { 0 };
            if l.attrs[3].on {
                v |= 4;
            }
        }
        if on(LIGHTING) {
            v |= 16;
            if l.attrs[4].on {
                v |= 8;
            }
            if on(NORMALIZE) {
                v |= 256;
            } else if on(RESCALE) {
                v |= 128;
            }
            if on(MATERIAL) {
                v |= 512;
                if self.material != 0x1602 {
                    crate::api::once("a lit draw with glColorMaterial other than ambient and diffuse");
                }
            }
        }
        if on(ALPHA) {
            // Vulkan's numbers: never 0, less 1 ... greater-or-equal 6, always 7.
            f |= match st.alpha_func {
                7 => 0,
                0 => 7,
                x => x as u32,
            } << 3;
        }
        // Depth alone needs no fog.
        if on(FOG) && st.mask != 0 {
            f |= (st.fog_mode as u32) << 6;
            if st.fog_radial {
                f |= 512;
            }
        }
        if (0..3).any(|i| tex(i) && !st.env[i as usize].plain) {
            f |= 256;
        }
        (v, f | self.shading() << 10)
    }

    /// Looks up the pictures of the switched-on units.
    fn sync_textures(&mut self) {
        let mut live = [None; 3];
        for (i, x) in live.iter_mut().enumerate() {
            if self.st.on & TEX0 << i != 0 {
                let id = self.st.bound[i];
                if self.fbo != 0 && self.fbos.get(&self.fbo).is_some_and(|f| f.color == Some((true, id)) || f.depth == Some((true, id))) {
                    crate::api::once("drawing with the texture that is drawn into");
                    continue;
                }
                self.sample(id);
                *x = self.slot(id);
            }
        }
        if self.pass != Some(self.fbo) {
            self.begin_pass();
        }
        for i in 0..3 {
            if live[i].is_some() != self.live[i].is_some() {
                self.dirty |= D_PIPE;
            }
        }
        if live != self.live {
            if live[2] != self.live[2] {
                self.dirty |= D_ENV | D_PIPE;
            }
            self.live = live;
            self.dirty |= D_RECORD;
        }
        self.dirty &= !D_TEX;
    }

    /// After everything that uses the push constants in another way.
    pub fn push_base(&mut self) {
        if self.table.address != 0 {
            let shade = self.shade.as_ref().map_or([0; 4], |s| [s.color.to_bits(), s.slot, (1. / s.size[0] as f32).to_bits(), (1. / s.size[1] as f32).to_bits()]);
            self.frame.cmds.push(Cmd::Push { base: self.table.address, shade });
        }
    }

    fn table(&mut self) {
        if self.table.address == 0 || self.table.records as u64 * RECORD + RECORD + ENV > self.table.low as u64 {
            let p = self.frame.take(&self.s.d, TABLE, 256);
            self.table = Table { map: p.map as usize, address: p.address, records: 0, low: TABLE as u32 };
            self.push_base();
            self.env_last = None;
            self.dirty |= D_ENV;
        }
    }

    fn sync_record(&mut self) {
        self.table();
        // Many a push, move and pop ends where it began.
        if self.dirty & D_MVP != 0 && self.mv.top == self.sent_mv && self.proj.top == self.sent_proj && self.table.records != 0 {
            self.dirty &= !D_MVP;
            if self.dirty & (D_ENV | D_RECORD) == 0 {
                return;
            }
        }
        if self.dirty & D_ENV != 0 {
            let st = &self.st;
            let (v, f) = self.flags;
            let normal = if v & 24 == 16 { st.normal } else { [0.; 3] };
            let mut e = Env {
                texm: [self.tex[0].top, self.tex[1].top, self.tex[2].top],
                fog_color: st.fog_color,
                fog: [st.fog[0], st.fog[1], st.fog[2], 0.],
                ambient: st.ambient,
                lights: st.lights,
                env_color: [st.env[0].color, st.env[1].color, st.env[2].color],
                combine: [[0; 4]; 3],
                planes: [[0.; 4]; 4],
                modes: [0; 4],
                normal: [normal[0], normal[1], normal[2], st.alpha_ref],
                uv: if f & 1 != 0 && v & 2 == 0 { st.uv[0] } else { [0.; 4] },
                more: [self.live[2].unwrap_or(0), (st.on & LIGHT0 != 0) as u32 | ((st.on & LIGHT1 != 0) as u32) << 1, 0, 0],
            };
            for i in 0..3 {
                let u = &st.env[i];
                let pack = |a: usize| (0..3).fold(0, |v, k| v | ((u.src[a + k] | u.op[a + k] << 4) as u32) << (k * 8));
                e.combine[i] = [u.mode as u32 | (u.rgb as u32) << 4 | (u.alpha as u32) << 8 | (u.scale[0] as u32) << 12 | (u.scale[1] as u32) << 14, pack(0), pack(3), 0];
            }
            for i in 0..4 {
                if st.on & GEN0 << i != 0 {
                    // 1 looks from the eye, 2 from the object.
                    e.modes[i] = 1 + (st.gen_mode[i] != 0) as u32;
                    e.planes[i] = if st.gen_mode[i] != 0 { st.gen_plane[i] } else { st.gen_eye[i] };
                }
            }
            if self.env_last.as_deref() != Some(&e) {
                self.table.low -= ENV as u32;
                self.env_at = self.table.low / 16;
                unsafe { ((self.table.map + self.table.low as usize) as *mut Env).write(e.clone()) };
                self.env_last = Some(Box::new(e));
                self.stats.envs += 1;
            }
        }
        if self.dirty & D_MVP != 0 {
            self.mvp = mul(&self.proj.top, &self.mv.top);
            self.sent_mv = self.mv.top;
            self.sent_proj = self.proj.top;
        }
        let m = &self.mv.top;
        let u = self.st.uv[1];
        let t = &self.tex[1].top;
        let mut uv1 = [t[0] * u[0] + t[4] * u[1] + t[12], t[1] * u[0] + t[5] * u[1] + t[13]];
        // Glowing eyes ask for a light far outside the light picture; with GL_CLAMP that is its edge, mixed with the border.
        if uv1.iter().any(|x| !(0. ..=1.).contains(x))
            && let Some(p) = self.textures.get(&self.st.bound[1]).map(|t| t.params)
        {
            for (x, w) in uv1.iter_mut().zip([p.wrap_s, p.wrap_t]) {
                if w == 0x2900 {
                    *x = x.clamp(0., 1.);
                }
            }
        }
        let r = Record {
            mvp: self.mvp,
            eye: [[m[0], m[4], m[8], m[12]], [m[1], m[5], m[9], m[13]], [m[2], m[6], m[10], m[14]]],
            color: unorm(self.st.color),
            env: self.env_at,
            tex: self.live[0].unwrap_or(0) | self.live[1].unwrap_or(0) << 16,
            uv1: half(uv1[0]) as u32 | (half(uv1[1]) as u32) << 16,
        };
        self.record = self.table.records;
        unsafe { ((self.table.map + self.record as usize * RECORD as usize) as *mut Record).write(r) };
        self.table.records += 1;
        self.stats.records += 1;
        self.dirty &= !(D_ENV | D_RECORD | D_MVP);
    }

    // ---- shader programs

    /// Drawing with a GLSL program: attributes from the generic arrays (or the old ones) by location.
    fn draw_program(&mut self, mode: u32, first: u32, count: u32, index: Option<(u32, usize, i32)>) {
        let Some((s, n, close)) = shape(mode, count) else { return };
        if self.compiling.is_some() || close {
            crate::api::once("line loops and display lists with a shader program");
            return;
        }
        if self.pass != Some(self.fbo) {
            self.begin_pass();
        }
        let Some(p) = self.program_setup() else { return };
        if self.pass != Some(self.fbo) {
            self.begin_pass();
        }
        // The game's and the packs' own programs know nothing of the vignette.
        self.unshaded |= self.shade.is_some() && self.fbo == 0;
        let mut k = self.base_key();
        let (topology, class) = Gl::class(s);
        k.class = class;
        k.program = self.program;
        k.fragment = p.variant;
        let mut start = first;
        let mut slots: Vec<(u32, u32, usize)> = vec![]; // buffer, stride, lowest address
        let from: [Pointer; 8] = std::array::from_fn(|i| self.arrays.get(p.sources[i] as usize).copied().unwrap_or(self.generic[i]));
        for i in 0..8 {
            if p.attributes & 1 << i == 0 {
                continue;
            }
            let a = &from[i];
            let a = if a.on { *a } else { continue };
            let own = p.sources[i] >= 6;
            let stride = if a.stride == 0 { bytes(&a) } else { a.stride };
            let slot = slots.iter().position(|x| x.0 == a.buffer && x.1 == stride && a.at.abs_diff(x.2) < stride as usize).unwrap_or_else(|| {
                slots.push((a.buffer, stride, a.at));
                slots.len() - 1
            });
            slots[slot].2 = slots[slot].2.min(a.at);
            k.attrs[i] = Attr { format: generic(&a, own && self.generic_integer >> i & 1 != 0, if own { self.generic_normal >> i & 1 != 0 } else { matches!(p.sources[i], 1 | 2) }) as u16, offset: 0, slot: slot as u8, on: true };
        }
        for i in 0..8 {
            if k.attrs[i].on {
                k.attrs[i].offset = (from[i].at - slots[k.attrs[i].slot as usize].2) as u16;
            }
        }
        if slots.len() > 4 {
            crate::api::once("more than 4 vertex buffers for one draw");
            return;
        }
        if slots.iter().any(|s| s.1 == 0 || s.1 > 2048) || k.attrs.iter().any(|a| a.on && a.offset > 2047) {
            crate::api::once("vertices of more than 2048 bytes");
            return;
        }
        if !self.s.d.limits.scaled && k.attrs.iter().any(|a| a.on && matches!(a.format as i32, VK_FORMAT_R8_USCALED | VK_FORMAT_R8G8_USCALED | VK_FORMAT_R8G8B8A8_USCALED | VK_FORMAT_R8G8B8A8_SSCALED | VK_FORMAT_R16_SSCALED | VK_FORMAT_R16G16_SSCALED | VK_FORMAT_R16G16B16A16_SSCALED)) {
            crate::api::once("whole numbers as decimals for a shader program on this graphics card");
            return;
        }
        for (i, &(buffer, stride, low)) in slots.iter().enumerate() {
            let end = (0..8).filter(|&j| k.attrs[j].on && k.attrs[j].slot as usize == i).map(|j| k.attrs[j].offset as usize + bytes(&from[j]) as usize).max().unwrap_or(0);
            if buffer != 0 && index.is_none() && !self.holds(buffer, low, stride as usize, first, n, end) || buffer == 0 && low < 1 << 16 {
                return;
            }
        }
        if let Some((kind, at, _)) = index
            && self.indices(kind, at, n).is_none()
        {
            return;
        }
        let mut binds = vec![];
        for (i, &(buffer, stride, low)) in slots.iter().enumerate() {
            k.strides[i] = stride as u16;
            if buffer != 0 {
                let Some((vk, offset)) = self.gl_buffer(buffer) else { return };
                binds.push(Cmd::Vertices { slot: i as u32, buffer: vk, offset: offset + low as u64 });
            } else if index.is_none() {
                let size = n as u64 * stride as u64;
                let q = self.frame.take(&self.s.d, size, 16);
                unsafe { std::ptr::copy_nonoverlapping(low.wrapping_add((first as i32 as isize * stride as isize) as usize) as *const u8, q.map, size as usize) };
                binds.push(Cmd::Vertices { slot: i as u32, buffer: q.buffer, offset: q.offset });
                start = 0;
            } else {
                crate::api::once("indexed drawing from the game's memory with a shader program");
                return;
            }
        }
        let i = self.pipe_for(k, p.modules, p.layout);
        self.last = (!0, !0);
        self.sync_dynamic_all();
        let c = &mut self.frame.cmds;
        c.push(Cmd::Pipe(i));
        c.push(Cmd::Topology(topology));
        c.push(Cmd::Set { layout: p.layout, set: p.set, dynamic: p.dynamic });
        c.extend(binds);
        self.sent.pipe = !0;
        self.sent.topology = 255;
        self.sent.vertices = 0;
        self.dirty |= D_ALL;
        self.stats.draws += 1;
        if let Some((kind, at, base)) = index {
            let size = if kind == 0x1405 { 4 } else { 2 };
            let (buffer, offset, count, wide) = if kind == 0x1401 || s == Shape::Quads || at % size != 0 {
                // Written out as separate triangles, or as larger numbers.
                let Some(p) = self.indices(kind, at, n) else { return };
                let read = |i: u32| unsafe {
                    match kind {
                        0x1401 => *p.add(i as usize) as u32,
                        0x1403 => (p as *const u16).add(i as usize).read_unaligned() as u32,
                        _ => (p as *const u32).add(i as usize).read_unaligned(),
                    }
                };
                let all: Vec<u32> = if s == Shape::Quads { (0..n / 4).flat_map(|q| [3, 0, 2, 0, 1, 2].map(|c| read(q * 4 + c))).collect() } else { (0..n).map(read).collect() };
                let q = self.frame.take(&self.s.d, all.len() as u64 * 4, 16);
                unsafe { std::ptr::copy_nonoverlapping(all.as_ptr() as *const u8, q.map, all.len() * 4) };
                (q.buffer, q.offset, all.len() as u32, true)
            } else if self.index_buffer != 0 {
                let Some((b, o)) = self.gl_buffer(self.index_buffer) else { return };
                (b, o + at as u64, n, size == 4)
            } else {
                let q = self.frame.take(&self.s.d, n as u64 * 4, 16);
                unsafe { std::ptr::copy_nonoverlapping(at as *const u8, q.map, n as usize * size) };
                (q.buffer, q.offset, n, size == 4)
            };
            self.sent.indices = 0;
            self.frame.cmds.push(Cmd::Indices { buffer, offset, wide });
            self.frame.cmds.push(Cmd::DrawIndexed { first: 0, count, base, record: 0 });
        } else {
            self.emit(s, start, n);
        }
        // The bindless table takes its place again for ordinary drawing.
        self.frame.cmds.push(Cmd::Bindless);
        self.push_base();
    }

    fn sync_dynamic_all(&mut self) {
        self.dirty |= D_DEPTH | D_RASTER | D_VIEW;
        self.sync_dynamic();
    }
}

fn generic(p: &Pointer, integer: bool, normal: bool) -> i32 {
    let n = p.size.clamp(1, 4) as usize - 1;
    match (p.kind, integer, normal) {
        (0x1406, ..) => [VK_FORMAT_R32_SFLOAT, VK_FORMAT_R32G32_SFLOAT, VK_FORMAT_R32G32B32_SFLOAT, VK_FORMAT_R32G32B32A32_SFLOAT][n],
        (0x1401, false, true) => [VK_FORMAT_R8_UNORM, VK_FORMAT_R8G8_UNORM, VK_FORMAT_R8G8B8A8_UNORM, VK_FORMAT_R8G8B8A8_UNORM][n],
        (0x1401, true, _) => [VK_FORMAT_R8_UINT, VK_FORMAT_R8G8_UINT, VK_FORMAT_R8G8B8A8_UINT, VK_FORMAT_R8G8B8A8_UINT][n],
        (0x1401, ..) => [VK_FORMAT_R8_USCALED, VK_FORMAT_R8G8_USCALED, VK_FORMAT_R8G8B8A8_USCALED, VK_FORMAT_R8G8B8A8_USCALED][n],
        (0x1400, _, true) => VK_FORMAT_R8G8B8A8_SNORM,
        (0x1400, ..) => VK_FORMAT_R8G8B8A8_SSCALED,
        (0x1403, false, true) => [VK_FORMAT_R16_UNORM, VK_FORMAT_R16G16_UNORM, VK_FORMAT_R16G16B16A16_UNORM, VK_FORMAT_R16G16B16A16_UNORM][n],
        (0x1403, true, _) => [VK_FORMAT_R16_UINT, VK_FORMAT_R16G16_UINT, VK_FORMAT_R16G16B16A16_UINT, VK_FORMAT_R16G16B16A16_UINT][n],
        (0x1402, false, false) => [VK_FORMAT_R16_SSCALED, VK_FORMAT_R16G16_SSCALED, VK_FORMAT_R16G16B16A16_SSCALED, VK_FORMAT_R16G16B16A16_SSCALED][n],
        (0x1402, true, _) => [VK_FORMAT_R16_SINT, VK_FORMAT_R16G16_SINT, VK_FORMAT_R16G16B16A16_SINT, VK_FORMAT_R16G16B16A16_SINT][n],
        (0x1405, ..) => [VK_FORMAT_R32_UINT, VK_FORMAT_R32G32_UINT, VK_FORMAT_R32G32B32_UINT, VK_FORMAT_R32G32B32A32_UINT][n],
        (0x1404, ..) => [VK_FORMAT_R32_SINT, VK_FORMAT_R32G32_SINT, VK_FORMAT_R32G32B32_SINT, VK_FORMAT_R32G32B32A32_SINT][n],
        _ => VK_FORMAT_R32G32B32A32_SFLOAT,
    }
}

#[inline]
pub fn snorm(n: [f32; 3]) -> u32 {
    let b = |x: f32| (x * 127.) as i8 as u8 as u32;
    b(n[0]) | b(n[1]) << 8 | b(n[2]) << 16
}
#[inline]
pub fn unorm(c: [f32; 4]) -> u32 {
    let b = |x: f32| (x.clamp(0., 1.) * 255. + 0.5) as u32;
    b(c[0]) | b(c[1]) << 8 | b(c[2]) << 16 | b(c[3]) << 24
}

/// The same as `Env` and `Record` in shaders/common.glsl.
#[repr(C)]
#[derive(PartialEq, Clone)]
pub struct Env {
    texm: [Mat; 3],
    fog_color: [f32; 4],
    fog: [f32; 4],
    ambient: [f32; 4],
    lights: [[[f32; 4]; 3]; 2],
    env_color: [[f32; 4]; 3],
    combine: [[u32; 4]; 3],
    planes: [[f32; 4]; 4],
    modes: [u32; 4],
    normal: [f32; 4],
    uv: [f32; 4],
    more: [u32; 4],
}
const ENV: u64 = size_of::<Env>() as u64;
#[repr(C)]
struct Record {
    mvp: Mat,
    eye: [[f32; 4]; 3],
    color: u32,
    env: u32,
    tex: u32,
    uv1: u32,
}
const _: () = assert!(size_of::<Record>() == RECORD as usize && ENV % 16 == 0);
