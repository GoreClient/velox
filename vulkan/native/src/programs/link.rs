//! Two compiled shaders to one program: the same numbers for the same names. No graphics card needed.
use super::glsl::*;
use std::collections::{HashMap, HashSet};

/// Vertex attributes a draw can have.
pub const ATTRIBUTES: u32 = 8;
/// Where an attribute comes from when it is not one of the numbered arrays: `glVertexPointer` and so on.
pub const VERTEX: u8 = 0;
pub const NUMBERED: u8 = 16;

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Spot {
    Value { offset: u32, stride: u32 },
    Texel { offset: u32 },
}
#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Sort {
    Value(Type),
    /// Number in `Linked::samplers`.
    Sampler(u32),
    /// A texture that is a buffer.
    Texel,
}
#[derive(Clone, Debug)]
pub struct Entry {
    pub name: String,
    pub count: u32,
    /// OpenGL's number for the type.
    pub gl: u32,
    pub sort: Sort,
    /// Of the first element; the others follow.
    pub location: u32,
    /// In the vertex and the fragment buffer.
    pub places: [Option<Spot>; 2],
}
#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)]
pub struct Sampler {
    pub count: u32,
    /// 1 vertex, 2 fragment
    pub stages: u32,
    pub shadow: bool,
}
#[derive(Clone, Debug)]
pub struct Attribute {
    pub name: String,
    pub kind: Type,
    pub count: u32,
    pub location: u32,
    /// 0..5 = vertex, colour, normal, texture coordinate 0, 1, 2; `NUMBERED` = `glVertexAttribPointer`.
    pub source: u8,
}
#[derive(Clone, Debug)]
pub struct UniformBlock {
    pub name: String,
    pub size: u32,
    pub places: [Option<u32>; 2],
}
#[derive(Clone, Debug)]
pub struct Linked {
    pub words: [Vec<u32>; 2],
    #[cfg(test)]
    pub sizes: [u32; 2],
    pub start: [Vec<u8>; 2],
    pub uniforms: Vec<Entry>,
    /// Vulkan binding 2 + index.
    pub samplers: Vec<Sampler>,
    pub attributes: Vec<Attribute>,
    pub blocks: Vec<UniformBlock>,
    pub builtins: [Vec<(Builtin, u32)>; 2],
    pub outputs: Vec<(String, u32)>,
}

pub fn put(to: &mut [u8], at: u32, bits: u32) {
    to[at as usize..at as usize + 4].copy_from_slice(&bits.to_le_bytes());
}

fn free(taken: &mut HashSet<u32>, places: u32, most: u32) -> Option<u32> {
    let n = (0..=most.checked_sub(places)?).find(|n| (*n..n + places).all(|x| !taken.contains(&x)))?;
    taken.extend(n..n + places);
    Some(n)
}

