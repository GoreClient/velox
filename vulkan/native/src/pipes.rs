//! Pipelines: described on the game thread (`PipeKey`), built on the back-end thread when first drawn.
use crate::device::*;
use crate::log;
use crate::vk::*;
use std::ptr::null;
use std::sync::{Mutex, RwLock};
use std::sync::atomic::{AtomicU32, AtomicU64, Ordering::*};

/// Vertex buffer slot of the all-zero buffer that stands in for missing attributes.
pub const ZERO_SLOT: u32 = 7;

#[derive(Clone, Copy, PartialEq, Eq, Hash, Default, Debug)]
pub struct Attr {
    pub format: u16,
    pub offset: u16,
    pub slot: u8,
    pub on: bool,
}

#[derive(Clone, Copy, PartialEq, Eq, Hash, Default, Debug)]
pub struct PipeKey {
    /// 0 = fixed function, otherwise a linked program.
    pub program: u32,
    pub vertex: u32,
    pub fragment: u32,
    pub attrs: [Attr; 8],
    pub strides: [u16; 4],
    /// 0 off, else 1 | src<<1 | dst<<6 | srcA<<11 | dstA<<16 | eq<<21 | eqA<<24 (Vulkan numbers).
    pub blend: u32,
    pub mask: u8,
    /// 0 off, else 1 + VkLogicOp.
    pub logic: u8,
    /// 0 points, 1 lines, 2 triangles.
    pub class: u8,
    pub outline: bool,
    pub color: i32,
    pub depth: i32,
}

pub struct Pipe {
    pub key: PipeKey,
    pub modules: [VkShaderModule; 2],
    pub layout: VkPipelineLayout,
    built: AtomicU64,
}

pub struct Pipes {
    pub textures: VkDescriptorSet,
    pub layout: VkPipelineLayout,
    pub zero: Buffer,
    pub fixed: [VkShaderModule; 2],
    cache: VkPipelineCache,
    cache_file: Option<std::path::PathBuf>,
    /// How many pipelines the driver has made so far.
    pub made: AtomicU32,
    saving: Mutex<()>,
    list: RwLock<Vec<Box<Pipe>>>,
    /// Numbers of removed pipelines, to be used again.
    empty: Mutex<Vec<u32>>,
}

/// Program numbers from here up are the engine's own shaders (terrain).
pub const OWN: u32 = 0xffff_0000;
/// A pipeline the driver could not make.
pub const NO_PIPE: VkPipeline = !0;
/// Stands for "the window's format", known on the back-end thread only.
pub const WINDOW_FORMAT: i32 = -1;

pub fn words(bytes: &[u8]) -> Vec<u32> {
    bytes.chunks_exact(4).map(|b| u32::from_le_bytes(b.try_into().unwrap())).collect()
}

