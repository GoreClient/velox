//! OpenGL shader programs: compile, link, uniforms, and what a draw with one needs.
//! `programs/glsl.rs` turns the text into SPIR-V, `programs/link.rs` joins two stages; both work without a graphics card.
mod glsl;
mod link;
#[cfg(test)]
mod tests;

use crate::device::*;
use crate::gl::*;
use crate::log;
use crate::math::*;
use crate::vk::*;
use core::ffi::{CStr, c_char, c_void};
use glsl::*;
use link::*;
use std::collections::HashMap;
use std::ptr::null;
use std::rc::Rc;

pub struct Shader {
    kind: Kind,
    source: Vec<u8>,
    done: Option<Result<Rc<Stage>, String>>,
    /// Programs that hold it.
    held: u32,
    doomed: bool,
}

#[derive(Default)]
struct Program {
    shaders: Vec<u32>,
    linked: bool,
    log: String,
    doomed: bool,
    attributes: HashMap<String, u32>,
    outputs: HashMap<String, u32>,
    run: Option<Box<Run>>,
}

/// The result of the last good link.
struct Run {
    l: Linked,
    /// Uniform number -> entry.
    at: Vec<u32>,
    data: [Vec<u8>; 2],
    /// Texture units, and for buffer textures too, by uniform number.
    units: Vec<u32>,
    block_bindings: Vec<u32>,
    vertex: VkShaderModule,
    /// By alpha function 0..7: number of the pair, module.
    fragments: [(u32, VkShaderModule); 8],
    set_layout: VkDescriptorSetLayout,
    layout: VkPipelineLayout,
    mask: u32,
    // What this frame already has.
    serial: u64,
    changed: [bool; 2],
    pieces: [(VkBuffer, u32); 2],
    images: Vec<VkDescriptorImageInfo>,
    now: Vec<VkDescriptorImageInfo>,
    set: VkDescriptorSet,
    sets: Vec<([VkBuffer; 2], Vec<VkDescriptorImageInfo>, VkDescriptorSet)>,
}

#[derive(Default)]
pub struct Programs {
    compiler: Option<Result<Compiler, String>>,
    /// Shaders and programs share their numbers.
    next: u32,
    shaders: HashMap<u32, Shader, Quick>,
    list: HashMap<u32, Program, Quick>,
    /// The same text is compiled once.
    known: HashMap<(bool, Vec<u8>), Result<Rc<Stage>, String>>,
    layouts: HashMap<Vec<Sampler>, (VkDescriptorSetLayout, VkPipelineLayout)>,
    pairs: u32,
    /// Buffer texture (`glBindTexture(GL_TEXTURE_BUFFER, ..)`) per unit.
    pub texel_bound: [u32; 16],
    /// `glTexBuffer`: texture -> buffer, numbers per element.
    texels: HashMap<u32, (u32, u32), Quick>,
    /// `glBindBufferBase(GL_UNIFORM_BUFFER, ..)`: buffer, offset.
    uniform_buffers: [(u32, u64); 16],
    /// Zeros for a missing uniform buffer, in the frame with this number.
    blank: (u64, u64),
    /// A black picture for units without one.
    black: u32,
}

/// What a draw binds. `attributes` is a mask of locations.
pub struct ProgramDraw {
    pub modules: [VkShaderModule; 2],
    pub layout: VkPipelineLayout,
    pub set: VkDescriptorSet,
    pub dynamic: [u32; 2],
    pub attributes: u32,
    /// Belongs into the pipeline key: another number for every other pair of modules, also after a new link.
    pub variant: u32,
    /// For each location: 0..5 = this one of `Gl::arrays`, `NUMBERED` = the one of `Gl::generic` with the location's number.
    pub sources: [u8; 8],
}

impl Programs {
    fn compile(&mut self, kind: Kind, source: &[u8]) -> Result<Rc<Stage>, String> {
        let key = (kind == Kind::Fragment, source.to_vec());
        if let Some(r) = self.known.get(&key) {
            return r.clone();
        }
        let c = self.compiler.get_or_insert_with(|| {
            let file = std::env::var_os("GORE_VK_SHADERC").map(Into::into).or_else(|| crate::device::beside("shaderc.dll")).ok_or("the shader compiler is not there")?;
            Compiler::load(&file)
        });
        let r = match c {
            Ok(c) => c.unit(kind, &String::from_utf8_lossy(source)).map(Rc::new),
            Err(e) => Err(e.clone()),
        };
        if let Err(e) = &r {
            log(&format!("a {kind:?} shader does not compile: {e}"));
        }
        self.known.insert(key, r.clone());
        r
    }

    fn link(&mut self, id: u32) -> Result<Linked, String> {
        let p = &self.list[&id];
        let (mut units, attributes, outputs) = ([None, None], p.attributes.clone(), p.outputs.clone());
        for s in &p.shaders {
            let s = &self.shaders[s];
            let Some(Ok(u)) = &s.done else { return Err("error: a shader of the program is not compiled\n".into()) };
            let at = &mut units[s.kind as usize];
            if at.is_some() {
                return Err("error: more than one shader for the same stage is not supported\n".into());
            }
            *at = Some(u.clone());
        }
        let [v, f] = match units {
            [Some(v), Some(f)] => [v, f],
            [None, Some(f)] => [self.compile(Kind::Vertex, missing(Kind::Vertex, &f).as_bytes())?, f],
            [Some(v), None] => {
                let f = self.compile(Kind::Fragment, missing(Kind::Fragment, &v).as_bytes())?;
                [v, f]
            }
            _ => return Err("error: the program has no shaders\n".into()),
        };
        link(&v, &f, &attributes, &outputs)
    }

