//! Textures and renderbuffers: images, samplers, uploads, reading back.
use crate::device::*;
use crate::frame::*;
use crate::gl::*;
use crate::math::half;
use crate::vk::*;
use std::ptr::null;

#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)]
pub struct Params {
    pub min: u16,
    pub mag: u16,
    pub wrap_s: u16,
    pub wrap_t: u16,
    pub max_level: u16,
    pub base_level: u16,
    pub max_lod: i32,
    pub min_lod: i32,
    pub bias: i32,
    pub aniso: u32,
    pub compare: bool,
}

pub struct Texture {
    pub params: Params,
    pub image: Image,
    pub layout: VkImageLayout,
    /// Last frame that drew with it or into it.
    pub used: u64,
    pub levels: Vec<(u32, u32)>,
    pub internal: u32,
    /// Table entries by sampler setting. Switching filters back and forth must not cost new entries.
    pub slots: Vec<(Params, u32)>,
    pub slot: Option<u32>,
    /// Parts written since the last barrier, level by level. Copies onto the same place could overtake each other.
    pub fresh: Vec<(u32, Area)>,
    /// How solid the dots of the biggest level are, while that is known: small pictures that came in one piece.
    pub holes: Option<Holes>,
}

pub struct Holes {
    pub w: u32,
    pub h: u32,
    pub alpha: Vec<u8>,
    /// What is left of each body part with this picture, without its empty faces and with the rest cut to size as well,
    /// see `Gl::left`; and which store of parts that is about.
    pub left: [Vec<u32>; 2],
    /// Which of them are closed boxes without a see-through dot: 1 yes, 2 no, 0 not looked at yet.
    pub solid: Vec<u8>,
    pub store: u32,
    /// The frame that drew parts cut to this picture, so that their glow is cut the same way.
    pub cut: u64,
}
impl Holes {
    /// The dots between these places (counted in dots) that can be seen lie in here: from and to, across and down.
    /// None when there are none.
    pub fn seen(&self, u: [f32; 2], v: [f32; 2]) -> Option<[f32; 4]> {
        let Some([x0, x1, y0, y1]) = self.dots(u, v) else { return Some([f32::MIN, f32::MAX, f32::MIN, f32::MAX]) };
        let mut b = [usize::MAX, 0, usize::MAX, 0];
        for y in y0..y1 {
            let row = &self.alpha[y * self.w as usize..];
            for x in (x0..x1).filter(|&x| row[x] != 0) {
                b = [b[0].min(x), b[1].max(x + 1), b[2].min(y), b[3].max(y + 1)];
            }
        }
        (b[1] > 0).then(|| b.map(|x| x as f32))
    }
    /// Every dot between these places is fully solid.
    pub fn full(&self, u: [f32; 2], v: [f32; 2]) -> bool {
        self.dots(u, v).is_some_and(|[x0, x1, y0, y1]| (y0..y1).all(|y| self.alpha[y * self.w as usize..][x0..x1].iter().all(|&a| a == 255)))
    }
    /// The dots a face shows: from and to, across and down. None when it goes past the edge, which repeats the picture, or
    /// is as thin as a line.
    fn dots(&self, u: [f32; 2], v: [f32; 2]) -> Option<[usize; 4]> {
        let d = [(u[0] + 0.01).floor(), (u[1] - 0.01).ceil(), (v[0] + 0.01).floor(), (v[1] - 0.01).ceil()];
        (d[0] >= 0. && d[2] >= 0. && d[1] <= self.w as f32 && d[3] <= self.h as f32 && d[1] > d[0] && d[3] > d[2]).then(|| d.map(|x| x as usize))
    }
}
impl Texture {
    pub fn new(_id: u32) -> Texture {
        Texture {
            params: Params { min: 0x2702, mag: 0x2601, wrap_s: 0x2901, wrap_t: 0x2901, max_level: 1000, base_level: 0, max_lod: 1000 << 8, min_lod: -(1000 << 8), bias: 0, aniso: 1, compare: false },
            image: Image::default(),
            layout: VK_IMAGE_LAYOUT_UNDEFINED,
            used: 0,
            levels: vec![],
            internal: 0x8058,
            slots: vec![],
            slot: None,
            fresh: vec![],
            holes: None,
        }
    }
    /// Notes a write. True when something is there already that must be finished first.
    fn touch(&mut self, level: u32, a: Area) -> bool {
        let over = |b: &(u32, Area)| (b.0 == level || b.0 == !0 || level == !0) && a.x < b.1.x + b.1.w && b.1.x < a.x + a.w && a.y < b.1.y + b.1.h && b.1.y < a.y + a.h;
        let wait = self.fresh.len() >= 64 || self.fresh.iter().any(over);
        if wait {
            self.fresh.clear();
        }
        self.fresh.push((level, a));
        wait
    }
}

