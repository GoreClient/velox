//! Vulkan device, memory and swapchain. Nothing here knows about OpenGL.
use crate::log;
use crate::vk::*;
use core::ffi::{CStr, c_char, c_void};
use std::collections::BTreeMap;
use std::ptr::{null, null_mut};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicUsize, Ordering::*};
use std::sync::{Mutex, OnceLock};

static DEAD: AtomicBool = AtomicBool::new(false);
static WHY: OnceLock<std::ffi::CString> = OnceLock::new();

/// The graphics card is lost or out of memory. Nothing is sent to it any more; the next end of a frame tells Java, which makes the crash report.
#[cold]
pub fn fail(text: &str) {
    if WHY.set(std::ffi::CString::new(text.replace('\0', " ")).unwrap()).is_ok() {
        log(&format!("FATAL {text}"));
    }
    DEAD.store(true, Release);
}
#[inline]
pub fn dead() -> bool {
    DEAD.load(Relaxed)
}
/// What went wrong first.
pub fn why() -> Option<&'static CStr> {
    WHY.get().map(|w| w.as_c_str())
}

pub fn check(r: VkResult, what: &str) {
    if r < 0 {
        fail(&match r {
            VK_ERROR_DEVICE_LOST => format!("the graphics driver stopped or was restarted ({what})"),
            VK_ERROR_OUT_OF_DEVICE_MEMORY => format!("out of graphics memory ({what})"),
            VK_ERROR_OUT_OF_HOST_MEMORY => format!("out of memory ({what})"),
            _ => format!("{what} failed: {}", name(r)),
        });
    }
}
fn name(r: VkResult) -> String {
    match r {
        VK_ERROR_INITIALIZATION_FAILED => "initialization failed".into(),
        VK_ERROR_INCOMPATIBLE_DRIVER => "there is no Vulkan driver for this graphics card, or it is too old".into(),
        VK_ERROR_EXTENSION_NOT_PRESENT => "extension missing".into(),
        VK_ERROR_FEATURE_NOT_PRESENT => "feature missing".into(),
        VK_ERROR_LAYER_NOT_PRESENT => "layer missing".into(),
        VK_ERROR_SURFACE_LOST_KHR => "the window is gone".into(),
        _ => format!("error {r}"),
    }
}

/// Why Vulkan cannot be used on this PC. Java gets the number, the text goes into the log.
#[derive(Debug)]
pub struct No(pub i32, pub String);
/// No Vulkan driver at all.
pub const NO_DRIVER: i32 = 1;
/// No card with Vulkan 1.3 and everything the engine needs.
pub const NO_CARD: i32 = 2;
/// The driver refused something it had promised.
pub const REFUSED: i32 = 3;
fn sure(r: VkResult, code: i32, what: &str) -> Result<(), No> {
    if r < 0 { Err(No(code, format!("{what}: {}", name(r)))) } else { Ok(()) }
}

#[link(name = "kernel32")]
unsafe extern "system" {
    fn LoadLibraryA(name: *const c_char) -> *mut c_void;
    fn GetProcAddress(module: *mut c_void, name: *const c_char) -> *const c_void;
    fn GetModuleHandleA(name: *const c_char) -> *mut c_void;
    fn GetModuleHandleExW(flags: u32, address: *const c_void, module: *mut usize) -> i32;
    fn GetModuleFileNameW(module: usize, name: *mut u16, size: u32) -> u32;
}

/// A file that lies next to this library.
pub fn beside(file: &str) -> Option<std::path::PathBuf> {
    use std::os::windows::ffi::OsStringExt;
    let (mut module, mut name) = (0, vec![0u16; 32768]);
    // By an address inside of us, without counting as a user.
    let n = unsafe {
        if GetModuleHandleExW(4 | 2, beside as *const c_void, &mut module) == 0 {
            return None;
        }
        GetModuleFileNameW(module, name.as_mut_ptr(), name.len() as u32)
    } as usize;
    (n > 0 && n < name.len()).then(|| std::path::PathBuf::from(std::ffi::OsString::from_wide(&name[..n])).with_file_name(file))
}

pub unsafe fn library(name: &CStr) -> impl Fn(&CStr) -> *const c_void {
    let module = unsafe { LoadLibraryA(name.as_ptr()) };
    move |symbol| if module.is_null() { null() } else { unsafe { GetProcAddress(module, symbol.as_ptr()) } }
}

#[derive(Clone, Copy, Default)]
pub struct Limits {
    pub uniform_align: u64,
    pub max_anisotropy: f32,
    pub line_width: [f32; 2],
    pub wide_lines: bool,
    pub logic_op: bool,
    pub fill_lines: bool,
    pub max_textures: u32,
    /// Largest side of a picture.
    pub max_size: u32,
    /// Vertices may bring small whole numbers that the card turns into floats (SSCALED, USCALED). Not every card can.
    pub scaled: bool,
    /// Vulkan nanoseconds per timestamp tick.
    pub tick: f32,
}

pub struct Device {
    pub f: Fns,
    pub instance: VkInstance,
    pub gpu: VkPhysicalDevice,
    pub device: VkDevice,
    pub family: u32,
    pub queue: VkQueue,
    pub memory: VkPhysicalDeviceMemoryProperties,
    pub limits: Limits,
    pub name: String,
    pub depth_format: VkFormat,
    pub heaps: Mutex<Heaps>,
    /// Format of the window's pictures; the same as long as the engine runs, because pipelines are made for it.
    pub window_format: AtomicI32,
    /// Submissions and presents come from the back-end thread, waits for idle from the game thread.
    pub queue_lock: Mutex<()>,
}
unsafe impl Send for Device {}
unsafe impl Sync for Device {}