    fn layouts(&mut self, d: &Device, samplers: &[Sampler]) -> (VkDescriptorSetLayout, VkPipelineLayout) {
        if let Some(&l) = self.layouts.get(samplers) {
            return l;
        }
        let stage = |s: u32| if s & 1 != 0 { VK_SHADER_STAGE_VERTEX_BIT } else { 0 } | if s & 2 != 0 { VK_SHADER_STAGE_FRAGMENT_BIT } else { 0 };
        let mut b: Vec<_> = (0..2).map(|i| VkDescriptorSetLayoutBinding { binding: i, descriptorType: VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, descriptorCount: 1, stageFlags: stage(1 << i), ..Default::default() }).collect();
        for (i, s) in samplers.iter().enumerate() {
            b.push(VkDescriptorSetLayoutBinding { binding: 2 + i as u32, descriptorType: VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, descriptorCount: s.count, stageFlags: stage(s.stages), ..Default::default() });
        }
        let info = VkDescriptorSetLayoutCreateInfo { sType: VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, bindingCount: b.len() as u32, pBindings: b.as_ptr(), ..Default::default() };
        let (mut set, mut layout) = (0, 0);
        unsafe {
            check(d.f.createDescriptorSetLayout(d.device, &info, null(), &mut set), "program set layout");
            let info = VkPipelineLayoutCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, setLayoutCount: 1, pSetLayouts: &set, ..Default::default() };
            check(d.f.createPipelineLayout(d.device, &info, null(), &mut layout), "program layout");
        }
        self.layouts.insert(samplers.to_vec(), (set, layout));
        (set, layout)
    }

    fn new_name(&mut self) -> u32 {
        self.next += 1;
        self.next
    }
}

fn same(a: &[VkDescriptorImageInfo], b: &[VkDescriptorImageInfo]) -> bool {
    a.len() == b.len() && a.iter().zip(b).all(|(a, b)| (a.imageView, a.sampler) == (b.imageView, b.sampler))
}
/// Writes and tells whether anything is different.
fn write(to: &mut [u8], at: u32, bits: &[u32]) -> bool {
    let to = &mut to[at as usize..at as usize + bits.len() * 4];
    let mut changed = false;
    for (t, b) in to.chunks_exact_mut(4).zip(bits) {
        let b = b.to_le_bytes();
        if t != b {
            t.copy_from_slice(&b);
            changed = true;
        }
    }
    changed
}
fn transpose(m: &Mat) -> Mat {
    core::array::from_fn(|i| m[i / 4 + i % 4 * 4])
}

impl Gl {
    /// Everything a draw with the current program needs. None when it cannot draw.
    pub fn program_setup(&mut self) -> Option<ProgramDraw> {
        // `sample`, `gl_buffer` and the frame's memory do not touch the programs.
        let ps: &mut Programs = unsafe { &mut *(&mut self.programs as *mut Programs) };
        let run: &mut Run = ps.list.get_mut(&self.program)?.run.as_mut()?;
        let d: &'static Device = &self.s.d;

        // Pictures first: they may end the pass or bring new work.
        run.now.clear();
        for e in &run.l.uniforms {
            let Sort::Sampler(n) = e.sort else { continue };
            for k in 0..e.count.max(1) {
                let unit = run.units[(e.location + k) as usize] as usize;
                let mut id = self.st.bound.get(unit).copied().unwrap_or(0);
                self.sample(id);
                if self.textures.get(&id).is_none_or(|t| t.image.image == 0 || t.layout != VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) {
                    id = self.black(&mut ps.black);
                }
                let t = &self.textures[&id];
                let (mut p, levels, view) = (t.params, t.image.levels, t.image.view);
                p.compare = run.l.samplers[n as usize].shadow;
                let sampler = self.sampler(p, levels);
                run.now.push(VkDescriptorImageInfo { sampler, imageView: view, imageLayout: VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL });
            }
        }
        if run.serial != self.serial {
            run.serial = self.serial;
            run.changed = [true; 2];
            run.sets.clear();
            run.set = 0;
        }

        // Buffer textures and uniform buffers: the shader gets addresses.
        for i in 0..run.l.uniforms.len() {
            let e = &run.l.uniforms[i];
            if e.sort != Sort::Texel {
                continue;
            }
            let (places, unit) = (e.places, run.units[e.location as usize] as usize);
            let texture = ps.texel_bound.get(unit).copied().unwrap_or(0);
            let (buffer, n) = ps.texels.get(&texture).copied().unwrap_or((0, 1));
            let (address, size) = self.address_of(buffer).unwrap_or((0, 0));
            let v = [address as u32, (address >> 32) as u32, n, (size / (4 * n as u64)) as u32];
            for s in 0..2 {
                if let Some(Spot::Texel { offset }) = places[s] {
                    run.changed[s] |= write(&mut run.data[s], offset, &v);
                }
            }
        }
        for i in 0..run.l.blocks.len() {
            let (buffer, offset) = ps.uniform_buffers.get(run.block_bindings[i] as usize).copied().unwrap_or((0, 0));
            let need = run.l.blocks[i].size as u64;
            let mut address = self.address_of(buffer).filter(|x| offset.checked_add(need).is_some_and(|e| e <= x.1)).map_or(0, |x| x.0 + offset);
            if address == 0 {
                if ps.blank.0 != self.serial {
                    let p = self.frame.take(d, 65536, 256);
                    unsafe { std::ptr::write_bytes(p.map, 0, 65536) };
                    ps.blank = (self.serial, p.address);
                }
                address = ps.blank.1;
            }
            for s in 0..2 {
                if let Some(at) = run.l.blocks[i].places[s] {
                    run.changed[s] |= write(&mut run.data[s], at, &[address as u32, (address >> 32) as u32]);
                }
            }
        }
        for s in 0..2 {
            for &(b, at) in &run.l.builtins[s] {
                run.changed[s] |= self.builtin(b, at, &mut run.data[s]);
            }
        }

        // Uniform memory.
        for s in 0..2 {
            if run.changed[s] {
                run.changed[s] = false;
                let n = run.data[s].len();
                let p = self.frame.take(d, n.max(16) as u64, d.limits.uniform_align);
                unsafe { std::ptr::copy_nonoverlapping(run.data[s].as_ptr(), p.map, n) };
                if run.pieces[s].0 != p.buffer {
                    run.set = 0;
                }
                run.pieces[s] = (p.buffer, p.offset as u32);
            }
        }
        if run.set == 0 || !same(&run.now, &run.images) {
            std::mem::swap(&mut run.now, &mut run.images);
            let buffers = [run.pieces[0].0, run.pieces[1].0];
            run.set = match run.sets.iter().find(|x| x.0 == buffers && same(&x.1, &run.images)) {
                Some(x) => x.2,
                None => {
                    let s = new_set(d, self.frame.sets, run, buffers)?;
                    run.sets.push((buffers, run.images.clone(), s));
                    s
                }
            };
        }

        // The alpha test is part of the fragment shader here.
        let alpha = if self.st.on & ALPHA != 0 { (self.st.alpha_func & 7) as usize } else { 7 };
        if run.fragments[alpha].1 == 0 {
            let mut w = run.l.words[1].clone();
            run.fragments[alpha] = if alpha == 7 || set_alpha(&mut w, alpha as u32) {
                ps.pairs += 1;
                (ps.pairs, unsafe { d.shader(&w) })
            } else {
                run.fragments[7]
            };
        }
        let (variant, fragment) = run.fragments[alpha];
        let mut sources = [NUMBERED; 8];
        for a in &run.l.attributes {
            for k in 0..a.count.max(1) * a.kind.cols as u32 {
                sources[(a.location + k) as usize] = a.source;
            }
        }
        // OpenGL: number 0 and the old vertex array are the same thing.
        if sources[0] == NUMBERED && self.arrays[0].on && !self.generic[0].on {
            sources[0] = VERTEX;
        } else if sources[0] == VERTEX && !self.arrays[0].on {
            sources[0] = NUMBERED;
        }
        Some(ProgramDraw { modules: [run.vertex, fragment], layout: run.layout, set: run.set, dynamic: [run.pieces[0].1, run.pieces[1].1], attributes: run.mask, variant, sources })
    }

