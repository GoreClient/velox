//! Old and new OpenGL shader text to SPIR-V. No graphics card and no other engine file needed.
//!
//! How: the preprocessor of shaderc resolves macros, then the text is read as tokens. Every global uniform gets its own
//! small block with a fixed offset in one buffer per stage, every attribute, varying and sampler a provisional number.
//! What is left in the SPIR-V afterwards is what the shader really uses; `renumber` sets the final numbers when linking.
use std::collections::{HashMap, HashSet};
use std::ffi::{CStr, CString, c_char, c_int, c_void};

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Kind {
    Vertex,
    Fragment,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Base {
    Float,
    Int,
    Uint,
    Bool,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Type {
    pub base: Base,
    pub cols: u8,
    pub rows: u8,
}
impl Type {
    pub fn parse(s: &str) -> Option<Type> {
        let t = |base, cols, rows| Some(Type { base, cols, rows });
        let digit = |c: u8| (b'2'..=b'4').contains(&c).then(|| c - b'0');
        match s {
            "float" => return t(Base::Float, 1, 1),
            "int" => return t(Base::Int, 1, 1),
            "uint" => return t(Base::Uint, 1, 1),
            "bool" => return t(Base::Bool, 1, 1),
            _ => {}
        }
        if let Some(r) = s.strip_prefix("mat") {
            let r = r.as_bytes();
            return match r.len() {
                1 => t(Base::Float, digit(r[0])?, digit(r[0])?),
                3 if r[1] == b'x' => t(Base::Float, digit(r[0])?, digit(r[2])?),
                _ => None,
            };
        }
        let i = s.find("vec")?;
        let base = match &s[..i] {
            "" => Base::Float,
            "i" => Base::Int,
            "u" => Base::Uint,
            "b" => Base::Bool,
            _ => return None,
        };
        let r = s[i + 3..].as_bytes();
        if r.len() == 1 { t(base, 1, digit(r[0])?) } else { None }
    }
    pub fn matrix(&self) -> bool {
        self.cols > 1
    }
    /// Size and alignment by the std140 rules.
    fn room(&self) -> (u32, u32) {
        if self.matrix() {
            return (16 * self.cols as u32, 16);
        }
        match self.rows {
            1 => (4, 4),
            2 => (8, 8),
            3 => (12, 16),
            _ => (16, 16),
        }
    }
    /// The number OpenGL has for the type.
    pub fn gl(&self) -> u32 {
        let r = self.rows as u32;
        if self.matrix() {
            return match (self.cols, self.rows) {
                (2, 2) => 0x8B5A,
                (3, 3) => 0x8B5B,
                (4, 4) => 0x8B5C,
                (2, 3) => 0x8B65,
                (2, 4) => 0x8B66,
                (3, 2) => 0x8B67,
                (3, 4) => 0x8B68,
                (4, 2) => 0x8B69,
                _ => 0x8B6A,
            };
        }
        let (one, two) = match self.base {
            Base::Float => (0x1406, 0x8B50),
            Base::Int => (0x1404, 0x8B53),
            Base::Bool => (0x8B56, 0x8B57),
            Base::Uint => (0x1405, 0x8DC6),
        };
        if r == 1 { one } else { two + r - 2 }
    }
}

/// A value the shader reads from OpenGL's fixed state.
#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)]
pub enum Builtin {
    ModelView,
    Projection,
    Mvp,
    ModelViewInverse,
    ProjectionInverse,
    MvpInverse,
    ModelViewTranspose,
    ProjectionTranspose,
    MvpTranspose,
    ModelViewInverseTranspose,
    Normal,
    /// `mat4[8]`
    Texture,
    /// colour, then density, start, end, 1 / (end - start)
    Fog,
    /// 8 x { ambient, diffuse, specular, position, half vector }
    Lights,
    LightModel,
    /// emission, ambient, diffuse, specular, shininess
    Material,
    Color,
    CurrentNormal,
    /// `vec4[3]`
    Uv,
    /// Bits of the fixed vertex arrays the draw really has (1 vertex, 2 colour, 4 normal, 8, 16, 32 texture coordinates).
    Has,
    /// height and -1 for the window, 0 and 1 for a texture
    Flip,
    AlphaRef,
}

/// (name in the source, name in our text, what, type, array or 0)
const BUILTINS: &[(&str, &str, Builtin, &str, u32)] = &[
    ("gl_ModelViewMatrix", "gore_ModelViewMatrix", Builtin::ModelView, "mat4", 0),
    ("gl_ProjectionMatrix", "gore_ProjectionMatrix", Builtin::Projection, "mat4", 0),
    ("gl_ModelViewProjectionMatrix", "gore_ModelViewProjectionMatrix", Builtin::Mvp, "mat4", 0),
    ("gl_ModelViewMatrixInverse", "gore_ModelViewMatrixInverse", Builtin::ModelViewInverse, "mat4", 0),
    ("gl_ProjectionMatrixInverse", "gore_ProjectionMatrixInverse", Builtin::ProjectionInverse, "mat4", 0),
    ("gl_ModelViewProjectionMatrixInverse", "gore_ModelViewProjectionMatrixInverse", Builtin::MvpInverse, "mat4", 0),
    ("gl_ModelViewMatrixTranspose", "gore_ModelViewMatrixTranspose", Builtin::ModelViewTranspose, "mat4", 0),
    ("gl_ProjectionMatrixTranspose", "gore_ProjectionMatrixTranspose", Builtin::ProjectionTranspose, "mat4", 0),
    ("gl_ModelViewProjectionMatrixTranspose", "gore_ModelViewProjectionMatrixTranspose", Builtin::MvpTranspose, "mat4", 0),
    ("gl_ModelViewMatrixInverseTranspose", "gore_ModelViewMatrixInverseTranspose", Builtin::ModelViewInverseTranspose, "mat4", 0),
    ("gl_NormalMatrix", "gore_NormalMatrix", Builtin::Normal, "mat3", 0),
    ("gl_TextureMatrix", "gore_TextureMatrix", Builtin::Texture, "mat4", 8),
    ("gl_Fog", "gore_Fog", Builtin::Fog, "gore_FogParameters", 0),
    ("gl_LightSource", "gore_LightSource", Builtin::Lights, "gore_LightSourceParameters", 8),
    ("gl_LightModel", "gore_LightModel", Builtin::LightModel, "gore_LightModelParameters", 0),
    ("gl_FrontMaterial", "gore_FrontMaterial", Builtin::Material, "gore_MaterialParameters", 0),
    ("", "gore_CurrentColor", Builtin::Color, "vec4", 0),
    ("", "gore_CurrentNormal", Builtin::CurrentNormal, "vec3", 0),
    ("", "gore_CurrentUv", Builtin::Uv, "vec4", 3),
    ("", "gore_Has", Builtin::Has, "uint", 0),
    ("", "gore_Flip", Builtin::Flip, "vec2", 0),
    ("", "gore_AlphaRef", Builtin::AlphaRef, "float", 0),
];
const STRUCTS: &[(&str, &[(&str, &str)])] = &[
    ("gore_FogParameters", &[("vec4", "color"), ("float", "density"), ("float", "start"), ("float", "end"), ("float", "scale")]),
    ("gore_LightSourceParameters", &[("vec4", "ambient"), ("vec4", "diffuse"), ("vec4", "specular"), ("vec4", "position"), ("vec4", "halfVector")]),
    ("gore_LightModelParameters", &[("vec4", "ambient")]),
    ("gore_MaterialParameters", &[("vec4", "emission"), ("vec4", "ambient"), ("vec4", "diffuse"), ("vec4", "specular"), ("float", "shininess")]),
];
/// Fixed vertex arrays: name in the source, input, type, bit in `Has`, what to use when the draw has no such array.
const ARRAYS: &[(&str, &str, &str, u32, &str)] = &[
    ("gl_Vertex", "gore_inVertex", "vec4", 0, ""),
    ("gl_Color", "gore_inColor", "vec4", 1, "gore_CurrentColor"),
    ("gl_Normal", "gore_inNormal", "vec3", 2, "gore_CurrentNormal"),
    ("gl_MultiTexCoord0", "gore_inUv0", "vec4", 3, "gore_CurrentUv[0]"),
    ("gl_MultiTexCoord1", "gore_inUv1", "vec4", 4, "gore_CurrentUv[1]"),
    ("gl_MultiTexCoord2", "gore_inUv2", "vec4", 5, "gore_CurrentUv[2]"),
];

#[derive(Clone, Debug)]
pub enum What {
    Value { kind: Type, offset: u32, stride: u32, default: Vec<f64> },
    /// Provisional binding.
    Sampler { gl: u32, binding: u32 },
    /// A texture that is a buffer: four words at this offset hold its address, the numbers per element and the elements.
    Texel { gl: u32, offset: u32 },
}
#[derive(Clone, Debug)]
pub struct Uniform {
    pub name: String,
    /// 0 = no array.
    pub count: u32,
    pub what: What,
}

#[derive(Clone, Debug)]
pub struct Port {
    pub name: String,
    pub kind: Type,
    pub count: u32,
    /// Provisional number in the SPIR-V.
    pub place: u32,
    pub fixed: Option<u32>,
    pub used: bool,
}
impl Port {
    pub fn places(&self) -> u32 {
        self.count.max(1) * self.kind.cols as u32
    }
}

/// A uniform block: the shader reads it through an address kept at `offset`.
#[derive(Clone, Debug)]
pub struct Block {
    pub name: String,
    pub offset: u32,
    pub size: u32,
}

/// One compiled shader.
#[derive(Clone, Debug)]
pub struct Stage {
    pub kind: Kind,
    pub words: Vec<u32>,
    /// Bytes of the uniform buffer.
    pub size: u32,
    pub uniforms: Vec<Uniform>,
    pub builtins: Vec<(Builtin, u32)>,
    pub blocks: Vec<Block>,
    /// Vertex attributes; the fixed arrays are called `gl_Vertex` and so on.
    pub attributes: Vec<Port>,
    /// Vertex outputs or fragment inputs.
    pub varyings: Vec<Port>,
    pub outputs: Vec<Port>,
    /// The text that was given to the compiler, for looking into problems.
    pub text: String,
}

// ---------------------------------------------------------------- shaderc

type P = *mut c_void;
pub struct Compiler {
    compiler: P,
    options: P,
    compile: unsafe extern "C" fn(P, *const c_char, usize, c_int, *const c_char, *const c_char, P) -> P,
    preprocess: unsafe extern "C" fn(P, *const c_char, usize, c_int, *const c_char, *const c_char, P) -> P,
    status: unsafe extern "C" fn(P) -> c_int,
    message: unsafe extern "C" fn(P) -> *const c_char,
    length: unsafe extern "C" fn(P) -> usize,
    bytes: unsafe extern "C" fn(P) -> *const u8,
    release: unsafe extern "C" fn(P),
}

#[link(name = "kernel32")]
unsafe extern "system" {
    fn LoadLibraryW(name: *const u16) -> P;
    fn GetProcAddress(module: P, name: *const c_char) -> *const c_void;
}

impl Compiler {
    pub fn load(file: &std::path::Path) -> Result<Compiler, String> {
        use std::os::windows::ffi::OsStrExt;
        let wide: Vec<u16> = file.as_os_str().encode_wide().chain([0]).collect();
        unsafe {
            let dll = LoadLibraryW(wide.as_ptr());
            if dll.is_null() {
                return Err(format!("the shader compiler {} cannot be loaded", file.display()));
            }
            let get = |n: &CStr| {
                let p = GetProcAddress(dll, n.as_ptr());
                if p.is_null() { Err(format!("{} is missing in the shader compiler", n.to_string_lossy())) } else { Ok(p as P) }
            };
            macro_rules! f {
                ($n:literal, $t:ty) => {
                    std::mem::transmute::<P, $t>(get($n)?)
                };
            }
            let compiler = f!(c"shaderc_compiler_initialize", unsafe extern "C" fn() -> P)();
            let options = f!(c"shaderc_compile_options_initialize", unsafe extern "C" fn() -> P)();
            if compiler.is_null() || options.is_null() {
                return Err("the shader compiler does not start".into());
            }
            // Vulkan 1.3, SPIR-V 1.6, optimise for speed: unused things disappear, which is how we know what is used.
            f!(c"shaderc_compile_options_set_target_env", unsafe extern "C" fn(P, c_int, u32))(options, 0, (1 << 22) | (3 << 12));
            f!(c"shaderc_compile_options_set_target_spirv", unsafe extern "C" fn(P, c_int))(options, 0x010600);
            f!(c"shaderc_compile_options_set_optimization_level", unsafe extern "C" fn(P, c_int))(options, 2);
            f!(c"shaderc_compile_options_set_suppress_warnings", unsafe extern "C" fn(P))(options);
            Ok(Compiler {
                compiler,
                options,
                compile: f!(c"shaderc_compile_into_spv", unsafe extern "C" fn(P, *const c_char, usize, c_int, *const c_char, *const c_char, P) -> P),
                preprocess: f!(c"shaderc_compile_into_preprocessed_text", unsafe extern "C" fn(P, *const c_char, usize, c_int, *const c_char, *const c_char, P) -> P),
                status: f!(c"shaderc_result_get_compilation_status", unsafe extern "C" fn(P) -> c_int),
                message: f!(c"shaderc_result_get_error_message", unsafe extern "C" fn(P) -> *const c_char),
                length: f!(c"shaderc_result_get_length", unsafe extern "C" fn(P) -> usize),
                bytes: f!(c"shaderc_result_get_bytes", unsafe extern "C" fn(P) -> *const u8),
                release: f!(c"shaderc_result_release", unsafe extern "C" fn(P)),
            })
        }
    }

    fn run(&self, spirv: bool, kind: Kind, text: &str) -> Result<Vec<u8>, String> {
        let name = CString::new("shader").unwrap();
        let main = CString::new("main").unwrap();
        let f = if spirv { self.compile } else { self.preprocess };
        unsafe {
            let r = f(self.compiler, text.as_ptr() as _, text.len(), (kind == Kind::Fragment) as c_int, name.as_ptr(), main.as_ptr(), self.options);
            if r.is_null() {
                return Err("the shader compiler gave no answer".into());
            }
            let out = if (self.status)(r) == 0 {
                Ok(std::slice::from_raw_parts((self.bytes)(r), (self.length)(r)).to_vec())
            } else {
                Err(CStr::from_ptr((self.message)(r)).to_string_lossy().into_owned())
            };
            (self.release)(r);
            out
        }
    }

    pub fn unit(&self, kind: Kind, source: &str) -> Result<Stage, String> {
        let clean = self.run(false, kind, &prepare(source, kind)).map_err(|e| format!("{e}(preprocessor)"))?;
        let clean = String::from_utf8_lossy(&clean).into_owned();
        // Our own first lines out, so that the line numbers of errors are those of the game's text.
        let clean = clean.split_once("#line 1\n").map_or(clean.as_str(), |x| x.1);
        let mut u = Reader::new(kind).read(clean)?;
        let code = self.run(true, kind, &u.text).map_err(|e| e.replace("gore_main", "main").replace("gore_", "gl_"))?;
        u.words = code.chunks_exact(4).map(|b| u32::from_le_bytes(b.try_into().unwrap())).collect();
        reflect(&mut u)?;
        Ok(u)
    }
}

// ---------------------------------------------------------------- text

fn word(c: u8) -> bool {
    c.is_ascii_alphanumeric() || c == b'_'
}

/// Replaces whole words.
fn replace_words(line: &str, f: &dyn Fn(&str) -> Option<String>) -> String {
    let b = line.as_bytes();
    let mut out = String::with_capacity(line.len());
    let mut i = 0;
    while i < b.len() {
        let s = i;
        if word(b[i]) {
            while i < b.len() && word(b[i]) {
                i += 1;
            }
            match f(&line[s..i]) {
                Some(x) => out += &x,
                None => out += &line[s..i],
            }
        } else {
            while i < b.len() && !word(b[i]) {
                i += 1;
            }
            out += &line[s..i];
        }
    }
    out
}

/// Makes the text digestible for a Vulkan GLSL preprocessor without changing its line numbers.
fn prepare(source: &str, kind: Kind) -> String {
    let source = source.replace("\r\n", "\n").replace('\r', "\n").replace('\0', "");
    let (mut version, mut core) = (110, false);
    let mut body = String::with_capacity(source.len() + 256);
    let mut seen = false;
    for line in source.split('\n') {
        let t = line.trim_start().strip_prefix('#').map(str::trim_start).unwrap_or("");
        if !seen && let Some(v) = t.strip_prefix("version") {
            seen = true;
            let mut w = v.split_whitespace();
            version = w.next().and_then(|n| n.parse().ok()).unwrap_or(110);
            core = version >= 150 && w.next() != Some("compatibility");
        } else if t.starts_with("extension") {
            // Everything we understand is always on.
        } else {
            // Names with GL_ may not be defined by a shader compiler's user, so they get another name.
            body += &replace_words(line, &|w| match w {
                "__VERSION__" => Some(version.to_string()),
                _ => w.strip_prefix("GL_").map(|x| format!("gore_GL_{x}")),
            });
        }
        body.push('\n');
    }
    let mut head = String::from("#version 450\n");
    for x in ["EXT_gpu_shader4", "ARB_shader_texture_lod", "ARB_texture_rectangle", "ARB_gpu_shader5", "ARB_shading_language_420pack", "ARB_explicit_attrib_location", "ARB_draw_instanced", "ARB_shader_bit_encoding"] {
        head += &format!("#define gore_GL_{x} 1\n");
    }
    if version >= 150 {
        head += if core { "#define gore_GL_core_profile 1\n" } else { "#define gore_GL_compatibility_profile 1\n" };
    }
    if kind == Kind::Fragment {
        head += "#define gore_GL_FRAGMENT_PRECISION_HIGH 1\n";
    }
    head + "#line 1\n" + &body
}

#[derive(Clone, Copy, PartialEq, Debug)]
enum T<'a> {
    Word(&'a str),
    Number(&'a str),
    Sign(char),
    Space(&'a str),
}
fn tokens(s: &str) -> Vec<T<'_>> {
    let b = s.as_bytes();
    let mut v = vec![];
    let mut i = 0;
    let mut fresh = true;
    while i < b.len() {
        let c = b[i];
        let s0 = i;
        if c.is_ascii_whitespace() {
            while i < b.len() && b[i].is_ascii_whitespace() {
                fresh |= b[i] == b'\n';
                i += 1;
            }
            v.push(T::Space(&s[s0..i]));
            continue;
        }
        if c == b'#' && fresh {
            // A directive the preprocessor left behind: only `#line` and `#pragma` and our own version line.
            while i < b.len() && b[i] != b'\n' {
                i += 1;
            }
            continue;
        }
        fresh = false;
        if c.is_ascii_digit() || c == b'.' && b.get(i + 1).is_some_and(u8::is_ascii_digit) {
            let hex = c == b'0' && matches!(b.get(i + 1), Some(b'x' | b'X'));
            while i < b.len() && (word(b[i]) || b[i] == b'.' || !hex && matches!(b[i], b'+' | b'-') && matches!(b[i - 1], b'e' | b'E')) {
                i += 1;
            }
            v.push(T::Number(&s[s0..i]));
        } else if word(c) {
            while i < b.len() && word(b[i]) {
                i += 1;
            }
            v.push(T::Word(&s[s0..i]));
        } else {
            let ch = s[i..].chars().next().unwrap();
            i += ch.len_utf8();
            v.push(T::Sign(ch));
        }
    }
    v
}
fn join(t: &[T]) -> String {
    let mut s = String::new();
    for x in t {
        match x {
            T::Word(w) | T::Number(w) | T::Space(w) => s += w,
            T::Sign(c) => s.push(*c),
        }
    }
    s
}
fn line_ends(t: &[T]) -> String {
    "\n".repeat(t.iter().map(|x| if let T::Space(s) = x { s.matches('\n').count() } else { 0 }).sum())
}

/// Numbers in a constant expression: `3`, `vec3(1.0, 2.0, 3.0)`, `4 * 2`. None when it is more than that.
fn constant(t: &[T], known: &HashMap<String, f64>) -> Option<Vec<f64>> {
    let t: Vec<T> = t.iter().copied().filter(|x| !matches!(x, T::Space(_))).collect();
    let mut i = 0;
    let v = sum(&t, &mut i, known)?;
    return (i == t.len()).then_some(v);

    fn each(a: Vec<f64>, b: Vec<f64>, f: fn(f64, f64) -> f64) -> Option<Vec<f64>> {
        match (a.len(), b.len()) {
            (x, y) if x == y => Some(a.iter().zip(&b).map(|(a, b)| f(*a, *b)).collect()),
            (1, _) => Some(b.iter().map(|b| f(a[0], *b)).collect()),
            (_, 1) => Some(a.iter().map(|a| f(*a, b[0])).collect()),
            _ => None,
        }
    }
    fn sum(t: &[T], i: &mut usize, k: &HashMap<String, f64>) -> Option<Vec<f64>> {
        let mut a = product(t, i, k)?;
        while let Some(T::Sign(c @ ('+' | '-'))) = t.get(*i) {
            *i += 1;
            let b = product(t, i, k)?;
            a = each(a, b, if *c == '+' { |a, b| a + b } else { |a, b| a - b })?;
        }
        Some(a)
    }
    fn product(t: &[T], i: &mut usize, k: &HashMap<String, f64>) -> Option<Vec<f64>> {
        let mut a = one(t, i, k)?;
        while let Some(T::Sign(c @ ('*' | '/'))) = t.get(*i) {
            *i += 1;
            let b = one(t, i, k)?;
            a = each(a, b, if *c == '*' { |a, b| a * b } else { |a, b| a / b })?;
        }
        Some(a)
    }
    fn one(t: &[T], i: &mut usize, k: &HashMap<String, f64>) -> Option<Vec<f64>> {
        let x = *t.get(*i)?;
        *i += 1;
        match x {
            T::Sign('-') => Some(one(t, i, k)?.iter().map(|x| -x).collect()),
            T::Sign('+') => one(t, i, k),
            T::Sign('(') => {
                let v = sum(t, i, k)?;
                *i += 1;
                (t.get(*i - 1) == Some(&T::Sign(')'))).then_some(v)
            }
            T::Number(n) => {
                let n = n.to_ascii_lowercase();
                if let Some(h) = n.strip_prefix("0x") {
                    return Some(vec![i64::from_str_radix(h.trim_end_matches('u'), 16).ok()? as f64]);
                }
                Some(vec![n.trim_end_matches("lf").trim_end_matches(['f', 'u']).parse().ok()?])
            }
            T::Word("true") => Some(vec![1.]),
            T::Word("false") => Some(vec![0.]),
            T::Word(w) if t.get(*i) == Some(&T::Sign('(')) => {
                let kind = Type::parse(w)?;
                let mut v = vec![];
                loop {
                    *i += 1;
                    v.extend(sum(t, i, k)?);
                    match t.get(*i)? {
                        T::Sign(',') => {}
                        T::Sign(')') => break,
                        _ => return None,
                    }
                }
                *i += 1;
                let n = kind.cols as usize * kind.rows as usize;
                if v.len() == 1 && kind.matrix() {
                    let d = v[0];
                    v = (0..n).map(|i| if i / kind.rows as usize == i % kind.rows as usize { d } else { 0. }).collect();
                } else if v.len() == 1 {
                    v = vec![v[0]; n];
                }
                if matches!(kind.base, Base::Int | Base::Uint) {
                    v.iter_mut().for_each(|x| *x = x.trunc());
                }
                (v.len() == n).then_some(v)
            }
            T::Word(w) => Some(vec![*k.get(w)?]),
            _ => None,
        }
    }
}

type Struct = Vec<(String, String, u32)>;

/// Words that became reserved after the shader was written.
const RESERVED: &[&str] = &[
    "sample", "patch", "subroutine", "buffer", "shared", "coherent", "restrict", "readonly", "writeonly", "precise", "resource", "common", "partition", "active", "filter", "input", "output", "superp", "double", "half", "fixed", "smooth", "flat",
    "noperspective", "uint",
];

/// Functions that old shaders do not know, so they use the names for variables.
const FUNCTIONS: &[&str] = &["texture", "textureLod", "textureProj", "textureProjLod", "textureGrad", "textureOffset", "textureLodOffset", "textureGradOffset", "textureSize", "texelFetch", "texelFetchOffset"];

struct Reader {
    kind: Kind,
    out: String,
    structs: HashMap<String, Struct>,
    consts: HashMap<String, f64>,
    uniforms: Vec<Uniform>,
    blocks: Vec<Block>,
    attributes: Vec<Port>,
    varyings: Vec<Port>,
    outputs: Vec<Port>,
    builtins: Vec<(Builtin, u32)>,
    size: u32,
    pieces: u32,
    samplers: u32,
    texels: HashSet<String>,
    renamed: HashSet<String>,
    /// Member of an unnamed uniform block -> how to reach it.
    members: HashMap<String, String>,
    references: bool,
    globals: HashSet<&'static str>,
}

impl Reader {
    fn new(kind: Kind) -> Reader {
        Reader {
            kind,
            out: String::new(),
            structs: STRUCTS.iter().map(|(n, m)| (n.to_string(), m.iter().map(|(t, n)| (t.to_string(), n.to_string(), 0)).collect())).collect(),
            consts: HashMap::new(),
            uniforms: vec![],
            blocks: vec![],
            attributes: vec![],
            varyings: vec![],
            outputs: vec![],
            builtins: vec![],
            size: 0,
            pieces: 0,
            samplers: 0,
            texels: HashSet::new(),
            renamed: HashSet::new(),
            members: HashMap::new(),
            references: false,
            globals: HashSet::new(),
        }
    }

    fn read(mut self, clean: &str) -> Result<Stage, String> {
        let t = tokens(clean);
        let words: HashSet<&str> = t.iter().filter_map(|x| if let T::Word(w) = x { Some(*w) } else { None }).collect();
        // Old shaders may use newer keywords as names. One that is used as `uint x` or `flat in` is meant as the keyword.
        for r in RESERVED {
            if words.contains(r) && !keyword(&t, r) {
                self.renamed.insert(r.to_string());
            }
        }
        let mut i = 0;
        let mut found_main = false;
        while i < t.len() {
            // One global statement: up to `;`, or a function with its body.
            let (s, mut depth, mut body, mut end) = (i, 0i32, None, i);
            while end < t.len() {
                match t[end] {
                    T::Sign('(' | '[') => depth += 1,
                    T::Sign(')' | ']') => depth -= 1,
                    T::Sign('{') => {
                        if depth == 0 && body.is_none() {
                            body = Some(end);
                        }
                        depth += 1;
                    }
                    T::Sign('}') => {
                        depth -= 1;
                        if depth == 0 && body.is_some_and(|b| function(&t[s..b])) {
                            break;
                        }
                    }
                    T::Sign(';') if depth == 0 => break,
                    _ => {}
                }
                end += 1;
            }
            let end = (end + 1).min(t.len());
            let part = &t[s..end];
            i = end;
            if let Some(b) = body
                && function(&t[s..b])
            {
                let head: Vec<&T> = t[s..b].iter().filter(|x| !matches!(x, T::Space(_))).collect();
                found_main |= matches!(head[..], [T::Word("void"), T::Word("main"), ..]);
                let x = self.code(part)?;
                self.out += &x;
                continue;
            }
            self.global(part, body.map(|b| b - s))?;
        }
        if !found_main {
            return Err("shader:0: error: there is no main function\n".into());
        }
        self.finish()
    }

    fn name(&self, n: &str) -> String {
        if self.renamed.contains(n) || FUNCTIONS.contains(&n) { format!("gore_n_{n}") } else { n.to_string() }
    }

    fn number(&self, t: &[T]) -> Result<u32, String> {
        constant(t, &self.consts).filter(|v| v.len() == 1 && v[0] >= 1.).map(|v| v[0] as u32).ok_or_else(|| format!("shader:0: error: array size `{}` is not understood\n", join(t).trim()))
    }

    /// Size and alignment by the std140 rules; `n` = 0 is no array.
    fn room(&self, kind: &str, n: u32) -> Result<(u32, u32), String> {
        let (size, align) = if let Some(t) = Type::parse(kind) {
            t.room()
        } else if let Some(s) = self.structs.get(kind) {
            let (mut at, mut most) = (0u32, 16);
            for (t, _, n) in s {
                let (z, a) = self.room(t, *n)?;
                at = at.next_multiple_of(a) + z;
                most = most.max(a);
            }
            (at.next_multiple_of(most), most)
        } else {
            return Err(format!("shader:0: error: uniforms of the type `{kind}` are not supported\n"));
        };
        Ok(if n == 0 { (size, align) } else { (size.next_multiple_of(16) * n, 16) })
    }

    fn place(&mut self, size: u32, align: u32) -> u32 {
        let at = self.size.next_multiple_of(align);
        self.size = at + size;
        at
    }

    /// `layout(...) uniform` text for one value of the buffer.
    fn piece(&mut self, declaration: &str, offset: u32) -> String {
        self.pieces += 1;
        format!("layout(std140,set=0,binding={}) uniform gore_U{}{{layout(offset={offset}) {declaration};}};", (self.kind == Kind::Fragment) as u32, self.pieces)
    }

    fn leaves(&mut self, name: &str, kind: &str, count: u32, offset: u32, default: Vec<f64>) -> Result<(), String> {
        if let Some(t) = Type::parse(kind) {
            let stride = t.room().0.next_multiple_of(16);
            self.uniforms.push(Uniform { name: name.into(), count, what: What::Value { kind: t, offset, stride, default } });
            return Ok(());
        }
        let members = self.structs[kind].clone();
        let step = self.room(kind, 0)?.0;
        for k in 0..count.max(1) {
            let base = if count == 0 { name.to_string() } else { format!("{name}[{k}]") };
            let mut at = offset + k * step;
            for (t, n, c) in &members {
                let (z, a) = self.room(t, *c)?;
                at = at.next_multiple_of(a);
                self.leaves(&format!("{base}.{n}"), t, *c, at, vec![])?;
                at += z;
            }
        }
        Ok(())
    }

    fn builtin(&mut self, ours: &str) {
        let &(_, _, b, kind, n) = BUILTINS.iter().find(|x| x.1 == ours).unwrap();
        if self.builtins.iter().any(|x| x.0 == b) {
            return;
        }
        let (size, align) = self.room(kind, n).unwrap();
        let at = self.place(size, align);
        self.builtins.push((b, at));
    }

    fn varying(&mut self, name: &str, kind: &str, count: u32, fixed: Option<u32>) -> Result<u32, String> {
        let list = &mut self.varyings;
        if let Some(p) = list.iter().find(|p| p.name == name) {
            return Ok(p.place);
        }
        let kind = Type::parse(kind).ok_or_else(|| format!("shader:0: error: `{name}`: varyings of the type `{kind}` are not supported\n"))?;
        let place = list.iter().map(|p| p.place + p.places()).max().unwrap_or(0);
        list.push(Port { name: name.into(), kind, count, place, fixed, used: false });
        Ok(place)
    }

    fn attribute(&mut self, name: &str, kind: &str, count: u32, fixed: Option<u32>) -> Result<u32, String> {
        if let Some(p) = self.attributes.iter().find(|p| p.name == name) {
            return Ok(p.place);
        }
        let kind = Type::parse(kind).ok_or_else(|| format!("shader:0: error: `{name}`: attributes of the type `{kind}` are not supported\n"))?;
        let place = self.attributes.iter().map(|p| p.place + p.places()).max().unwrap_or(0);
        self.attributes.push(Port { name: name.into(), kind, count, place, fixed, used: false });
        Ok(place)
    }

    fn output(&mut self, name: &str, kind: &str, count: u32, fixed: Option<u32>) -> Result<u32, String> {
        if let Some(p) = self.outputs.iter().find(|p| p.name == name) {
            return Ok(p.place);
        }
        let kind = Type::parse(kind).ok_or_else(|| format!("shader:0: error: `{name}`: outputs of the type `{kind}` are not supported\n"))?;
        let place = self.outputs.iter().map(|p| p.place + p.places()).max().unwrap_or(0);
        self.outputs.push(Port { name: name.into(), kind, count, place, fixed, used: false });
        Ok(place)
    }

    fn global(&mut self, part: &[T], body: Option<usize>) -> Result<(), String> {
        let t: Vec<T> = part.iter().copied().filter(|x| !matches!(x, T::Space(_))).collect();
        let lines = line_ends(part);
        // Qualifiers, `layout(...)` apart.
        let (mut q, mut layout, mut i) = (vec![], vec![], 0);
        loop {
            match t.get(i) {
                Some(T::Word("layout")) => {
                    let close = close(&t, i + 1);
                    layout.extend_from_slice(&t[(i + 2).min(close)..close]);
                    i = close + 1;
                }
                Some(T::Word(w @ ("uniform" | "attribute" | "varying" | "in" | "out" | "flat" | "smooth" | "noperspective" | "centroid" | "sample" | "invariant" | "precise" | "highp" | "mediump" | "lowp" | "const" | "buffer" | "shared" | "readonly" | "writeonly" | "coherent" | "restrict" | "volatile")))
                    if !self.renamed.contains(*w) =>
                {
                    q.push(*w);
                    i += 1;
                }
                _ => break,
            }
        }
        let has = |x: &str| q.contains(&x);
        match t.get(i) {
            Some(T::Word("precision")) => {
                self.out += &lines;
                return Ok(());
            }
            Some(T::Word("struct")) => return self.structure(part, &t[i..], has("uniform")),
            _ => {}
        }
        if has("buffer") {
            return Err("shader:0: error: storage buffers are not supported\n".into());
        }
        if has("const") && !has("in") {
            self.remember(&t[i..]);
        }
        let port = has("attribute") || has("varying") || has("in") || has("out");
        if !(port || has("uniform")) || i >= t.len() - 1 {
            // Constants, plain globals, prototypes, `invariant gl_Position;`, `layout(...) in;`
            let x = self.code(part)?;
            self.out += &x;
            return Ok(());
        }
        if has("uniform")
            && let Some(b) = body
        {
            return self.block(&part[b..], &t[i..], &lines);
        }
        if body.is_some() && !t.contains(&T::Sign('=')) {
            return Err("shader:0: error: `in` and `out` blocks are not supported\n".into());
        }
        let T::Word(kind) = t[i] else { return Err(format!("shader:0: error: `{}` is not understood\n", join(part).trim())) };
        let (kind, mut i) = match (kind, t.get(i + 1)) {
            ("unsigned", Some(T::Word("int"))) => ("uint", i + 2),
            _ => (kind, i + 1),
        };
        let mut every = 0;
        if t.get(i) == Some(&T::Sign('[')) {
            let c = close(&t, i);
            every = self.number(&t[i + 1..c])?;
            i = c + 1;
        }
        let fixed = layout.iter().position(|x| *x == T::Word("location")).and_then(|p| constant(&layout[p + 2..layout[p..].iter().position(|x| *x == T::Sign(',')).map_or(layout.len(), |e| p + e)], &self.consts)).map(|v| v[0] as u32);
        let modes: String = q.iter().filter(|x| matches!(**x, "flat" | "smooth" | "noperspective" | "centroid" | "invariant" | "precise")).map(|x| format!("{x} ")).collect();
        while let Some(T::Word(raw)) = t.get(i).copied() {
            i += 1;
            let mut count = every;
            if t.get(i) == Some(&T::Sign('[')) {
                let c = close(&t, i);
                count = self.number(&t[i + 1..c])?;
                i = c + 1;
            }
            let from = i;
            let mut depth = 0;
            while i < t.len() && !(depth == 0 && matches!(t[i], T::Sign(',' | ';'))) {
                match t[i] {
                    T::Sign('(' | '{') => depth += 1,
                    T::Sign(')' | '}') => depth -= 1,
                    _ => {}
                }
                i += 1;
            }
            let value = &t[from..i];
            i += 1;
            if raw.starts_with("gl_") {
                // `in vec4 gl_FragCoord;` and the like say nothing new.
                continue;
            }
            let name = self.name(raw);
            let array = if count > 0 { format!("[{count}]") } else { String::new() };
            let text = if has("uniform") {
                self.uniform(raw, &name, kind, count, &array, value)?
            } else if self.kind == Kind::Vertex && (has("attribute") || has("in")) {
                let p = self.attribute(raw, kind, count, fixed)?;
                format!("layout(location={p}) in {kind} {name}{array};")
            } else if self.kind == Kind::Fragment && has("out") {
                let p = self.output(raw, kind, count, fixed)?;
                format!("layout(location={p}) out {kind} {name}{array};")
            } else {
                let p = self.varying(raw, kind, count, fixed)?;
                let way = if self.kind == Kind::Vertex { "out" } else { "in" };
                // Whole numbers cannot be blended between corners; old compilers knew that by themselves.
                let flat = if self.kind == Kind::Fragment && !modes.contains("flat") && Type::parse(kind).is_some_and(|k| k.base != Base::Float) { "flat " } else { "" };
                format!("layout(location={p}) {flat}{modes}{way} {kind} {name}{array};")
            };
            self.out += &text;
        }
        self.out += &lines;
        Ok(())
    }

    fn uniform(&mut self, raw: &str, name: &str, kind: &str, count: u32, array: &str, value: &[T]) -> Result<String, String> {
        let gl = match kind {
            "sampler2D" => 0x8B5E,
            "sampler2DShadow" => 0x8B62,
            "isampler2D" => 0x8DCA,
            "usampler2D" => 0x8DD2,
            "samplerBuffer" => 0x8DC2,
            "isamplerBuffer" => 0x8DD0,
            "usamplerBuffer" => 0x8DD8,
            _ => 0,
        };
        if gl == 0 && (kind.contains("sampler") || kind.contains("image")) {
            return Err(format!("shader:0: error: `{raw}`: textures of the type `{kind}` are not supported\n"));
        }
        if kind.ends_with("samplerBuffer") {
            if count != 0 {
                return Err(format!("shader:0: error: `{raw}`: arrays of buffer textures are not supported\n"));
            }
            let offset = self.place(16, 16);
            self.uniforms.push(Uniform { name: raw.into(), count, what: What::Texel { gl, offset } });
            self.texels.insert(raw.into());
            self.references = true;
            let (v, from) = match kind.as_bytes()[0] {
                b'i' => ("ivec4", "int"),
                b'u' => ("uvec4", "uint"),
                _ => ("vec4", "uintBitsToFloat"),
            };
            let one = if v == "vec4" { "1.0" } else { "1" };
            let piece = self.piece(&format!("uvec4 gore_t_{name}"), offset);
            return Ok(format!(
                "{piece}{v} gore_f_{name}(int i){{if(uint(i)>=gore_t_{name}.w)return {v}(0);gore_Texel t=gore_Texel(gore_t_{name}.xy);int n=int(gore_t_{name}.z);i*=n;return {v}({from}(t.v[i]),n>1?{from}(t.v[i+1]):{from}(0u),n>2?{from}(t.v[i+2]):{from}(0u),n>3?{from}(t.v[i+3]):{one});}}"
            ));
        }
        if gl != 0 {
            let binding = 2 + self.samplers;
            self.samplers += 1;
            self.uniforms.push(Uniform { name: raw.into(), count, what: What::Sampler { gl, binding } });
            return Ok(format!("layout(set=0,binding={binding}) uniform {kind} {name}{array};"));
        }
        let (size, align) = self.room(kind, count)?;
        let offset = self.place(size, align);
        let default = if value.first() == Some(&T::Sign('=')) { constant(&value[1..], &self.consts).ok_or_else(|| format!("shader:0: error: `{raw}`: the start value is not understood\n"))? } else { vec![] };
        self.leaves(raw, kind, count, offset, default)?;
        Ok(self.piece(&format!("{kind} {name}{array}"), offset))
    }

    /// `uniform Name { ... } [instance];`
    fn block(&mut self, body: &[T], head: &[T], lines: &str) -> Result<(), String> {
        let T::Word(name) = head[0] else { return Err("shader:0: error: a uniform block without a name\n".into()) };
        let c = close(body, 0);
        let mut size = 0u32;
        let mut names = vec![];
        for m in self.fields(&body[1..c])? {
            let (z, a) = self.room(&m.0, m.2)?;
            size = size.next_multiple_of(a) + z;
            names.push(m.1);
        }
        let rest: Vec<T> = body[c + 1..].iter().copied().filter(|x| !matches!(x, T::Space(_))).collect();
        let offset = self.place(8, 8);
        self.blocks.push(Block { name: name.into(), offset, size: size.next_multiple_of(16) });
        self.references = true;
        let inner = join(&body[1..c]).replace('\n', " ");
        let piece = self.piece(&format!("gore_B_{name} gore_b_{name}"), offset);
        self.out += &format!("layout(buffer_reference,std140,buffer_reference_align=4) readonly buffer gore_B_{name}{{{inner}}};{piece}{lines}");
        match rest.first() {
            Some(T::Word(instance)) => {
                self.members.insert(instance.to_string(), format!("gore_b_{name}"));
            }
            _ => {
                for n in names {
                    self.members.insert(n.clone(), format!("gore_b_{name}.{n}"));
                }
            }
        }
        Ok(())
    }

    fn fields(&self, t: &[T]) -> Result<Struct, String> {
        let t: Vec<T> = t.iter().copied().filter(|x| !matches!(x, T::Space(_))).collect();
        let mut out = vec![];
        for m in t.split(|x| *x == T::Sign(';')).filter(|m| !m.is_empty()) {
            let mut i = 0;
            loop {
                match m.get(i) {
                    Some(T::Word("highp" | "mediump" | "lowp")) => i += 1,
                    Some(T::Word("layout")) => i = close(m, i + 1) + 1,
                    _ => break,
                }
            }
            let Some(T::Word(kind)) = m.get(i).copied() else { return Err("shader:0: error: a structure is not understood\n".into()) };
            i += 1;
            let mut every = 0;
            if m.get(i) == Some(&T::Sign('[')) {
                let c = close(m, i);
                every = self.number(&m[i + 1..c])?;
                i = c + 1;
            }
            while let Some(T::Word(n)) = m.get(i).copied() {
                i += 1;
                let mut count = every;
                if m.get(i) == Some(&T::Sign('[')) {
                    let c = close(m, i);
                    count = self.number(&m[i + 1..c])?;
                    i = c + 1;
                }
                out.push((kind.to_string(), n.to_string(), count));
                i += 1;
            }
        }
        Ok(out)
    }

    fn structure(&mut self, part: &[T], t: &[T], uniform: bool) -> Result<(), String> {
        if let (Some(T::Word(name)), Some(T::Sign('{'))) = (t.get(1), t.get(2)) {
            let c = close(t, 2);
            if uniform {
                return Err(format!("shader:0: error: `{name}`: declare the structure and the uniform one after the other\n"));
            }
            if let Ok(f) = self.fields(&t[3..c]) {
                self.structs.insert(name.to_string(), f);
            }
        }
        let x = self.code(part)?;
        self.out += &x;
        Ok(())
    }

    /// `const int N = 4;` may be an array size later.
    fn remember(&mut self, t: &[T]) {
        let Some(T::Word("int" | "uint" | "float")) = t.first() else { return };
        for d in t[1..].split(|x| matches!(x, T::Sign(',' | ';'))) {
            if let [T::Word(n), T::Sign('='), v @ ..] = d
                && let Some(v) = constant(v, &self.consts)
            {
                self.consts.insert(n.to_string(), v[0]);
            }
        }
    }

    /// Function bodies and everything else that stays: old names become new ones.
    fn code(&mut self, t: &[T]) -> Result<String, String> {
        let mut o = String::new();
        let mut i = 0;
        let next = |mut i: usize| {
            loop {
                i += 1;
                if !matches!(t.get(i), Some(T::Space(_))) {
                    return i;
                }
            }
        };
        let mut before = ' ';
        while i < t.len() {
            let T::Word(w) = t[i] else {
                o += &join(&t[i..i + 1]);
                if let T::Sign(c) = t[i] {
                    before = c;
                }
                i += 1;
                continue;
            };
            let field = before == '.';
            before = ' ';
            let n = next(i);
            if self.renamed.contains(w) || FUNCTIONS.contains(&w) && t.get(n) != Some(&T::Sign('(')) {
                o += &self.name(w);
                i += 1;
                continue;
            }
            if field {
                o += w;
                i += 1;
                continue;
            }
            if w == "unsigned" && t.get(n) == Some(&T::Word("int")) {
                o += "uint";
                i = n + 1;
                continue;
            }
            if matches!(w, "texelFetch" | "texelFetchBuffer") && t.get(n) == Some(&T::Sign('(')) {
                let s = next(n);
                if let Some(T::Word(x)) = t.get(s)
                    && self.texels.contains(*x)
                {
                    o += &format!("gore_f_{}(", self.name(x));
                    i = next(s) + 1; // the comma
                    continue;
                }
            }
            if w == "ftransform" && t.get(n) == Some(&T::Sign('(')) {
                self.builtin("gore_ModelViewProjectionMatrix");
                self.attribute("gl_Vertex", "vec4", 0, None)?;
                o += "(gore_ModelViewProjectionMatrix*gore_inVertex)";
                i = next(n) + 1;
                continue;
            }
            if matches!(w, "gl_TexCoord" | "gl_FragData") && t.get(n) == Some(&T::Sign('[')) {
                let c = close(t, n);
                let k = constant(&t[n + 1..c], &self.consts).filter(|v| v.len() == 1 && (0. ..8.).contains(&v[0])).ok_or_else(|| format!("shader:0: error: `{w}` needs a constant index\n"))?[0] as u32;
                if w == "gl_TexCoord" {
                    self.varying(&format!("gl_TexCoord{k}"), "vec4", 0, None)?;
                    o += &format!("gore_TexCoord{k}");
                } else {
                    self.output(if k == 0 { "gl_FragColor".into() } else { format!("gl_FragData{k}") }.as_str(), "vec4", 0, Some(k))?;
                    o += &if k == 0 { "gore_FragColor".into() } else { format!("gore_FragData{k}") };
                }
                i = c + 1;
                continue;
            }
            i += 1;
            if self.kind == Kind::Vertex
                && let Some(a) = ARRAYS.iter().find(|a| a.0 == w)
            {
                self.attribute(w, a.2, 0, None)?;
                if a.3 == 0 {
                    o += a.1;
                } else {
                    self.builtin("gore_Has");
                    self.builtin(a.4.split('[').next().unwrap());
                    o += &format!("((gore_Has&{}u)!=0u?{}:{})", 1 << a.3, a.1, a.4);
                }
                continue;
            }
            if let Some(b) = BUILTINS.iter().find(|b| b.0 == w) {
                self.builtin(b.1);
                o += b.1;
                continue;
            }
            let fragment = self.kind == Kind::Fragment;
            let new = match w {
                "main" => "gore_main",
                "texture1D" | "texture2D" | "texture3D" | "textureCube" => "texture",
                "texture2DProj" => "textureProj",
                "texture2DLod" | "texture2DLodEXT" | "texture2DLodARB" | "textureCubeLod" => "textureLod",
                "texture2DProjLod" | "texture2DProjLodEXT" => "textureProjLod",
                "texture2DGrad" | "texture2DGradARB" | "texture2DGradEXT" => "textureGrad",
                "texture2DOffset" => "textureOffset",
                "texture2DLodOffset" => "textureLodOffset",
                "texture2DGradOffset" => "textureGradOffset",
                "texelFetch2D" => "texelFetch",
                "texelFetch2DOffset" => "texelFetchOffset",
                "textureSize2D" => "textureSize",
                "shadow2D" => self.helper("shadow2D"),
                "shadow2DProj" => self.helper("shadow2DProj"),
                "gl_VertexID" => "gl_VertexIndex",
                "gl_InstanceID" => self.helper("gl_InstanceID"),
                "gl_FragColor" if fragment => {
                    self.output("gl_FragColor", "vec4", 0, Some(0))?;
                    "gore_FragColor"
                }
                "gl_FragCoord" if fragment => self.helper("gl_FragCoord"),
                "dFdy" if fragment => self.helper("dFdy"),
                "gl_Color" if fragment => self.pass("gl_FrontColor", "vec4")?,
                "gl_SecondaryColor" if fragment => self.pass("gl_FrontSecondaryColor", "vec4")?,
                "gl_FogFragCoord" => self.pass("gl_FogFragCoord", "float")?,
                "gl_FrontColor" if !fragment => self.pass("gl_FrontColor", "vec4")?,
                "gl_FrontSecondaryColor" if !fragment => self.pass("gl_FrontSecondaryColor", "vec4")?,
                "gl_BackColor" | "gl_BackSecondaryColor" | "gl_ClipVertex" if !fragment => {
                    self.globals.insert(match w {
                        "gl_BackColor" => "vec4 gore_BackColor;",
                        "gl_BackSecondaryColor" => "vec4 gore_BackSecondaryColor;",
                        _ => "vec4 gore_ClipVertex;",
                    });
                    match w {
                        "gl_BackColor" => "gore_BackColor",
                        "gl_BackSecondaryColor" => "gore_BackSecondaryColor",
                        _ => "gore_ClipVertex",
                    }
                }
                "gl_SecondaryColor" if !fragment => "vec4(0.0,0.0,0.0,1.0)",
                "gl_FogCoord" if !fragment => "0.0",
                "gl_MultiTexCoord3" | "gl_MultiTexCoord4" | "gl_MultiTexCoord5" | "gl_MultiTexCoord6" | "gl_MultiTexCoord7" if !fragment => "vec4(0.0,0.0,0.0,1.0)",
                "gl_PointSize" if !fragment => self.helper("gl_PointSize"),
                _ => {
                    if let Some(m) = self.members.get(w) {
                        o += m;
                    } else {
                        o += w;
                    }
                    continue;
                }
            };
            o += new;
        }
        Ok(o)
    }

    fn pass(&mut self, name: &str, kind: &str) -> Result<&'static str, String> {
        self.varying(name, kind, 0, None)?;
        Ok(match name {
            "gl_FrontColor" => "gore_FrontColor",
            "gl_FrontSecondaryColor" => "gore_FrontSecondaryColor",
            _ => "gore_FogFragCoord",
        })
    }

    fn helper(&mut self, what: &str) -> &'static str {
        let (line, new) = match what {
            "shadow2D" => ("#define gore_shadow2D(s,c) vec4(texture(s,c))\n", "gore_shadow2D"),
            "shadow2DProj" => ("#define gore_shadow2DProj(s,c) vec4(textureProj(s,c))\n", "gore_shadow2DProj"),
            "gl_InstanceID" => ("#extension GL_ARB_shader_draw_parameters : require\n#define gore_InstanceID (gl_InstanceIndex-gl_BaseInstanceARB)\n", "gore_InstanceID"),
            "gl_PointSize" => ("#define gore_PointSize gl_PointSize\n", "gore_PointSize"),
            "gl_FragCoord" => {
                self.builtin("gore_Flip");
                ("vec4 gore_FragCoord;\n", "gore_FragCoord")
            }
            _ => {
                self.builtin("gore_Flip");
                // The window is drawn upside down, so the step to the next row has the other sign there.
                ("#define gore_dFdy(x) (gore_Flip.y*dFdy(x))\n", "gore_dFdy")
            }
        };
        self.globals.insert(line);
        new
    }

    fn finish(mut self) -> Result<Stage, String> {
        let vertex = self.kind == Kind::Vertex;
        let color = self.outputs.iter().find(|p| p.fixed.unwrap_or(p.place) == 0 && p.kind == Type { base: Base::Float, cols: 1, rows: 4 }).map(|p| if p.name == "gl_FragColor" { "gore_FragColor".to_string() } else { self.name(&p.name) + if p.count > 0 { "[0]" } else { "" } });
        if color.is_some() {
            self.builtin("gore_AlphaRef");
        }
        let mut head = String::from("#version 450\n");
        if self.references {
            head += "#extension GL_EXT_buffer_reference : require\n#extension GL_EXT_buffer_reference_uvec2 : require\nlayout(buffer_reference,std430,buffer_reference_align=4) readonly buffer gore_Texel{uint v[];};\n";
        }
        let mut lines: Vec<&&str> = self.globals.iter().collect();
        lines.sort_by_key(|l| (!l.starts_with("#extension"), **l));
        for l in lines {
            head += l;
            if !l.ends_with('\n') {
                head.push('\n');
            }
        }
        if vertex {
            head += "out gl_PerVertex{vec4 gl_Position;float gl_PointSize;};\n";
        }
        for (b, at) in self.builtins.clone() {
            let x = BUILTINS.iter().find(|x| x.2 == b).unwrap();
            if let Some(s) = STRUCTS.iter().find(|s| s.0 == x.3) {
                head += &format!("struct {}{{{}}};", s.0, s.1.iter().map(|(t, n)| format!("{t} {n};")).collect::<String>());
            }
            let array = if x.4 > 0 { format!("[{}]", x.4) } else { String::new() };
            head += &self.piece(&format!("{} {}{array}", x.3, x.1), at);
            head.push('\n');
        }
        for p in &self.attributes {
            if let Some(a) = ARRAYS.iter().find(|a| a.0 == p.name) {
                head += &format!("layout(location={}) in {} {};\n", p.place, a.2, a.1);
            }
        }
        for p in self.varyings.iter().filter(|p| p.name.starts_with("gl_")) {
            head += &format!("layout(location={}) {} {} gore_{};\n", p.place, if vertex { "out" } else { "in" }, if p.kind.rows == 1 { "float" } else { "vec4" }, &p.name[3..]);
        }
        for p in self.outputs.iter().filter(|p| p.name.starts_with("gl_")) {
            head += &format!("layout(location={}) out vec4 gore_{};\n", p.place, &p.name[3..]);
        }
        let mut tail = String::new();
        if vertex {
            // OpenGL's depth goes from -1 to 1, Vulkan's from 0 to 1.
            let size = if self.globals.iter().any(|g| g.contains("gore_PointSize")) { "" } else { "gl_PointSize=1.0;" };
            tail += &format!("\nvoid main(){{{size}gore_main();gl_Position.z=(gl_Position.z+gl_Position.w)*0.5;}}\n");
        } else {
            let coord = if self.globals.iter().any(|g| g.contains("gore_FragCoord")) { "gore_FragCoord=vec4(gl_FragCoord.x,gore_Flip.x+gore_Flip.y*gl_FragCoord.y,gl_FragCoord.zw);" } else { "" };
            let mut test = String::new();
            if let Some(c) = color {
                // OpenGL's alpha test still applies after a shader. 7 = always; other modules differ in this number only.
                head += "layout(constant_id=0) const uint gore_Alpha=7u;\n";
                test = format!("if(gore_Alpha!=7u){{float a={c}.a;bool k=gore_Alpha==0u?false:gore_Alpha==1u?a<gore_AlphaRef:gore_Alpha==2u?a==gore_AlphaRef:gore_Alpha==3u?a<=gore_AlphaRef:gore_Alpha==4u?a>gore_AlphaRef:gore_Alpha==5u?a!=gore_AlphaRef:a>=gore_AlphaRef;if(!k)discard;}}");
            }
            tail += &format!("\nvoid main(){{{coord}gore_main();{test}}}\n");
        }
        let text = head + "#line 1\n" + &self.out + &tail;
        Ok(Stage { kind: self.kind, words: vec![], size: self.size.next_multiple_of(16), uniforms: self.uniforms, builtins: self.builtins, blocks: self.blocks, attributes: self.attributes, varyings: self.varyings, outputs: self.outputs, text })
    }
}

/// `name(...)` right before the body, and not `= name(...)`.
fn function(head: &[T]) -> bool {
    let mut it = head.iter().rev().filter(|x| !matches!(x, T::Space(_)));
    it.next() == Some(&T::Sign(')')) && !head.contains(&T::Sign('='))
}
/// The bracket that belongs to the one at `i`.
fn close(t: &[T], i: usize) -> usize {
    let mut depth = 0;
    for (k, x) in t.iter().enumerate().skip(i) {
        match x {
            T::Sign('(' | '[' | '{') => depth += 1,
            T::Sign(')' | ']' | '}') => {
                depth -= 1;
                if depth == 0 {
                    return k;
                }
            }
            _ => {}
        }
    }
    t.len() - 1
}
/// Whether a reserved word is really used as the keyword: followed by a name or another keyword.
fn keyword(t: &[T], w: &str) -> bool {
    let t: Vec<&T> = t.iter().filter(|x| !matches!(x, T::Space(_))).collect();
    t.windows(2).any(|p| *p[0] == T::Word(w) && (matches!(p[1], T::Word(_)) || w == "uint" && matches!(p[1], T::Sign('(' | '['))))
}

// ---------------------------------------------------------------- SPIR-V

const DECORATE: u32 = 71;
const MEMBER_DECORATE: u32 = 72;
const VARIABLE: u32 = 59;
const SPEC_CONSTANT: u32 = 50;
const SPEC_ID: u32 = 1;
const LOCATION: u32 = 30;
const BINDING: u32 = 33;
const OFFSET: u32 = 35;

fn steps(words: &[u32]) -> impl Iterator<Item = (u32, usize, &[u32])> {
    let mut i = 5;
    std::iter::from_fn(move || {
        let w = *words.get(i)?;
        let n = (w >> 16).max(1) as usize;
        let s = i;
        i += n;
        Some((w & 0xffff, s, words.get(s..i)?))
    })
}

/// Keeps only what the compiled code reads or writes, and compares the places with those we worked out ourselves.
fn reflect(u: &mut Stage) -> Result<(), String> {
    let mut places: HashMap<u32, u32> = HashMap::new(); // variable -> location
    let mut bindings: HashMap<u32, u32> = HashMap::new();
    let mut offsets: HashMap<u32, u32> = HashMap::new(); // structure -> offset of its only member
    let mut pointers: HashMap<u32, u32> = HashMap::new(); // pointer type -> what it points to
    let mut variables = vec![]; // (id, pointer type, storage class)
    let mut used: HashSet<u32> = HashSet::new();
    for (op, _, w) in steps(&u.words) {
        match op {
            DECORATE if w[2] == LOCATION => {
                places.insert(w[1], w[3]);
            }
            DECORATE if w[2] == BINDING => {
                bindings.insert(w[1], w[3]);
            }
            MEMBER_DECORATE if w[3] == OFFSET && w[2] == 0 => {
                offsets.insert(w[1], w[4]);
            }
            32 => {
                pointers.insert(w[1], w[3]);
            }
            VARIABLE => variables.push((w[2], w[1], w[3])),
            61 | 65 | 66 | 67 | 83 => {
                used.insert(w[3]); // load, access chains, copy object
            }
            62 => {
                used.insert(w[1]); // store
            }
            63 => used.extend([w[1], w[2]]), // copy memory
            57 => used.extend(&w[4..]),      // function call
            _ => {}
        }
    }
    let (mut values, mut samplers) = (HashSet::new(), HashSet::new());
    for (id, pointer, class) in variables {
        if !used.contains(&id) {
            continue;
        }
        match class {
            // Input and output
            1 | 3 => {
                let Some(&l) = places.get(&id) else { continue };
                let list = match (u.kind, class) {
                    (Kind::Vertex, 1) => &mut u.attributes,
                    (Kind::Fragment, 3) => &mut u.outputs,
                    _ => &mut u.varyings,
                };
                if let Some(p) = list.iter_mut().find(|p| p.place == l) {
                    p.used = true;
                }
            }
            0 => {
                samplers.insert(bindings.get(&id).copied().unwrap_or(!0));
            }
            2 => {
                let at = pointers.get(&pointer).and_then(|s| offsets.get(s)).copied().ok_or("a uniform has no offset in the compiled shader\n")?;
                values.insert(at);
            }
            _ => {}
        }
    }
    // A structure is one variable but many uniforms: find each in the variable it belongs to.
    let mut starts: Vec<u32> = u.uniforms.iter().filter_map(|x| if let What::Value { offset, .. } | What::Texel { offset, .. } = x.what { Some(offset) } else { None }).chain(u.builtins.iter().map(|b| b.1)).chain(u.blocks.iter().map(|b| b.offset)).collect();
    starts.sort();
    if let Some(x) = values.iter().find(|x| !starts.contains(x)) {
        return Err(format!("the compiled shader has a uniform at an unknown place {x}\n"));
    }
    let structure = |n: &str| n.split(['.', '[']).next().unwrap().to_string();
    let live: HashSet<String> = u.uniforms.iter().filter(|x| matches!(x.what, What::Value { offset, .. } if values.contains(&offset))).map(|x| structure(&x.name)).collect();
    u.uniforms.retain(|x| match x.what {
        What::Value { .. } => live.contains(&structure(&x.name)),
        What::Sampler { binding, .. } => samplers.contains(&binding),
        What::Texel { offset, .. } => values.contains(&offset),
    });
    u.builtins.retain(|b| values.contains(&b.1));
    u.blocks.retain(|b| values.contains(&b.offset));
    if u.uniforms.is_empty() && u.builtins.is_empty() && u.blocks.is_empty() {
        u.size = 0;
    }
    Ok(())
}

/// Writes the final numbers into the compiled code. `inputs` and `outputs`: old location -> new one.
pub fn renumber(words: &mut [u32], inputs: &HashMap<u32, u32>, outputs: &HashMap<u32, u32>, bindings: &HashMap<u32, u32>) {
    let classes: HashMap<u32, u32> = steps(words).filter(|x| x.0 == VARIABLE).map(|x| (x.2[2], x.2[3])).collect();
    let mut todo = vec![];
    for (op, at, w) in steps(words) {
        if op != DECORATE || w.len() < 4 {
            continue;
        }
        let map = match (w[2], classes.get(&w[1])) {
            (LOCATION, Some(1)) => inputs,
            (LOCATION, Some(3)) => outputs,
            (BINDING, Some(0)) => bindings,
            _ => continue,
        };
        if let Some(&n) = map.get(&w[3]) {
            todo.push((at + 3, n));
        }
    }
    for (at, n) in todo {
        words[at] = n;
    }
}

/// Sets the comparison of the alpha test, 0 never .. 7 always. False when the shader has none.
pub fn set_alpha(words: &mut [u32], function: u32) -> bool {
    let id = steps(words).find(|x| x.0 == DECORATE && x.2[2] == SPEC_ID && x.2[3] == 0).map(|x| x.2[1]);
    let at = id.and_then(|id| steps(words).find(|x| x.0 == SPEC_CONSTANT && x.2[2] == id).map(|x| x.1 + 3));
    if let Some(at) = at {
        words[at] = function;
    }
    at.is_some()
}