pub struct Slots {
    pub free: Vec<u32>,
}
impl Slots {
    pub fn new(n: u32) -> Slots {
        Slots { free: (0..n).rev().collect() }
    }
}

const READ: VkImageLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
const WRITE: VkImageLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;

/// Bytes per pixel of what the game hands over, 0 when unknown.
fn pixel(format: u32, kind: u32) -> usize {
    let n = match format {
        0x1908 | 0x80E1 => 4,                            // RGBA, BGRA
        0x1907 | 0x80E0 => 3,                            // RGB, BGR
        0x190A | 0x8227 => 2,                            // LUMINANCE_ALPHA, RG
        0x1903 | 0x1906 | 0x1909 | 0x1902 | 0x80E2 => 1, // RED, ALPHA, LUMINANCE, DEPTH, INTENSITY
        0x84F9 => 1,                                     // DEPTH_STENCIL
        _ => return 0,
    };
    match kind {
        0x1401 | 0x1400 => n,
        0x8367 | 0x8035 | 0x84FA => 4, // UNSIGNED_INT_8_8_8_8_REV, UNSIGNED_INT_8_8_8_8, UNSIGNED_INT_24_8
        0x1403 | 0x1402 | 0x140B => n * 2,
        0x1406 | 0x1405 | 0x1404 => n * 4,
        _ => 0,
    }
}

impl Store {
    /// How many bytes of the game's memory a picture of `w` x `h` reaches over.
    pub fn end(&self, w: i32, h: i32, format: u32, kind: u32) -> usize {
        let size = pixel(format, kind);
        if w <= 0 || h <= 0 || size == 0 {
            return 0;
        }
        let row = (if self.row != 0 { self.row as usize } else { w as usize } * size).next_multiple_of(self.align.max(1) as usize);
        (self.skip_rows as usize + h as usize - 1).saturating_mul(row).saturating_add((self.skip_pixels as usize + w as usize) * size)
    }
}

pub fn image_format(internal: u32, depth: VkFormat) -> VkFormat {
    match internal {
        0x1902 | 0x81A5 | 0x81A6 | 0x81A7 | 0x84F9 | 0x88F0 | 0x8CAC | 0x8CAD => depth,
        0x881A | 0x881B => VK_FORMAT_R16G16B16A16_SFLOAT,
        0x8814 | 0x8815 => VK_FORMAT_R32G32B32A32_SFLOAT,
        0x8C3A => VK_FORMAT_B10G11R11_UFLOAT_PACK32,
        _ => VK_FORMAT_B8G8R8A8_UNORM,
    }
}

/// Bytes per pixel on the card.
fn card_pixel(f: VkFormat) -> usize {
    match f {
        VK_FORMAT_R16G16B16A16_SFLOAT => 8,
        VK_FORMAT_R32G32B32A32_SFLOAT => 16,
        _ => 4,
    }
}
/// A float with `mantissa` bits, five for the exponent and no sign, as in B10G11R11.
fn small_float(x: f32, mantissa: u32) -> u32 {
    (half(x.max(0.)) as u32 & 0x7fff) >> (10 - mantissa)
}
fn from_half(h: u32) -> f32 {
    let (e, m) = (h >> 10 & 31, (h & 1023) as f32 / 1024.);
    let v = match e {
        0 => m / 16384.,
        31 => if m == 0. { f32::INFINITY } else { 0. },
        _ => (1. + m) * 2f32.powi(e as i32 - 15),
    };
    if h & 0x8000 != 0 { -v } else { v }
}
/// R, G, B, A to the bytes of a floating-point picture.
fn encode(v: [f32; 4], f: VkFormat, to: &mut [u8]) {
    match f {
        VK_FORMAT_R16G16B16A16_SFLOAT => to.chunks_exact_mut(2).zip(v).for_each(|(t, v)| t.copy_from_slice(&half(v).to_le_bytes())),
        VK_FORMAT_R32G32B32A32_SFLOAT => to.chunks_exact_mut(4).zip(v).for_each(|(t, v)| t.copy_from_slice(&v.to_le_bytes())),
        _ => to.copy_from_slice(&(small_float(v[0], 6) | small_float(v[1], 6) << 11 | small_float(v[2], 5) << 22).to_le_bytes()),
    }
}
/// And back to B, G, R, A of one byte each.
fn decode(p: &[u8], f: VkFormat) -> [u8; 4] {
    let word = |i: usize| u32::from_le_bytes(p[i * 4..i * 4 + 4].try_into().unwrap());
    let v = match f {
        VK_FORMAT_R16G16B16A16_SFLOAT => core::array::from_fn(|i| from_half(u16::from_le_bytes([p[i * 2], p[i * 2 + 1]]) as u32)),
        VK_FORMAT_R32G32B32A32_SFLOAT => core::array::from_fn(|i| f32::from_bits(word(i))),
        _ => [from_half((word(0) & 0x7ff) << 4), from_half((word(0) >> 11 & 0x7ff) << 4), from_half((word(0) >> 22) << 5), 1.],
    };
    [v[2], v[1], v[0], v[3]].map(|x| (x.clamp(0., 1.) * 255. + 0.5) as u8)
}
fn is_float(f: VkFormat) -> bool {
    matches!(f, VK_FORMAT_R16G16B16A16_SFLOAT | VK_FORMAT_R32G32B32A32_SFLOAT | VK_FORMAT_B10G11R11_UFLOAT_PACK32)
}
/// What lies inside a picture of `w` x `h`; none when nothing does.
fn inside(a: Area, w: i32, h: i32) -> Option<Area> {
    let (x0, y0) = (a.x.max(0) as i64, a.y.max(0) as i64);
    let (x1, y1) = ((a.x as i64 + a.w as i64).min(w as i64), (a.y as i64 + a.h as i64).min(h as i64));
    (x1 > x0 && y1 > y0).then(|| Area { x: x0 as i32, y: y0 as i32, w: (x1 - x0) as i32, h: (y1 - y0) as i32 })
}
fn level_size(i: &Image, level: u32) -> (i32, i32) {
    ((i.w >> level).max(1) as i32, (i.h >> level).max(1) as i32)
}