    fn address_of(&mut self, buffer: u32) -> Option<(u64, u64)> {
        if buffer == 0 {
            return None;
        }
        self.gl_buffer(buffer)?;
        let b = self.buffers.get(&buffer)?;
        Some((self.arena.blocks[b.place.block as usize].0.address + b.place.offset, b.data.len() as u64))
    }

    /// OpenGL reads black from a unit without a picture.
    fn black(&mut self, id: &mut u32) -> u32 {
        if *id == 0 {
            // A name the game never gets from `glGenTextures`.
            *id = !0;
            let (unit, unpack) = (self.st.unit, self.unpack);
            self.st.unit = 0;
            let old = std::mem::replace(&mut self.st.bound[0], *id);
            self.unpack = Store { align: 4, ..Default::default() };
            self.textures.insert(*id, crate::textures::Texture::new(*id));
            unsafe { self.tex_image(0, 0x8058, 1, 1, 0x1908, 0x1401, [0u8, 0, 0, 255].as_ptr()) };
            self.st.bound[0] = old;
            (self.st.unit, self.unpack) = (unit, unpack);
            self.dirty |= D_TEX;
        }
        self.sample(*id);
        *id
    }

    /// Writes one value of OpenGL's fixed state.
    fn builtin(&self, what: Builtin, at: u32, to: &mut [u8]) -> bool {
        let st = &self.st;
        let mut put = |more: u32, v: &[f32]| {
            let mut bits = [0; 16];
            for (b, v) in bits.iter_mut().zip(v) {
                *b = v.to_bits();
            }
            write(to, at + more, &bits[..v.len()])
        };
        let (mv, p) = (&self.mv.top, &self.proj.top);
        match what {
            Builtin::ModelView => put(0, mv),
            Builtin::Projection => put(0, p),
            Builtin::Mvp => put(0, &mul(p, mv)),
            Builtin::ModelViewInverse => put(0, &invert(mv)),
            Builtin::ProjectionInverse => put(0, &invert(p)),
            Builtin::MvpInverse => put(0, &invert(&mul(p, mv))),
            Builtin::ModelViewTranspose => put(0, &transpose(mv)),
            Builtin::ProjectionTranspose => put(0, &transpose(p)),
            Builtin::MvpTranspose => put(0, &transpose(&mul(p, mv))),
            Builtin::ModelViewInverseTranspose => put(0, &transpose(&invert(mv))),
            Builtin::Normal => {
                let mut m = *mv;
                (m[12], m[13], m[14]) = (0., 0., 0.);
                let m = transpose(&invert(&m));
                put(0, &[m[0], m[1], m[2], 0., m[4], m[5], m[6], 0., m[8], m[9], m[10], 0.])
            }
            Builtin::Texture => (0..8).fold(false, |c, i| put(i * 64, self.tex.get(i as usize).map_or(&ONE, |t| &t.top)) | c),
            Builtin::Fog => {
                let c = put(0, &st.fog_color);
                let [start, end, density] = st.fog;
                put(16, &[density, start, end, if end != start { 1. / (end - start) } else { 0. }]) | c
            }
            Builtin::Lights => (0..2).fold(false, |c, i| {
                let [position, diffuse, ambient] = st.lights[i as usize];
                let mut half = [position[0], position[1], position[2] + 1., 0.];
                let n = half.iter().map(|x| x * x).sum::<f32>().sqrt().max(1e-9);
                half = half.map(|x| x / n);
                put(i * 80, &ambient) | put(i * 80 + 16, &diffuse) | put(i * 80 + 32, &[0., 0., 0., 1.]) | put(i * 80 + 48, &position) | put(i * 80 + 64, &half) | c
            }),
            Builtin::LightModel => put(0, &st.ambient),
            Builtin::Material => put(0, &[0., 0., 0., 1., 0.2, 0.2, 0.2, 1., 0.8, 0.8, 0.8, 1., 0., 0., 0., 1.]) | put(64, &[0.]),
            Builtin::Color => put(0, &st.color),
            Builtin::CurrentNormal => put(0, &st.normal),
            Builtin::Uv => put(0, &st.uv[0]) | put(16, &st.uv[1]) | put(32, &st.uv[2]),
            Builtin::Has => {
                let bits = self.arrays.iter().enumerate().fold(0, |b, (i, a)| b | (a.on as u32) << i);
                write(to, at, &[bits])
            }
            Builtin::Flip => {
                if self.fbo == 0 {
                    put(0, &[self.s.window[1].load(std::sync::atomic::Ordering::Relaxed) as f32, -1.])
                } else {
                    put(0, &[0., 1.])
                }
            }
            Builtin::AlphaRef => put(0, &[st.alpha_ref]),
        }
    }

