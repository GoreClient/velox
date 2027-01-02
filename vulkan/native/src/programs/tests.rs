//! Every real shader of the game, the client and the renderer goes through the compiler here. Needs no graphics card,
//! except the last test, which makes real pipelines and is started by name.
use super::glsl::*;
use super::link::*;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};

fn root() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("../../..").canonicalize().unwrap()
}
fn compiler() -> &'static Compiler {
    struct One(Compiler);
    unsafe impl Sync for One {}
    unsafe impl Send for One {}
    static C: std::sync::OnceLock<One> = std::sync::OnceLock::new();
    &C.get_or_init(|| One(Compiler::load(&root().join("build/vulkan-next/third-party/shaderc/shaderc.dll")).unwrap())).0
}
/// One at a time: the compiler keeps no locks for us.
static TURN: std::sync::Mutex<()> = std::sync::Mutex::new(());

fn text(path: &str) -> String {
    let p = root().join(path);
    std::fs::read_to_string(&p).unwrap_or_else(|e| panic!("{}: {e}", p.display()))
}
const RENDERER: &str = "build/velox-189/branches/parity-1710/renderer/common/src/main";

struct Made {
    name: String,
    f: Stage,
    l: Linked,
}

fn unit(name: &str, kind: Kind, source: &str) -> Stage {
    let _turn = TURN.lock().unwrap_or_else(|e| e.into_inner());
    compiler().unit(kind, source).unwrap_or_else(|e| panic!("{name} {kind:?}: {e}"))
}
fn make(name: &str, v: Option<&str>, f: Option<&str>, attributes: &[(&str, u32)]) -> Made {
    let (v, f) = match (v, f) {
        (Some(v), Some(f)) => (unit(name, Kind::Vertex, v), unit(name, Kind::Fragment, f)),
        (None, Some(f)) => {
            let f = unit(name, Kind::Fragment, f);
            (unit(name, Kind::Vertex, &missing(Kind::Vertex, &f)), f)
        }
        (Some(v), None) => {
            let v = unit(name, Kind::Vertex, v);
            let f = unit(name, Kind::Fragment, &missing(Kind::Fragment, &v));
            (v, f)
        }
        _ => unreachable!(),
    };
    let attributes = attributes.iter().map(|(n, i)| (n.to_string(), *i)).collect();
    let l = link(&v, &f, &attributes, &HashMap::new()).unwrap_or_else(|e| panic!("{name}: {e}"));
    let m = Made { name: name.into(), f, l };
    verify(&m);
    m
}

/// What the final SPIR-V says itself: (storage class, location or binding, whether anything touches it).
fn variables(words: &[u32]) -> Vec<(u32, u32, bool)> {
    let mut list = vec![];
    let (mut at, mut used, mut vars) = (HashMap::new(), HashSet::new(), vec![]);
    let mut i = 5;
    while i < words.len() {
        let (n, op) = ((words[i] >> 16) as usize, words[i] & 0xffff);
        let w = &words[i..i + n];
        match op {
            71 if w[2] == 30 || w[2] == 33 => {
                at.insert(w[1], w[3]);
            }
            59 => vars.push((w[2], w[3])),
            61 | 65 => {
                used.insert(w[3]);
            }
            62 => {
                used.insert(w[1]);
            }
            _ => {}
        }
        i += n;
    }
    for (id, class) in vars {
        if let Some(&n) = at.get(&id) {
            list.push((class, n, used.contains(&id)));
        }
    }
    list
}

fn verify(m: &Made) {
    let n = &m.name;
    let (v, f) = (variables(&m.l.words[0]), variables(&m.l.words[1]));
    let of = |l: &[(u32, u32, bool)], class: u32| -> Vec<u32> { l.iter().filter(|x| x.0 == class && x.2).map(|x| x.1).collect() };
    let outs = of(&v, 3);
    assert_eq!(outs.len(), outs.iter().collect::<HashSet<_>>().len(), "{n}: two outputs on one place");
    for i in of(&f, 1) {
        assert!(outs.contains(&i), "{n}: fragment input {i} has no vertex output; outputs {outs:?}");
    }
    let ins = of(&v, 1);
    let mask: HashSet<u32> = m.l.attributes.iter().flat_map(|a| a.location..a.location + a.count.max(1) * a.kind.cols as u32).collect();
    for i in &ins {
        assert!(mask.contains(i), "{n}: vertex input {i} is not reported");
        assert!(*i < ATTRIBUTES);
    }
    assert_eq!(ins.len(), ins.iter().collect::<HashSet<_>>().len(), "{n}: two attributes on one place");
    // Things nobody touches would still have to match the pipeline: are there any?
    for x in v.iter().filter(|x| x.0 == 1 && !x.2) {
        panic!("{n}: unused vertex input {} is still declared", x.1);
    }
    for (s, l) in [(0, &v), (1, &f)] {
        for b in of(l, 0) {
            let s1 = m.l.samplers.get(b as usize - 2).unwrap_or_else(|| panic!("{n}: sampler binding {b} is not reported"));
            assert!(s1.stages & 1 << s != 0);
        }
        for b in of(l, 2) {
            assert_eq!(b, s, "{n}: uniform buffer binding");
        }
        assert!(m.l.sizes[s as usize] as usize == m.l.start[s as usize].len());
    }
    // Places do not overlap and stay inside the buffer.
    for s in 0..2 {
        let mut taken: Vec<(u32, u32, &str)> = vec![];
        for e in &m.l.uniforms {
            let (from, size) = match (e.places[s], e.sort) {
                (Some(Spot::Value { offset, stride }), Sort::Value(k)) => (offset, if e.count > 0 { stride * e.count } else { (k.cols as u32 - 1) * 16 + k.rows as u32 * 4 }),
                (Some(Spot::Texel { offset }), _) => (offset, 16),
                _ => continue,
            };
            assert!(from + size <= m.l.sizes[s], "{n}: {} is outside the buffer", e.name);
            for t in &taken {
                assert!(from >= t.1 || from + size <= t.0, "{n}: {} lies on {}", e.name, t.2);
            }
            taken.push((from, from + size, &e.name));
        }
    }
    let mut locations: Vec<u32> = m.l.uniforms.iter().flat_map(|e| e.location..e.location + e.count.max(1)).collect();
    let all = locations.len();
    locations.dedup();
    assert_eq!(all, locations.len());
}
fn entry<'a>(m: &'a Made, name: &str) -> &'a Entry {
    m.l.uniforms.iter().find(|e| e.name == name).unwrap_or_else(|| panic!("{}: `{name}` is not there: {:?}", m.name, m.l.uniforms.iter().map(|e| &e.name).collect::<Vec<_>>()))
}
fn at(m: &Made, name: &str) -> u32 {
    m.l.attributes.iter().find(|a| a.name == name).unwrap_or_else(|| panic!("{}: no attribute {name}", m.name)).location
}