/// `attributes` and `outputs`: numbers the game asked for by name.
pub fn link(v: &Stage, f: &Stage, attributes: &HashMap<String, u32>, outputs: &HashMap<String, u32>) -> Result<Linked, String> {
    let units = [v, f];
    let mut words = [v.words.clone(), f.words.clone()];

    // Attributes: numbers from the shader, then from the game, then what is left.
    let (mut taken, mut inputs, mut list) = (HashSet::new(), HashMap::new(), vec![]);
    let wish = |p: &Port| if p.name == "gl_Vertex" { Some(0) } else { p.fixed.or_else(|| attributes.get(&p.name).copied()) };
    for asked in [true, false] {
        for p in v.attributes.iter().filter(|p| p.used && wish(p).is_some() == asked) {
            let n = match wish(p) {
                Some(n) if n + p.places() <= ATTRIBUTES => {
                    taken.extend(n..n + p.places());
                    Some(n)
                }
                Some(_) => None,
                None => free(&mut taken, p.places(), ATTRIBUTES),
            };
            let location = n.ok_or_else(|| format!("error: no room for the attribute `{}`, there are {ATTRIBUTES}\n", p.name))?;
            inputs.insert(p.place, location);
            let source = ["gl_Vertex", "gl_Color", "gl_Normal", "gl_MultiTexCoord0", "gl_MultiTexCoord1", "gl_MultiTexCoord2"].iter().position(|n| *n == p.name).map_or(NUMBERED, |i| i as u8);
            list.push(Attribute { name: p.name.clone(), kind: p.kind, count: p.count, location, source });
        }
    }
    let mut spare = ATTRIBUTES..;
    for p in v.attributes.iter().filter(|p| !p.used) {
        inputs.insert(p.place, spare.nth(p.places() as usize - 1).unwrap() - (p.places() - 1));
    }

    // Varyings: by name, or by number when both shaders give one.
    let (mut out, mut into, mut next) = (HashMap::new(), HashMap::new(), 0);
    for p in &f.varyings {
        let other = v.varyings.iter().find(|o| o.name == p.name).or_else(|| v.varyings.iter().find(|o| o.fixed.is_some() && o.fixed == p.fixed));
        if let Some(o) = other
            && p.used
            && (o.kind, o.count) != (p.kind, p.count)
        {
            return Err(format!("error: `{}` has different types in the vertex and the fragment shader\n", p.name));
        }
        if p.used && other.is_none() && !p.name.starts_with("gl_") {
            return Err(format!("error: the fragment shader reads `{}`, the vertex shader does not have it\n", p.name));
        }
        into.insert(p.place, next);
        if let Some(o) = other {
            out.insert(o.place, next);
        }
        next += p.places();
    }
    for o in &v.varyings {
        out.entry(o.place).or_insert_with(|| {
            next += o.places();
            next - o.places()
        });
    }
    if next > 31 {
        return Err(format!("error: too many varyings ({next}, 31 are possible)\n"));
    }

    // Colour outputs.
    let (mut taken, mut colors, mut names) = (HashSet::new(), HashMap::new(), vec![]);
    let wish = |p: &Port| p.fixed.or_else(|| outputs.get(&p.name).copied());
    for asked in [true, false] {
        for p in f.outputs.iter().filter(|p| wish(p).is_some() == asked) {
            let n = match wish(p) {
                Some(n) => {
                    taken.extend(n..n + p.places());
                    n
                }
                None => free(&mut taken, p.places(), 8).ok_or("error: too many outputs\n")?,
            };
            colors.insert(p.place, n);
            names.push((p.name.clone(), n));
        }
    }

    // Uniforms.
    let (mut uniforms, mut samplers): (Vec<Entry>, Vec<Sampler>) = (vec![], vec![]);
    let mut bindings = [HashMap::new(), HashMap::new()];
    let mut start = [vec![0; v.size as usize], vec![0; f.size as usize]];
    let mut location = 0;
    for (s, u) in units.iter().enumerate() {
        for x in &u.uniforms {
            let (gl, sort) = match &x.what {
                What::Value { kind, .. } => (kind.gl(), Sort::Value(*kind)),
                What::Sampler { gl, .. } => (*gl, Sort::Sampler(samplers.len() as u32)),
                What::Texel { gl, .. } => (*gl, Sort::Texel),
            };
            let i = match uniforms.iter().position(|e| e.name == x.name) {
                Some(i) => i,
                None => {
                    if let Sort::Sampler(_) = sort {
                        samplers.push(Sampler { count: x.count.max(1), stages: 0, shadow: gl == 0x8B62 });
                    }
                    uniforms.push(Entry { name: x.name.clone(), count: x.count, gl, sort, location, places: [None; 2] });
                    location += x.count.max(1);
                    uniforms.len() - 1
                }
            };
            let e = &mut uniforms[i];
            if (e.gl, e.count) != (gl, x.count) {
                return Err(format!("error: the uniform `{}` has different types in the vertex and the fragment shader\n", x.name));
            }
            match &x.what {
                What::Sampler { binding, .. } => {
                    let Sort::Sampler(n) = e.sort else { unreachable!() };
                    samplers[n as usize].stages |= 1 << s;
                    bindings[s].insert(*binding, 2 + n);
                }
                What::Texel { offset, .. } => e.places[s] = Some(Spot::Texel { offset: *offset }),
                What::Value { kind, offset, stride, default } => {
                    e.places[s] = Some(Spot::Value { offset: *offset, stride: *stride });
                    for (k, d) in default.iter().enumerate() {
                        let (c, r) = (k as u32 / kind.rows as u32, k as u32 % kind.rows as u32);
                        let bits = match kind.base {
                            Base::Float => (*d as f32).to_bits(),
                            Base::Int => *d as i64 as u32,
                            Base::Uint => *d as i64 as u32,
                            Base::Bool => (*d != 0.) as u32,
                        };
                        put(&mut start[s], offset + c * 16 + r * 4, bits);
                    }
                }
            }
        }
        // Unused ones must not sit on a number that means something else now.
        let used: HashSet<u32> = bindings[s].keys().copied().collect();
        for b in 2..2 + 64 {
            if !used.contains(&b) {
                bindings[s].insert(b, b + 1000);
            }
        }
        if u.size > 65536 {
            return Err(format!("error: {} bytes of uniforms, 65536 are possible\n", u.size));
        }
    }
    let mut blocks: Vec<UniformBlock> = vec![];
    for (s, u) in units.iter().enumerate() {
        for b in &u.blocks {
            let i = blocks.iter().position(|x| x.name == b.name).unwrap_or_else(|| {
                blocks.push(UniformBlock { name: b.name.clone(), size: b.size, places: [None; 2] });
                blocks.len() - 1
            });
            blocks[i].places[s] = Some(b.offset);
            blocks[i].size = blocks[i].size.max(b.size);
        }
    }
    renumber(&mut words[0], &inputs, &out, &bindings[0]);
    renumber(&mut words[1], &into, &colors, &bindings[1]);
    Ok(Linked { words, #[cfg(test)] sizes: [v.size, f.size], start, uniforms, samplers, attributes: list, blocks, builtins: [v.builtins.clone(), f.builtins.clone()], outputs: names })
}

/// What stands in for a missing stage: the old fixed drawing, as far as the other stage looks at it.
pub fn missing(kind: Kind, other: &Stage) -> String {
    if kind == Kind::Fragment {
        return "#version 120\nvoid main(){gl_FragColor=gl_Color;}".into();
    }
    let mut s = String::from("#version 120\nvoid main(){gl_Position=ftransform();\n");
    for p in &other.varyings {
        s += &match p.name.as_str() {
            "gl_FrontColor" => "gl_FrontColor=gl_Color;\n".to_string(),
            "gl_FogFragCoord" => "gl_FogFragCoord=abs((gl_ModelViewMatrix*gl_Vertex).z);\n".into(),
            n => match n.strip_prefix("gl_TexCoord") {
                Some(k @ ("0" | "1" | "2")) => format!("gl_TexCoord[{k}]=gl_TextureMatrix[{k}]*gl_MultiTexCoord{k};\n"),
                _ => continue,
            },
        };
    }
    s + "}"
}