    fn free_run(&mut self, id: u32, r: Option<Box<Run>>) {
        let Some(r) = r else { return };
        // The pipelines first: they were made from the shaders.
        let pipes: Vec<_> = self.pipes.iter().filter(|(k, _)| k.program == id).map(|(k, &i)| (*k, i)).collect();
        for (k, i) in pipes {
            self.pipes.remove(&k);
            self.later(Old::Pipe(i));
        }
        self.later(Old::Shader(r.vertex));
        for (i, f) in r.fragments.iter().enumerate() {
            // Shaders without a colour have one module for all alpha functions.
            if f.1 != 0 && !r.fragments[..i].iter().any(|x| x.1 == f.1) {
                self.later(Old::Shader(f.1));
            }
        }
    }

    fn free_program(&mut self, id: u32) {
        let Some(p) = self.programs.list.remove(&id) else { return };
        for s in p.shaders {
            self.release(s);
        }
        self.free_run(id, p.run);
    }

    /// One program less holds the shader.
    fn release(&mut self, shader: u32) {
        if let Some(s) = self.programs.shaders.get_mut(&shader) {
            s.held -= 1;
            if s.held == 0 && s.doomed {
                self.programs.shaders.remove(&shader);
            }
        }
    }

    fn link_program(&mut self, id: u32) {
        let r = self.programs.link(id);
        let d: &'static Device = &self.s.d;
        let ps = &mut self.programs;
        let run = match r {
            Ok(l) => {
                let (set_layout, layout) = ps.layouts(d, &l.samplers);
                let at: Vec<u32> = l.uniforms.iter().enumerate().flat_map(|(i, e)| vec![i as u32; e.count.max(1) as usize]).collect();
                ps.pairs += 1;
                let mut fragments = [(0, 0); 8];
                let modules = unsafe { [d.shader(&l.words[0]), d.shader(&l.words[1])] };
                fragments[7] = (ps.pairs, modules[1]);
                let mask = l.attributes.iter().flat_map(|a| a.location..a.location + a.count.max(1) * a.kind.cols as u32).fold(0, |m, i| m | 1 << i);
                Ok(Box::new(Run {
                    units: vec![0; at.len()],
                    at,
                    data: l.start.clone(),
                    block_bindings: vec![0; l.blocks.len()],
                    vertex: modules[0],
                    fragments,
                    set_layout,
                    layout,
                    mask,
                    serial: 0,
                    changed: [true; 2],
                    pieces: [(0, 0); 2],
                    images: vec![],
                    now: vec![],
                    set: 0,
                    sets: vec![],
                    l,
                }))
            }
            Err(e) => {
                log(&format!("program {id} does not link: {e}"));
                Err(e)
            }
        };
        let p = ps.list.get_mut(&id).unwrap();
        p.linked = run.is_ok();
        p.log.clear();
        match run {
            Ok(r) => {
                let old = p.run.replace(r);
                self.free_run(id, old);
            }
            // A program in use keeps drawing with its last good link.
            Err(e) => p.log = e,
        }
    }

    fn fail(&mut self, error: u32) {
        if self.error == 0 {
            self.error = error;
        }
    }

    /// `glUniform*`: `n` elements of `cols` x `rows` numbers from `from`.
    unsafe fn uniform(&mut self, location: i32, base: Base, cols: u32, rows: u32, n: i32, turned: bool, from: *const u32) {
        if location == -1 {
            return;
        }
        let run = self.programs.list.get_mut(&self.program).and_then(|p| p.run.as_mut());
        let ok = run.is_some_and(|r| unsafe { r.store(location, base, cols, rows, n, turned, from) });
        if !ok {
            self.fail(0x502);
        }
    }
}

fn new_set(d: &Device, pool: VkDescriptorPool, run: &Run, buffers: [VkBuffer; 2]) -> Option<VkDescriptorSet> {
    let info = VkDescriptorSetAllocateInfo { sType: VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO, descriptorPool: pool, descriptorSetCount: 1, pSetLayouts: &run.set_layout, ..Default::default() };
    let mut set = 0;
    if unsafe { d.f.allocateDescriptorSets(d.device, &info, &mut set) } != 0 {
        crate::api::once("so many draws with shader programs in one frame; some are missing");
        return None;
    }
    let b: [VkDescriptorBufferInfo; 2] = core::array::from_fn(|i| VkDescriptorBufferInfo { buffer: buffers[i], offset: 0, range: run.data[i].len().max(16) as u64 });
    let mut w: Vec<_> = b
        .iter()
        .enumerate()
        .map(|(i, b)| VkWriteDescriptorSet { sType: VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET, dstSet: set, dstBinding: i as u32, descriptorCount: 1, descriptorType: VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, pBufferInfo: b, ..Default::default() })
        .collect();
    let mut at = 0;
    for (i, s) in run.l.samplers.iter().enumerate() {
        w.push(VkWriteDescriptorSet { sType: VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET, dstSet: set, dstBinding: 2 + i as u32, descriptorCount: s.count, descriptorType: VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, pImageInfo: &run.images[at], ..Default::default() });
        at += s.count as usize;
    }
    unsafe { d.f.updateDescriptorSets(d.device, w.len() as u32, w.as_ptr(), 0, null()) };
    Some(set)
}