impl Pipes {
    pub unsafe fn new(d: &Device, cache_file: Option<std::path::PathBuf>) -> Pipes {
        unsafe {
            let flags = (VK_DESCRIPTOR_BINDING_PARTIALLY_BOUND_BIT | VK_DESCRIPTOR_BINDING_UPDATE_AFTER_BIND_BIT | VK_DESCRIPTOR_BINDING_UPDATE_UNUSED_WHILE_PENDING_BIT) as u32;
            let info = VkDescriptorSetLayoutBindingFlagsCreateInfo { sType: VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_BINDING_FLAGS_CREATE_INFO, bindingCount: 1, pBindingFlags: &flags, ..Default::default() };
            let b = VkDescriptorSetLayoutBinding { binding: 0, descriptorType: VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, descriptorCount: d.limits.max_textures, stageFlags: VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, ..Default::default() };
            let info = VkDescriptorSetLayoutCreateInfo {
                sType: VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO,
                pNext: &info as *const _ as _,
                flags: VK_DESCRIPTOR_SET_LAYOUT_CREATE_UPDATE_AFTER_BIND_POOL_BIT,
                bindingCount: 1,
                pBindings: &b,
            };
            let mut textures_layout = 0;
            check(d.f.createDescriptorSetLayout(d.device, &info, null(), &mut textures_layout), "texture table");
            let size = VkDescriptorPoolSize { kind: VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, descriptorCount: d.limits.max_textures };
            let info = VkDescriptorPoolCreateInfo { sType: VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO, flags: VK_DESCRIPTOR_POOL_CREATE_UPDATE_AFTER_BIND_BIT, maxSets: 1, poolSizeCount: 1, pPoolSizes: &size, ..Default::default() };
            let mut pool = 0;
            check(d.f.createDescriptorPool(d.device, &info, null(), &mut pool), "texture table");
            let info = VkDescriptorSetAllocateInfo { sType: VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO, descriptorPool: pool, descriptorSetCount: 1, pSetLayouts: &textures_layout, ..Default::default() };
            let mut textures = 0;
            check(d.f.allocateDescriptorSets(d.device, &info, &mut textures), "texture table");
            let push = VkPushConstantRange { stageFlags: VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, offset: 0, size: 128 };
            let info = VkPipelineLayoutCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, setLayoutCount: 1, pSetLayouts: &textures_layout, pushConstantRangeCount: 1, pPushConstantRanges: &push, ..Default::default() };
            let mut layout = 0;
            check(d.f.createPipelineLayout(d.device, &info, null(), &mut layout), "pipeline layout");
            let zero = d.buffer(256, true, false);
            std::ptr::write_bytes(zero.map, 0, 256);
            let old = cache_file.as_ref().and_then(|p| std::fs::read(p).ok()).unwrap_or_default();
            let info = VkPipelineCacheCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_CACHE_CREATE_INFO, initialDataSize: old.len(), pInitialData: old.as_ptr() as _, ..Default::default() };
            let mut cache = 0;
            check(d.f.createPipelineCache(d.device, &info, null(), &mut cache), "pipeline cache");
            let fixed = [d.shader(&words(include_bytes!("../../shaders/fixed.vert.spv"))), d.shader(&words(include_bytes!("../../shaders/fixed.frag.spv")))];
            Pipes { textures, layout, zero, fixed, cache, cache_file, made: AtomicU32::new(0), saving: Mutex::new(()), list: RwLock::new(vec![]), empty: Mutex::new(vec![]) }
        }
    }

    /// Game thread: a number for this kind of drawing.
    pub fn add(&self, key: PipeKey, modules: [VkShaderModule; 2], layout: VkPipelineLayout) -> u32 {
        let mut l = self.list.write().unwrap();
        let new = Box::new(Pipe { key, modules, layout, built: AtomicU64::new(0) });
        if let Some(i) = self.empty.lock().unwrap().pop() {
            l[i as usize] = new;
            return i;
        }
        l.push(new);
        l.len() as u32 - 1
    }
    /// Game thread, once no frame can use it any more.
    pub unsafe fn remove(&self, d: &Device, i: u32) {
        let b = self.list.write().unwrap()[i as usize].built.swap(0, Relaxed);
        if b != 0 && b != NO_PIPE {
            unsafe { d.f.destroyPipeline(d.device, b, null()) };
        }
        self.empty.lock().unwrap().push(i);
    }
    /// Test help, see `COUNT` in frame.rs.
    pub fn kind(&self, i: u32) -> [u32; 3] {
        let l = self.list.read().unwrap();
        let k = &l[i as usize].key;
        [k.vertex, k.fragment, k.blend]
    }
    pub fn count(&self) -> usize {
        self.list.read().unwrap().len()
    }

    pub unsafe fn get(&self, d: &Device, i: u32, window: VkFormat) -> VkPipeline {
        let l = self.list.read().unwrap();
        let p = &l[i as usize];
        let b = p.built.load(Relaxed);
        if b != 0 {
            return b;
        }
        let b = unsafe { self.build(d, p, window) };
        if *crate::frame::PARTS {
            let k = &p.key;
            crate::log(&format!("pipe {i} = {:x}/{:x} program {} blend {:x} mask {:x} stride {}", k.vertex, k.fragment, k.program, k.blend, k.mask, k.strides[0]));
        }
        p.built.store(b, Relaxed);
        b
    }

    unsafe fn build(&self, d: &Device, p: &Pipe, window: VkFormat) -> VkPipeline {
        unsafe {
            let k = &p.key;
            let t = std::time::Instant::now();
            let map = [
                VkSpecializationMapEntry { constantID: 0, offset: 0, size: 4 },
                VkSpecializationMapEntry { constantID: 1, offset: 4, size: 4 },
            ];
            let data = [k.vertex, k.fragment];
            let special = VkSpecializationInfo { mapEntryCount: 2, pMapEntries: map.as_ptr(), dataSize: 8, pData: data.as_ptr() as _ };
            let stage = |i: usize, s: u32| VkPipelineShaderStageCreateInfo {
                sType: VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,
                stage: s as _,
                module: p.modules[i],
                pName: c"main".as_ptr(),
                pSpecializationInfo: if k.program == 0 || k.program >= OWN { &special } else { null() },
                ..Default::default()
            };
            let stages = [stage(0, VK_SHADER_STAGE_VERTEX_BIT), stage(1, VK_SHADER_STAGE_FRAGMENT_BIT)];
            let mut attrs = vec![];
            let mut slots = 0u32;
            for (i, a) in k.attrs.iter().enumerate() {
                if a.on {
                    slots |= 1 << a.slot;
                    attrs.push(VkVertexInputAttributeDescription { location: i as u32, binding: a.slot as u32, format: a.format as i32, offset: a.offset as u32 });
                } else {
                    // The shader decides by itself not to look at it; something must be bound all the same.
                    slots |= 1 << ZERO_SLOT;
                    attrs.push(VkVertexInputAttributeDescription { location: i as u32, binding: ZERO_SLOT, format: VK_FORMAT_R32G32B32A32_SFLOAT, offset: 0 });
                }
            }
            if k.program == 0 {
                attrs.truncate(5);
            }
            let bindings: Vec<_> = (0..8)
                .filter(|s| slots & (1 << s) != 0)
                .map(|s| VkVertexInputBindingDescription { binding: s, stride: if s == ZERO_SLOT { 0 } else { k.strides[s as usize] as u32 }, inputRate: if s == ZERO_SLOT { VK_VERTEX_INPUT_RATE_INSTANCE } else { VK_VERTEX_INPUT_RATE_VERTEX } })
                .collect();
            let input = VkPipelineVertexInputStateCreateInfo {
                sType: VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO,
                vertexBindingDescriptionCount: bindings.len() as u32,
                pVertexBindingDescriptions: bindings.as_ptr(),
                vertexAttributeDescriptionCount: attrs.len() as u32,
                pVertexAttributeDescriptions: attrs.as_ptr(),
                ..Default::default()
            };
            let assembly = VkPipelineInputAssemblyStateCreateInfo {
                sType: VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO,
                topology: [VK_PRIMITIVE_TOPOLOGY_POINT_LIST, VK_PRIMITIVE_TOPOLOGY_LINE_LIST, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST][k.class as usize],
                ..Default::default()
            };
            let view = VkPipelineViewportStateCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO, viewportCount: 1, scissorCount: 1, ..Default::default() };
            let raster = VkPipelineRasterizationStateCreateInfo {
                sType: VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO,
                polygonMode: if k.outline && d.limits.fill_lines { VK_POLYGON_MODE_LINE } else { VK_POLYGON_MODE_FILL },
                lineWidth: 1.0,
                ..Default::default()
            };
            let samples = VkPipelineMultisampleStateCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO, rasterizationSamples: VK_SAMPLE_COUNT_1_BIT as _, ..Default::default() };
            let depth = VkPipelineDepthStencilStateCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO, ..Default::default() };
            let b = k.blend;
            let blend = VkPipelineColorBlendAttachmentState {
                blendEnable: b & 1,
                srcColorBlendFactor: (b >> 1 & 31) as i32,
                dstColorBlendFactor: (b >> 6 & 31) as i32,
                srcAlphaBlendFactor: (b >> 11 & 31) as i32,
                dstAlphaBlendFactor: (b >> 16 & 31) as i32,
                colorBlendOp: (b >> 21 & 7) as i32,
                alphaBlendOp: (b >> 24 & 7) as i32,
                colorWriteMask: k.mask as u32,
            };
            let blending = VkPipelineColorBlendStateCreateInfo {
                sType: VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO,
                logicOpEnable: (k.logic != 0 && d.limits.logic_op) as u32,
                logicOp: k.logic.saturating_sub(1) as i32,
                attachmentCount: (k.color != 0) as u32,
                pAttachments: &blend,
                ..Default::default()
            };
            let states = [
                VK_DYNAMIC_STATE_VIEWPORT,
                VK_DYNAMIC_STATE_SCISSOR,
                VK_DYNAMIC_STATE_LINE_WIDTH,
                VK_DYNAMIC_STATE_DEPTH_BIAS,
                VK_DYNAMIC_STATE_STENCIL_COMPARE_MASK,
                VK_DYNAMIC_STATE_STENCIL_WRITE_MASK,
                VK_DYNAMIC_STATE_STENCIL_REFERENCE,
                VK_DYNAMIC_STATE_CULL_MODE,
                VK_DYNAMIC_STATE_FRONT_FACE,
                VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY,
                VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE,
                VK_DYNAMIC_STATE_DEPTH_WRITE_ENABLE,
                VK_DYNAMIC_STATE_DEPTH_COMPARE_OP,
                VK_DYNAMIC_STATE_DEPTH_BOUNDS_TEST_ENABLE,
                VK_DYNAMIC_STATE_STENCIL_TEST_ENABLE,
                VK_DYNAMIC_STATE_STENCIL_OP,
                VK_DYNAMIC_STATE_RASTERIZER_DISCARD_ENABLE,
                VK_DYNAMIC_STATE_DEPTH_BIAS_ENABLE,
                VK_DYNAMIC_STATE_PRIMITIVE_RESTART_ENABLE,
            ];
            let dynamic = VkPipelineDynamicStateCreateInfo { sType: VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO, dynamicStateCount: states.len() as u32, pDynamicStates: states.as_ptr(), ..Default::default() };
            let color = if k.color == WINDOW_FORMAT { window } else { k.color };
            let formats = VkPipelineRenderingCreateInfo {
                sType: VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO,
                colorAttachmentCount: (k.color != 0) as u32,
                pColorAttachmentFormats: &color,
                depthAttachmentFormat: k.depth,
                stencilAttachmentFormat: if aspects(k.depth) & VK_IMAGE_ASPECT_STENCIL_BIT != 0 { k.depth } else { 0 },
                ..Default::default()
            };
            let info = VkGraphicsPipelineCreateInfo {
                sType: VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO,
                pNext: &formats as *const _ as _,
                stageCount: 2,
                pStages: stages.as_ptr(),
                pVertexInputState: &input,
                pInputAssemblyState: &assembly,
                pViewportState: &view,
                pRasterizationState: &raster,
                pMultisampleState: &samples,
                pDepthStencilState: &depth,
                pColorBlendState: &blending,
                pDynamicState: &dynamic,
                layout: p.layout,
                ..Default::default()
            };
            let mut out = 0;
            let r = d.f.createGraphicsPipelines(d.device, self.cache, 1, &info, null(), &mut out);
            if matches!(r, VK_ERROR_DEVICE_LOST | VK_ERROR_OUT_OF_HOST_MEMORY | VK_ERROR_OUT_OF_DEVICE_MEMORY) {
                check(r, "making a pipeline");
                return 0;
            }
            if r < 0 || out == 0 {
                log(&format!("ERROR the driver refuses a pipeline ({r}), its draws are missing: {k:?}"));
                return NO_PIPE;
            }
            self.made.fetch_add(1, Relaxed);
            let ms = t.elapsed().as_secs_f32() * 1000.0;
            if ms > 3.0 {
                log(&format!("pipeline {:x}/{:x} program {} took {ms:.1} ms", k.vertex, k.fragment, k.program));
            }
            out
        }
    }

    /// Remember compiled pipelines for the next start.
    pub unsafe fn save(&self, d: &Device) {
        unsafe {
            let Some(file) = &self.cache_file else { return };
            let _one = self.saving.lock().unwrap_or_else(|e| e.into_inner());
            let mut n = 0;
            d.f.getPipelineCacheData(d.device, self.cache, &mut n, std::ptr::null_mut());
            let mut data = vec![0u8; n];
            if d.f.getPipelineCacheData(d.device, self.cache, &mut n, data.as_mut_ptr() as _) == VK_SUCCESS {
                data.truncate(n);
                let part = file.with_extension("new");
                if std::fs::write(&part, &data).is_ok() {
                    let _ = std::fs::rename(&part, file);
                }
            }
        }
    }
}