/// One pixel to B, G, R, A.
#[inline]
fn bgra(p: &[u8], format: u32, kind: u32) -> [u8; 4] {
    let mut v = [0u8; 4];
    let n = match kind {
        0x1401 => p.len().min(4),
        0x8367 => 4,
        0x8035 => {
            v = [p[3], p[2], p[1], p[0]];
            0
        }
        // The upper byte of sixteen bits.
        0x1403 => {
            for (v, p) in v.iter_mut().zip(p.chunks_exact(2)) {
                *v = p[1];
            }
            0
        }
        0x1406 => {
            let n = (p.len() / 4).min(4);
            for i in 0..n {
                v[i] = (f32::from_le_bytes(p[i * 4..i * 4 + 4].try_into().unwrap()).clamp(0., 1.) * 255. + 0.5) as u8;
            }
            0
        }
        _ => 0,
    };
    v[..n].copy_from_slice(&p[..n]);
    match format {
        0x80E1 => v,
        0x1908 => [v[2], v[1], v[0], v[3]],
        0x1907 => [v[2], v[1], v[0], 255],
        0x80E0 => [v[0], v[1], v[2], 255],
        0x1909 => [v[0], v[0], v[0], 255],
        0x190A => [v[0], v[0], v[0], v[1]],
        0x1906 => [255, 255, 255, v[0]], // alone it only changes the alpha
        0x80E2 => [v[0]; 4],
        0x1903 => [0, 0, v[0], 255],
        _ => [0, v[1], v[0], 255],
    }
}

impl Gl {
    /// The texture bound to the active unit.
    pub fn bound(&mut self) -> &mut Texture {
        let id = self.st.bound[self.st.unit];
        self.textures.entry(id).or_insert_with(|| Texture::new(id))
    }