impl Run {
    unsafe fn store(&mut self, location: i32, base: Base, cols: u32, rows: u32, n: i32, turned: bool, from: *const u32) -> bool {
        let Some(&i) = self.at.get(location as usize) else { return false };
        let e = &self.l.uniforms[i as usize];
        let first = location as u32 - e.location;
        let n = (n.max(0) as u32).min(e.count.max(1) - first);
        let size = cols * rows;
        let read = |k: u32| unsafe { *from.add(k as usize) };
        let kind = match e.sort {
            Sort::Value(k) => k,
            _ => {
                if (base, size) != (Base::Int, 1) {
                    return false;
                }
                for k in 0..n {
                    self.units[(location as u32 + k) as usize] = read(k);
                }
                return true;
            }
        };
        if (kind.cols as u32, kind.rows as u32) != (cols, rows) || kind.base != base && (kind.base != Base::Bool || cols > 1) {
            return false;
        }
        for (s, p) in e.places.iter().enumerate() {
            let Some(Spot::Value { offset, stride }) = *p else { continue };
            for k in 0..n {
                for c in 0..cols {
                    let mut v = [0; 4];
                    for r in 0..rows {
                        let x = read(k * size + if turned { r * cols + c } else { c * rows + r });
                        v[r as usize] = match (kind.base, base) {
                            (Base::Bool, Base::Float) => (f32::from_bits(x) != 0.) as u32,
                            (Base::Bool, _) => (x != 0) as u32,
                            _ => x,
                        };
                    }
                    self.changed[s] |= write(&mut self.data[s], offset + (first + k) * stride + c * 16, &v[..rows as usize]);
                }
            }
        }
        true
    }

    /// The number of `name`, `name[0]` or `name[3]`.
    fn find(&self, name: &str) -> i32 {
        if let Some(e) = self.l.uniforms.iter().find(|e| e.name == name) {
            return e.location as i32;
        }
        let Some((n, k)) = name.strip_suffix(']').and_then(|n| n.rsplit_once('[')) else { return -1 };
        let Ok(k) = k.parse::<u32>() else { return -1 };
        self.l.uniforms.iter().find(|e| e.name == n && k < e.count).map_or(-1, |e| (e.location + k) as i32)
    }
}

// ---------------------------------------------------------------- the OpenGL functions

unsafe fn name(p: *const c_char) -> String {
    if p.is_null() { String::new() } else { unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned() }
}
/// Text for the game: at most `room` bytes with the zero at the end.
unsafe fn give(text: &str, room: i32, length: *mut i32, to: *mut c_char) {
    let n = text.len().min((room.max(1) - 1) as usize);
    unsafe {
        if !to.is_null() && room > 0 {
            std::ptr::copy_nonoverlapping(text.as_ptr(), to as *mut u8, n);
            *to.add(n) = 0;
        }
        if !length.is_null() {
            *length = n as i32;
        }
    }
}
fn length(s: &str) -> i32 {
    if s.is_empty() { 0 } else { s.len() as i32 + 1 }
}
fn title(name: &str, count: u32) -> String {
    if count > 0 { format!("{name}[0]") } else { name.into() }
}
fn run(program: u32) -> Option<&'static mut Run> {
    gl().programs.list.get_mut(&program)?.run.as_deref_mut()
}
/// The text of the last compile or link.
fn report(id: u32) -> Option<String> {
    let ps = &gl().programs;
    if let Some(s) = ps.shaders.get(&id) {
        return Some(match &s.done {
            Some(Err(e)) => e.clone(),
            _ => String::new(),
        });
    }
    ps.list.get(&id).map(|p| p.log.clone())
}
fn shader_value(id: u32, what: u32) -> Option<i32> {
    let s = gl().programs.shaders.get(&id)?;
    Some(match what {
        0x8B4F => if s.kind == Kind::Vertex { 0x8B31 } else { 0x8B30 },
        0x8B80 => s.doomed as i32,
        0x8B81 => matches!(s.done, Some(Ok(_))) as i32,
        0x8B84 => length(&report(id)?),
        0x8B88 => if s.source.is_empty() { 0 } else { s.source.len() as i32 + 1 },
        _ => return None,
    })
}
fn program_value(id: u32, what: u32) -> Option<i32> {
    let p = gl().programs.list.get(&id)?;
    let r = p.run.as_ref();
    let longest = |f: &dyn Fn(&Run) -> usize| r.map_or(0, |r| f(r) as i32);
    Some(match what {
        0x8B80 => p.doomed as i32,
        0x8B82 => p.linked as i32,
        0x8B83 => p.linked as i32,
        0x8B84 => length(&p.log),
        0x8B85 => p.shaders.len() as i32,
        0x8B86 => longest(&|r| r.l.uniforms.len()),
        0x8B87 => longest(&|r| r.l.uniforms.iter().map(|e| title(&e.name, e.count).len() + 1).max().unwrap_or(0)),
        0x8B89 => longest(&|r| r.l.attributes.len()),
        0x8B8A => longest(&|r| r.l.attributes.iter().map(|e| e.name.len() + 1).max().unwrap_or(0)),
        0x8A36 => longest(&|r| r.l.blocks.len()),
        0x8A35 => longest(&|r| r.l.blocks.iter().map(|b| b.name.len() + 1).max().unwrap_or(0)),
        // No ready-made program files: length 0.
        0x8741 | 0x8257 => 0,
        _ => return None,
    })
}