static SEEN: AtomicUsize = AtomicUsize::new(0);
/// Errors the validation layer has reported.
pub static COMPLAINTS: AtomicUsize = AtomicUsize::new(0);
unsafe extern "system" fn message(
    severity: VkDebugUtilsMessageSeverityFlagBitsEXT,
    _kind: VkDebugUtilsMessageTypeFlagsEXT,
    data: *const VkDebugUtilsMessengerCallbackDataEXT,
    _user: *mut c_void,
) -> VkBool32 {
    let text = unsafe { CStr::from_ptr((*data).pMessage) }.to_string_lossy();
    if text.contains("vkGetDeviceProcAddr()") {
        return 0; // `Fns::load` asks for every name
    }
    if severity as u32 & VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT != 0 {
        COMPLAINTS.fetch_add(1, Relaxed);
    }
    if SEEN.fetch_add(1, Relaxed) < 200 {
        log(&format!("VALIDATION {} {text}", if severity as u32 & VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT != 0 { "error" } else { "warning" }));
    }
    0
}

impl Device {
    pub unsafe fn new(validation: bool) -> Result<Device, No> {
        unsafe {
            let (mut f, instance) = Device::instance(validation)?;
            let made = Device::choose(&f, instance).and_then(|c| Device::open(&mut f, &c).map(|d| (c, d)));
            let (c, (device, queue)) = match made {
                Ok(x) => x,
                Err(e) => {
                    f.destroyInstance(instance, null());
                    return Err(e);
                }
            };
            let mut memory = VkPhysicalDeviceMemoryProperties::default();
            f.getPhysicalDeviceMemoryProperties(c.gpu, &mut memory);
            let l = &c.props.limits;
            log(&format!("device {}, Vulkan {}, driver {:x}, {} textures", c.name, version(c.props.apiVersion), c.props.driverVersion, c.max_textures));
            let have = &c.have;
            let vertex = |x: VkFormat| features(&f, c.gpu, x).bufferFeatures & VK_FORMAT_FEATURE_VERTEX_BUFFER_BIT != 0;
            let scaled = [VK_FORMAT_R16G16_SSCALED, VK_FORMAT_R16G16B16A16_SSCALED, VK_FORMAT_R8G8B8A8_SSCALED, VK_FORMAT_R8G8B8A8_USCALED].into_iter().all(vertex);
            let limits = Limits {
                uniform_align: l.minUniformBufferOffsetAlignment.max(16),
                max_anisotropy: if have.samplerAnisotropy != 0 { l.maxSamplerAnisotropy } else { 1.0 },
                line_width: if have.wideLines != 0 { l.lineWidthRange } else { [1.; 2] },
                wide_lines: have.wideLines != 0,
                logic_op: have.logicOp != 0,
                fill_lines: have.fillModeNonSolid != 0,
                max_textures: c.max_textures,
                max_size: l.maxImageDimension2D.min(l.maxFramebufferWidth).min(l.maxFramebufferHeight).min(16384),
                scaled,
                tick: l.timestampPeriod,
            };
            Ok(Device {
                f,
                instance,
                gpu: c.gpu,
                device,
                family: c.family,
                queue,
                memory,
                limits,
                name: c.name,
                depth_format: c.depth_format,
                heaps: Mutex::new(Heaps::default()),
                window_format: AtomicI32::new(VK_FORMAT_B8G8R8A8_UNORM),
                queue_lock: Mutex::new(()),
            })
        }
    }

    /// Can Vulkan be used here? Asked before there is a window, so that the game can still take OpenGL.
    pub unsafe fn probe() -> Result<String, No> {
        unsafe {
            let (f, instance) = Device::instance(false)?;
            let r = Device::choose(&f, instance).map(|c| c.name);
            f.destroyInstance(instance, null());
            r
        }
    }

    unsafe fn instance(validation: bool) -> Result<(Fns, VkInstance), No> {
        unsafe {
            let get = library(c"vulkan-1.dll");
            let mut f = Fns::default();
            f.load(&get);
            if f.vkCreateInstance.is_none() {
                return Err(No(NO_DRIVER, "there is no Vulkan driver on this PC".into()));
            }
            let app = VkApplicationInfo {
                sType: VK_STRUCTURE_TYPE_APPLICATION_INFO,
                pApplicationName: c"Gore".as_ptr(),
                pEngineName: c"Gore Vulkan".as_ptr(),
                apiVersion: VULKAN_1_3,
                ..Default::default()
            };
            let debug = VkDebugUtilsMessengerCreateInfoEXT {
                sType: VK_STRUCTURE_TYPE_DEBUG_UTILS_MESSENGER_CREATE_INFO_EXT,
                messageSeverity: VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT,
                messageType: VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT,
                pfnUserCallback: Some(message),
                ..Default::default()
            };
            // The layer also looks for missing barriers.
            let more = [VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT];
            let checks = VkValidationFeaturesEXT {
                sType: VK_STRUCTURE_TYPE_VALIDATION_FEATURES_EXT,
                pNext: &debug as *const _ as _,
                enabledValidationFeatureCount: 1,
                pEnabledValidationFeatures: more.as_ptr(),
                ..Default::default()
            };
            let layers = [c"VK_LAYER_KHRONOS_validation".as_ptr()];
            let mut instance = 0;
            let mut r = VK_ERROR_LAYER_NOT_PRESENT;
            let mut watched = validation;
            for with in [true, false] {
                if with && !validation {
                    continue;
                }
                let mut ext = vec![c"VK_KHR_surface".as_ptr(), c"VK_KHR_win32_surface".as_ptr()];
                if with {
                    ext.extend([c"VK_EXT_debug_utils".as_ptr(), c"VK_EXT_validation_features".as_ptr()]);
                }
                let info = VkInstanceCreateInfo {
                    sType: VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO,
                    pNext: if with { &checks as *const _ as _ } else { null() },
                    pApplicationInfo: &app,
                    enabledLayerCount: with as u32,
                    ppEnabledLayerNames: layers.as_ptr(),
                    enabledExtensionCount: ext.len() as u32,
                    ppEnabledExtensionNames: ext.as_ptr(),
                    ..Default::default()
                };
                r = f.createInstance(&info, null(), &mut instance);
                watched = with;
                if r >= 0 {
                    break;
                }
                if with {
                    log(&format!("WITHOUT the validation layer: {}", name(r)));
                }
            }
            sure(r, NO_DRIVER, "Vulkan does not start")?;
            let gipa = f.vkGetInstanceProcAddr.unwrap();
            f.load(&|n| core::mem::transmute(gipa(instance, n.as_ptr())));
            if watched && f.vkCreateDebugUtilsMessengerEXT.is_some() {
                let mut m = 0;
                f.createDebugUtilsMessengerEXT(instance, &debug, null(), &mut m);
            }
            Ok((f, instance))
        }
    }