    pub fn sampler(&mut self, p: Params, levels: u32) -> VkSampler {
        let mut p = p;
        p.max_level = p.max_level.min(levels.saturating_sub(1) as u16);
        if let Some(&s) = self.samplers.get(&p) {
            return s;
        }
        // Cards allow about 4000. Only a setting that changes all the time comes near; then an older one has to do.
        if self.samplers.len() >= 2000
            && let Some((_, &s)) = self.samplers.iter().find(|(q, _)| (q.min, q.mag, q.wrap_s, q.wrap_t, q.compare) == (p.min, p.mag, p.wrap_s, p.wrap_t, p.compare)).or_else(|| self.samplers.iter().next())
        {
            return s;
        }
        let d = &self.s.d;
        let near = |x: u16| if matches!(x, 0x2600 | 0x2700 | 0x2702) { VK_FILTER_NEAREST } else { VK_FILTER_LINEAR };
        let wrap = |x: u16| match x {
            // The old GL_CLAMP: the coordinate stops at 1, where a smooth filter mixes the edge half and half with the border.
            0x2900 if near(p.mag) == VK_FILTER_LINEAR => VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER,
            0x812F | 0x2900 => VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE,
            0x812D => VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER,
            0x8370 => VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT,
            _ => VK_SAMPLER_ADDRESS_MODE_REPEAT,
        };
        let mips = p.min >= 0x2700;
        let aniso = (p.aniso as f32).min(d.limits.max_anisotropy);
        // 0.25 lets magnification still be told apart when there is one level only.
        let max = if mips { (p.max_lod as f32 / 256.).min(p.max_level as f32).max(0.) } else { 0.25 };
        let info = VkSamplerCreateInfo {
            sType: VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO,
            magFilter: near(p.mag),
            minFilter: near(p.min),
            mipmapMode: if p.min >= 0x2702 { VK_SAMPLER_MIPMAP_MODE_LINEAR } else { VK_SAMPLER_MIPMAP_MODE_NEAREST },
            addressModeU: wrap(p.wrap_s),
            addressModeV: wrap(p.wrap_t),
            addressModeW: VK_SAMPLER_ADDRESS_MODE_REPEAT,
            mipLodBias: (p.bias as f32 / 256.).clamp(-15., 15.),
            anisotropyEnable: (aniso > 1.) as u32,
            maxAnisotropy: aniso.max(1.),
            compareEnable: p.compare as u32,
            compareOp: VK_COMPARE_OP_LESS_OR_EQUAL,
            minLod: (p.min_lod as f32 / 256.).clamp(0., max),
            maxLod: max,
            ..Default::default()
        };
        let mut s = 0;
        check(unsafe { d.f.createSampler(d.device, &info, null(), &mut s) }, "sampler");
        self.samplers.insert(p, s);
        s
    }

    /// Number in the texture table for drawing; 0..n. None when the texture has no picture.
    pub fn slot(&mut self, id: u32) -> Option<u32> {
        let t = self.textures.get_mut(&id)?;
        if let Some(s) = t.slot {
            return Some(s);
        }
        if t.image.image == 0 {
            return None;
        }
        if let Some(x) = t.slots.iter().find(|x| x.0 == t.params) {
            t.slot = Some(x.1);
            return t.slot;
        }
        let (p, levels, view) = (t.params, t.image.levels, t.image.view);
        // A setting that keeps changing must not use up the table.
        let spare = if t.slots.len() >= 8 { std::mem::take(&mut t.slots) } else { vec![] };
        for s in spare {
            self.later(Old::Slot(s.1));
        }
        let sampler = self.sampler(p, levels);
        let Some(slot) = self.slots.free.pop() else {
            crate::api::once("so many textures at once; some are missing");
            return None;
        };
        let i = VkDescriptorImageInfo { sampler, imageView: view, imageLayout: READ };
        let w = VkWriteDescriptorSet {
            sType: VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET,
            dstSet: self.s.pipes.textures,
            dstArrayElement: slot,
            descriptorCount: 1,
            descriptorType: VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,
            pImageInfo: &i,
            ..Default::default()
        };
        unsafe { self.s.d.f.updateDescriptorSets(self.s.d.device, 1, &w, 0, null()) };
        let t = self.textures.get_mut(&id).unwrap();
        t.slots.push((p, slot));
        t.slot = Some(slot);
        t.slot
    }

    /// Lets go of the picture; the card may still be using it.
    pub fn drop_picture(&mut self, texture: bool, id: u32) {
        if let Some(f) = self.pass.and_then(|f| self.fbos.get(&f))
            && [f.color, f.depth].contains(&Some((texture, id)))
        {
            self.end_pass();
        }
        let t = if texture { self.textures.get_mut(&id) } else { self.renderbuffers.get_mut(&id) };
        let Some(t) = t else { return };
        let i = std::mem::take(&mut t.image);
        t.layout = VK_IMAGE_LAYOUT_UNDEFINED;
        t.fresh.clear();
        t.holes = None;
        t.slot = None;
        let slots = std::mem::take(&mut t.slots);
        if i.image != 0 {
            self.later(Old::Image(i));
        }
        for s in slots {
            self.later(Old::Slot(s.1));
        }
    }