// ---------------------------------------------------------------- the real sources

/// The game's own shaders, taken out of the player's jar into the build folder.
fn vanilla() -> PathBuf {
    static ONCE: std::sync::OnceLock<PathBuf> = std::sync::OnceLock::new();
    ONCE.get_or_init(|| {
        let to = std::env::current_exe().unwrap().with_file_name("game-shaders");
        std::fs::create_dir_all(&to).unwrap();
        let jar = root().join(".wiped/versions/1.8.9/1.8.9.jar");
        let jar = jar.to_string_lossy().trim_start_matches(r"\\?\").to_string();
        let ok = std::process::Command::new(r"C:\Windows\System32\tar.exe").arg("-xf").arg(jar).arg("-C").arg(&to).arg("assets/minecraft/shaders/program").status().unwrap();
        assert!(ok.success(), "the jar cannot be unpacked");
        to.join("assets/minecraft/shaders/program")
    })
    .clone()
}
/// All `"name": "x"` inside `"list": [ ... ]`, or the one text of `"key": "x"`.
fn json(s: &str, key: &str) -> Vec<String> {
    let Some(i) = s.find(&format!("\"{key}\"")) else { return vec![] };
    let rest = s[i + key.len() + 2..].trim_start().trim_start_matches(':').trim_start();
    let quoted = |s: &str| s.split('"').nth(1).unwrap().to_string();
    if !rest.starts_with('[') {
        return vec![quoted(rest)];
    }
    let mut depth = 0;
    let end = rest.char_indices().find(|(_, c)| {
        depth += matches!(c, '[') as i32 - matches!(c, ']') as i32;
        depth == 0
    });
    let list = &rest[..end.unwrap().0];
    if list.contains("\"name\"") { list.split("\"name\"").skip(1).map(|x| quoted(x.split_once(':').unwrap().1)).collect() } else { list.split('"').skip(1).step_by(2).map(String::from).collect() }
}
fn vanilla_programs() -> Vec<(Made, String)> {
    let dir = vanilla();
    let mut list = vec![];
    let mut names: Vec<_> = std::fs::read_dir(&dir).unwrap().map(|e| e.unwrap().path()).filter(|p| p.extension().is_some_and(|e| e == "json")).collect();
    names.sort();
    for p in names {
        let j = std::fs::read_to_string(&p).unwrap();
        let read = |n: &str, e: &str| std::fs::read_to_string(dir.join(format!("{n}.{e}"))).unwrap();
        let (v, f) = (read(&json(&j, "vertex")[0], "vsh"), read(&json(&j, "fragment")[0], "fsh"));
        list.push((make(&p.file_stem().unwrap().to_string_lossy(), Some(&v), Some(&f), &[]), j));
    }
    list
}

/// The text a Java constant holds.
fn java(source: &str, constant: &str, between: &str) -> String {
    let s = &source[source.find(constant).unwrap()..];
    let mut out: Vec<String> = vec![];
    let mut b = s.chars().peekable();
    let mut inside = false;
    let mut line = String::new();
    while let Some(c) = b.next() {
        match (inside, c) {
            (false, '"') => inside = true,
            (false, '/') if b.peek() == Some(&'/') => {
                b.by_ref().find(|c| *c == '\n');
            }
            (false, ';') => break,
            (false, _) => {}
            (true, '\\') => line.push(match b.next().unwrap() {
                'n' => '\n',
                't' => '\t',
                c => c,
            }),
            (true, '"') => {
                inside = false;
                out.push(std::mem::take(&mut line));
            }
            (true, c) => line.push(c),
        }
    }
    out.join(between)
}

type Element = (&'static str, u32, &'static str, u32, bool, bool);
/// The vertex formats of the renderer: name, offset, kind, count, normalised, whole numbers.
const COMPACT: &[Element] = &[("a_PosId", 0, "ushort", 4, false, true), ("a_Color", 8, "ubyte", 4, true, false), ("a_TexCoord", 12, "ushort", 2, false, true), ("a_LightCoord", 16, "uint", 1, false, true), ("a_RdhFactor", 20, "byte", 4, true, false)];
const VANILLA: &[Element] = &[("a_PosId", 0, "float", 3, false, false), ("a_Color", 12, "ubyte", 4, true, false), ("a_TexCoord", 16, "float", 2, false, false), ("a_LightCoord", 24, "uint", 1, false, true), ("a_RdhFactor", 28, "byte", 4, true, false)];
const RELATIVE_HEAD: &[Element] = &[("a_QuadData", 0, "uint", 2, false, true)];
const RELATIVE: &[Element] = &[("a_Position", 0, "ushort", 3, false, true), ("a_LightCoord", 6, "ushort", 1, false, true), ("a_TexCoord", 8, "ushort", 2, false, true), ("a_Color", 12, "ubyte", 4, true, false), ("a_LowBits", 16, "uint", 1, false, true)];
const RECORD_HEAD: &[Element] = &[("a_QuadA", 0, "uint", 4, false, true), ("a_QuadB", 16, "uint", 4, false, true)];
const RECORD: &[Element] = &[("a_Corner", 0, "uint", 1, false, true)];

fn kind_of(e: &Element) -> String {
    let base = if e.5 { "u" } else { "" };
    if e.3 == 1 { if e.5 { "uint".into() } else { "float".into() } } else { format!("{base}vec{}", e.3) }
}
/// The same text as the renderer's `VertexFetchGenerator`.
fn fetch(head: &[Element], vertex: &[Element], sizes: [u32; 2], pulled: bool) -> String {
    let mut o = String::new();
    for e in head.iter().chain(vertex) {
        o += &format!("#define VERT_HAS_{}\n", e.0);
    }
    for e in head.iter().chain(vertex) {
        o += &format!("{}{} {};\n", if pulled { "" } else { "in " }, kind_of(e), e.0);
    }
    o += "\nint _vert_corner;\n\n";
    if !pulled {
        return o + "void _vert_fetch() {\n    _vert_corner = gl_VertexID % 4;\n}\n";
    }
    o += "#define VERT_CAN_FETCH_CORNERS\n\nuniform usamplerBuffer u_VertexData;\n\n";
    let read = |list: &[Element], prefix: &str, base: &str| {
        let mut words: Vec<u32> = vec![];
        for e in list {
            let size = if e.2.ends_with("byte") { 1 } else if e.2 == "ushort" { 2 } else { 4 };
            words.extend((0..e.3).map(|i| (e.1 + i * size) / 4));
        }
        words.sort();
        words.dedup();
        words.iter().map(|w| format!("    uint {prefix}{w} = texelFetch(u_VertexData, {base} + {w}).r;\n")).collect::<String>()
    };
    let value = |e: &Element, prefix: &str| {
        let v: Vec<String> = (0..e.3)
            .map(|i| {
                let size = if e.2.ends_with("byte") { 1 } else if e.2 == "ushort" { 2 } else { 4 };
                let (at, bits) = (e.1 + i * size, size * 8);
                let (w, shift) = (format!("{prefix}{}", at / 4), at % 4 * 8);
                let part = if bits == 32 { w.clone() } else if shift == 0 { format!("({w} & 0x{:X}u)", (1u64 << bits) - 1) } else { format!("(({w} >> {shift}u) & 0x{:X}u)", (1u64 << bits) - 1) };
                match (e.2, e.4) {
                    ("float", _) => format!("uintBitsToFloat({w})"),
                    ("byte", true) => format!("max(float((int(({w} << {}u)) >> 24)) / 127.0, -1.0)", 24 - shift),
                    (_, true) => format!("(float({part}) / 255.0)"),
                    _ => part,
                }
            })
            .collect();
        if v.len() == 1 { v[0].clone() } else { format!("{}({})", kind_of(e), v.join(", ")) }
    };
    o += "struct _VertInputs {\n";
    for e in vertex {
        o += &format!("    {} {};\n", kind_of(e), e.0);
    }
    let (h, s) = (sizes[0] / 4, sizes[1] / 4);
    let record = h + 4 * s;
    o += &format!("}};\n\n_VertInputs _vert_fetch_corner(int corner) {{\n    int _vf_vertex = ((gl_VertexID / 4) * {record}) + {}(corner * {s});\n", if h > 0 { format!("{h} + ") } else { String::new() });
    o += &read(vertex, "_vf_v", "_vf_vertex");
    o += "    _VertInputs v;\n";
    for e in vertex {
        o += &format!("    v.{} = {};\n", e.0, value(e, "_vf_v"));
    }
    o += "    return v;\n}\n\nvoid _vert_fetch() {\n    _vert_corner = gl_VertexID % 4;\n";
    if !head.is_empty() {
        o += &format!("    int _vf_record = (gl_VertexID / 4) * {record};\n");
        o += &read(head, "_vf_h", "_vf_record");
        for e in head {
            o += &format!("    {} = {};\n", e.0, value(e, "_vf_h"));
        }
    }
    o += "    _VertInputs v = _vert_fetch_corner(_vert_corner);\n";
    for e in vertex {
        o += &format!("    {0} = v.{0};\n", e.0);
    }
    o + "}\n"
}

/// `#import` like the renderer does it.
fn import(source: &str, extra: &[(&str, String)]) -> String {
    let mut o = String::new();
    for l in source.lines() {
        if let Some(n) = l.trim().strip_prefix("#import <").and_then(|x| x.strip_suffix('>')) {
            let t = match extra.iter().find(|e| e.0 == n) {
                Some(e) => e.1.clone(),
                None => {
                    let (space, path) = n.split_once(':').unwrap();
                    text(&format!("{RENDERER}/resources/assets/{space}/shaders/{path}"))
                }
            };
            o += &import(&t, extra);
        } else {
            o += l;
        }
        o.push('\n');
    }
    o
}
fn terrain(name: &str, format: &str, fetch: String, defines: &[&str]) -> Made {
    let extra = [("sodium:generated/vertex_fetch.glsl", fetch), ("sodium:generated/vertex_format.glsl", format!("#import <sodium:include/vertex_format/{format}.glsl>"))];
    let mut both = ["vsh", "fsh"].map(|e| {
        let s = import(&text(&format!("{RENDERER}/resources/assets/sodium/shaders/blocks/block_layer_opaque.{e}")), &extra);
        let (version, rest) = s.split_once('\n').unwrap();
        let d: String = defines.iter().map(|d| format!("#define {d}\n")).collect();
        format!("{version}\n{d}#define VERT_POS_SCALE 0.000030517578125\n#define VERT_POS_OFFSET -8.0\n#define VERT_TEX_SCALE 0.0000038146973\n{rest}")
    });
    let f = both[1].split_off(0);
    make(name, Some(&both[0]), Some(&f), &[])
}
fn terrains() -> Vec<Made> {
    let mut list = vec![];
    let sets: &[&[&str]] = &[
        &[],
        &["USE_FOG", "USE_FOG_SMOOTH"],
        &["USE_FOG", "USE_FOG_SMOOTH", "USE_SKY_FOG", "USE_FRAGMENT_DISCARD"],
        &["USE_FOG", "USE_FOG_EXP", "USE_CHUNK_FADE_IN"],
        &["USE_FOG", "USE_FOG_EXP2", "VELOX_VIGNETTE", "USE_FRAGMENT_DISCARD"],
        &["USE_FOG", "USE_FOG_SMOOTH", "VELOX_PAGE_SLOTS", "VELOX_PAGE_SLOT_COUNT 32", "VELOX_VIGNETTE"],
        &["USE_FOG", "USE_FOG_SMOOTH", "VELOX_FRAME_UBO"],
    ];
    for (i, d) in sets.iter().enumerate() {
        list.push(terrain(&format!("terrain compact {i}"), "compact", fetch(&[], COMPACT, [0, 24], false), d));
        list.push(terrain(&format!("terrain vanilla-like {i}"), "vanilla_like", fetch(&[], VANILLA, [0, 32], false), d));
        list.push(terrain(&format!("terrain compact pulled {i}"), "compact", fetch(&[], COMPACT, [0, 24], true), d));
        if !d.contains(&"VELOX_PAGE_SLOTS") {
            list.push(terrain(&format!("terrain relative {i}"), "quad_relative", fetch(RELATIVE_HEAD, RELATIVE, [8, 20], true), d));
            list.push(terrain(&format!("terrain record {i}"), "velox_quad_record", fetch(RECORD_HEAD, RECORD, [32, 4], true), d));
        }
    }
    list.push(terrain("terrain greedy", "vanilla_like", fetch(&[], VANILLA, [0, 32], false), &["USE_FOG", "USE_FOG_SMOOTH", "VELOX_GREEDY"]));
    list
}
fn small() -> Vec<Made> {
    let v = |p: &str| text(&format!("{RENDERER}/resources/assets/{p}"));
    let full = v("velox/shaders/upscale/fullscreen.vsh");
    let mut list = vec![];
    for n in ["copy", "easu", "rcas"] {
        list.push(make(n, Some(&full), Some(&v(&format!("velox/shaders/upscale/{n}.fsh"))), &[]));
    }
    list.push(make("hiz", Some(&v("sodium/shaders/velox/hiz_downsample.vsh")), Some(&v("sodium/shaders/velox/hiz_downsample.fsh")), &[]));
    list.push(make("clouds", Some(&v("sodium/shaders/clouds/clouds.vsh")), Some(&v("sodium/shaders/clouds/clouds.fsh")), &[]));
    let p = text(&format!("{RENDERER}/java/org/taumc/velox/particle/ParticleShaders.java"));
    list.push(make("particles", Some(&java(&p, "String VERTEX", "\n")), Some(&java(&p, "String FRAGMENT", "\n")), &[]));
    let w = text("build/velox-189/night/client/client/src/main/java/gg/gore/client/studio/WorldColor.java");
    list.push(make("world colour", None, Some(&java(&w, "\"#version 120", "")), &[]));
    list
}

// ---------------------------------------------------------------- tests

#[test]
fn vanilla_shaders() {
    let list = vanilla_programs();
    assert!(list.len() > 20, "{} programs", list.len());
    let mut idle = vec![];
    for (m, j) in &list {
        assert_eq!(at(m, "Position"), 0, "{}", m.name);
        assert_eq!(entry(m, "ProjMat").gl, 0x8B5C);
        for u in json(j, "uniforms").iter().chain(&json(j, "samplers")) {
            if !m.l.uniforms.iter().any(|e| e.name == *u) {
                idle.push(format!("{}.{u}", m.name));
            }
        }
    }
    // Compared with the sources: declared but never read, or (overlay) covered by a picture that is always opaque.
    let known = "antialias.OutSize blobs.OutSize bumpy.OutSize downscale.OutSize invert.InSize ntsc_decode.BaseSampler outline_watercolor.LumaRamp overlay.InSize overlay.MosaicSize overlay.RedMatrix overlay.GreenMatrix overlay.BlueMatrix overlay.DiffuseSampler spider.InSize spider.Time";
    assert_eq!(idle.join(" "), known);
}

#[test]
fn renderer_and_client_shaders() {
    let list = small();
    let m = |n: &str| list.iter().find(|m| m.name == n).unwrap();
    let w = m("world colour");
    assert_eq!((entry(w, "scene").gl, entry(w, "strength").gl, entry(w, "grade").gl), (0x8B5E, 0x1406, 0x8B52));
    assert_eq!(w.l.attributes.iter().map(|a| (a.name.as_str(), a.source)).collect::<Vec<_>>(), [("gl_Vertex", 0), ("gl_MultiTexCoord0", 3)]);
    assert!(w.l.builtins[0].iter().any(|b| b.0 == Builtin::Mvp) && w.l.builtins[0].iter().any(|b| b.0 == Builtin::Texture));
    for n in ["copy", "easu", "rcas", "hiz"] {
        assert!(m(n).l.builtins[1].iter().any(|b| b.0 == Builtin::Flip), "{n} looks at gl_FragCoord");
    }
    assert!(m("hiz").l.attributes.is_empty());
    let p = m("particles");
    assert_eq!(["a_CenterSize", "a_Uv", "a_Color", "a_Light"].map(|n| at(p, n)), [0, 1, 2, 3]);
    assert!(p.l.builtins[1].iter().any(|b| b.0 == Builtin::Fog));
    let c = m("clouds");
    assert_eq!(entry(c, "CloudFaces").gl, 0x8DD0);
    assert_eq!(entry(c, "CloudFaces").sort, Sort::Texel);
}

#[test]
fn terrain_shaders() {
    for m in terrains() {
        let pulled = m.name.contains("pulled") || m.name.contains("re");
        let find = |n: &str| m.l.uniforms.iter().any(|e| e.name == n);
        assert!(find("u_BlockTex"), "{}", m.name);
        if !m.name.contains("greedy") && !m.name.contains("vanilla") {
            assert_eq!(pulled, find("u_VertexData"), "{}", m.name);
            assert_eq!(pulled, m.l.attributes.is_empty(), "{}", m.name);
        }
        if m.name.ends_with(" 6") {
            assert_eq!(m.l.blocks.len(), 1, "{}", m.name);
            assert!(m.l.blocks[0].size > 0);
        } else {
            assert!(m.l.blocks.is_empty());
            assert!(find("u_ModelViewMatrix"));
        }
    }
}

#[test]
fn uniform_places() {
    let m = make(
        "places",
        Some("#version 120\nattribute vec3 a; attribute mat3 m; attribute vec2 b; uniform mat3 turn; uniform vec3 list[4]; uniform float one=2.5, two; uniform bool on; varying vec2 uv; uniform vec2 never;\nvoid main(){ uv=b*two; gl_Position=vec4(turn*m*a+list[2]*one,on?1.0:0.0); }"),
        Some("#version 120\nuniform float two; varying vec2 uv; uniform sampler2D s[2]; uniform sampler2D t; struct L{vec3 p; float k;}; uniform L lights[2];\nvoid main(){ gl_FragData[0]=texture2D(s[0],uv)+texture2D(s[1],uv)+texture2D(t,uv)*two+vec4(lights[1].p,lights[0].k); }"),
        &[("b", 1)],
    );
    assert_eq!(at(&m, "b"), 1);
    assert_eq!(at(&m, "a"), 0);
    assert_eq!(at(&m, "m"), 2);
    assert!(m.l.uniforms.iter().all(|u| u.name != "never"));
    assert_eq!(entry(&m, "list").count, 4);
    assert_eq!(entry(&m, "turn").gl, 0x8B5B);
    assert!(matches!(entry(&m, "two").places, [Some(_), Some(_)]));
    let Some(Spot::Value { offset, .. }) = entry(&m, "one").places[0] else { panic!() };
    assert_eq!(m.l.start[0][offset as usize..offset as usize + 4], 2.5f32.to_le_bytes());
    assert_eq!(m.l.samplers.len(), 2);
    assert_eq!(m.l.samplers[0].count, 2);
    entry(&m, "lights[1].p");
    assert!(m.f.text.contains("gore_FragColor"));
}

#[test]
fn old_words() {
    // Names that became keywords, `unsigned int`, a function called like a new built-in, comments in odd places.
    make(
        "words",
        Some("#version 110\n/* x */ varying vec4 sample; uniform vec4 buffer;\nvoid main(){ sample=gl_Color*buffer; gl_FrontColor=gl_Color; gl_TexCoord[0]=gl_TextureMatrix[0]*gl_MultiTexCoord0; gl_Position=ftransform(); }"),
        Some("#version 110\n#ifdef GL_ES\nprecision mediump float;\n#endif\nvarying vec4 sample; uniform sampler2D texture;\nvec4 half4(vec4 filter){ return filter*.5; }\nvoid main(){ if(sample.a<.1) discard; gl_FragColor=half4(sample)+gl_Color+texture2D(texture,gl_TexCoord[0].xy); }"),
        &[],
    );
}

#[test]
fn alpha_test() {
    let m = make("alpha", Some("void main(){gl_Position=ftransform();gl_FrontColor=gl_Color;}"), Some("void main(){gl_FragColor=gl_Color;}"), &[]);
    let mut w = m.l.words[1].clone();
    assert!(set_alpha(&mut w, 4));
    assert_eq!(w.iter().zip(&m.l.words[1]).filter(|(a, b)| a != b).count(), 1);
    assert!(m.l.builtins[1].iter().any(|b| b.0 == Builtin::AlphaRef));
}

#[test]
fn errors() {
    let _turn = TURN.lock().unwrap_or_else(|e| e.into_inner());
    let e = compiler().unit(Kind::Fragment, "#version 120\nuniform vec4 a;\nvoid main(){\n gl_FragColor=b;\n}").unwrap_err();
    assert!(e.contains(":4:") && e.contains("'b'"), "{e}");
    assert!(compiler().unit(Kind::Fragment, "uniform float x;").is_err());
    let v = compiler().unit(Kind::Vertex, "void main(){gl_Position=vec4(0.0);}").unwrap();
    let f = compiler().unit(Kind::Fragment, "varying vec2 uv; void main(){gl_FragColor=uv.xyxy;}").unwrap();
    assert!(link(&v, &f, &HashMap::new(), &HashMap::new()).unwrap_err().contains("uv"));
}

/// The whole way on the real card without a window: OpenGL calls in, pixels out. Start with `-- --ignored on_the_card`.
/// `cargo test` does not run it by itself, because a game may be using the card.
#[test]
#[ignore]
fn on_the_card() {
    use crate::api::*;
    use crate::device::*;
    use crate::frame::*;
    use crate::gl::*;
    use crate::pipes::*;
    use crate::programs::*;
    use crate::vk::*;
    use std::ffi::CString;
    use std::ptr::null;

    unsafe fn program(v: Option<&str>, f: Option<&str>) -> u32 {
        unsafe {
            let p = glCreateProgram();
            for (kind, s) in [(0x8B31, v), (0x8B30, f)] {
                let Some(s) = s else { continue };
                let id = glCreateShader(kind);
                let c = CString::new(s).unwrap();
                glShaderSource(id, 1, &c.as_ptr(), null());
                glCompileShader(id);
                let mut ok = 0;
                glGetShaderiv(id, 0x8B81, &mut ok);
                assert_eq!(ok, 1);
                glAttachShader(p, id);
                glDeleteShader(id);
            }
            glLinkProgram(p);
            let mut ok = 0;
            glGetProgramiv(p, 0x8B82, &mut ok);
            assert_eq!(ok, 1);
            p
        }
    }
    unsafe fn place(p: u32, n: &str) -> i32 {
        let c = CString::new(n).unwrap();
        unsafe { glGetUniformLocation(p, c.as_ptr()) }
    }
    unsafe fn picture(w: i32, h: i32, data: Option<&[u8]>) -> u32 {
        unsafe {
            let mut t = 0;
            glGenTextures(1, &mut t);
            glBindTexture(0xDE1, t);
            glTexParameteri(0xDE1, 0x2801, 0x2600);
            glTexParameteri(0xDE1, 0x2800, 0x2600);
            glTexImage2D(0xDE1, 0, 0x8058, w, h, 0, 0x1908, 0x1401, data.map_or(null(), |d| d.as_ptr() as _));
            t
        }
    }
    /// R, G, B, A of one pixel, rows from the bottom.
    unsafe fn pixel(x: i32, y: i32) -> [u8; 4] {
        let mut b = [0u8; 4];
        unsafe { glReadPixels(x, y, 1, 1, 0x1908, 0x1401, b.as_mut_ptr() as _) };
        b
    }

    unsafe {
        // The compiler's place comes from the environment, as in the game.
        std::env::set_var("GORE_VK_SHADERC", root().join("build/vulkan-next/third-party/shaderc/shaderc.dll"));
        let d = Device::new(std::env::var_os("GORE_VK_VALIDATION").is_some()).unwrap_or_else(|e| panic!("{e:?}"));
        let pipes = Pipes::new(&d, None);
        let kind = VkSemaphoreTypeCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO, semaphoreType: VK_SEMAPHORE_TYPE_TIMELINE, ..Default::default() };
        let info = VkSemaphoreCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, pNext: &kind as *const _ as _, ..Default::default() };
        let mut timeline = 0;
        check(d.f.createSemaphore(d.device, &info, null(), &mut timeline), "frame counter");
        let s: &'static Shared = Box::leak(Box::new(Shared { d, pipes, timeline, presented: Default::default(), resize: Default::default(), window: Default::default(), cost: Default::default(), timing: false }));
        let (work, get) = std::sync::mpsc::channel();
        let (give, back) = std::sync::mpsc::channel();
        let end = Backend::new(s, 0);
        std::thread::spawn(move || end.run(get, give));
        GL = Box::leak(Box::new(Gl::new(s, work, back)));

        // Red, green below; blue, white above.
        let four = picture(2, 2, Some(&[255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 255]));
        let target = picture(64, 64, None);
        let mut fbo = 0;
        glGenFramebuffers(1, &mut fbo);
        glBindFramebuffer(0x8D40, fbo);
        glFramebufferTexture2D(0x8D40, 0x8CE0, 0xDE1, target, 0);
        glViewport(0, 0, 64, 64);
        glClearColor(0., 0., 0., 0.);
        glClear(0x4000);
        glBindTexture(0xDE1, four);
        let quarters = || [pixel(16, 16), pixel(48, 16), pixel(16, 48), pixel(48, 48)];
        let expected = [[255, 0, 0, 255], [0, 255, 0, 255], [0, 0, 255, 255], [255, 255, 255, 255]];

        // A game effect as 1.8.9 draws it: `Position` fed by glVertexPointer, four corners, its matrix with y downwards (the shader turns the picture back).
        let dir = vanilla();
        let read = |n: &str| std::fs::read_to_string(dir.join(n)).unwrap();
        let blit = program(Some(&read("blit.vsh")), Some(&read("blit.fsh")));
        glUseProgram(blit);
        let ortho: [f32; 16] = [2. / 64., 0., 0., 0., 0., -2. / 64., 0., 0., 0., 0., -2. / 999.9, 0., -1., 1., -1000.1 / 999.9, 1.];
        glUniformMatrix4fv(place(blit, "ProjMat"), 1, 0, ortho.as_ptr() as _);
        glUniform2f(place(blit, "InSize"), 64., 64.);
        glUniform2f(place(blit, "OutSize"), 64., 64.);
        glUniform4f(place(blit, "ColorModulate"), 1., 1., 1., 1.);
        glUniform1i(place(blit, "DiffuseSampler"), 0);
        let corners: [f32; 12] = [0., 0., -500., 64., 0., -500., 64., 64., -500., 0., 64., -500.];
        glEnableClientState(0x8074);
        glVertexPointer(3, 0x1406, 12, corners.as_ptr() as _);
        glDrawArrays(7, 0, 4);
        assert_eq!(quarters(), expected, "the picture as it is");
        // Another value between two draws of one frame.
        glViewport(0, 0, 32, 64);
        glUniform4f(place(blit, "ColorModulate"), 1., 0., 0., 1.);
        glDrawArrays(7, 0, 4);
        glViewport(32, 0, 32, 64);
        glUniform4f(place(blit, "ColorModulate"), 0., 0., 1., 1.);
        glDrawArrays(7, 0, 4);
        assert_eq!([pixel(8, 48), pixel(24, 48), pixel(40, 48), pixel(56, 48)], [[0, 0, 0, 255], [255, 0, 0, 255], [0, 0, 255, 255], [0, 0, 255, 255]]);
        glViewport(0, 0, 64, 64);
        glDisableClientState(0x8074);

        // The client's colour program: no vertex shader, glBegin, texture coordinates through the texture matrix.
        let w = text("build/velox-189/night/client/client/src/main/java/gg/gore/client/studio/WorldColor.java");
        let color = program(None, Some(&java(&w, "\"#version 120", "")));
        glUseProgram(color);
        glUniform1f(place(color, "strength"), 1.);
        glUniform1f(place(color, "light"), 1.);
        glUniform4f(place(color, "grade"), 1., 0., 1., 0.);
        glUniform4f(place(color, "tone"), 1., 0., 0., 0.);
        glUniform4f(place(color, "gain"), 1., 1., 1., 0.);
        let square = || {
            glBegin(7);
            for (x, y) in [(0., 0.), (1., 0.), (1., 1.), (0., 1.)] {
                glTexCoord2f(x, y);
                glVertex2f(x * 2. - 1., y * 2. - 1.);
            }
            glEnd();
        };
        square();
        assert_eq!(quarters(), expected, "the client's colours");
        glUniform1f(place(color, "light"), 0.);
        square();
        assert_eq!(quarters(), [[0, 0, 0, 255]; 4], "no brightness is black");

        // Alpha test after the shader, depth, gl_FragCoord with row 0 at the bottom.
        let v = "attribute vec4 Position; attribute vec2 uv; varying vec2 t; void main(){t=uv;gl_Position=Position;}";
        let half = program(Some(v), Some("varying vec2 t; void main(){gl_FragColor=vec4(gl_FragCoord.xy/64.0,0.0,t.x);}"));
        glUseProgram(half);
        let mesh: [f32; 30] = [-1., -1., 0., 0., 0., 1., -1., 0., 1., 0., 1., 1., 0., 1., 1., -1., -1., 0., 0., 0., 1., 1., 0., 1., 1., -1., 1., 0., 0., 1.];
        let mut buffer = 0;
        glGenBuffers(1, &mut buffer);
        glBindBuffer(0x8892, buffer);
        glBufferData(0x8892, 120, mesh.as_ptr() as _, 0x88E4);
        let at = |n: &str| glGetAttribLocation(half, CString::new(n).unwrap().as_ptr()) as u32;
        assert_eq!(at("Position"), 0);
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(at("uv"));
        glVertexAttribPointer(0, 3, 0x1406, 0, 20, null());
        glVertexAttribPointer(at("uv"), 2, 0x1406, 0, 20, 12 as _);
        glClear(0x4000);
        glEnable(0xBC0);
        glAlphaFunc(0x204, 0.5);
        glDrawArrays(4, 0, 6);
        assert_eq!(pixel(16, 16), [0; 4], "below one half nothing is drawn");
        let [r, g, _, a] = pixel(48, 16);
        assert!(r.abs_diff(193) < 3 && g.abs_diff(66) < 3 && a.abs_diff(193) < 3, "{r} {g} {a}");
        glAlphaFunc(0x201, 0.5);
        glDrawArrays(4, 0, 6);
        assert!(pixel(16, 16)[3].abs_diff(66) < 3);
        glDisable(0xBC0);

        // A buffer as a texture, a uniform buffer, an array and a unit without a picture.
        let f = "#version 330 core\nuniform isamplerBuffer cells; layout(std140) uniform Frame{vec4 tint; float more[2];}; uniform float list[3]; uniform sampler2D none; out vec4 c;\nvoid main(){ int i=int(gl_FragCoord.x)/16; c=vec4(float(texelFetch(cells,i).r)/255.0,tint.g*more[1],list[2],1.0)+texture(none,vec2(0.5))*0.0+vec4(texture(none,vec2(0.5)).rgb,0.0); }";
        let cells = program(Some(v), Some(f));
        glUseProgram(cells);
        let mut b = [0; 2];
        glGenBuffers(2, b.as_mut_ptr());
        glBindBuffer(0x8C2A, b[0]);
        glBufferData(0x8C2A, 12, [51i32, 102, 153].as_ptr() as _, 0x88E4);
        glBindBuffer(0x8A11, b[1]);
        glBufferData(0x8A11, 48, [0f32, 0.5, 0., 0., 9., 0., 0., 0., 0.8, 0., 0., 0.].as_ptr() as _, 0x88E4);
        glBindBufferBase(0x8A11, 2, b[1]);
        let block = CString::new("Frame").unwrap();
        glUniformBlockBinding(cells, glGetUniformBlockIndex(cells, block.as_ptr()), 2);
        let mut t = 0;
        glGenTextures(1, &mut t);
        glActiveTexture(0x84C0 + 15);
        glBindTexture(0x8C2A, t);
        glTexBuffer(0x8C2A, 0x8235, b[0]);
        glActiveTexture(0x84C0);
        glUniform1i(place(cells, "cells"), 15);
        glUniform1i(place(cells, "none"), 9);
        glUniform1f(place(cells, "list[2]"), 0.2);
        glDrawArrays(4, 0, 6);
        assert_eq!([8, 24, 40, 56].map(|x| pixel(x, 32)), [[51, 102, 51, 255], [102, 102, 51, 255], [153, 102, 51, 255], [0, 102, 51, 255]]);

        // Ordinary drawing afterwards is what it was.
        glDisableVertexAttribArray(0);
        glDisableVertexAttribArray(at("uv"));
        glUseProgram(0);
        glEnable(0xDE1);
        square();
        assert_eq!(quarters(), expected, "without a program");

        // Every real program becomes a pipeline of the driver.
        glDisable(0xDE1);
        let mut n = 0;
        for m in vanilla_programs().into_iter().map(|x| x.0).chain(small()).chain(terrains()) {
            let modules = [s.d.shader(&m.l.words[0]), s.d.shader(&m.l.words[1])];
            let layout = gl().programs.layouts(&s.d, &m.l.samplers).1;
            let mut k = PipeKey { program: 1, ..Default::default() };
            (k.fragment, k.class, k.mask, k.color) = (100_000 + n, 2, 15, VK_FORMAT_R8G8B8A8_UNORM);
            for a in &m.l.attributes {
                k.attrs[a.location as usize] = Attr { format: if a.kind.base == Base::Uint { VK_FORMAT_R32G32B32A32_UINT } else { VK_FORMAT_R32G32B32A32_SFLOAT } as u16, offset: 0, slot: 0, on: true };
            }
            k.strides[0] = 16;
            let i = s.pipes.add(k, modules, layout);
            assert!(s.pipes.get(&s.d, i, 0) != 0, "{}", m.name);
            n += 1;
        }
        println!("{n} real programs are pipelines of {}", s.d.name);
        assert_eq!(glGetError(), 0);
        glFinish();
    }
}