    /// The fastest card that has everything. GORE_VK_CARD (part of a name) prefers another one.
    unsafe fn choose(f: &Fns, instance: VkInstance) -> Result<Card, No> {
        unsafe {
            let mut n = 0;
            f.enumeratePhysicalDevices(instance, &mut n, null_mut());
            let mut gpus = vec![0; n as usize];
            f.enumeratePhysicalDevices(instance, &mut n, gpus.as_mut_ptr());
            gpus.truncate(n as usize);
            let wish = std::env::var("GORE_VK_CARD").ok().map(|x| x.to_lowercase());
            let mut best: Option<(u32, Card)> = None;
            let mut said = vec![];
            for gpu in gpus {
                match Card::look(f, gpu) {
                    Ok(c) => {
                        let mut score = if c.props.deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU { 2 } else { 1 };
                        if wish.as_ref().is_some_and(|w| c.name.to_lowercase().contains(w)) {
                            score += 10;
                        }
                        if best.as_ref().is_none_or(|b| score > b.0) {
                            best = Some((score, c));
                        }
                    }
                    Err(e) => {
                        log(&format!("not used: {e}"));
                        said.push(e);
                    }
                }
            }
            best.map(|b| b.1).ok_or_else(|| No(NO_CARD, if said.is_empty() { "Vulkan finds no graphics card".into() } else { said.join("; ") }))
        }
    }

    unsafe fn open(f: &mut Fns, c: &Card) -> Result<(VkDevice, VkQueue), No> {
        unsafe {
            let have = &c.have;
            let priority = 1.0f32;
            let queue_info = VkDeviceQueueCreateInfo { sType: VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO, queueFamilyIndex: c.family, queueCount: 1, pQueuePriorities: &priority, ..Default::default() };
            let mut v13 = VkPhysicalDeviceVulkan13Features { sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES, dynamicRendering: 1, synchronization2: 1, shaderDemoteToHelperInvocation: 1, ..Default::default() };
            let mut v12 = VkPhysicalDeviceVulkan12Features {
                sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES,
                pNext: &mut v13 as *mut _ as _,
                descriptorIndexing: 1,
                shaderSampledImageArrayNonUniformIndexing: 1,
                descriptorBindingSampledImageUpdateAfterBind: 1,
                descriptorBindingUpdateUnusedWhilePending: 1,
                descriptorBindingPartiallyBound: 1,
                runtimeDescriptorArray: 1,
                scalarBlockLayout: 1,
                bufferDeviceAddress: 1,
                timelineSemaphore: 1,
                hostQueryReset: 1,
                ..Default::default()
            };
            let feat = VkPhysicalDeviceFeatures {
                multiDrawIndirect: 1,
                drawIndirectFirstInstance: 1,
                samplerAnisotropy: have.samplerAnisotropy,
                fillModeNonSolid: have.fillModeNonSolid,
                wideLines: have.wideLines,
                logicOp: have.logicOp,
                depthClamp: have.depthClamp,
                shaderInt64: have.shaderInt64,
                fullDrawIndexUint32: have.fullDrawIndexUint32,
                shaderClipDistance: have.shaderClipDistance,
                pipelineStatisticsQuery: *crate::frame::PARTS as u32,
                ..Default::default()
            };
            let ext = [c"VK_KHR_swapchain".as_ptr()];
            let info = VkDeviceCreateInfo {
                sType: VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO,
                pNext: &mut v12 as *mut _ as _,
                queueCreateInfoCount: 1,
                pQueueCreateInfos: &queue_info,
                enabledExtensionCount: 1,
                ppEnabledExtensionNames: ext.as_ptr(),
                pEnabledFeatures: &feat,
                ..Default::default()
            };
            let mut device = 0;
            sure(f.createDevice(c.gpu, &info, null(), &mut device), REFUSED, &c.name)?;
            let gdpa = f.vkGetDeviceProcAddr.unwrap();
            f.load(&|n| core::mem::transmute(gdpa(device, n.as_ptr())));
            let mut queue = 0;
            f.getDeviceQueue(device, c.family, 0, &mut queue);
            Ok((device, queue))
        }
    }