    /// Gives the texture an image with room for `levels` levels, keeping what it had.
    fn picture(&mut self, id: u32, levels: u32) {
        let Some(t) = self.textures.get(&id) else { return };
        let Some(&(w, h)) = t.levels.first() else { return };
        let format = image_format(t.internal, self.s.d.depth_format);
        let old = t.image;
        if old.image != 0 && (old.w, old.h, old.format) == (w, h, format) && (old.levels >= levels || depth_format(format)) {
            return;
        }
        if w == 0 || h == 0 {
            return;
        }
        let depth = depth_format(format);
        let usage = VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | if depth { VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT } else { VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT };
        let most = 32 - w.max(h).leading_zeros();
        let new = unsafe { self.s.d.image(format, w, h, levels.min(most), usage) };
        if new.image == 0 {
            return;
        }
        let keep = old.image != 0 && (old.w, old.h, old.format) == (w, h, format);
        if keep {
            self.settle(true, id, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            let a = aspects(format);
            self.end_pass();
            self.frame.cmds.push(Cmd::Barrier { image: new.image, aspects: a, from: VK_IMAGE_LAYOUT_UNDEFINED, to: WRITE });
            for l in 0..old.levels {
                let area = Area { x: 0, y: 0, w: (w >> l).max(1) as i32, h: (h >> l).max(1) as i32 };
                self.frame.cmds.push(Cmd::CopyImage { from: old.image, to: new.image, area, x: 0, y: 0, from_level: l, level: l });
            }
        }
        self.drop_picture(true, id);
        let serial = self.serial;
        let t = self.textures.get_mut(&id).unwrap();
        t.image = new;
        if keep {
            t.layout = WRITE;
            t.used = serial;
            t.fresh.push((!0, Area { x: 0, y: 0, w: w as i32, h: h as i32 }));
        } else {
            t.used = 0;
        }
        self.dirty |= D_TEX;
    }

    /// Brings an image into a layout inside the frame's main stream. Drawing is interrupted when needed.
    pub fn settle(&mut self, texture: bool, id: u32, to: VkImageLayout) {
        if texture && self.textures.get(&id).is_some_and(|t| t.image.image == 0 && !t.levels.is_empty()) {
            self.picture(id, 1);
        }
        let serial = self.serial;
        let Some(t) = (if texture { self.textures.get_mut(&id) } else { self.renderbuffers.get_mut(&id) }) else { return };
        if t.image.image == 0 {
            return;
        }
        if to != READ && to != VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL {
            t.holes = None; // about to be drawn or copied into
        }
        let a = aspects(t.image.format);
        let image = t.image.image;
        if t.layout == WRITE && t.used != serial {
            // Written by the uploads before this frame's drawing.
            self.frame.pre.push(Cmd::Barrier { image, aspects: a, from: WRITE, to: READ });
            t.layout = READ;
            t.fresh.clear();
        }
        t.used = serial;
        if t.layout == to {
            return;
        }
        let from = t.layout;
        t.layout = to;
        t.fresh.clear();
        if to != READ {
            // It may still be bound for drawing: the next draw brings it back.
            self.dirty |= D_TEX;
        }
        self.end_pass();
        self.frame.cmds.push(Cmd::Barrier { image, aspects: a, from, to });
    }

    /// Before drawing with it. The quick way out is the normal case.
    #[inline]
    pub fn sample(&mut self, id: u32) {
        let serial = self.serial;
        if let Some(t) = self.textures.get_mut(&id)
            && t.layout == READ
        {
            t.used = serial;
            return;
        }
        self.settle(true, id, READ);
    }

    /// `glTexImage2D`
    pub unsafe fn tex_image(&mut self, level: u32, internal: u32, w: u32, h: u32, format: u32, kind: u32, data: *const u8) {
        let id = self.st.bound[self.st.unit];
        let depth = self.s.d.depth_format;
        if level > 15 || w.max(h) > self.s.d.limits.max_size {
            self.error = 0x501;
            return;
        }
        let t = self.bound();
        if level == 0 {
            let same = t.levels.first() == Some(&(w, h)) && image_format(internal, depth) == image_format(t.internal, depth) && t.image.image != 0;
            t.internal = internal;
            if !same {
                t.levels.clear();
                self.drop_picture(true, id);
                self.dirty |= D_TEX;
            }
        }
        let t = self.bound();
        let l = level as usize;
        if t.levels.len() <= l {
            t.levels.resize(l + 1, (0, 0));
        }
        t.levels[l] = (w, h);
        if !data.is_null() {
            unsafe { self.tex_sub_image(level, 0, 0, w, h, format, kind, data) };
        }
    }

    /// `glTexSubImage2D`
    pub unsafe fn tex_sub_image(&mut self, level: u32, x: u32, y: u32, w: u32, h: u32, format: u32, kind: u32, data: *const u8) {
        let id = self.st.bound[self.st.unit];
        if w == 0 || h == 0 || data.is_null() {
            return;
        }
        let size = pixel(format, kind);
        if size == 0 {
            crate::api::once(&format!("texture data of the kind {format:#x}/{kind:#x}"));
            return;
        }
        let t = self.bound();
        // All levels at once when the game has said how many there will be.
        let told = t.params.max_level as u32 + 1;
        let want = (t.levels.len() as u32).max(level + 1).max(if told <= 16 { told } else { 1 });
        self.picture(id, want);
        let t = &self.textures[&id];
        if t.image.image == 0 || level >= t.image.levels {
            return;
        }
        let (lw, lh) = ((t.image.w >> level).max(1), (t.image.h >> level).max(1));
        if x as u64 + w as u64 > lw as u64 || y as u64 + h as u64 > lh as u64 {
            self.error = 0x501;
            return;
        }
        let to = t.image.format;
        if depth_format(to) {
            return;
        }
        let row = if self.unpack.row != 0 { self.unpack.row } else { w } as usize * size;
        let row = row.next_multiple_of(self.unpack.align.max(1) as usize);
        let from = unsafe { data.add(self.unpack.skip_rows as usize * row + self.unpack.skip_pixels as usize * size) };
        let n = card_pixel(to);
        let p = self.frame.take(&self.s.d, w as u64 * h as u64 * n as u64, 16);
        unsafe {
            for j in 0..h as usize {
                let src = std::slice::from_raw_parts(from.add(j * row), w as usize * size);
                let dst = std::slice::from_raw_parts_mut(p.map.add(j * w as usize * n), w as usize * n);
                if is_float(to) {
                    for (d, s) in dst.chunks_exact_mut(n).zip(src.chunks_exact(size)) {
                        let c = if kind == 0x1406 {
                            let f = |i: usize| s.get(i * 4..i * 4 + 4).map_or(0., |b| f32::from_le_bytes(b.try_into().unwrap()));
                            match format {
                                0x80E1 => [f(2), f(1), f(0), f(3)],
                                0x80E0 => [f(2), f(1), f(0), 1.],
                                0x1908 => [f(0), f(1), f(2), f(3)],
                                0x1909 => [f(0), f(0), f(0), 1.],
                                0x190A => [f(0), f(0), f(0), f(1)],
                                0x1906 => [1., 1., 1., f(0)],
                                0x80E2 => [f(0); 4],
                                _ => [f(0), f(1), f(2), 1.],
                            }
                        } else {
                            let b = bgra(s, format, kind).map(|x| x as f32 / 255.);
                            [b[2], b[1], b[0], b[3]]
                        };
                        encode(c, to, d);
                    }
                } else if size == 4 && format == 0x80E1 && kind != 0x8035 {
                    dst.copy_from_slice(src);
                } else if size == 4 && format == 0x1908 && kind != 0x8035 {
                    for (d, s) in dst.chunks_exact_mut(4).zip(src.chunks_exact(4)) {
                        let v = u32::from_le_bytes(s.try_into().unwrap());
                        d.copy_from_slice(&(v & 0xff00ff00 | v >> 16 & 0xff | (v & 0xff) << 16).to_le_bytes());
                    }
                } else {
                    for (d, s) in dst.chunks_exact_mut(4).zip(src.chunks_exact(size)) {
                        d.copy_from_slice(&bgra(s, format, kind));
                    }
                }
            }
        }
        let image = self.write(id);
        let up = Cmd::Upload { from: p.buffer, offset: p.offset, row: 0, image, level, x, y, w, h, aspects: VK_IMAGE_ASPECT_COLOR_BIT };
        self.put(id, level, Area { x: x as i32, y: y as i32, w: w as i32, h: h as i32 }, up);
        if level == 0 {
            let known = (w, h) == (lw, lh) && w as u64 * h as u64 <= 1 << 18 && size == 4 && matches!(format, 0x80E1 | 0x1908) && kind != 0x8035;
            // The last byte of a dot.
            let line = |j: usize| unsafe { std::slice::from_raw_parts(from.add(j * row), w as usize * 4) }.chunks_exact(4).map(|x| x[3]);
            let holes = known.then(|| Holes { w, h, alpha: (0..h as usize).flat_map(line).collect(), left: Default::default(), solid: vec![], store: 0, cut: 0 });
            self.textures.get_mut(&id).unwrap().holes = holes;
        }
    }

    /// Makes the texture writable: before the frame's drawing when this frame has not used it yet, else in between.
    fn write(&mut self, id: u32) -> VkImage {
        let serial = self.serial;
        let t = self.textures.get_mut(&id).unwrap();
        let image = t.image.image;
        if t.used == serial {
            self.settle(true, id, WRITE);
        } else if t.layout != WRITE {
            self.frame.pre.push(Cmd::Barrier { image, aspects: aspects(t.image.format), from: t.layout, to: WRITE });
            t.layout = WRITE;
            t.fresh.clear();
            self.writing.push(id);
        }
        image
    }
    fn put(&mut self, id: u32, level: u32, area: Area, c: Cmd) {
        let serial = self.serial;
        let Some(t) = self.textures.get_mut(&id) else { return };
        let wait = t.touch(level, area);
        let to = if t.used == serial {
            self.end_pass();
            &mut self.frame.cmds
        } else {
            &mut self.frame.pre
        };
        if wait {
            to.push(Cmd::Settled);
        }
        to.push(c);
    }

    pub fn shrink(&mut self) {
        let id = self.st.bound[self.st.unit];
        let Some(&(w, h)) = self.bound().levels.first() else { return };
        let levels = (32 - w.max(h).leading_zeros()).min(self.bound().params.max_level as u32 + 1);
        self.picture(id, levels);
        let i = self.textures[&id].image;
        if i.image == 0 || depth_format(i.format) || (i.w, i.h) != (w, h) {
            return;
        }
        let image = self.write(id);
        self.put(id, !0, Area { x: 0, y: 0, w: w as i32, h: h as i32 }, Cmd::Shrink { image, w, h, levels: levels.min(i.levels) });
    }

    /// `glCopyTexSubImage2D`
    pub fn copy_tex(&mut self, level: u32, x: i32, y: i32, area: Area) {
        let id = self.st.bound[self.st.unit];
        if level > 15 {
            return;
        }
        self.flush_clear();
        self.picture(id, level + 1);
        let Some(to) = self.textures.get(&id).map(|t| t.image) else { return };
        if to.image == 0 || depth_format(to.format) || level >= to.levels {
            return;
        }
        // First the part that exists in this texture, then the part that exists in the source.
        let (w, h) = level_size(&to, level);
        let Some(d) = inside(Area { x, y, w: area.w, h: area.h }, w, h) else { return };
        let source = |d: Area| Some(Area { x: area.x.checked_add(d.x.checked_sub(x)?)?, y: area.y.checked_add(d.y.checked_sub(y)?)?, w: d.w, h: d.h });
        let Some(s) = source(d) else { return };
        if self.fbo == 0 {
            self.settle(true, id, WRITE);
            self.end_pass();
            if self.textures.get_mut(&id).is_some_and(|t| t.touch(level, d)) {
                self.frame.cmds.push(Cmd::Settled);
            }
            self.frame.cmds.push(Cmd::CopyWindow { area: s, image: to.image, level, x: d.x, y: d.y });
            return;
        }
        let Some((texture, name)) = self.fbos.get(&self.fbo).and_then(|f| f.color) else { return };
        let Some(from) = (if texture { self.textures.get(&name) } else { self.renderbuffers.get(&name) }).map(|t| t.image) else { return };
        if from.image == 0 || depth_format(from.format) {
            return;
        }
        if from.image == to.image {
            crate::api::once("copying a texture into itself");
            return;
        }
        let Some(c) = inside(s, from.w as i32, from.h as i32) else { return };
        self.settle(true, id, WRITE);
        self.settle(texture, name, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        let d = Area { x: d.x + c.x - s.x, y: d.y + c.y - s.y, w: c.w, h: c.h };
        self.end_pass();
        if self.textures.get_mut(&id).is_some_and(|t| t.touch(level, d)) {
            self.frame.cmds.push(Cmd::Settled);
        }
        self.frame.cmds.push(Cmd::CopyImage { from: from.image, to: to.image, area: c, x: d.x, y: d.y, from_level: 0, level });
    }

    /// `glReadPixels` and `glGetTexImage`: B, G, R, A bytes, bottom row first.
    pub fn read(&mut self, texture: Option<(u32, u32)>, area: Area) -> Vec<u8> {
        let mut out = Vec::new();
        self.read_rows(texture, area, |_, row, format| {
            if is_float(format) {
                row.chunks_exact(card_pixel(format)).for_each(|p| out.extend_from_slice(&decode(p, format)));
            } else {
                out.extend_from_slice(row);
            }
        });
        out
    }
    /// The same row by row, the lowest first, as the card keeps them.
    pub fn read_rows(&mut self, texture: Option<(u32, u32)>, area: Area, mut each: impl FnMut(usize, &[u8], VkFormat)) {
        let pixels = area.w.max(0) as usize * area.h.max(0) as usize;
        // Nobody has a picture of more than that; the caller gets nothing rather than a crash.
        if pixels == 0 || pixels > 1 << 28 {
            return;
        }
        // Before anything is drawn the window means the picture that was shown last.
        if self.fbo != 0 || self.pending.color.is_some() {
            self.flush_clear();
        }
        let source = texture.map(|(t, l)| (true, t, l)).or_else(|| if self.fbo == 0 { None } else { Some(self.fbos.get(&self.fbo).and_then(|f| f.color).map_or((true, !0, 0), |(t, n)| (t, n, 0))) });
        let image = source.and_then(|(t, n, _)| if t { self.textures.get(&n) } else { self.renderbuffers.get(&n) }).map_or(Image::default(), |t| t.image);
        let size = card_pixel(image.format);
        let b = unsafe { self.s.d.buffer((pixels * size) as u64, true, true) };
        let mut whole = false;
        let mut turn = false;
        if let Some((texture, name, level)) = source {
            let (w, h) = level_size(&image, level.min(31));
            if image.image != 0
                && !depth_format(image.format)
                && level < image.levels
                && let Some(a) = inside(area, w, h)
            {
                self.settle(texture, name, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
                self.end_pass();
                whole = a.w == area.w && a.h == area.h;
                let offset = ((a.y - area.y) as u64 * area.w as u64 + (a.x - area.x) as u64) * size as u64;
                self.frame.cmds.push(Cmd::Download { image: image.image, aspects: VK_IMAGE_ASPECT_COLOR_BIT, level, area: a, row: area.w as u32, to: b.buffer, offset });
            }
        } else {
            self.end_pass();
            if !self.drawn {
                self.replay();
            }
            self.frame.cmds.push(Cmd::DownloadWindow { area, to: b.buffer, offset: 0 });
            turn = true;
        }
        // What lies outside of the picture stays black.
        if !whole {
            unsafe { std::ptr::write_bytes(b.map, 0, pixels * size) };
        }
        self.end_pass();
        self.frame.cmds.push(Cmd::Settled);
        self.finish();
        let raw = unsafe { std::slice::from_raw_parts(b.map, pixels * size) };
        let line = area.w as usize * size;
        for j in 0..area.h as usize {
            let k = if turn { area.h as usize - 1 - j } else { j };
            each(j, &raw[k * line..(k + 1) * line], image.format);
        }
        unsafe { self.s.d.drop_buffer(&b) };
    }
    /// Whole pictures in the two usual forms go straight to where the game wants them. False when this is not one.
    pub unsafe fn read_plain(&mut self, area: Area, format: u32, kind: u32, to: *mut u8) -> bool {
        let store = self.pack;
        if !matches!(format, 0x1908 | 0x80E1) || !matches!(kind, 0x1401 | 0x8367) || store.row != 0 || store.skip_rows != 0 || store.skip_pixels != 0 || store.align > 4 || to.is_null() {
            return false;
        }
        let line = area.w as usize * 4;
        self.read_rows(None, area, |j, row, from| {
            let to = unsafe { std::slice::from_raw_parts_mut(to.add(j * line), line) };
            if is_float(from) {
                for (t, p) in to.chunks_exact_mut(4).zip(row.chunks_exact(card_pixel(from))) {
                    let v = decode(p, from);
                    t.copy_from_slice(&if format == 0x1908 { [v[2], v[1], v[0], v[3]] } else { v });
                }
            } else if format == 0x80E1 {
                to.copy_from_slice(row);
            } else {
                for (t, p) in to.chunks_exact_mut(4).zip(row.chunks_exact(4)) {
                    let v = u32::from_le_bytes(p.try_into().unwrap());
                    t.copy_from_slice(&(v & 0xff00ff00 | v >> 16 & 0xff | (v & 0xff) << 16).to_le_bytes());
                }
            }
        });
        true
    }
}

/// Hands B, G, R, A pixels to the game in the form it asked for.
pub unsafe fn give(pixels: &[u8], w: usize, format: u32, kind: u32, store: &Store, to: *mut u8) {
    let size = pixel(format, kind);
    if size == 0 || w == 0 || to.is_null() {
        crate::api::once(&format!("reading pixels as {format:#x}/{kind:#x}"));
        return;
    }
    let row = (if store.row != 0 { store.row as usize } else { w } * size).next_multiple_of(store.align.max(1) as usize);
    for (j, line) in pixels.chunks_exact(w * 4).enumerate() {
        for (i, p) in line.chunks_exact(4).enumerate() {
            let q = unsafe { std::slice::from_raw_parts_mut(to.add(j * row + i * size), size) };
            let v: [u8; 4] = match format {
                0x80E1 | 0x80E0 => [p[0], p[1], p[2], p[3]],
                0x1908 | 0x1907 => [p[2], p[1], p[0], p[3]],
                0x1906 => [p[3]; 4],
                _ => [p[2], p[1], p[0], p[3]],
            };
            match kind {
                0x1406 => q.chunks_exact_mut(4).zip(v).for_each(|(q, v)| q.copy_from_slice(&(v as f32 / 255.).to_le_bytes())),
                0x8035 => q.copy_from_slice(&[v[3], v[2], v[1], v[0]]),
                0x1403 => q.chunks_exact_mut(2).zip(v).for_each(|(q, v)| q.copy_from_slice(&[v, v])),
                _ => q.copy_from_slice(&v[..size.min(4)]),
            }
        }
    }
}