macro_rules! api {
    ($($name:ident $(/ $other:ident)* ( $($a:ident : $t:ty),* $(,)? ) $(-> $r:ty)? $b:block)*) => {
        $(#[allow(non_snake_case, unused_variables, unused_unsafe)] pub unsafe extern "system" fn $name($($a: $t),*) $(-> $r)? { crate::guard(|| unsafe { $b }) })*
        pub const TABLE: &[(&str, *const ())] = &[$((stringify!($name), $name as *const ()), $((stringify!($other), $name as *const ()),)*)*];
    };
}

api! {
    glCreateShader / glCreateShaderObjectARB (kind: u32) -> u32 {
        let kind = match kind { 0x8B31 => Kind::Vertex, 0x8B30 => Kind::Fragment, _ => { crate::api::once(&format!("shader type {kind:#x}")); gl().fail(0x500); return 0; } };
        let ps = &mut gl().programs;
        let id = ps.new_name();
        ps.shaders.insert(id, Shader { kind, source: vec![], done: None, held: 0, doomed: false });
        id
    }
    glShaderSource / glShaderSourceARB (id: u32, n: i32, text: *const *const c_char, lengths: *const i32) {
        let g = gl();
        let Some(s) = g.programs.shaders.get_mut(&id) else { return g.fail(0x501) };
        s.source.clear();
        for i in 0..n.max(0) as usize {
            let p = *text.add(i);
            if p.is_null() { continue; }
            let l = if lengths.is_null() { -1 } else { *lengths.add(i) };
            s.source.extend_from_slice(if l < 0 { CStr::from_ptr(p).to_bytes() } else { core::slice::from_raw_parts(p as *const u8, l as usize) });
        }
    }
    glCompileShader / glCompileShaderARB (id: u32) {
        let g = gl();
        let Some(s) = g.programs.shaders.get_mut(&id) else { return g.fail(0x501) };
        let (kind, source) = (s.kind, std::mem::take(&mut s.source));
        let r = g.programs.compile(kind, &source);
        let s = g.programs.shaders.get_mut(&id).unwrap();
        (s.source, s.done) = (source, Some(r));
    }
    glDeleteShader (id: u32) {
        let ps = &mut gl().programs;
        if let Some(s) = ps.shaders.get_mut(&id) {
            s.doomed = true;
            if s.held == 0 { ps.shaders.remove(&id); }
        }
    }
    glIsShader (id: u32) -> u8 { gl().programs.shaders.contains_key(&id) as u8 }
    glIsProgram (id: u32) -> u8 { gl().programs.list.contains_key(&id) as u8 }
    glGetShaderiv (id: u32, what: u32, out: *mut i32) { match shader_value(id, what) { Some(v) => *out = v, None => gl().fail(0x501) } }
    glGetShaderInfoLog (id: u32, room: i32, length: *mut i32, to: *mut c_char) { give(&report(id).unwrap_or_default(), room, length, to); }
    glGetShaderSource / glGetShaderSourceARB (id: u32, room: i32, length: *mut i32, to: *mut c_char) {
        let s = gl().programs.shaders.get(&id).map(|s| String::from_utf8_lossy(&s.source).into_owned());
        give(&s.unwrap_or_default(), room, length, to);
    }
    glCreateProgram / glCreateProgramObjectARB () -> u32 {
        let ps = &mut gl().programs;
        let id = ps.new_name();
        ps.list.insert(id, Program::default());
        id
    }
    glAttachShader / glAttachObjectARB (id: u32, shader: u32) {
        let g = gl();
        let ps = &mut g.programs;
        let (Some(p), Some(s)) = (ps.list.get_mut(&id), ps.shaders.get_mut(&shader)) else { return g.fail(0x501) };
        if p.shaders.contains(&shader) { return g.fail(0x502); }
        p.shaders.push(shader);
        s.held += 1;
    }
    glDetachShader / glDetachObjectARB (id: u32, shader: u32) {
        let g = gl();
        let Some(p) = g.programs.list.get_mut(&id) else { return g.fail(0x501) };
        let Some(i) = p.shaders.iter().position(|s| *s == shader) else { return g.fail(0x502) };
        p.shaders.remove(i);
        g.release(shader);
    }
    glGetAttachedShaders / glGetAttachedObjectsARB (id: u32, room: i32, count: *mut i32, out: *mut u32) {
        let s = gl().programs.list.get(&id).map_or(&[][..], |p| &p.shaders);
        let n = s.len().min(room.max(0) as usize);
        core::ptr::copy_nonoverlapping(s.as_ptr(), out, n);
        if !count.is_null() { *count = n as i32; }
    }
    glLinkProgram / glLinkProgramARB (id: u32) { let g = gl(); if g.programs.list.contains_key(&id) { g.link_program(id); } else { g.fail(0x501); } }
    glValidateProgram / glValidateProgramARB (id: u32) {}
    glUseProgram / glUseProgramObjectARB (id: u32) {
        let g = gl();
        if id == g.program { return; }
        if id != 0 && g.programs.list.get(&id).is_none_or(|p| !p.linked) { return g.fail(0x502); }
        let old = std::mem::replace(&mut g.program, id);
        if g.programs.list.get(&old).is_some_and(|p| p.doomed) { g.free_program(old); }
    }
    glDeleteProgram (id: u32) {
        let g = gl();
        if g.program == id {
            if let Some(p) = g.programs.list.get_mut(&id) { p.doomed = true; }
        } else {
            g.free_program(id);
        }
    }
    glDeleteObjectARB (id: u32) { if gl().programs.list.contains_key(&id) { glDeleteProgram(id); } else { glDeleteShader(id); } }
    glGetHandleARB (what: u32) -> u32 { if what == 0x8B40 { gl().program } else { 0 } }
    glGetProgramiv (id: u32, what: u32, out: *mut i32) { match program_value(id, what) { Some(v) => *out = v, None => gl().fail(0x501) } }
    glGetProgramInfoLog (id: u32, room: i32, length: *mut i32, to: *mut c_char) { give(&report(id).unwrap_or_default(), room, length, to); }
    glGetInfoLogARB (id: u32, room: i32, length: *mut i32, to: *mut c_char) { give(&report(id).unwrap_or_default(), room, length, to); }
    glGetObjectParameterivARB (id: u32, what: u32, out: *mut i32) {
        let shader = gl().programs.shaders.contains_key(&id);
        let v = if what == 0x8B4E { Some(if shader { 0x8B48 } else { 0x8B40 }) } else if shader { shader_value(id, what) } else { program_value(id, what) };
        match v { Some(v) => *out = v, None => gl().fail(0x501) }
    }
    glGetObjectParameterfvARB (id: u32, what: u32, out: *mut f32) { let mut v = 0; glGetObjectParameterivARB(id, what, &mut v); *out = v as f32; }

    // ---- attributes and outputs
    glBindAttribLocation / glBindAttribLocationARB (id: u32, at: u32, text: *const c_char) {
        let g = gl();
        if at >= ATTRIBUTES { return g.fail(0x501); }
        if let Some(p) = g.programs.list.get_mut(&id) { p.attributes.insert(name(text), at); }
    }
    glGetAttribLocation / glGetAttribLocationARB (id: u32, text: *const c_char) -> i32 {
        let n = name(text);
        run(id).and_then(|r| r.l.attributes.iter().find(|a| a.source == NUMBERED && a.name == n)).map_or(-1, |a| a.location as i32)
    }
    glGetActiveAttrib / glGetActiveAttribARB (id: u32, i: u32, room: i32, length: *mut i32, size: *mut i32, kind: *mut u32, to: *mut c_char) {
        let Some(a) = run(id).and_then(|r| r.l.attributes.get(i as usize)) else { return gl().fail(0x501) };
        *size = a.count.max(1) as i32; *kind = a.kind.gl();
        give(&a.name, room, length, to);
    }
    glBindFragDataLocation / glBindFragDataLocationEXT (id: u32, at: u32, text: *const c_char) {
        if let Some(p) = gl().programs.list.get_mut(&id) { p.outputs.insert(name(text), at); }
    }
    glGetFragDataLocation / glGetFragDataLocationEXT (id: u32, text: *const c_char) -> i32 {
        let n = name(text);
        run(id).and_then(|r| r.l.outputs.iter().find(|o| o.0 == n)).map_or(-1, |o| o.1 as i32)
    }

    // ---- uniforms
    glGetUniformLocation / glGetUniformLocationARB (id: u32, text: *const c_char) -> i32 { let n = name(text); run(id).map_or(-1, |r| r.find(&n)) }
    glGetActiveUniform / glGetActiveUniformARB (id: u32, i: u32, room: i32, length: *mut i32, size: *mut i32, kind: *mut u32, to: *mut c_char) {
        let Some(e) = run(id).and_then(|r| r.l.uniforms.get(i as usize)) else { return gl().fail(0x501) };
        *size = e.count.max(1) as i32; *kind = e.gl;
        give(&title(&e.name, e.count), room, length, to);
    }
    glGetUniformfv / glGetUniformfvARB (id: u32, at: i32, out: *mut f32) { fetch(id, at, &mut |i, k, x| *out.add(i) = if k == Base::Float { f32::from_bits(x) } else if k == Base::Uint { x as f32 } else { x as i32 as f32 }); }
    glGetUniformiv / glGetUniformivARB (id: u32, at: i32, out: *mut i32) { fetch(id, at, &mut |i, k, x| *out.add(i) = if k == Base::Float { f32::from_bits(x).round() as i32 } else { x as i32 }); }
    glUniform1f / glUniform1fARB (at: i32, a: f32) { gl().uniform(at, Base::Float, 1, 1, 1, false, [a].as_ptr() as _); }
    glUniform2f / glUniform2fARB (at: i32, a: f32, b: f32) { gl().uniform(at, Base::Float, 1, 2, 1, false, [a, b].as_ptr() as _); }
    glUniform3f / glUniform3fARB (at: i32, a: f32, b: f32, c: f32) { gl().uniform(at, Base::Float, 1, 3, 1, false, [a, b, c].as_ptr() as _); }
    glUniform4f / glUniform4fARB (at: i32, a: f32, b: f32, c: f32, d: f32) { gl().uniform(at, Base::Float, 1, 4, 1, false, [a, b, c, d].as_ptr() as _); }
    glUniform1i / glUniform1iARB (at: i32, a: i32) { gl().uniform(at, Base::Int, 1, 1, 1, false, [a].as_ptr() as _); }
    glUniform2i / glUniform2iARB (at: i32, a: i32, b: i32) { gl().uniform(at, Base::Int, 1, 2, 1, false, [a, b].as_ptr() as _); }
    glUniform3i / glUniform3iARB (at: i32, a: i32, b: i32, c: i32) { gl().uniform(at, Base::Int, 1, 3, 1, false, [a, b, c].as_ptr() as _); }
    glUniform4i / glUniform4iARB (at: i32, a: i32, b: i32, c: i32, d: i32) { gl().uniform(at, Base::Int, 1, 4, 1, false, [a, b, c, d].as_ptr() as _); }
    glUniform1ui / glUniform1uiEXT (at: i32, a: u32) { gl().uniform(at, Base::Uint, 1, 1, 1, false, [a].as_ptr()); }
    glUniform2ui / glUniform2uiEXT (at: i32, a: u32, b: u32) { gl().uniform(at, Base::Uint, 1, 2, 1, false, [a, b].as_ptr()); }
    glUniform3ui / glUniform3uiEXT (at: i32, a: u32, b: u32, c: u32) { gl().uniform(at, Base::Uint, 1, 3, 1, false, [a, b, c].as_ptr()); }
    glUniform4ui / glUniform4uiEXT (at: i32, a: u32, b: u32, c: u32, d: u32) { gl().uniform(at, Base::Uint, 1, 4, 1, false, [a, b, c, d].as_ptr()); }
    glUniform1fv / glUniform1fvARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Float, 1, 1, n, false, p); }
    glUniform2fv / glUniform2fvARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Float, 1, 2, n, false, p); }
    glUniform3fv / glUniform3fvARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Float, 1, 3, n, false, p); }
    glUniform4fv / glUniform4fvARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Float, 1, 4, n, false, p); }
    glUniform1iv / glUniform1ivARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Int, 1, 1, n, false, p); }
    glUniform2iv / glUniform2ivARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Int, 1, 2, n, false, p); }
    glUniform3iv / glUniform3ivARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Int, 1, 3, n, false, p); }
    glUniform4iv / glUniform4ivARB (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Int, 1, 4, n, false, p); }
    glUniform1uiv / glUniform1uivEXT (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Uint, 1, 1, n, false, p); }
    glUniform2uiv / glUniform2uivEXT (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Uint, 1, 2, n, false, p); }
    glUniform3uiv / glUniform3uivEXT (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Uint, 1, 3, n, false, p); }
    glUniform4uiv / glUniform4uivEXT (at: i32, n: i32, p: *const u32) { gl().uniform(at, Base::Uint, 1, 4, n, false, p); }
    glUniformMatrix2fv / glUniformMatrix2fvARB (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 2, 2, n, turned != 0, p); }
    glUniformMatrix3fv / glUniformMatrix3fvARB (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 3, 3, n, turned != 0, p); }
    glUniformMatrix4fv / glUniformMatrix4fvARB (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 4, 4, n, turned != 0, p); }
    glUniformMatrix2x3fv (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 2, 3, n, turned != 0, p); }
    glUniformMatrix3x2fv (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 3, 2, n, turned != 0, p); }
    glUniformMatrix2x4fv (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 2, 4, n, turned != 0, p); }
    glUniformMatrix4x2fv (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 4, 2, n, turned != 0, p); }
    glUniformMatrix3x4fv (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 3, 4, n, turned != 0, p); }
    glUniformMatrix4x3fv (at: i32, n: i32, turned: u8, p: *const u32) { gl().uniform(at, Base::Float, 4, 3, n, turned != 0, p); }

    // ---- uniform buffers, buffer textures, ready-made programs
    glGetUniformBlockIndex (id: u32, text: *const c_char) -> u32 { let n = name(text); run(id).and_then(|r| r.l.blocks.iter().position(|b| b.name == n)).map_or(!0, |i| i as u32) }
    glUniformBlockBinding (id: u32, block: u32, binding: u32) { match run(id).and_then(|r| r.block_bindings.get_mut(block as usize)) { Some(b) => *b = binding, None => gl().fail(0x501) } }
    glBindBufferBase / glBindBufferBaseEXT (target: u32, i: u32, buffer: u32) { glBindBufferRange(target, i, buffer, 0, 0); }
    glBindBufferRange / glBindBufferRangeEXT (target: u32, i: u32, buffer: u32, offset: isize, size: isize) {
        crate::api::glBindBuffer(target, buffer);
        if target != 0x8A11 { crate::api::once(&format!("numbered buffer binding {target:#x}")); return; }
        if let Some(b) = gl().programs.uniform_buffers.get_mut(i as usize) { *b = (buffer, offset as u64); }
    }
    glTexBuffer / glTexBufferARB / glTexBufferEXT (target: u32, format: u32, buffer: u32) {
        let n = match format {
            0x8235 | 0x8236 | 0x822E => 1,
            0x823B | 0x823C | 0x8230 => 2,
            0x8D83 | 0x8D71 | 0x8815 => 3,
            0x8D82 | 0x8D70 | 0x8814 => 4,
            _ => { crate::api::once(&format!("buffer texture format {format:#x}")); return; }
        };
        let g = gl();
        let texture = g.programs.texel_bound[g.st.unit.min(15)];
        g.programs.texels.insert(texture, (buffer, n));
    }
    glProgramParameteri / glProgramParameteriARB (id: u32, what: u32, value: i32) {}
    // Nothing is offered, so nothing fits: the game compiles from the text again.
    glProgramBinary (id: u32, format: u32, data: *const c_void, size: i32) { let g = gl(); if let Some(p) = g.programs.list.get_mut(&id) { p.linked = false; } g.fail(0x500); }
    glGetProgramBinary (id: u32, room: i32, length: *mut i32, format: *mut u32, data: *mut c_void) { if !length.is_null() { *length = 0; } gl().fail(0x502); }
    glReleaseShaderCompiler () {}
}

/// Reads one uniform element back: index, kind, bits.
fn fetch(id: u32, at: i32, out: &mut dyn FnMut(usize, Base, u32)) {
    let Some(r) = run(id) else { return gl().fail(0x502) };
    let Some(&i) = r.at.get(at as usize) else { return gl().fail(0x502) };
    let e = &r.l.uniforms[i as usize];
    let Sort::Value(kind) = e.sort else { return out(0, Base::Int, r.units[at as usize]) };
    let Some((s, offset, stride)) = e.places.iter().enumerate().find_map(|(s, p)| if let Some(Spot::Value { offset, stride }) = p { Some((s, *offset, *stride)) } else { None }) else { return };
    for c in 0..kind.cols as u32 {
        for w in 0..kind.rows as u32 {
            let p = (offset + (at as u32 - e.location) * stride + c * 16 + w * 4) as usize;
            out((c * kind.rows as u32 + w) as usize, kind.base, u32::from_le_bytes(r.data[s][p..p + 4].try_into().unwrap()));
        }
    }
}