    /// Memory types for a use, the best first; the others are for when that one is full.
    fn kinds(&self, bits: u32, host: bool, read: bool) -> Vec<u32> {
        kinds(&self.memory, bits, host, read)
    }

    unsafe fn allocate(&self, size: u64, kind: u32, address: bool, map: bool) -> Result<(VkDeviceMemory, *mut u8), VkResult> {
        unsafe {
            let flags = VkMemoryAllocateFlagsInfo { sType: VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_FLAGS_INFO, flags: VK_MEMORY_ALLOCATE_DEVICE_ADDRESS_BIT, ..Default::default() };
            let info = VkMemoryAllocateInfo {
                sType: VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,
                pNext: if address { &flags as *const _ as _ } else { null() },
                allocationSize: size,
                memoryTypeIndex: kind,
            };
            let mut m = 0;
            let r = self.f.allocateMemory(self.device, &info, null(), &mut m);
            if r < 0 {
                return Err(r);
            }
            let mut p = null_mut();
            if map {
                let r = self.f.mapMemory(self.device, m, 0, VK_WHOLE_SIZE as u64, 0, &mut p);
                if r < 0 {
                    self.f.freeMemory(self.device, m, null());
                    return Err(r);
                }
            }
            Ok((m, p as *mut u8))
        }
    }

    /// A buffer with its own memory. For rings and arenas, not for every little thing.
    /// Without memory the engine is stopped (`fail`), but a mapped buffer can still be written to until Java hears of it.
    pub unsafe fn buffer(&self, size: u64, host: bool, read: bool) -> Buffer {
        unsafe {
            let info = VkBufferCreateInfo {
                sType: VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO,
                size,
                usage: VK_BUFFER_USAGE_TRANSFER_SRC_BIT
                    | VK_BUFFER_USAGE_TRANSFER_DST_BIT
                    | VK_BUFFER_USAGE_VERTEX_BUFFER_BIT
                    | VK_BUFFER_USAGE_INDEX_BUFFER_BIT
                    | VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT
                    | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
                    | VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT
                    | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT,
                ..Default::default()
            };
            let mut b = Buffer { size, ..Default::default() };
            let mut r = if dead() { VK_ERROR_DEVICE_LOST } else { self.f.createBuffer(self.device, &info, null(), &mut b.buffer) };
            if r >= 0 {
                let mut need = VkMemoryRequirements::default();
                self.f.getBufferMemoryRequirements(self.device, b.buffer, &mut need);
                r = VK_ERROR_OUT_OF_DEVICE_MEMORY;
                for kind in self.kinds(need.memoryTypeBits, host, read) {
                    match self.allocate(need.size, kind, true, host) {
                        Ok((m, p)) => {
                            (b.memory, b.map) = (m, p);
                            r = self.f.bindBufferMemory(self.device, b.buffer, b.memory, 0);
                            break;
                        }
                        Err(e) => r = e,
                    }
                }
            }
            if r < 0 {
                check(r, &format!("buffer of {} MB", size >> 20));
                self.f.destroyBuffer(self.device, b.buffer, null());
                self.f.freeMemory(self.device, b.memory, null());
                b = Buffer { size, map: if host { Vec::leak(vec![0u64; size as usize / 8 + 1]).as_mut_ptr() as _ } else { null_mut() }, ..Default::default() };
                return b;
            }
            let a = VkBufferDeviceAddressInfo { sType: VK_STRUCTURE_TYPE_BUFFER_DEVICE_ADDRESS_INFO, buffer: b.buffer, ..Default::default() };
            b.address = self.f.getBufferDeviceAddress(self.device, &a);
            b
        }
    }

    pub unsafe fn drop_buffer(&self, b: &Buffer) {
        if b.buffer == 0 {
            return;
        }
        unsafe {
            self.f.destroyBuffer(self.device, b.buffer, null());
            self.f.freeMemory(self.device, b.memory, null());
        }
    }

    pub unsafe fn image(&self, format: VkFormat, w: u32, h: u32, levels: u32, usage: u32) -> Image {
        unsafe {
            let info = VkImageCreateInfo {
                sType: VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO,
                imageType: VK_IMAGE_TYPE_2D,
                format,
                extent: VkExtent3D { width: w, height: h, depth: 1 },
                mipLevels: levels,
                arrayLayers: 1,
                samples: VK_SAMPLE_COUNT_1_BIT as _,
                tiling: VK_IMAGE_TILING_OPTIMAL,
                usage,
                initialLayout: VK_IMAGE_LAYOUT_UNDEFINED,
                ..Default::default()
            };
            let mut i = Image { format, w, h, levels, ..Default::default() };
            let mut r = if dead() { VK_ERROR_DEVICE_LOST } else { self.f.createImage(self.device, &info, null(), &mut i.image) };
            if r >= 0 {
                let mut need = VkMemoryRequirements::default();
                self.f.getImageMemoryRequirements(self.device, i.image, &mut need);
                r = VK_ERROR_OUT_OF_DEVICE_MEMORY;
                let mut heaps = self.heaps.lock().unwrap();
                for kind in self.kinds(need.memoryTypeBits, false, false) {
                    match heaps.take(self, kind, need.size, need.alignment) {
                        Ok(s) => {
                            i.space = s;
                            r = self.f.bindImageMemory(self.device, i.image, s.memory, s.offset);
                            break;
                        }
                        Err(e) => r = e,
                    }
                }
            }
            if r < 0 {
                check(r, &format!("picture of {w}x{h}"));
                self.f.destroyImage(self.device, i.image, null());
                return Image::default();
            }
            let depth = depth_format(format);
            let view = VkImageViewCreateInfo {
                sType: VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO,
                image: i.image,
                viewType: VK_IMAGE_VIEW_TYPE_2D,
                format,
                subresourceRange: VkImageSubresourceRange {
                    aspectMask: if depth { VK_IMAGE_ASPECT_DEPTH_BIT } else { VK_IMAGE_ASPECT_COLOR_BIT },
                    levelCount: levels,
                    layerCount: 1,
                    ..Default::default()
                },
                ..Default::default()
            };
            check(self.f.createImageView(self.device, &view, null(), &mut i.view), "image view");
            i.target = i.view;
            if levels > 1 || depth {
                let mut v = view;
                v.subresourceRange.levelCount = 1;
                v.subresourceRange.aspectMask = aspects(format);
                check(self.f.createImageView(self.device, &v, null(), &mut i.target), "image view");
            }
            i
        }
    }

    pub unsafe fn drop_image(&self, i: &Image) {
        if i.image == 0 {
            return;
        }
        unsafe {
            if i.target != i.view {
                self.f.destroyImageView(self.device, i.target, null());
            }
            self.f.destroyImageView(self.device, i.view, null());
            self.f.destroyImage(self.device, i.image, null());
            self.heaps.lock().unwrap().give(self, &i.space);
        }
    }

    pub unsafe fn shader(&self, code: &[u32]) -> VkShaderModule {
        unsafe {
            let info = VkShaderModuleCreateInfo {
                sType: VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO,
                codeSize: code.len() * 4,
                pCode: code.as_ptr(),
                ..Default::default()
            };
            let mut m = 0;
            check(self.f.createShaderModule(self.device, &info, null(), &mut m), "shader");
            m
        }
    }
}

const VULKAN_1_3: u32 = (1 << 22) | (3 << 12);
fn version(v: u32) -> String {
    format!("{}.{}.{}", v >> 22 & 127, v >> 12 & 1023, v & 4095)
}
unsafe fn features(f: &Fns, gpu: VkPhysicalDevice, format: VkFormat) -> VkFormatProperties {
    let mut p = VkFormatProperties::default();
    unsafe { f.getPhysicalDeviceFormatProperties(gpu, format, &mut p) };
    p
}

/// A graphics card the engine can run on.
struct Card {
    gpu: VkPhysicalDevice,
    family: u32,
    name: String,
    props: VkPhysicalDeviceProperties,
    have: VkPhysicalDeviceFeatures,
    depth_format: VkFormat,
    max_textures: u32,
}
impl Card {
    /// Err says what is missing.
    unsafe fn look(f: &Fns, gpu: VkPhysicalDevice) -> Result<Card, String> {
        unsafe {
            let mut props = VkPhysicalDeviceProperties::default();
            f.getPhysicalDeviceProperties(gpu, &mut props);
            let name = CStr::from_ptr(props.deviceName.as_ptr()).to_string_lossy().into_owned();
            if props.apiVersion < VULKAN_1_3 {
                return Err(format!("{name} has Vulkan {} only, 1.3 is needed (a newer driver may help)", version(props.apiVersion)));
            }
            if props.deviceType == VK_PHYSICAL_DEVICE_TYPE_CPU {
                return Err(format!("{name} is not a graphics card"));
            }
            let mut n = 0;
            f.enumerateDeviceExtensionProperties(gpu, null(), &mut n, null_mut());
            let mut ext = vec![VkExtensionProperties::default(); n as usize];
            f.enumerateDeviceExtensionProperties(gpu, null(), &mut n, ext.as_mut_ptr());
            if !ext.iter().any(|e| CStr::from_ptr(e.extensionName.as_ptr()) == c"VK_KHR_swapchain") {
                return Err(format!("{name} cannot show pictures in a window"));
            }
            f.getPhysicalDeviceQueueFamilyProperties(gpu, &mut n, null_mut());
            let mut q = vec![VkQueueFamilyProperties::default(); n as usize];
            f.getPhysicalDeviceQueueFamilyProperties(gpu, &mut n, q.as_mut_ptr());
            let family = (0..n).find(|&i| q[i as usize].queueFlags & VK_QUEUE_GRAPHICS_BIT != 0 && f.getPhysicalDeviceWin32PresentationSupportKHR(gpu, i) != 0);
            let Some(family) = family else { return Err(format!("{name} cannot draw to a window")) };

            let mut v13 = VkPhysicalDeviceVulkan13Features { sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES, ..Default::default() };
            let mut v12 = VkPhysicalDeviceVulkan12Features { sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES, pNext: &mut v13 as *mut _ as _, ..Default::default() };
            let mut all = VkPhysicalDeviceFeatures2 { sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, pNext: &mut v12 as *mut _ as _, ..Default::default() };
            f.getPhysicalDeviceFeatures2(gpu, &mut all);
            let have = all.features;
            // Everything `Device::open` switches on without asking again.
            let missing: Vec<&str> = [
                ("dynamicRendering", v13.dynamicRendering),
                ("synchronization2", v13.synchronization2),
                ("shaderDemoteToHelperInvocation", v13.shaderDemoteToHelperInvocation),
                ("descriptorIndexing", v12.descriptorIndexing),
                ("shaderSampledImageArrayNonUniformIndexing", v12.shaderSampledImageArrayNonUniformIndexing),
                ("descriptorBindingSampledImageUpdateAfterBind", v12.descriptorBindingSampledImageUpdateAfterBind),
                ("descriptorBindingUpdateUnusedWhilePending", v12.descriptorBindingUpdateUnusedWhilePending),
                ("descriptorBindingPartiallyBound", v12.descriptorBindingPartiallyBound),
                ("runtimeDescriptorArray", v12.runtimeDescriptorArray),
                ("scalarBlockLayout", v12.scalarBlockLayout),
                ("bufferDeviceAddress", v12.bufferDeviceAddress),
                ("timelineSemaphore", v12.timelineSemaphore),
                ("hostQueryReset", v12.hostQueryReset),
                ("multiDrawIndirect", have.multiDrawIndirect),
                ("drawIndirectFirstInstance", have.drawIndirectFirstInstance),
            ]
            .into_iter()
            .filter(|x| x.1 == 0)
            .map(|x| x.0)
            .collect();
            if !missing.is_empty() {
                return Err(format!("{name} does not have {}", missing.join(", ")));
            }

            let mut p12 = VkPhysicalDeviceVulkan12Properties { sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_PROPERTIES, ..Default::default() };
            let mut p = VkPhysicalDeviceProperties2 { sType: VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, pNext: &mut p12 as *mut _ as _, ..Default::default() };
            f.getPhysicalDeviceProperties2(gpu, &mut p);
            // One table entry is a picture with its sampler, seen by both shader stages. 32 are left for the GLSL programs.
            let room = [
                p12.maxPerStageDescriptorUpdateAfterBindSamplers,
                p12.maxPerStageDescriptorUpdateAfterBindSampledImages,
                p12.maxPerStageUpdateAfterBindResources,
                p12.maxDescriptorSetUpdateAfterBindSamplers,
                p12.maxDescriptorSetUpdateAfterBindSampledImages,
                p12.maxUpdateAfterBindDescriptorsInAllPools,
            ]
            .into_iter()
            .min()
            .unwrap();
            let max_textures = room.saturating_sub(32).min(MOST_TEXTURES);
            if max_textures < 1024 {
                return Err(format!("{name} takes {room} textures at once only"));
            }
            let depth_format = [VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_D32_SFLOAT_S8_UINT].into_iter().find(|&x| {
                let want = VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT;
                features(f, gpu, x).optimalTilingFeatures & want == want
            });
            let Some(depth_format) = depth_format else { return Err(format!("{name} has no depth format with a stencil")) };
            Ok(Card { gpu, family, name, props, have, depth_format, max_textures })
        }
    }
}
/// Table numbers must fit into 16 bits (`Record::tex`).
const MOST_TEXTURES: u32 = 16384;

/// See `Device::kinds`.
fn kinds(m: &VkPhysicalDeviceMemoryProperties, bits: u32, host: bool, read: bool) -> Vec<u32> {
    // Protected, lazily allocated and AMD's special kinds may not be used for ordinary things.
    let plain = VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT | VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT | VK_MEMORY_PROPERTY_HOST_CACHED_BIT;
    let coherent = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
    let (local, cached) = (VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
    // (must have, must not have). Mapped memory on the card itself is small on most PCs, so it is not the first choice for anything.
    let order: &[(u32, u32)] = match (host, read) {
        (true, true) => &[(coherent | cached, 0), (coherent, 0)],
        (true, false) => &[(coherent, local | cached), (coherent, cached), (coherent, 0)],
        _ => &[(local, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT), (local, 0), (0, 0)],
    };
    let mut out = vec![];
    for &(want, avoid) in order {
        for i in 0..m.memoryTypeCount {
            let p = m.memoryTypes[i as usize].propertyFlags;
            if bits & 1 << i != 0 && p & want == want && p & avoid == 0 && p & !plain == 0 && !out.contains(&i) {
                out.push(i);
            }
        }
    }
    out
}

pub fn depth_format(f: VkFormat) -> bool {
    matches!(f, VK_FORMAT_D24_UNORM_S8_UINT | VK_FORMAT_D32_SFLOAT_S8_UINT | VK_FORMAT_D32_SFLOAT | VK_FORMAT_D16_UNORM)
}
pub fn aspects(f: VkFormat) -> u32 {
    match f {
        VK_FORMAT_D24_UNORM_S8_UINT | VK_FORMAT_D32_SFLOAT_S8_UINT => VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT,
        VK_FORMAT_D32_SFLOAT | VK_FORMAT_D16_UNORM => VK_IMAGE_ASPECT_DEPTH_BIT,
        _ => VK_IMAGE_ASPECT_COLOR_BIT,
    }
}

#[derive(Clone, Copy)]
pub struct Buffer {
    pub buffer: VkBuffer,
    pub memory: VkDeviceMemory,
    pub map: *mut u8,
    pub size: u64,
    pub address: u64,
}
impl Default for Buffer {
    fn default() -> Self {
        Buffer { buffer: 0, memory: 0, map: null_mut(), size: 0, address: 0 }
    }
}
unsafe impl Send for Buffer {}
unsafe impl Sync for Buffer {}

#[derive(Clone, Copy, Default)]
pub struct Image {
    pub image: VkImage,
    /// All levels, for sampling.
    pub view: VkImageView,
    /// Level 0 with every aspect, for drawing into.
    pub target: VkImageView,
    pub format: VkFormat,
    pub w: u32,
    pub h: u32,
    pub levels: u32,
    pub space: Space,
}

#[derive(Clone, Copy, Default)]
pub struct Space {
    pub memory: VkDeviceMemory,
    pub offset: u64,
    pub size: u64,
    kind: u32,
}

/// Free ranges inside one large block. First fit by offset, neighbours are joined again.
#[derive(Default)]
pub struct Ranges {
    free: BTreeMap<u64, u64>,
    pub used: u64,
}
impl Ranges {
    pub fn new(size: u64) -> Self {
        Ranges { free: BTreeMap::from([(0, size)]), used: 0 }
    }
    pub fn take(&mut self, size: u64, align: u64) -> Option<u64> {
        let (at, start, len) = self.free.iter().find_map(|(&o, &n)| {
            let s = o.next_multiple_of(align);
            (s + size <= o + n).then_some((o, s, n))
        })?;
        self.free.remove(&at);
        if start > at {
            self.free.insert(at, start - at);
        }
        if at + len > start + size {
            self.free.insert(start + size, at + len - start - size);
        }
        self.used += size;
        Some(start)
    }
    pub fn give(&mut self, mut offset: u64, mut size: u64) {
        self.used -= size;
        if let Some((&o, &n)) = self.free.range(..offset).next_back()
            && o + n == offset
        {
            self.free.remove(&o);
            offset = o;
            size += n;
        }
        if let Some(n) = self.free.remove(&(offset + size)) {
            size += n;
        }
        self.free.insert(offset, size);
    }
    pub fn is_empty(&self) -> bool {
        self.used == 0
    }
}

/// Memory for images: blocks of 32 MB per memory type, larger things alone.
#[derive(Default)]
pub struct Heaps {
    blocks: Vec<(u32, VkDeviceMemory, Ranges)>,
    pub bytes: u64,
}
const BLOCK: u64 = 32 << 20;
impl Heaps {
    unsafe fn take(&mut self, d: &Device, kind: u32, size: u64, align: u64) -> Result<Space, VkResult> {
        unsafe {
            if size > BLOCK / 2 {
                let memory = d.allocate(size, kind, false, false)?.0;
                self.bytes += size;
                return Ok(Space { memory, offset: 0, size, kind: u32::MAX });
            }
            for (k, memory, r) in &mut self.blocks {
                if *k == kind
                    && let Some(offset) = r.take(size, align)
                {
                    self.bytes += size;
                    return Ok(Space { memory: *memory, offset, size, kind });
                }
            }
            let mut r = Ranges::new(BLOCK);
            let offset = r.take(size, align).unwrap();
            let memory = d.allocate(BLOCK, kind, false, false)?.0;
            self.blocks.push((kind, memory, r));
            self.bytes += size;
            Ok(Space { memory, offset, size, kind })
        }
    }
    unsafe fn give(&mut self, d: &Device, s: &Space) {
        self.bytes -= s.size;
        if s.kind == u32::MAX {
            unsafe { d.f.freeMemory(d.device, s.memory, null()) };
            return;
        }
        if let Some(i) = self.blocks.iter().position(|b| b.1 == s.memory) {
            self.blocks[i].2.give(s.offset, s.size);
            if self.blocks[i].2.is_empty() {
                unsafe { d.f.freeMemory(d.device, s.memory, null()) };
                self.blocks.swap_remove(i);
            }
        }
    }
}

/// The game's window, for making the surface again when Windows took it away.
static WINDOW: AtomicUsize = AtomicUsize::new(0);

pub unsafe fn window_surface(d: &Device, hwnd: *mut c_void) -> Result<VkSurfaceKHR, No> {
    unsafe {
        WINDOW.store(hwnd as usize, Relaxed);
        let info = VkWin32SurfaceCreateInfoKHR { sType: VK_STRUCTURE_TYPE_WIN32_SURFACE_CREATE_INFO_KHR, hinstance: GetModuleHandleA(null()), hwnd, ..Default::default() };
        let mut s = 0;
        sure(d.f.createWin32SurfaceKHR(d.instance, &info, null(), &mut s), REFUSED, "no surface for the window")?;
        let mut ok = 0;
        d.f.getPhysicalDeviceSurfaceSupportKHR(d.gpu, d.family, s, &mut ok);
        let formats = formats(d, s);
        let format = [VK_FORMAT_B8G8R8A8_UNORM, VK_FORMAT_R8G8B8A8_UNORM].into_iter().find(|&f| formats.iter().any(|x| x.format == f));
        let Some(format) = format.filter(|_| ok != 0) else {
            d.f.destroySurfaceKHR(d.instance, s, null());
            return Err(No(REFUSED, format!("{} cannot show ordinary colours in this window", d.name)));
        };
        d.window_format.store(format, Relaxed);
        Ok(s)
    }
}
unsafe fn formats(d: &Device, surface: VkSurfaceKHR) -> Vec<VkSurfaceFormatKHR> {
    unsafe {
        let mut n = 0;
        d.f.getPhysicalDeviceSurfaceFormatsKHR(d.gpu, surface, &mut n, null_mut());
        let mut v = vec![VkSurfaceFormatKHR::default(); n as usize];
        d.f.getPhysicalDeviceSurfaceFormatsKHR(d.gpu, surface, &mut n, v.as_mut_ptr());
        v.truncate(n as usize);
        v
    }
}

/// The window's pictures. Lives on the back-end thread.
#[derive(Default)]
pub struct Swapchain {
    pub surface: VkSurfaceKHR,
    pub chain: VkSwapchainKHR,
    pub format: VkFormat,
    pub w: u32,
    pub h: u32,
    pub images: Vec<VkImage>,
    pub views: Vec<VkImageView>,
    /// One per picture: a picture that is shown again proves its last present is done with the semaphore.
    pub done: Vec<VkSemaphore>,
    /// Pictures that were shown before keep their layout.
    pub shown: Vec<bool>,
    pub vsync: bool,
}
impl Swapchain {
    /// False while the window has no size (minimised).
    pub unsafe fn build(&mut self, d: &Device, vsync: bool) -> bool {
        unsafe {
            if self.surface == 0 || dead() {
                return false;
            }
            let mut caps = VkSurfaceCapabilitiesKHR::default();
            let mut r = d.f.getPhysicalDeviceSurfaceCapabilitiesKHR(d.gpu, self.surface, &mut caps);
            if r == VK_ERROR_SURFACE_LOST_KHR {
                log("the window's surface was lost; making a new one");
                self.clear(d);
                d.f.destroySurfaceKHR(d.instance, self.surface, null());
                self.surface = window_surface(d, WINDOW.load(Relaxed) as _).unwrap_or(0);
                if self.surface == 0 {
                    fail("the game's window can no longer be drawn to");
                    return false;
                }
                r = d.f.getPhysicalDeviceSurfaceCapabilitiesKHR(d.gpu, self.surface, &mut caps);
            }
            if r < 0 {
                return false;
            }
            let (w, h) = (caps.currentExtent.width, caps.currentExtent.height);
            if w == 0 || h == 0 || w == u32::MAX {
                return false;
            }
            let want = d.window_format.load(Relaxed);
            let Some(format) = formats(d, self.surface).into_iter().find(|x| x.format == want) else { return false };
            let mut n = 0;
            d.f.getPhysicalDeviceSurfacePresentModesKHR(d.gpu, self.surface, &mut n, null_mut());
            let mut modes = vec![0; n as usize];
            d.f.getPhysicalDeviceSurfacePresentModesKHR(d.gpu, self.surface, &mut n, modes.as_mut_ptr());
            let mode = if vsync {
                VK_PRESENT_MODE_FIFO_KHR
            } else {
                [VK_PRESENT_MODE_IMMEDIATE_KHR, VK_PRESENT_MODE_MAILBOX_KHR].into_iter().find(|m| modes.contains(m)).unwrap_or(VK_PRESENT_MODE_FIFO_KHR)
            };
            let mut count = caps.minImageCount.max(3);
            if caps.maxImageCount != 0 {
                count = count.min(caps.maxImageCount);
            }
            let old = self.chain;
            let info = VkSwapchainCreateInfoKHR {
                sType: VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR,
                surface: self.surface,
                minImageCount: count,
                imageFormat: format.format,
                imageColorSpace: format.colorSpace,
                imageExtent: caps.currentExtent,
                imageArrayLayers: 1,
                imageUsage: (VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT) & caps.supportedUsageFlags,
                preTransform: caps.currentTransform,
                compositeAlpha: if caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR != 0 { VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR } else { VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR } as _,
                presentMode: mode,
                clipped: 1,
                oldSwapchain: old,
                ..Default::default()
            };
            let mut chain = 0;
            let r = d.f.createSwapchainKHR(d.device, &info, null(), &mut chain);
            if r < 0 {
                // The old one counts as used up even now.
                self.clear(d);
                log(&format!("swapchain {w}x{h} refused: {}", name(r)));
                if r == VK_ERROR_DEVICE_LOST {
                    check(r, "window");
                }
                return false;
            }
            self.clear(d);
            self.chain = chain;
            self.format = format.format;
            (self.w, self.h) = (w, h);
            self.vsync = vsync;
            d.f.getSwapchainImagesKHR(d.device, chain, &mut n, null_mut());
            self.images = vec![0; n as usize];
            d.f.getSwapchainImagesKHR(d.device, chain, &mut n, self.images.as_mut_ptr());
            for &image in &self.images {
                let info = VkImageViewCreateInfo {
                    sType: VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO,
                    image,
                    viewType: VK_IMAGE_VIEW_TYPE_2D,
                    format: self.format,
                    subresourceRange: VkImageSubresourceRange { aspectMask: VK_IMAGE_ASPECT_COLOR_BIT, levelCount: 1, layerCount: 1, ..Default::default() },
                    ..Default::default()
                };
                let mut v = 0;
                check(d.f.createImageView(d.device, &info, null(), &mut v), "window view");
                self.views.push(v);
                self.done.push(semaphore(d));
                self.shown.push(false);
            }
            log(&format!("window {w}x{h}, {n} pictures, format {}, present mode {mode}", self.format));
            true
        }
    }
    /// The caller has waited for the queue to be idle.
    pub unsafe fn clear(&mut self, d: &Device) {
        unsafe {
            for v in self.views.drain(..) {
                d.f.destroyImageView(d.device, v, null());
            }
            for s in self.done.drain(..) {
                d.f.destroySemaphore(d.device, s, null());
            }
            if self.chain != 0 {
                d.f.destroySwapchainKHR(d.device, self.chain, null());
                self.chain = 0;
            }
            self.images.clear();
            self.shown.clear();
        }
    }
    /// The same, before the window itself goes away.
    pub unsafe fn close(&mut self, d: &Device) {
        unsafe {
            self.clear(d);
            d.f.destroySurfaceKHR(d.instance, self.surface, null());
            self.surface = 0;
        }
    }
}

pub unsafe fn semaphore(d: &Device) -> VkSemaphore {
    unsafe {
        let info = VkSemaphoreCreateInfo { sType: VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, ..Default::default() };
        let mut s = 0;
        check(d.f.createSemaphore(d.device, &info, null(), &mut s), "semaphore");
        s
    }
}
