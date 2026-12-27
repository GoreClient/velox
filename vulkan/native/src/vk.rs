// Made by tools/bindings.py from the Khronos Vulkan headers (Apache-2.0 OR MIT). Do not edit.
#![allow(non_camel_case_types, non_snake_case, non_upper_case_globals, dead_code, clippy::all)]
use core::ffi::{c_char, c_void, CStr};
pub const VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT: u64 = 0x00000080;
pub const VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT: u64 = 0x00000100;
pub const VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT: u64 = 0x00000200;
pub const VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT: u64 = 0x00000400;
pub const VK_ACCESS_2_MEMORY_READ_BIT: u64 = 0x00008000;
pub const VK_ACCESS_2_MEMORY_WRITE_BIT: u64 = 0x00010000;
pub const VK_ACCESS_2_SHADER_SAMPLED_READ_BIT: u64 = 0x100000000;
pub const VK_ACCESS_2_TRANSFER_READ_BIT: u64 = 0x00000800;
pub const VK_ACCESS_2_TRANSFER_WRITE_BIT: u64 = 0x00001000;
pub const VK_ATTACHMENT_LOAD_OP_CLEAR: i32 = 1;
pub const VK_ATTACHMENT_LOAD_OP_DONT_CARE: i32 = 2;
pub const VK_ATTACHMENT_LOAD_OP_LOAD: i32 = 0;
pub const VK_ATTACHMENT_STORE_OP_STORE: i32 = 0;
pub const VK_BLEND_FACTOR_DST_COLOR: i32 = 4;
pub const VK_BLEND_FACTOR_SRC_COLOR: i32 = 2;
pub const VK_BLEND_FACTOR_ZERO: i32 = 0;
pub const VK_BUFFER_USAGE_INDEX_BUFFER_BIT: u32 = 0x00000040;
pub const VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT: u32 = 0x00000100;
pub const VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT: u32 = 0x00020000;
pub const VK_BUFFER_USAGE_STORAGE_BUFFER_BIT: u32 = 0x00000020;
pub const VK_BUFFER_USAGE_TRANSFER_DST_BIT: u32 = 0x00000002;
pub const VK_BUFFER_USAGE_TRANSFER_SRC_BIT: u32 = 0x00000001;
pub const VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT: u32 = 0x00000010;
pub const VK_BUFFER_USAGE_VERTEX_BUFFER_BIT: u32 = 0x00000080;
pub const VK_COMMAND_BUFFER_LEVEL_PRIMARY: i32 = 0;
pub const VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT: u32 = 0x00000001;
pub const VK_COMMAND_POOL_CREATE_TRANSIENT_BIT: u32 = 0x00000001;
pub const VK_COMPARE_OP_LESS_OR_EQUAL: i32 = 3;
pub const VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR: u32 = 0x00000008;
pub const VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR: u32 = 0x00000001;
pub const VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT: u32 = 0x00001000;
pub const VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT: u32 = 0x00000100;
pub const VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT: u32 = 0x00000001;
pub const VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT: u32 = 0x00000002;
pub const VK_DESCRIPTOR_BINDING_PARTIALLY_BOUND_BIT: u32 = 0x00000004;
pub const VK_DESCRIPTOR_BINDING_UPDATE_AFTER_BIND_BIT: u32 = 0x00000001;
pub const VK_DESCRIPTOR_BINDING_UPDATE_UNUSED_WHILE_PENDING_BIT: u32 = 0x00000002;
pub const VK_DESCRIPTOR_POOL_CREATE_UPDATE_AFTER_BIND_BIT: u32 = 0x00000002;
pub const VK_DESCRIPTOR_SET_LAYOUT_CREATE_UPDATE_AFTER_BIND_POOL_BIT: u32 = 0x00000002;
pub const VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER: i32 = 1;
pub const VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC: i32 = 8;
pub const VK_DYNAMIC_STATE_CULL_MODE: i32 = 1000267000;
pub const VK_DYNAMIC_STATE_DEPTH_BIAS: i32 = 3;
pub const VK_DYNAMIC_STATE_DEPTH_BIAS_ENABLE: i32 = 1000377002;
pub const VK_DYNAMIC_STATE_DEPTH_BOUNDS_TEST_ENABLE: i32 = 1000267009;
pub const VK_DYNAMIC_STATE_DEPTH_COMPARE_OP: i32 = 1000267008;
pub const VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE: i32 = 1000267006;
pub const VK_DYNAMIC_STATE_DEPTH_WRITE_ENABLE: i32 = 1000267007;
pub const VK_DYNAMIC_STATE_FRONT_FACE: i32 = 1000267001;
pub const VK_DYNAMIC_STATE_LINE_WIDTH: i32 = 2;
pub const VK_DYNAMIC_STATE_PRIMITIVE_RESTART_ENABLE: i32 = 1000377004;
pub const VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY: i32 = 1000267002;
pub const VK_DYNAMIC_STATE_RASTERIZER_DISCARD_ENABLE: i32 = 1000377001;
pub const VK_DYNAMIC_STATE_SCISSOR: i32 = 1;
pub const VK_DYNAMIC_STATE_STENCIL_COMPARE_MASK: i32 = 6;
pub const VK_DYNAMIC_STATE_STENCIL_OP: i32 = 1000267011;
pub const VK_DYNAMIC_STATE_STENCIL_REFERENCE: i32 = 8;
pub const VK_DYNAMIC_STATE_STENCIL_TEST_ENABLE: i32 = 1000267010;
pub const VK_DYNAMIC_STATE_STENCIL_WRITE_MASK: i32 = 7;
pub const VK_DYNAMIC_STATE_VIEWPORT: i32 = 0;
pub const VK_ERROR_DEVICE_LOST: i32 = -4;
pub const VK_ERROR_EXTENSION_NOT_PRESENT: i32 = -7;
pub const VK_ERROR_FEATURE_NOT_PRESENT: i32 = -8;
pub const VK_ERROR_INCOMPATIBLE_DRIVER: i32 = -9;
pub const VK_ERROR_INITIALIZATION_FAILED: i32 = -3;
pub const VK_ERROR_LAYER_NOT_PRESENT: i32 = -6;
pub const VK_ERROR_OUT_OF_DEVICE_MEMORY: i32 = -2;
pub const VK_ERROR_OUT_OF_HOST_MEMORY: i32 = -1;
pub const VK_ERROR_SURFACE_LOST_KHR: i32 = -1000000000;
pub const VK_FILTER_LINEAR: i32 = 1;
pub const VK_FILTER_NEAREST: i32 = 0;
pub const VK_FORMAT_B10G11R11_UFLOAT_PACK32: i32 = 122;
pub const VK_FORMAT_B8G8R8A8_UNORM: i32 = 44;
pub const VK_FORMAT_D16_UNORM: i32 = 124;
pub const VK_FORMAT_D24_UNORM_S8_UINT: i32 = 129;
pub const VK_FORMAT_D32_SFLOAT: i32 = 126;
pub const VK_FORMAT_D32_SFLOAT_S8_UINT: i32 = 130;
pub const VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT: u32 = 0x00000200;
pub const VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT: u32 = 0x00000001;
pub const VK_FORMAT_FEATURE_VERTEX_BUFFER_BIT: u32 = 0x00000040;
pub const VK_FORMAT_R16G16B16A16_SFLOAT: i32 = 97;
pub const VK_FORMAT_R16G16B16A16_SINT: i32 = 96;
pub const VK_FORMAT_R16G16B16A16_SNORM: i32 = 92;
pub const VK_FORMAT_R16G16B16A16_SSCALED: i32 = 94;
pub const VK_FORMAT_R16G16B16A16_UINT: i32 = 95;
pub const VK_FORMAT_R16G16B16A16_UNORM: i32 = 91;
pub const VK_FORMAT_R16G16_SINT: i32 = 82;
pub const VK_FORMAT_R16G16_SSCALED: i32 = 80;
pub const VK_FORMAT_R16G16_UINT: i32 = 81;
pub const VK_FORMAT_R16G16_UNORM: i32 = 77;
pub const VK_FORMAT_R16_SINT: i32 = 75;
pub const VK_FORMAT_R16_SSCALED: i32 = 73;
pub const VK_FORMAT_R16_UINT: i32 = 74;
pub const VK_FORMAT_R16_UNORM: i32 = 70;
pub const VK_FORMAT_R32G32B32A32_SFLOAT: i32 = 109;
pub const VK_FORMAT_R32G32B32A32_SINT: i32 = 108;
pub const VK_FORMAT_R32G32B32A32_UINT: i32 = 107;
pub const VK_FORMAT_R32G32B32_SFLOAT: i32 = 106;
pub const VK_FORMAT_R32G32B32_SINT: i32 = 105;
pub const VK_FORMAT_R32G32B32_UINT: i32 = 104;
pub const VK_FORMAT_R32G32_SFLOAT: i32 = 103;
pub const VK_FORMAT_R32G32_SINT: i32 = 102;
pub const VK_FORMAT_R32G32_UINT: i32 = 101;
pub const VK_FORMAT_R32_SFLOAT: i32 = 100;
pub const VK_FORMAT_R32_SINT: i32 = 99;
pub const VK_FORMAT_R32_UINT: i32 = 98;
pub const VK_FORMAT_R8G8B8A8_SNORM: i32 = 38;
pub const VK_FORMAT_R8G8B8A8_SSCALED: i32 = 40;
pub const VK_FORMAT_R8G8B8A8_UINT: i32 = 41;
pub const VK_FORMAT_R8G8B8A8_UNORM: i32 = 37;
pub const VK_FORMAT_R8G8B8A8_USCALED: i32 = 39;
pub const VK_FORMAT_R8G8_UINT: i32 = 20;
pub const VK_FORMAT_R8G8_UNORM: i32 = 16;
pub const VK_FORMAT_R8G8_USCALED: i32 = 18;
pub const VK_FORMAT_R8_UINT: i32 = 13;
pub const VK_FORMAT_R8_UNORM: i32 = 9;
pub const VK_FORMAT_R8_USCALED: i32 = 11;
pub const VK_FRONT_FACE_CLOCKWISE: i32 = 1;
pub const VK_FRONT_FACE_COUNTER_CLOCKWISE: i32 = 0;
pub const VK_IMAGE_ASPECT_COLOR_BIT: u32 = 0x00000001;
pub const VK_IMAGE_ASPECT_DEPTH_BIT: u32 = 0x00000002;
pub const VK_IMAGE_ASPECT_STENCIL_BIT: u32 = 0x00000004;
pub const VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL: i32 = 2;
pub const VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL: i32 = 3;
pub const VK_IMAGE_LAYOUT_PRESENT_SRC_KHR: i32 = 1000001002;
pub const VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL: i32 = 5;
pub const VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL: i32 = 7;
pub const VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL: i32 = 6;
pub const VK_IMAGE_LAYOUT_UNDEFINED: i32 = 0;
pub const VK_IMAGE_TILING_OPTIMAL: i32 = 0;
pub const VK_IMAGE_TYPE_2D: i32 = 1;
pub const VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT: u32 = 0x00000010;
pub const VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT: u32 = 0x00000020;
pub const VK_IMAGE_USAGE_SAMPLED_BIT: u32 = 0x00000004;
pub const VK_IMAGE_USAGE_TRANSFER_DST_BIT: u32 = 0x00000002;
pub const VK_IMAGE_USAGE_TRANSFER_SRC_BIT: u32 = 0x00000001;
pub const VK_IMAGE_VIEW_TYPE_2D: i32 = 1;
pub const VK_INDEX_TYPE_UINT16: i32 = 0;
pub const VK_INDEX_TYPE_UINT32: i32 = 1;
pub const VK_MAX_DRIVER_INFO_SIZE: u32 = 256;
pub const VK_MAX_DRIVER_NAME_SIZE: u32 = 256;
pub const VK_MAX_EXTENSION_NAME_SIZE: u32 = 256;
pub const VK_MAX_MEMORY_HEAPS: u32 = 16;
pub const VK_MAX_MEMORY_TYPES: u32 = 32;
pub const VK_MAX_PHYSICAL_DEVICE_NAME_SIZE: u32 = 256;
pub const VK_MEMORY_ALLOCATE_DEVICE_ADDRESS_BIT: u32 = 0x00000002;
pub const VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT: u32 = 0x00000001;
pub const VK_MEMORY_PROPERTY_HOST_CACHED_BIT: u32 = 0x00000008;
pub const VK_MEMORY_PROPERTY_HOST_COHERENT_BIT: u32 = 0x00000004;
pub const VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT: u32 = 0x00000002;
pub const VK_PHYSICAL_DEVICE_TYPE_CPU: i32 = 4;
pub const VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU: i32 = 2;
pub const VK_PIPELINE_BIND_POINT_GRAPHICS: i32 = 0;
pub const VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT: u64 = 0x00010000;
pub const VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT: u64 = 0x00001000;
pub const VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT: u64 = 0x00000400;
pub const VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT: u64 = 0x00000002;
pub const VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT: u64 = 0x00000100;
pub const VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT: u64 = 0x00000080;
pub const VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT: u64 = 0x00000200;
pub const VK_PIPELINE_STAGE_2_NONE: u64 = 0;
pub const VK_PIPELINE_STAGE_2_VERTEX_INPUT_BIT: u64 = 0x00000004;
pub const VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT: u64 = 0x00000008;
pub const VK_POLYGON_MODE_FILL: i32 = 0;
pub const VK_POLYGON_MODE_LINE: i32 = 1;
pub const VK_PRESENT_MODE_FIFO_KHR: i32 = 2;
pub const VK_PRESENT_MODE_IMMEDIATE_KHR: i32 = 0;
pub const VK_PRESENT_MODE_MAILBOX_KHR: i32 = 1;
pub const VK_PRIMITIVE_TOPOLOGY_LINE_LIST: i32 = 1;
pub const VK_PRIMITIVE_TOPOLOGY_LINE_STRIP: i32 = 2;
pub const VK_PRIMITIVE_TOPOLOGY_POINT_LIST: i32 = 0;
pub const VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN: i32 = 5;
pub const VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST: i32 = 3;
pub const VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP: i32 = 4;
pub const VK_QUERY_PIPELINE_STATISTIC_CLIPPING_PRIMITIVES_BIT: u32 = 0x00000040;
pub const VK_QUERY_PIPELINE_STATISTIC_FRAGMENT_SHADER_INVOCATIONS_BIT: u32 = 0x00000080;
pub const VK_QUERY_PIPELINE_STATISTIC_VERTEX_SHADER_INVOCATIONS_BIT: u32 = 0x00000004;
pub const VK_QUERY_RESULT_64_BIT: u32 = 0x00000001;
pub const VK_QUERY_TYPE_PIPELINE_STATISTICS: i32 = 1;
pub const VK_QUERY_TYPE_TIMESTAMP: i32 = 2;
pub const VK_QUEUE_GRAPHICS_BIT: u32 = 0x00000001;
pub const VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER: i32 = 3;
pub const VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE: i32 = 2;
pub const VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT: i32 = 1;
pub const VK_SAMPLER_ADDRESS_MODE_REPEAT: i32 = 0;
pub const VK_SAMPLER_MIPMAP_MODE_LINEAR: i32 = 1;
pub const VK_SAMPLER_MIPMAP_MODE_NEAREST: i32 = 0;
pub const VK_SAMPLE_COUNT_1_BIT: u32 = 0x00000001;
pub const VK_SEMAPHORE_TYPE_TIMELINE: i32 = 1;
pub const VK_SHADER_STAGE_FRAGMENT_BIT: u32 = 0x00000010;
pub const VK_SHADER_STAGE_VERTEX_BIT: u32 = 0x00000001;
pub const VK_STENCIL_FACE_BACK_BIT: u32 = 0x00000002;
pub const VK_STENCIL_FACE_FRONT_BIT: u32 = 0x00000001;
pub const VK_STRUCTURE_TYPE_APPLICATION_INFO: i32 = 0;
pub const VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO: i32 = 12;
pub const VK_STRUCTURE_TYPE_BUFFER_DEVICE_ADDRESS_INFO: i32 = 1000244001;
pub const VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO: i32 = 40;
pub const VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO: i32 = 42;
pub const VK_STRUCTURE_TYPE_COMMAND_BUFFER_SUBMIT_INFO: i32 = 1000314006;
pub const VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO: i32 = 39;
pub const VK_STRUCTURE_TYPE_DEBUG_UTILS_MESSENGER_CREATE_INFO_EXT: i32 = 1000128004;
pub const VK_STRUCTURE_TYPE_DEPENDENCY_INFO: i32 = 1000314003;
pub const VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO: i32 = 33;
pub const VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO: i32 = 34;
pub const VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_BINDING_FLAGS_CREATE_INFO: i32 = 1000161000;
pub const VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO: i32 = 32;
pub const VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO: i32 = 3;
pub const VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO: i32 = 2;
pub const VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO: i32 = 28;
pub const VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO: i32 = 14;
pub const VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER_2: i32 = 1000314002;
pub const VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO: i32 = 15;
pub const VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO: i32 = 1;
pub const VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_FLAGS_INFO: i32 = 1000060000;
pub const VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO: i32 = 5;
pub const VK_STRUCTURE_TYPE_MEMORY_BARRIER_2: i32 = 1000314000;
pub const VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2: i32 = 1000059000;
pub const VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2: i32 = 1000059001;
pub const VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES: i32 = 51;
pub const VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_PROPERTIES: i32 = 52;
pub const VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES: i32 = 53;
pub const VK_STRUCTURE_TYPE_PIPELINE_CACHE_CREATE_INFO: i32 = 17;
pub const VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO: i32 = 26;
pub const VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO: i32 = 25;
pub const VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO: i32 = 27;
pub const VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO: i32 = 20;
pub const VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO: i32 = 30;
pub const VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO: i32 = 24;
pub const VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO: i32 = 23;
pub const VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO: i32 = 1000044002;
pub const VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO: i32 = 18;
pub const VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO: i32 = 19;
pub const VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO: i32 = 22;
pub const VK_STRUCTURE_TYPE_PRESENT_INFO_KHR: i32 = 1000001001;
pub const VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO: i32 = 11;
pub const VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO: i32 = 1000044001;
pub const VK_STRUCTURE_TYPE_RENDERING_INFO: i32 = 1000044000;
pub const VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO: i32 = 31;
pub const VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO: i32 = 9;
pub const VK_STRUCTURE_TYPE_SEMAPHORE_SUBMIT_INFO: i32 = 1000314005;
pub const VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO: i32 = 1000207002;
pub const VK_STRUCTURE_TYPE_SEMAPHORE_WAIT_INFO: i32 = 1000207004;
pub const VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO: i32 = 16;
pub const VK_STRUCTURE_TYPE_SUBMIT_INFO_2: i32 = 1000314004;
pub const VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR: i32 = 1000001000;
pub const VK_STRUCTURE_TYPE_VALIDATION_FEATURES_EXT: i32 = 1000247000;
pub const VK_STRUCTURE_TYPE_WIN32_SURFACE_CREATE_INFO_KHR: i32 = 1000009000;
pub const VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET: i32 = 35;
pub const VK_SUBOPTIMAL_KHR: i32 = 1000001003;
pub const VK_SUCCESS: i32 = 0;
pub const VK_UUID_SIZE: u32 = 16;
pub const VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT: i32 = 4;
pub const VK_VERTEX_INPUT_RATE_INSTANCE: i32 = 1;
pub const VK_VERTEX_INPUT_RATE_VERTEX: i32 = 0;
pub const VK_WHOLE_SIZE: u64 = !0;
pub type PFN_vkAcquireNextImageKHR = Option<unsafe extern "system" fn(VkDevice, VkSwapchainKHR, u64, VkSemaphore, VkFence, *mut u32) -> VkResult>;
pub type PFN_vkAllocateCommandBuffers = Option<unsafe extern "system" fn(VkDevice, *const VkCommandBufferAllocateInfo, *mut VkCommandBuffer) -> VkResult>;
pub type PFN_vkAllocateDescriptorSets = Option<unsafe extern "system" fn(VkDevice, *const VkDescriptorSetAllocateInfo, *mut VkDescriptorSet) -> VkResult>;
pub type PFN_vkAllocateMemory = Option<unsafe extern "system" fn(VkDevice, *const VkMemoryAllocateInfo, *const VkAllocationCallbacks, *mut VkDeviceMemory) -> VkResult>;
pub type PFN_vkAllocationFunction = Option<unsafe extern "system" fn(*mut c_void, usize, usize, VkSystemAllocationScope) -> *mut c_void>;
pub type PFN_vkBeginCommandBuffer = Option<unsafe extern "system" fn(VkCommandBuffer, *const VkCommandBufferBeginInfo) -> VkResult>;
pub type PFN_vkBindBufferMemory = Option<unsafe extern "system" fn(VkDevice, VkBuffer, VkDeviceMemory, VkDeviceSize) -> VkResult>;
pub type PFN_vkBindImageMemory = Option<unsafe extern "system" fn(VkDevice, VkImage, VkDeviceMemory, VkDeviceSize) -> VkResult>;
pub type PFN_vkCmdBeginQuery = Option<unsafe extern "system" fn(VkCommandBuffer, VkQueryPool, u32, VkQueryControlFlags)>;
pub type PFN_vkCmdBeginRendering = Option<unsafe extern "system" fn(VkCommandBuffer, *const VkRenderingInfo)>;
pub type PFN_vkCmdBindDescriptorSets = Option<unsafe extern "system" fn(VkCommandBuffer, VkPipelineBindPoint, VkPipelineLayout, u32, u32, *const VkDescriptorSet, u32, *const u32)>;
pub type PFN_vkCmdBindIndexBuffer = Option<unsafe extern "system" fn(VkCommandBuffer, VkBuffer, VkDeviceSize, VkIndexType)>;
pub type PFN_vkCmdBindPipeline = Option<unsafe extern "system" fn(VkCommandBuffer, VkPipelineBindPoint, VkPipeline)>;
pub type PFN_vkCmdBindVertexBuffers = Option<unsafe extern "system" fn(VkCommandBuffer, u32, u32, *const VkBuffer, *const VkDeviceSize)>;
pub type PFN_vkCmdBlitImage = Option<unsafe extern "system" fn(VkCommandBuffer, VkImage, VkImageLayout, VkImage, VkImageLayout, u32, *const VkImageBlit, VkFilter)>;
pub type PFN_vkCmdClearAttachments = Option<unsafe extern "system" fn(VkCommandBuffer, u32, *const VkClearAttachment, u32, *const VkClearRect)>;
pub type PFN_vkCmdCopyBuffer = Option<unsafe extern "system" fn(VkCommandBuffer, VkBuffer, VkBuffer, u32, *const VkBufferCopy)>;
pub type PFN_vkCmdCopyBufferToImage = Option<unsafe extern "system" fn(VkCommandBuffer, VkBuffer, VkImage, VkImageLayout, u32, *const VkBufferImageCopy)>;
pub type PFN_vkCmdCopyImageToBuffer = Option<unsafe extern "system" fn(VkCommandBuffer, VkImage, VkImageLayout, VkBuffer, u32, *const VkBufferImageCopy)>;
pub type PFN_vkCmdDraw = Option<unsafe extern "system" fn(VkCommandBuffer, u32, u32, u32, u32)>;
pub type PFN_vkCmdDrawIndexed = Option<unsafe extern "system" fn(VkCommandBuffer, u32, u32, u32, i32, u32)>;
pub type PFN_vkCmdDrawIndexedIndirect = Option<unsafe extern "system" fn(VkCommandBuffer, VkBuffer, VkDeviceSize, u32, u32)>;
pub type PFN_vkCmdEndQuery = Option<unsafe extern "system" fn(VkCommandBuffer, VkQueryPool, u32)>;
pub type PFN_vkCmdEndRendering = Option<unsafe extern "system" fn(VkCommandBuffer)>;
pub type PFN_vkCmdPipelineBarrier2 = Option<unsafe extern "system" fn(VkCommandBuffer, *const VkDependencyInfo)>;
pub type PFN_vkCmdPushConstants = Option<unsafe extern "system" fn(VkCommandBuffer, VkPipelineLayout, VkShaderStageFlags, u32, u32, *const c_void)>;
pub type PFN_vkCmdSetCullMode = Option<unsafe extern "system" fn(VkCommandBuffer, VkCullModeFlags)>;
pub type PFN_vkCmdSetDepthBias = Option<unsafe extern "system" fn(VkCommandBuffer, f32, f32, f32)>;
pub type PFN_vkCmdSetDepthBiasEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetDepthBoundsTestEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetDepthCompareOp = Option<unsafe extern "system" fn(VkCommandBuffer, VkCompareOp)>;
pub type PFN_vkCmdSetDepthTestEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetDepthWriteEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetFrontFace = Option<unsafe extern "system" fn(VkCommandBuffer, VkFrontFace)>;
pub type PFN_vkCmdSetLineWidth = Option<unsafe extern "system" fn(VkCommandBuffer, f32)>;
pub type PFN_vkCmdSetPrimitiveRestartEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetPrimitiveTopology = Option<unsafe extern "system" fn(VkCommandBuffer, VkPrimitiveTopology)>;
pub type PFN_vkCmdSetRasterizerDiscardEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetScissor = Option<unsafe extern "system" fn(VkCommandBuffer, u32, u32, *const VkRect2D)>;
pub type PFN_vkCmdSetStencilCompareMask = Option<unsafe extern "system" fn(VkCommandBuffer, VkStencilFaceFlags, u32)>;
pub type PFN_vkCmdSetStencilOp = Option<unsafe extern "system" fn(VkCommandBuffer, VkStencilFaceFlags, VkStencilOp, VkStencilOp, VkStencilOp, VkCompareOp)>;
pub type PFN_vkCmdSetStencilReference = Option<unsafe extern "system" fn(VkCommandBuffer, VkStencilFaceFlags, u32)>;
pub type PFN_vkCmdSetStencilTestEnable = Option<unsafe extern "system" fn(VkCommandBuffer, VkBool32)>;
pub type PFN_vkCmdSetStencilWriteMask = Option<unsafe extern "system" fn(VkCommandBuffer, VkStencilFaceFlags, u32)>;
pub type PFN_vkCmdSetViewport = Option<unsafe extern "system" fn(VkCommandBuffer, u32, u32, *const VkViewport)>;
pub type PFN_vkCmdWriteTimestamp2 = Option<unsafe extern "system" fn(VkCommandBuffer, VkPipelineStageFlags2, VkQueryPool, u32)>;
pub type PFN_vkCreateBuffer = Option<unsafe extern "system" fn(VkDevice, *const VkBufferCreateInfo, *const VkAllocationCallbacks, *mut VkBuffer) -> VkResult>;
pub type PFN_vkCreateCommandPool = Option<unsafe extern "system" fn(VkDevice, *const VkCommandPoolCreateInfo, *const VkAllocationCallbacks, *mut VkCommandPool) -> VkResult>;
pub type PFN_vkCreateDebugUtilsMessengerEXT = Option<unsafe extern "system" fn(VkInstance, *const VkDebugUtilsMessengerCreateInfoEXT, *const VkAllocationCallbacks, *mut VkDebugUtilsMessengerEXT) -> VkResult>;
pub type PFN_vkCreateDescriptorPool = Option<unsafe extern "system" fn(VkDevice, *const VkDescriptorPoolCreateInfo, *const VkAllocationCallbacks, *mut VkDescriptorPool) -> VkResult>;
pub type PFN_vkCreateDescriptorSetLayout = Option<unsafe extern "system" fn(VkDevice, *const VkDescriptorSetLayoutCreateInfo, *const VkAllocationCallbacks, *mut VkDescriptorSetLayout) -> VkResult>;
pub type PFN_vkCreateDevice = Option<unsafe extern "system" fn(VkPhysicalDevice, *const VkDeviceCreateInfo, *const VkAllocationCallbacks, *mut VkDevice) -> VkResult>;
pub type PFN_vkCreateGraphicsPipelines = Option<unsafe extern "system" fn(VkDevice, VkPipelineCache, u32, *const VkGraphicsPipelineCreateInfo, *const VkAllocationCallbacks, *mut VkPipeline) -> VkResult>;
pub type PFN_vkCreateImage = Option<unsafe extern "system" fn(VkDevice, *const VkImageCreateInfo, *const VkAllocationCallbacks, *mut VkImage) -> VkResult>;
pub type PFN_vkCreateImageView = Option<unsafe extern "system" fn(VkDevice, *const VkImageViewCreateInfo, *const VkAllocationCallbacks, *mut VkImageView) -> VkResult>;
pub type PFN_vkCreateInstance = Option<unsafe extern "system" fn(*const VkInstanceCreateInfo, *const VkAllocationCallbacks, *mut VkInstance) -> VkResult>;
pub type PFN_vkCreatePipelineCache = Option<unsafe extern "system" fn(VkDevice, *const VkPipelineCacheCreateInfo, *const VkAllocationCallbacks, *mut VkPipelineCache) -> VkResult>;
pub type PFN_vkCreatePipelineLayout = Option<unsafe extern "system" fn(VkDevice, *const VkPipelineLayoutCreateInfo, *const VkAllocationCallbacks, *mut VkPipelineLayout) -> VkResult>;
pub type PFN_vkCreateQueryPool = Option<unsafe extern "system" fn(VkDevice, *const VkQueryPoolCreateInfo, *const VkAllocationCallbacks, *mut VkQueryPool) -> VkResult>;
pub type PFN_vkCreateSampler = Option<unsafe extern "system" fn(VkDevice, *const VkSamplerCreateInfo, *const VkAllocationCallbacks, *mut VkSampler) -> VkResult>;
pub type PFN_vkCreateSemaphore = Option<unsafe extern "system" fn(VkDevice, *const VkSemaphoreCreateInfo, *const VkAllocationCallbacks, *mut VkSemaphore) -> VkResult>;
pub type PFN_vkCreateShaderModule = Option<unsafe extern "system" fn(VkDevice, *const VkShaderModuleCreateInfo, *const VkAllocationCallbacks, *mut VkShaderModule) -> VkResult>;
pub type PFN_vkCreateSwapchainKHR = Option<unsafe extern "system" fn(VkDevice, *const VkSwapchainCreateInfoKHR, *const VkAllocationCallbacks, *mut VkSwapchainKHR) -> VkResult>;
pub type PFN_vkCreateWin32SurfaceKHR = Option<unsafe extern "system" fn(VkInstance, *const VkWin32SurfaceCreateInfoKHR, *const VkAllocationCallbacks, *mut VkSurfaceKHR) -> VkResult>;
pub type PFN_vkDebugUtilsMessengerCallbackEXT = Option<unsafe extern "system" fn(VkDebugUtilsMessageSeverityFlagBitsEXT, VkDebugUtilsMessageTypeFlagsEXT, *const VkDebugUtilsMessengerCallbackDataEXT, *mut c_void) -> VkBool32>;
pub type PFN_vkDestroyBuffer = Option<unsafe extern "system" fn(VkDevice, VkBuffer, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroyImage = Option<unsafe extern "system" fn(VkDevice, VkImage, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroyImageView = Option<unsafe extern "system" fn(VkDevice, VkImageView, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroyInstance = Option<unsafe extern "system" fn(VkInstance, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroyPipeline = Option<unsafe extern "system" fn(VkDevice, VkPipeline, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroySemaphore = Option<unsafe extern "system" fn(VkDevice, VkSemaphore, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroyShaderModule = Option<unsafe extern "system" fn(VkDevice, VkShaderModule, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroySurfaceKHR = Option<unsafe extern "system" fn(VkInstance, VkSurfaceKHR, *const VkAllocationCallbacks)>;
pub type PFN_vkDestroySwapchainKHR = Option<unsafe extern "system" fn(VkDevice, VkSwapchainKHR, *const VkAllocationCallbacks)>;
pub type PFN_vkDeviceWaitIdle = Option<unsafe extern "system" fn(VkDevice) -> VkResult>;
pub type PFN_vkEndCommandBuffer = Option<unsafe extern "system" fn(VkCommandBuffer) -> VkResult>;
pub type PFN_vkEnumerateDeviceExtensionProperties = Option<unsafe extern "system" fn(VkPhysicalDevice, *const c_char, *mut u32, *mut VkExtensionProperties) -> VkResult>;
pub type PFN_vkEnumeratePhysicalDevices = Option<unsafe extern "system" fn(VkInstance, *mut u32, *mut VkPhysicalDevice) -> VkResult>;
pub type PFN_vkFreeFunction = Option<unsafe extern "system" fn(*mut c_void, *mut c_void)>;
pub type PFN_vkFreeMemory = Option<unsafe extern "system" fn(VkDevice, VkDeviceMemory, *const VkAllocationCallbacks)>;
pub type PFN_vkGetBufferDeviceAddress = Option<unsafe extern "system" fn(VkDevice, *const VkBufferDeviceAddressInfo) -> VkDeviceAddress>;
pub type PFN_vkGetBufferMemoryRequirements = Option<unsafe extern "system" fn(VkDevice, VkBuffer, *mut VkMemoryRequirements)>;
pub type PFN_vkGetDeviceProcAddr = Option<unsafe extern "system" fn(VkDevice, *const c_char) -> PFN_vkVoidFunction>;
pub type PFN_vkGetDeviceQueue = Option<unsafe extern "system" fn(VkDevice, u32, u32, *mut VkQueue)>;
pub type PFN_vkGetImageMemoryRequirements = Option<unsafe extern "system" fn(VkDevice, VkImage, *mut VkMemoryRequirements)>;
pub type PFN_vkGetInstanceProcAddr = Option<unsafe extern "system" fn(VkInstance, *const c_char) -> PFN_vkVoidFunction>;
pub type PFN_vkGetPhysicalDeviceFeatures2 = Option<unsafe extern "system" fn(VkPhysicalDevice, *mut VkPhysicalDeviceFeatures2)>;
pub type PFN_vkGetPhysicalDeviceFormatProperties = Option<unsafe extern "system" fn(VkPhysicalDevice, VkFormat, *mut VkFormatProperties)>;
pub type PFN_vkGetPhysicalDeviceMemoryProperties = Option<unsafe extern "system" fn(VkPhysicalDevice, *mut VkPhysicalDeviceMemoryProperties)>;
pub type PFN_vkGetPhysicalDeviceProperties = Option<unsafe extern "system" fn(VkPhysicalDevice, *mut VkPhysicalDeviceProperties)>;
pub type PFN_vkGetPhysicalDeviceProperties2 = Option<unsafe extern "system" fn(VkPhysicalDevice, *mut VkPhysicalDeviceProperties2)>;
pub type PFN_vkGetPhysicalDeviceQueueFamilyProperties = Option<unsafe extern "system" fn(VkPhysicalDevice, *mut u32, *mut VkQueueFamilyProperties)>;
pub type PFN_vkGetPhysicalDeviceSurfaceCapabilitiesKHR = Option<unsafe extern "system" fn(VkPhysicalDevice, VkSurfaceKHR, *mut VkSurfaceCapabilitiesKHR) -> VkResult>;
pub type PFN_vkGetPhysicalDeviceSurfaceFormatsKHR = Option<unsafe extern "system" fn(VkPhysicalDevice, VkSurfaceKHR, *mut u32, *mut VkSurfaceFormatKHR) -> VkResult>;
pub type PFN_vkGetPhysicalDeviceSurfacePresentModesKHR = Option<unsafe extern "system" fn(VkPhysicalDevice, VkSurfaceKHR, *mut u32, *mut VkPresentModeKHR) -> VkResult>;
pub type PFN_vkGetPhysicalDeviceSurfaceSupportKHR = Option<unsafe extern "system" fn(VkPhysicalDevice, u32, VkSurfaceKHR, *mut VkBool32) -> VkResult>;
pub type PFN_vkGetPhysicalDeviceWin32PresentationSupportKHR = Option<unsafe extern "system" fn(VkPhysicalDevice, u32) -> VkBool32>;
pub type PFN_vkGetPipelineCacheData = Option<unsafe extern "system" fn(VkDevice, VkPipelineCache, *mut usize, *mut c_void) -> VkResult>;
pub type PFN_vkGetQueryPoolResults = Option<unsafe extern "system" fn(VkDevice, VkQueryPool, u32, u32, usize, *mut c_void, VkDeviceSize, VkQueryResultFlags) -> VkResult>;
pub type PFN_vkGetSemaphoreCounterValue = Option<unsafe extern "system" fn(VkDevice, VkSemaphore, *mut u64) -> VkResult>;
pub type PFN_vkGetSwapchainImagesKHR = Option<unsafe extern "system" fn(VkDevice, VkSwapchainKHR, *mut u32, *mut VkImage) -> VkResult>;
pub type PFN_vkInternalAllocationNotification = Option<unsafe extern "system" fn(*mut c_void, usize, VkInternalAllocationType, VkSystemAllocationScope)>;
pub type PFN_vkInternalFreeNotification = Option<unsafe extern "system" fn(*mut c_void, usize, VkInternalAllocationType, VkSystemAllocationScope)>;
pub type PFN_vkMapMemory = Option<unsafe extern "system" fn(VkDevice, VkDeviceMemory, VkDeviceSize, VkDeviceSize, VkMemoryMapFlags, *mut *mut c_void) -> VkResult>;
pub type PFN_vkQueuePresentKHR = Option<unsafe extern "system" fn(VkQueue, *const VkPresentInfoKHR) -> VkResult>;
pub type PFN_vkQueueSubmit2 = Option<unsafe extern "system" fn(VkQueue, u32, *const VkSubmitInfo2, VkFence) -> VkResult>;
pub type PFN_vkQueueWaitIdle = Option<unsafe extern "system" fn(VkQueue) -> VkResult>;
pub type PFN_vkReallocationFunction = Option<unsafe extern "system" fn(*mut c_void, *mut c_void, usize, usize, VkSystemAllocationScope) -> *mut c_void>;
pub type PFN_vkResetCommandPool = Option<unsafe extern "system" fn(VkDevice, VkCommandPool, VkCommandPoolResetFlags) -> VkResult>;
pub type PFN_vkResetDescriptorPool = Option<unsafe extern "system" fn(VkDevice, VkDescriptorPool, VkDescriptorPoolResetFlags) -> VkResult>;
pub type PFN_vkResetQueryPool = Option<unsafe extern "system" fn(VkDevice, VkQueryPool, u32, u32)>;
pub type PFN_vkUpdateDescriptorSets = Option<unsafe extern "system" fn(VkDevice, u32, *const VkWriteDescriptorSet, u32, *const VkCopyDescriptorSet)>;
pub type PFN_vkVoidFunction = Option<unsafe extern "system" fn()>;
pub type PFN_vkWaitSemaphores = Option<unsafe extern "system" fn(VkDevice, *const VkSemaphoreWaitInfo, u64) -> VkResult>;
pub type VkAccessFlags2 = VkFlags64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkAllocationCallbacks {
    pub pUserData: *mut c_void,
    pub pfnAllocation: PFN_vkAllocationFunction,
    pub pfnReallocation: PFN_vkReallocationFunction,
    pub pfnFree: PFN_vkFreeFunction,
    pub pfnInternalAllocation: PFN_vkInternalAllocationNotification,
    pub pfnInternalFree: PFN_vkInternalFreeNotification,
}
impl Default for VkAllocationCallbacks {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkApplicationInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub pApplicationName: *const c_char,
    pub applicationVersion: u32,
    pub pEngineName: *const c_char,
    pub engineVersion: u32,
    pub apiVersion: u32,
}
impl Default for VkApplicationInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkAttachmentLoadOp = i32;
pub type VkAttachmentStoreOp = i32;
pub type VkBlendFactor = i32;
pub type VkBlendOp = i32;
pub type VkBool32 = u32;
pub type VkBorderColor = i32;
pub type VkBuffer = u64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkBufferCopy {
    pub srcOffset: VkDeviceSize,
    pub dstOffset: VkDeviceSize,
    pub size: VkDeviceSize,
}
impl Default for VkBufferCopy {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkBufferCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkBufferCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkBufferCreateFlags,
    pub size: VkDeviceSize,
    pub usage: VkBufferUsageFlags,
    pub sharingMode: VkSharingMode,
    pub queueFamilyIndexCount: u32,
    pub pQueueFamilyIndices: *const u32,
}
impl Default for VkBufferCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkBufferDeviceAddressInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub buffer: VkBuffer,
}
impl Default for VkBufferDeviceAddressInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkBufferImageCopy {
    pub bufferOffset: VkDeviceSize,
    pub bufferRowLength: u32,
    pub bufferImageHeight: u32,
    pub imageSubresource: VkImageSubresourceLayers,
    pub imageOffset: VkOffset3D,
    pub imageExtent: VkExtent3D,
}
impl Default for VkBufferImageCopy {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkBufferMemoryBarrier2 {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub srcStageMask: VkPipelineStageFlags2,
    pub srcAccessMask: VkAccessFlags2,
    pub dstStageMask: VkPipelineStageFlags2,
    pub dstAccessMask: VkAccessFlags2,
    pub srcQueueFamilyIndex: u32,
    pub dstQueueFamilyIndex: u32,
    pub buffer: VkBuffer,
    pub offset: VkDeviceSize,
    pub size: VkDeviceSize,
}
impl Default for VkBufferMemoryBarrier2 {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkBufferUsageFlags = VkFlags;
pub type VkBufferView = u64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkClearAttachment {
    pub aspectMask: VkImageAspectFlags,
    pub colorAttachment: u32,
    pub clearValue: VkClearValue,
}
impl Default for VkClearAttachment {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub union VkClearColorValue {
    pub float32: [f32; 4],
    pub int32: [i32; 4],
    pub uint32: [u32; 4],
}
impl Default for VkClearColorValue {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkClearDepthStencilValue {
    pub depth: f32,
    pub stencil: u32,
}
impl Default for VkClearDepthStencilValue {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkClearRect {
    pub rect: VkRect2D,
    pub baseArrayLayer: u32,
    pub layerCount: u32,
}
impl Default for VkClearRect {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub union VkClearValue {
    pub color: VkClearColorValue,
    pub depthStencil: VkClearDepthStencilValue,
}
impl Default for VkClearValue {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkColorComponentFlags = VkFlags;
pub type VkColorSpaceKHR = i32;
pub type VkCommandBuffer = usize;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkCommandBufferAllocateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub commandPool: VkCommandPool,
    pub level: VkCommandBufferLevel,
    pub commandBufferCount: u32,
}
impl Default for VkCommandBufferAllocateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkCommandBufferBeginInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkCommandBufferUsageFlags,
    pub pInheritanceInfo: *const VkCommandBufferInheritanceInfo,
}
impl Default for VkCommandBufferBeginInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkCommandBufferInheritanceInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub renderPass: VkRenderPass,
    pub subpass: u32,
    pub framebuffer: VkFramebuffer,
    pub occlusionQueryEnable: VkBool32,
    pub queryFlags: VkQueryControlFlags,
    pub pipelineStatistics: VkQueryPipelineStatisticFlags,
}
impl Default for VkCommandBufferInheritanceInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkCommandBufferLevel = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkCommandBufferSubmitInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub commandBuffer: VkCommandBuffer,
    pub deviceMask: u32,
}
impl Default for VkCommandBufferSubmitInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkCommandBufferUsageFlags = VkFlags;
pub type VkCommandPool = u64;
pub type VkCommandPoolCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkCommandPoolCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkCommandPoolCreateFlags,
    pub queueFamilyIndex: u32,
}
impl Default for VkCommandPoolCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkCommandPoolResetFlags = VkFlags;
pub type VkCompareOp = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkComponentMapping {
    pub r: VkComponentSwizzle,
    pub g: VkComponentSwizzle,
    pub b: VkComponentSwizzle,
    pub a: VkComponentSwizzle,
}
impl Default for VkComponentMapping {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkComponentSwizzle = i32;
pub type VkCompositeAlphaFlagBitsKHR = i32;
pub type VkCompositeAlphaFlagsKHR = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkConformanceVersion {
    pub major: u8,
    pub minor: u8,
    pub subminor: u8,
    pub patch: u8,
}
impl Default for VkConformanceVersion {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkCopyDescriptorSet {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub srcSet: VkDescriptorSet,
    pub srcBinding: u32,
    pub srcArrayElement: u32,
    pub dstSet: VkDescriptorSet,
    pub dstBinding: u32,
    pub dstArrayElement: u32,
    pub descriptorCount: u32,
}
impl Default for VkCopyDescriptorSet {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkCullModeFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDebugUtilsLabelEXT {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub pLabelName: *const c_char,
    pub color: [f32; 4],
}
impl Default for VkDebugUtilsLabelEXT {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDebugUtilsMessageSeverityFlagBitsEXT = i32;
pub type VkDebugUtilsMessageSeverityFlagsEXT = VkFlags;
pub type VkDebugUtilsMessageTypeFlagsEXT = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDebugUtilsMessengerCallbackDataEXT {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkDebugUtilsMessengerCallbackDataFlagsEXT,
    pub pMessageIdName: *const c_char,
    pub messageIdNumber: i32,
    pub pMessage: *const c_char,
    pub queueLabelCount: u32,
    pub pQueueLabels: *const VkDebugUtilsLabelEXT,
    pub cmdBufLabelCount: u32,
    pub pCmdBufLabels: *const VkDebugUtilsLabelEXT,
    pub objectCount: u32,
    pub pObjects: *const VkDebugUtilsObjectNameInfoEXT,
}
impl Default for VkDebugUtilsMessengerCallbackDataEXT {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDebugUtilsMessengerCallbackDataFlagsEXT = VkFlags;
pub type VkDebugUtilsMessengerCreateFlagsEXT = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDebugUtilsMessengerCreateInfoEXT {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkDebugUtilsMessengerCreateFlagsEXT,
    pub messageSeverity: VkDebugUtilsMessageSeverityFlagsEXT,
    pub messageType: VkDebugUtilsMessageTypeFlagsEXT,
    pub pfnUserCallback: PFN_vkDebugUtilsMessengerCallbackEXT,
    pub pUserData: *mut c_void,
}
impl Default for VkDebugUtilsMessengerCreateInfoEXT {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDebugUtilsMessengerEXT = u64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDebugUtilsObjectNameInfoEXT {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub objectType: VkObjectType,
    pub objectHandle: u64,
    pub pObjectName: *const c_char,
}
impl Default for VkDebugUtilsObjectNameInfoEXT {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDependencyFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDependencyInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub dependencyFlags: VkDependencyFlags,
    pub memoryBarrierCount: u32,
    pub pMemoryBarriers: *const VkMemoryBarrier2,
    pub bufferMemoryBarrierCount: u32,
    pub pBufferMemoryBarriers: *const VkBufferMemoryBarrier2,
    pub imageMemoryBarrierCount: u32,
    pub pImageMemoryBarriers: *const VkImageMemoryBarrier2,
}
impl Default for VkDependencyInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorBindingFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorBufferInfo {
    pub buffer: VkBuffer,
    pub offset: VkDeviceSize,
    pub range: VkDeviceSize,
}
impl Default for VkDescriptorBufferInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorImageInfo {
    pub sampler: VkSampler,
    pub imageView: VkImageView,
    pub imageLayout: VkImageLayout,
}
impl Default for VkDescriptorImageInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorPool = u64;
pub type VkDescriptorPoolCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorPoolCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkDescriptorPoolCreateFlags,
    pub maxSets: u32,
    pub poolSizeCount: u32,
    pub pPoolSizes: *const VkDescriptorPoolSize,
}
impl Default for VkDescriptorPoolCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorPoolResetFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorPoolSize {
    pub kind: VkDescriptorType,
    pub descriptorCount: u32,
}
impl Default for VkDescriptorPoolSize {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorSet = u64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorSetAllocateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub descriptorPool: VkDescriptorPool,
    pub descriptorSetCount: u32,
    pub pSetLayouts: *const VkDescriptorSetLayout,
}
impl Default for VkDescriptorSetAllocateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorSetLayout = u64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorSetLayoutBinding {
    pub binding: u32,
    pub descriptorType: VkDescriptorType,
    pub descriptorCount: u32,
    pub stageFlags: VkShaderStageFlags,
    pub pImmutableSamplers: *const VkSampler,
}
impl Default for VkDescriptorSetLayoutBinding {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorSetLayoutBindingFlagsCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub bindingCount: u32,
    pub pBindingFlags: *const VkDescriptorBindingFlags,
}
impl Default for VkDescriptorSetLayoutBindingFlagsCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorSetLayoutCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDescriptorSetLayoutCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkDescriptorSetLayoutCreateFlags,
    pub bindingCount: u32,
    pub pBindings: *const VkDescriptorSetLayoutBinding,
}
impl Default for VkDescriptorSetLayoutCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDescriptorType = i32;
pub type VkDevice = usize;
pub type VkDeviceAddress = u64;
pub type VkDeviceCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDeviceCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkDeviceCreateFlags,
    pub queueCreateInfoCount: u32,
    pub pQueueCreateInfos: *const VkDeviceQueueCreateInfo,
    pub enabledLayerCount: u32,
    pub ppEnabledLayerNames: *const *const c_char,
    pub enabledExtensionCount: u32,
    pub ppEnabledExtensionNames: *const *const c_char,
    pub pEnabledFeatures: *const VkPhysicalDeviceFeatures,
}
impl Default for VkDeviceCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDeviceMemory = u64;
pub type VkDeviceQueueCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkDeviceQueueCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkDeviceQueueCreateFlags,
    pub queueFamilyIndex: u32,
    pub queueCount: u32,
    pub pQueuePriorities: *const f32,
}
impl Default for VkDeviceQueueCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkDeviceSize = u64;
pub type VkDriverId = i32;
pub type VkDynamicState = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkExtensionProperties {
    pub extensionName: [c_char; VK_MAX_EXTENSION_NAME_SIZE as usize],
    pub specVersion: u32,
}
impl Default for VkExtensionProperties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkExtent2D {
    pub width: u32,
    pub height: u32,
}
impl Default for VkExtent2D {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkExtent3D {
    pub width: u32,
    pub height: u32,
    pub depth: u32,
}
impl Default for VkExtent3D {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkFence = u64;
pub type VkFilter = i32;
pub type VkFlags = u32;
pub type VkFlags64 = u64;
pub type VkFormat = i32;
pub type VkFormatFeatureFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkFormatProperties {
    pub linearTilingFeatures: VkFormatFeatureFlags,
    pub optimalTilingFeatures: VkFormatFeatureFlags,
    pub bufferFeatures: VkFormatFeatureFlags,
}
impl Default for VkFormatProperties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkFramebuffer = u64;
pub type VkFrontFace = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkGraphicsPipelineCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineCreateFlags,
    pub stageCount: u32,
    pub pStages: *const VkPipelineShaderStageCreateInfo,
    pub pVertexInputState: *const VkPipelineVertexInputStateCreateInfo,
    pub pInputAssemblyState: *const VkPipelineInputAssemblyStateCreateInfo,
    pub pTessellationState: *const VkPipelineTessellationStateCreateInfo,
    pub pViewportState: *const VkPipelineViewportStateCreateInfo,
    pub pRasterizationState: *const VkPipelineRasterizationStateCreateInfo,
    pub pMultisampleState: *const VkPipelineMultisampleStateCreateInfo,
    pub pDepthStencilState: *const VkPipelineDepthStencilStateCreateInfo,
    pub pColorBlendState: *const VkPipelineColorBlendStateCreateInfo,
    pub pDynamicState: *const VkPipelineDynamicStateCreateInfo,
    pub layout: VkPipelineLayout,
    pub renderPass: VkRenderPass,
    pub subpass: u32,
    pub basePipelineHandle: VkPipeline,
    pub basePipelineIndex: i32,
}
impl Default for VkGraphicsPipelineCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkImage = u64;
pub type VkImageAspectFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkImageBlit {
    pub srcSubresource: VkImageSubresourceLayers,
    pub srcOffsets: [VkOffset3D; 2],
    pub dstSubresource: VkImageSubresourceLayers,
    pub dstOffsets: [VkOffset3D; 2],
}
impl Default for VkImageBlit {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkImageCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkImageCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkImageCreateFlags,
    pub imageType: VkImageType,
    pub format: VkFormat,
    pub extent: VkExtent3D,
    pub mipLevels: u32,
    pub arrayLayers: u32,
    pub samples: VkSampleCountFlagBits,
    pub tiling: VkImageTiling,
    pub usage: VkImageUsageFlags,
    pub sharingMode: VkSharingMode,
    pub queueFamilyIndexCount: u32,
    pub pQueueFamilyIndices: *const u32,
    pub initialLayout: VkImageLayout,
}
impl Default for VkImageCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkImageLayout = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkImageMemoryBarrier2 {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub srcStageMask: VkPipelineStageFlags2,
    pub srcAccessMask: VkAccessFlags2,
    pub dstStageMask: VkPipelineStageFlags2,
    pub dstAccessMask: VkAccessFlags2,
    pub oldLayout: VkImageLayout,
    pub newLayout: VkImageLayout,
    pub srcQueueFamilyIndex: u32,
    pub dstQueueFamilyIndex: u32,
    pub image: VkImage,
    pub subresourceRange: VkImageSubresourceRange,
}
impl Default for VkImageMemoryBarrier2 {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkImageSubresourceLayers {
    pub aspectMask: VkImageAspectFlags,
    pub mipLevel: u32,
    pub baseArrayLayer: u32,
    pub layerCount: u32,
}
impl Default for VkImageSubresourceLayers {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkImageSubresourceRange {
    pub aspectMask: VkImageAspectFlags,
    pub baseMipLevel: u32,
    pub levelCount: u32,
    pub baseArrayLayer: u32,
    pub layerCount: u32,
}
impl Default for VkImageSubresourceRange {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkImageTiling = i32;
pub type VkImageType = i32;
pub type VkImageUsageFlags = VkFlags;
pub type VkImageView = u64;
pub type VkImageViewCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkImageViewCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkImageViewCreateFlags,
    pub image: VkImage,
    pub viewType: VkImageViewType,
    pub format: VkFormat,
    pub components: VkComponentMapping,
    pub subresourceRange: VkImageSubresourceRange,
}
impl Default for VkImageViewCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkImageViewType = i32;
pub type VkIndexType = i32;
pub type VkInstance = usize;
pub type VkInstanceCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkInstanceCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkInstanceCreateFlags,
    pub pApplicationInfo: *const VkApplicationInfo,
    pub enabledLayerCount: u32,
    pub ppEnabledLayerNames: *const *const c_char,
    pub enabledExtensionCount: u32,
    pub ppEnabledExtensionNames: *const *const c_char,
}
impl Default for VkInstanceCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkInternalAllocationType = i32;
pub type VkLogicOp = i32;
pub type VkMemoryAllocateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkMemoryAllocateFlagsInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkMemoryAllocateFlags,
    pub deviceMask: u32,
}
impl Default for VkMemoryAllocateFlagsInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkMemoryAllocateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub allocationSize: VkDeviceSize,
    pub memoryTypeIndex: u32,
}
impl Default for VkMemoryAllocateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkMemoryBarrier2 {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub srcStageMask: VkPipelineStageFlags2,
    pub srcAccessMask: VkAccessFlags2,
    pub dstStageMask: VkPipelineStageFlags2,
    pub dstAccessMask: VkAccessFlags2,
}
impl Default for VkMemoryBarrier2 {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkMemoryHeap {
    pub size: VkDeviceSize,
    pub flags: VkMemoryHeapFlags,
}
impl Default for VkMemoryHeap {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkMemoryHeapFlags = VkFlags;
pub type VkMemoryMapFlags = VkFlags;
pub type VkMemoryPropertyFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkMemoryRequirements {
    pub size: VkDeviceSize,
    pub alignment: VkDeviceSize,
    pub memoryTypeBits: u32,
}
impl Default for VkMemoryRequirements {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkMemoryType {
    pub propertyFlags: VkMemoryPropertyFlags,
    pub heapIndex: u32,
}
impl Default for VkMemoryType {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkObjectType = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkOffset2D {
    pub x: i32,
    pub y: i32,
}
impl Default for VkOffset2D {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkOffset3D {
    pub x: i32,
    pub y: i32,
    pub z: i32,
}
impl Default for VkOffset3D {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPhysicalDevice = usize;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceFeatures {
    pub robustBufferAccess: VkBool32,
    pub fullDrawIndexUint32: VkBool32,
    pub imageCubeArray: VkBool32,
    pub independentBlend: VkBool32,
    pub geometryShader: VkBool32,
    pub tessellationShader: VkBool32,
    pub sampleRateShading: VkBool32,
    pub dualSrcBlend: VkBool32,
    pub logicOp: VkBool32,
    pub multiDrawIndirect: VkBool32,
    pub drawIndirectFirstInstance: VkBool32,
    pub depthClamp: VkBool32,
    pub depthBiasClamp: VkBool32,
    pub fillModeNonSolid: VkBool32,
    pub depthBounds: VkBool32,
    pub wideLines: VkBool32,
    pub largePoints: VkBool32,
    pub alphaToOne: VkBool32,
    pub multiViewport: VkBool32,
    pub samplerAnisotropy: VkBool32,
    pub textureCompressionETC2: VkBool32,
    pub textureCompressionASTC_LDR: VkBool32,
    pub textureCompressionBC: VkBool32,
    pub occlusionQueryPrecise: VkBool32,
    pub pipelineStatisticsQuery: VkBool32,
    pub vertexPipelineStoresAndAtomics: VkBool32,
    pub fragmentStoresAndAtomics: VkBool32,
    pub shaderTessellationAndGeometryPointSize: VkBool32,
    pub shaderImageGatherExtended: VkBool32,
    pub shaderStorageImageExtendedFormats: VkBool32,
    pub shaderStorageImageMultisample: VkBool32,
    pub shaderStorageImageReadWithoutFormat: VkBool32,
    pub shaderStorageImageWriteWithoutFormat: VkBool32,
    pub shaderUniformBufferArrayDynamicIndexing: VkBool32,
    pub shaderSampledImageArrayDynamicIndexing: VkBool32,
    pub shaderStorageBufferArrayDynamicIndexing: VkBool32,
    pub shaderStorageImageArrayDynamicIndexing: VkBool32,
    pub shaderClipDistance: VkBool32,
    pub shaderCullDistance: VkBool32,
    pub shaderFloat64: VkBool32,
    pub shaderInt64: VkBool32,
    pub shaderInt16: VkBool32,
    pub shaderResourceResidency: VkBool32,
    pub shaderResourceMinLod: VkBool32,
    pub sparseBinding: VkBool32,
    pub sparseResidencyBuffer: VkBool32,
    pub sparseResidencyImage2D: VkBool32,
    pub sparseResidencyImage3D: VkBool32,
    pub sparseResidency2Samples: VkBool32,
    pub sparseResidency4Samples: VkBool32,
    pub sparseResidency8Samples: VkBool32,
    pub sparseResidency16Samples: VkBool32,
    pub sparseResidencyAliased: VkBool32,
    pub variableMultisampleRate: VkBool32,
    pub inheritedQueries: VkBool32,
}
impl Default for VkPhysicalDeviceFeatures {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceFeatures2 {
    pub sType: VkStructureType,
    pub pNext: *mut c_void,
    pub features: VkPhysicalDeviceFeatures,
}
impl Default for VkPhysicalDeviceFeatures2 {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceLimits {
    pub maxImageDimension1D: u32,
    pub maxImageDimension2D: u32,
    pub maxImageDimension3D: u32,
    pub maxImageDimensionCube: u32,
    pub maxImageArrayLayers: u32,
    pub maxTexelBufferElements: u32,
    pub maxUniformBufferRange: u32,
    pub maxStorageBufferRange: u32,
    pub maxPushConstantsSize: u32,
    pub maxMemoryAllocationCount: u32,
    pub maxSamplerAllocationCount: u32,
    pub bufferImageGranularity: VkDeviceSize,
    pub sparseAddressSpaceSize: VkDeviceSize,
    pub maxBoundDescriptorSets: u32,
    pub maxPerStageDescriptorSamplers: u32,
    pub maxPerStageDescriptorUniformBuffers: u32,
    pub maxPerStageDescriptorStorageBuffers: u32,
    pub maxPerStageDescriptorSampledImages: u32,
    pub maxPerStageDescriptorStorageImages: u32,
    pub maxPerStageDescriptorInputAttachments: u32,
    pub maxPerStageResources: u32,
    pub maxDescriptorSetSamplers: u32,
    pub maxDescriptorSetUniformBuffers: u32,
    pub maxDescriptorSetUniformBuffersDynamic: u32,
    pub maxDescriptorSetStorageBuffers: u32,
    pub maxDescriptorSetStorageBuffersDynamic: u32,
    pub maxDescriptorSetSampledImages: u32,
    pub maxDescriptorSetStorageImages: u32,
    pub maxDescriptorSetInputAttachments: u32,
    pub maxVertexInputAttributes: u32,
    pub maxVertexInputBindings: u32,
    pub maxVertexInputAttributeOffset: u32,
    pub maxVertexInputBindingStride: u32,
    pub maxVertexOutputComponents: u32,
    pub maxTessellationGenerationLevel: u32,
    pub maxTessellationPatchSize: u32,
    pub maxTessellationControlPerVertexInputComponents: u32,
    pub maxTessellationControlPerVertexOutputComponents: u32,
    pub maxTessellationControlPerPatchOutputComponents: u32,
    pub maxTessellationControlTotalOutputComponents: u32,
    pub maxTessellationEvaluationInputComponents: u32,
    pub maxTessellationEvaluationOutputComponents: u32,
    pub maxGeometryShaderInvocations: u32,
    pub maxGeometryInputComponents: u32,
    pub maxGeometryOutputComponents: u32,
    pub maxGeometryOutputVertices: u32,
    pub maxGeometryTotalOutputComponents: u32,
    pub maxFragmentInputComponents: u32,
    pub maxFragmentOutputAttachments: u32,
    pub maxFragmentDualSrcAttachments: u32,
    pub maxFragmentCombinedOutputResources: u32,
    pub maxComputeSharedMemorySize: u32,
    pub maxComputeWorkGroupCount: [u32; 3],
    pub maxComputeWorkGroupInvocations: u32,
    pub maxComputeWorkGroupSize: [u32; 3],
    pub subPixelPrecisionBits: u32,
    pub subTexelPrecisionBits: u32,
    pub mipmapPrecisionBits: u32,
    pub maxDrawIndexedIndexValue: u32,
    pub maxDrawIndirectCount: u32,
    pub maxSamplerLodBias: f32,
    pub maxSamplerAnisotropy: f32,
    pub maxViewports: u32,
    pub maxViewportDimensions: [u32; 2],
    pub viewportBoundsRange: [f32; 2],
    pub viewportSubPixelBits: u32,
    pub minMemoryMapAlignment: usize,
    pub minTexelBufferOffsetAlignment: VkDeviceSize,
    pub minUniformBufferOffsetAlignment: VkDeviceSize,
    pub minStorageBufferOffsetAlignment: VkDeviceSize,
    pub minTexelOffset: i32,
    pub maxTexelOffset: u32,
    pub minTexelGatherOffset: i32,
    pub maxTexelGatherOffset: u32,
    pub minInterpolationOffset: f32,
    pub maxInterpolationOffset: f32,
    pub subPixelInterpolationOffsetBits: u32,
    pub maxFramebufferWidth: u32,
    pub maxFramebufferHeight: u32,
    pub maxFramebufferLayers: u32,
    pub framebufferColorSampleCounts: VkSampleCountFlags,
    pub framebufferDepthSampleCounts: VkSampleCountFlags,
    pub framebufferStencilSampleCounts: VkSampleCountFlags,
    pub framebufferNoAttachmentsSampleCounts: VkSampleCountFlags,
    pub maxColorAttachments: u32,
    pub sampledImageColorSampleCounts: VkSampleCountFlags,
    pub sampledImageIntegerSampleCounts: VkSampleCountFlags,
    pub sampledImageDepthSampleCounts: VkSampleCountFlags,
    pub sampledImageStencilSampleCounts: VkSampleCountFlags,
    pub storageImageSampleCounts: VkSampleCountFlags,
    pub maxSampleMaskWords: u32,
    pub timestampComputeAndGraphics: VkBool32,
    pub timestampPeriod: f32,
    pub maxClipDistances: u32,
    pub maxCullDistances: u32,
    pub maxCombinedClipAndCullDistances: u32,
    pub discreteQueuePriorities: u32,
    pub pointSizeRange: [f32; 2],
    pub lineWidthRange: [f32; 2],
    pub pointSizeGranularity: f32,
    pub lineWidthGranularity: f32,
    pub strictLines: VkBool32,
    pub standardSampleLocations: VkBool32,
    pub optimalBufferCopyOffsetAlignment: VkDeviceSize,
    pub optimalBufferCopyRowPitchAlignment: VkDeviceSize,
    pub nonCoherentAtomSize: VkDeviceSize,
}
impl Default for VkPhysicalDeviceLimits {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceMemoryProperties {
    pub memoryTypeCount: u32,
    pub memoryTypes: [VkMemoryType; VK_MAX_MEMORY_TYPES as usize],
    pub memoryHeapCount: u32,
    pub memoryHeaps: [VkMemoryHeap; VK_MAX_MEMORY_HEAPS as usize],
}
impl Default for VkPhysicalDeviceMemoryProperties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceProperties {
    pub apiVersion: u32,
    pub driverVersion: u32,
    pub vendorID: u32,
    pub deviceID: u32,
    pub deviceType: VkPhysicalDeviceType,
    pub deviceName: [c_char; VK_MAX_PHYSICAL_DEVICE_NAME_SIZE as usize],
    pub pipelineCacheUUID: [u8; VK_UUID_SIZE as usize],
    pub limits: VkPhysicalDeviceLimits,
    pub sparseProperties: VkPhysicalDeviceSparseProperties,
}
impl Default for VkPhysicalDeviceProperties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceProperties2 {
    pub sType: VkStructureType,
    pub pNext: *mut c_void,
    pub properties: VkPhysicalDeviceProperties,
}
impl Default for VkPhysicalDeviceProperties2 {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceSparseProperties {
    pub residencyStandard2DBlockShape: VkBool32,
    pub residencyStandard2DMultisampleBlockShape: VkBool32,
    pub residencyStandard3DBlockShape: VkBool32,
    pub residencyAlignedMipSize: VkBool32,
    pub residencyNonResidentStrict: VkBool32,
}
impl Default for VkPhysicalDeviceSparseProperties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPhysicalDeviceType = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceVulkan12Features {
    pub sType: VkStructureType,
    pub pNext: *mut c_void,
    pub samplerMirrorClampToEdge: VkBool32,
    pub drawIndirectCount: VkBool32,
    pub storageBuffer8BitAccess: VkBool32,
    pub uniformAndStorageBuffer8BitAccess: VkBool32,
    pub storagePushConstant8: VkBool32,
    pub shaderBufferInt64Atomics: VkBool32,
    pub shaderSharedInt64Atomics: VkBool32,
    pub shaderFloat16: VkBool32,
    pub shaderInt8: VkBool32,
    pub descriptorIndexing: VkBool32,
    pub shaderInputAttachmentArrayDynamicIndexing: VkBool32,
    pub shaderUniformTexelBufferArrayDynamicIndexing: VkBool32,
    pub shaderStorageTexelBufferArrayDynamicIndexing: VkBool32,
    pub shaderUniformBufferArrayNonUniformIndexing: VkBool32,
    pub shaderSampledImageArrayNonUniformIndexing: VkBool32,
    pub shaderStorageBufferArrayNonUniformIndexing: VkBool32,
    pub shaderStorageImageArrayNonUniformIndexing: VkBool32,
    pub shaderInputAttachmentArrayNonUniformIndexing: VkBool32,
    pub shaderUniformTexelBufferArrayNonUniformIndexing: VkBool32,
    pub shaderStorageTexelBufferArrayNonUniformIndexing: VkBool32,
    pub descriptorBindingUniformBufferUpdateAfterBind: VkBool32,
    pub descriptorBindingSampledImageUpdateAfterBind: VkBool32,
    pub descriptorBindingStorageImageUpdateAfterBind: VkBool32,
    pub descriptorBindingStorageBufferUpdateAfterBind: VkBool32,
    pub descriptorBindingUniformTexelBufferUpdateAfterBind: VkBool32,
    pub descriptorBindingStorageTexelBufferUpdateAfterBind: VkBool32,
    pub descriptorBindingUpdateUnusedWhilePending: VkBool32,
    pub descriptorBindingPartiallyBound: VkBool32,
    pub descriptorBindingVariableDescriptorCount: VkBool32,
    pub runtimeDescriptorArray: VkBool32,
    pub samplerFilterMinmax: VkBool32,
    pub scalarBlockLayout: VkBool32,
    pub imagelessFramebuffer: VkBool32,
    pub uniformBufferStandardLayout: VkBool32,
    pub shaderSubgroupExtendedTypes: VkBool32,
    pub separateDepthStencilLayouts: VkBool32,
    pub hostQueryReset: VkBool32,
    pub timelineSemaphore: VkBool32,
    pub bufferDeviceAddress: VkBool32,
    pub bufferDeviceAddressCaptureReplay: VkBool32,
    pub bufferDeviceAddressMultiDevice: VkBool32,
    pub vulkanMemoryModel: VkBool32,
    pub vulkanMemoryModelDeviceScope: VkBool32,
    pub vulkanMemoryModelAvailabilityVisibilityChains: VkBool32,
    pub shaderOutputViewportIndex: VkBool32,
    pub shaderOutputLayer: VkBool32,
    pub subgroupBroadcastDynamicId: VkBool32,
}
impl Default for VkPhysicalDeviceVulkan12Features {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceVulkan12Properties {
    pub sType: VkStructureType,
    pub pNext: *mut c_void,
    pub driverID: VkDriverId,
    pub driverName: [c_char; VK_MAX_DRIVER_NAME_SIZE as usize],
    pub driverInfo: [c_char; VK_MAX_DRIVER_INFO_SIZE as usize],
    pub conformanceVersion: VkConformanceVersion,
    pub denormBehaviorIndependence: VkShaderFloatControlsIndependence,
    pub roundingModeIndependence: VkShaderFloatControlsIndependence,
    pub shaderSignedZeroInfNanPreserveFloat16: VkBool32,
    pub shaderSignedZeroInfNanPreserveFloat32: VkBool32,
    pub shaderSignedZeroInfNanPreserveFloat64: VkBool32,
    pub shaderDenormPreserveFloat16: VkBool32,
    pub shaderDenormPreserveFloat32: VkBool32,
    pub shaderDenormPreserveFloat64: VkBool32,
    pub shaderDenormFlushToZeroFloat16: VkBool32,
    pub shaderDenormFlushToZeroFloat32: VkBool32,
    pub shaderDenormFlushToZeroFloat64: VkBool32,
    pub shaderRoundingModeRTEFloat16: VkBool32,
    pub shaderRoundingModeRTEFloat32: VkBool32,
    pub shaderRoundingModeRTEFloat64: VkBool32,
    pub shaderRoundingModeRTZFloat16: VkBool32,
    pub shaderRoundingModeRTZFloat32: VkBool32,
    pub shaderRoundingModeRTZFloat64: VkBool32,
    pub maxUpdateAfterBindDescriptorsInAllPools: u32,
    pub shaderUniformBufferArrayNonUniformIndexingNative: VkBool32,
    pub shaderSampledImageArrayNonUniformIndexingNative: VkBool32,
    pub shaderStorageBufferArrayNonUniformIndexingNative: VkBool32,
    pub shaderStorageImageArrayNonUniformIndexingNative: VkBool32,
    pub shaderInputAttachmentArrayNonUniformIndexingNative: VkBool32,
    pub robustBufferAccessUpdateAfterBind: VkBool32,
    pub quadDivergentImplicitLod: VkBool32,
    pub maxPerStageDescriptorUpdateAfterBindSamplers: u32,
    pub maxPerStageDescriptorUpdateAfterBindUniformBuffers: u32,
    pub maxPerStageDescriptorUpdateAfterBindStorageBuffers: u32,
    pub maxPerStageDescriptorUpdateAfterBindSampledImages: u32,
    pub maxPerStageDescriptorUpdateAfterBindStorageImages: u32,
    pub maxPerStageDescriptorUpdateAfterBindInputAttachments: u32,
    pub maxPerStageUpdateAfterBindResources: u32,
    pub maxDescriptorSetUpdateAfterBindSamplers: u32,
    pub maxDescriptorSetUpdateAfterBindUniformBuffers: u32,
    pub maxDescriptorSetUpdateAfterBindUniformBuffersDynamic: u32,
    pub maxDescriptorSetUpdateAfterBindStorageBuffers: u32,
    pub maxDescriptorSetUpdateAfterBindStorageBuffersDynamic: u32,
    pub maxDescriptorSetUpdateAfterBindSampledImages: u32,
    pub maxDescriptorSetUpdateAfterBindStorageImages: u32,
    pub maxDescriptorSetUpdateAfterBindInputAttachments: u32,
    pub supportedDepthResolveModes: VkResolveModeFlags,
    pub supportedStencilResolveModes: VkResolveModeFlags,
    pub independentResolveNone: VkBool32,
    pub independentResolve: VkBool32,
    pub filterMinmaxSingleComponentFormats: VkBool32,
    pub filterMinmaxImageComponentMapping: VkBool32,
    pub maxTimelineSemaphoreValueDifference: u64,
    pub framebufferIntegerColorSampleCounts: VkSampleCountFlags,
}
impl Default for VkPhysicalDeviceVulkan12Properties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPhysicalDeviceVulkan13Features {
    pub sType: VkStructureType,
    pub pNext: *mut c_void,
    pub robustImageAccess: VkBool32,
    pub inlineUniformBlock: VkBool32,
    pub descriptorBindingInlineUniformBlockUpdateAfterBind: VkBool32,
    pub pipelineCreationCacheControl: VkBool32,
    pub privateData: VkBool32,
    pub shaderDemoteToHelperInvocation: VkBool32,
    pub shaderTerminateInvocation: VkBool32,
    pub subgroupSizeControl: VkBool32,
    pub computeFullSubgroups: VkBool32,
    pub synchronization2: VkBool32,
    pub textureCompressionASTC_HDR: VkBool32,
    pub shaderZeroInitializeWorkgroupMemory: VkBool32,
    pub dynamicRendering: VkBool32,
    pub shaderIntegerDotProduct: VkBool32,
    pub maintenance4: VkBool32,
}
impl Default for VkPhysicalDeviceVulkan13Features {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipeline = u64;
pub type VkPipelineBindPoint = i32;
pub type VkPipelineCache = u64;
pub type VkPipelineCacheCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineCacheCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineCacheCreateFlags,
    pub initialDataSize: usize,
    pub pInitialData: *const c_void,
}
impl Default for VkPipelineCacheCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineColorBlendAttachmentState {
    pub blendEnable: VkBool32,
    pub srcColorBlendFactor: VkBlendFactor,
    pub dstColorBlendFactor: VkBlendFactor,
    pub colorBlendOp: VkBlendOp,
    pub srcAlphaBlendFactor: VkBlendFactor,
    pub dstAlphaBlendFactor: VkBlendFactor,
    pub alphaBlendOp: VkBlendOp,
    pub colorWriteMask: VkColorComponentFlags,
}
impl Default for VkPipelineColorBlendAttachmentState {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineColorBlendStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineColorBlendStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineColorBlendStateCreateFlags,
    pub logicOpEnable: VkBool32,
    pub logicOp: VkLogicOp,
    pub attachmentCount: u32,
    pub pAttachments: *const VkPipelineColorBlendAttachmentState,
    pub blendConstants: [f32; 4],
}
impl Default for VkPipelineColorBlendStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineCreateFlags = VkFlags;
pub type VkPipelineDepthStencilStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineDepthStencilStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineDepthStencilStateCreateFlags,
    pub depthTestEnable: VkBool32,
    pub depthWriteEnable: VkBool32,
    pub depthCompareOp: VkCompareOp,
    pub depthBoundsTestEnable: VkBool32,
    pub stencilTestEnable: VkBool32,
    pub front: VkStencilOpState,
    pub back: VkStencilOpState,
    pub minDepthBounds: f32,
    pub maxDepthBounds: f32,
}
impl Default for VkPipelineDepthStencilStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineDynamicStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineDynamicStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineDynamicStateCreateFlags,
    pub dynamicStateCount: u32,
    pub pDynamicStates: *const VkDynamicState,
}
impl Default for VkPipelineDynamicStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineInputAssemblyStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineInputAssemblyStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineInputAssemblyStateCreateFlags,
    pub topology: VkPrimitiveTopology,
    pub primitiveRestartEnable: VkBool32,
}
impl Default for VkPipelineInputAssemblyStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineLayout = u64;
pub type VkPipelineLayoutCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineLayoutCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineLayoutCreateFlags,
    pub setLayoutCount: u32,
    pub pSetLayouts: *const VkDescriptorSetLayout,
    pub pushConstantRangeCount: u32,
    pub pPushConstantRanges: *const VkPushConstantRange,
}
impl Default for VkPipelineLayoutCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineMultisampleStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineMultisampleStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineMultisampleStateCreateFlags,
    pub rasterizationSamples: VkSampleCountFlagBits,
    pub sampleShadingEnable: VkBool32,
    pub minSampleShading: f32,
    pub pSampleMask: *const VkSampleMask,
    pub alphaToCoverageEnable: VkBool32,
    pub alphaToOneEnable: VkBool32,
}
impl Default for VkPipelineMultisampleStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineRasterizationStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineRasterizationStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineRasterizationStateCreateFlags,
    pub depthClampEnable: VkBool32,
    pub rasterizerDiscardEnable: VkBool32,
    pub polygonMode: VkPolygonMode,
    pub cullMode: VkCullModeFlags,
    pub frontFace: VkFrontFace,
    pub depthBiasEnable: VkBool32,
    pub depthBiasConstantFactor: f32,
    pub depthBiasClamp: f32,
    pub depthBiasSlopeFactor: f32,
    pub lineWidth: f32,
}
impl Default for VkPipelineRasterizationStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineRenderingCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub viewMask: u32,
    pub colorAttachmentCount: u32,
    pub pColorAttachmentFormats: *const VkFormat,
    pub depthAttachmentFormat: VkFormat,
    pub stencilAttachmentFormat: VkFormat,
}
impl Default for VkPipelineRenderingCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineShaderStageCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineShaderStageCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineShaderStageCreateFlags,
    pub stage: VkShaderStageFlagBits,
    pub module: VkShaderModule,
    pub pName: *const c_char,
    pub pSpecializationInfo: *const VkSpecializationInfo,
}
impl Default for VkPipelineShaderStageCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineStageFlags2 = VkFlags64;
pub type VkPipelineTessellationStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineTessellationStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineTessellationStateCreateFlags,
    pub patchControlPoints: u32,
}
impl Default for VkPipelineTessellationStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineVertexInputStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineVertexInputStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineVertexInputStateCreateFlags,
    pub vertexBindingDescriptionCount: u32,
    pub pVertexBindingDescriptions: *const VkVertexInputBindingDescription,
    pub vertexAttributeDescriptionCount: u32,
    pub pVertexAttributeDescriptions: *const VkVertexInputAttributeDescription,
}
impl Default for VkPipelineVertexInputStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPipelineViewportStateCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPipelineViewportStateCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkPipelineViewportStateCreateFlags,
    pub viewportCount: u32,
    pub pViewports: *const VkViewport,
    pub scissorCount: u32,
    pub pScissors: *const VkRect2D,
}
impl Default for VkPipelineViewportStateCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPolygonMode = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPresentInfoKHR {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub waitSemaphoreCount: u32,
    pub pWaitSemaphores: *const VkSemaphore,
    pub swapchainCount: u32,
    pub pSwapchains: *const VkSwapchainKHR,
    pub pImageIndices: *const u32,
    pub pResults: *mut VkResult,
}
impl Default for VkPresentInfoKHR {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkPresentModeKHR = i32;
pub type VkPrimitiveTopology = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkPushConstantRange {
    pub stageFlags: VkShaderStageFlags,
    pub offset: u32,
    pub size: u32,
}
impl Default for VkPushConstantRange {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkQueryControlFlags = VkFlags;
pub type VkQueryPipelineStatisticFlags = VkFlags;
pub type VkQueryPool = u64;
pub type VkQueryPoolCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkQueryPoolCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkQueryPoolCreateFlags,
    pub queryType: VkQueryType,
    pub queryCount: u32,
    pub pipelineStatistics: VkQueryPipelineStatisticFlags,
}
impl Default for VkQueryPoolCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkQueryResultFlags = VkFlags;
pub type VkQueryType = i32;
pub type VkQueue = usize;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkQueueFamilyProperties {
    pub queueFlags: VkQueueFlags,
    pub queueCount: u32,
    pub timestampValidBits: u32,
    pub minImageTransferGranularity: VkExtent3D,
}
impl Default for VkQueueFamilyProperties {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkQueueFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkRect2D {
    pub offset: VkOffset2D,
    pub extent: VkExtent2D,
}
impl Default for VkRect2D {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkRenderPass = u64;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkRenderingAttachmentInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub imageView: VkImageView,
    pub imageLayout: VkImageLayout,
    pub resolveMode: VkResolveModeFlagBits,
    pub resolveImageView: VkImageView,
    pub resolveImageLayout: VkImageLayout,
    pub loadOp: VkAttachmentLoadOp,
    pub storeOp: VkAttachmentStoreOp,
    pub clearValue: VkClearValue,
}
impl Default for VkRenderingAttachmentInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkRenderingFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkRenderingInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkRenderingFlags,
    pub renderArea: VkRect2D,
    pub layerCount: u32,
    pub viewMask: u32,
    pub colorAttachmentCount: u32,
    pub pColorAttachments: *const VkRenderingAttachmentInfo,
    pub pDepthAttachment: *const VkRenderingAttachmentInfo,
    pub pStencilAttachment: *const VkRenderingAttachmentInfo,
}
impl Default for VkRenderingInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkResolveModeFlagBits = i32;
pub type VkResolveModeFlags = VkFlags;
pub type VkResult = i32;
pub type VkSampleCountFlagBits = i32;
pub type VkSampleCountFlags = VkFlags;
pub type VkSampleMask = u32;
pub type VkSampler = u64;
pub type VkSamplerAddressMode = i32;
pub type VkSamplerCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSamplerCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkSamplerCreateFlags,
    pub magFilter: VkFilter,
    pub minFilter: VkFilter,
    pub mipmapMode: VkSamplerMipmapMode,
    pub addressModeU: VkSamplerAddressMode,
    pub addressModeV: VkSamplerAddressMode,
    pub addressModeW: VkSamplerAddressMode,
    pub mipLodBias: f32,
    pub anisotropyEnable: VkBool32,
    pub maxAnisotropy: f32,
    pub compareEnable: VkBool32,
    pub compareOp: VkCompareOp,
    pub minLod: f32,
    pub maxLod: f32,
    pub borderColor: VkBorderColor,
    pub unnormalizedCoordinates: VkBool32,
}
impl Default for VkSamplerCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkSamplerMipmapMode = i32;
pub type VkSemaphore = u64;
pub type VkSemaphoreCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSemaphoreCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkSemaphoreCreateFlags,
}
impl Default for VkSemaphoreCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSemaphoreSubmitInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub semaphore: VkSemaphore,
    pub value: u64,
    pub stageMask: VkPipelineStageFlags2,
    pub deviceIndex: u32,
}
impl Default for VkSemaphoreSubmitInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkSemaphoreType = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSemaphoreTypeCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub semaphoreType: VkSemaphoreType,
    pub initialValue: u64,
}
impl Default for VkSemaphoreTypeCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkSemaphoreWaitFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSemaphoreWaitInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkSemaphoreWaitFlags,
    pub semaphoreCount: u32,
    pub pSemaphores: *const VkSemaphore,
    pub pValues: *const u64,
}
impl Default for VkSemaphoreWaitInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkShaderFloatControlsIndependence = i32;
pub type VkShaderModule = u64;
pub type VkShaderModuleCreateFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkShaderModuleCreateInfo {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkShaderModuleCreateFlags,
    pub codeSize: usize,
    pub pCode: *const u32,
}
impl Default for VkShaderModuleCreateInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkShaderStageFlagBits = i32;
pub type VkShaderStageFlags = VkFlags;
pub type VkSharingMode = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSpecializationInfo {
    pub mapEntryCount: u32,
    pub pMapEntries: *const VkSpecializationMapEntry,
    pub dataSize: usize,
    pub pData: *const c_void,
}
impl Default for VkSpecializationInfo {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSpecializationMapEntry {
    pub constantID: u32,
    pub offset: u32,
    pub size: usize,
}
impl Default for VkSpecializationMapEntry {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkStencilFaceFlags = VkFlags;
pub type VkStencilOp = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkStencilOpState {
    pub failOp: VkStencilOp,
    pub passOp: VkStencilOp,
    pub depthFailOp: VkStencilOp,
    pub compareOp: VkCompareOp,
    pub compareMask: u32,
    pub writeMask: u32,
    pub reference: u32,
}
impl Default for VkStencilOpState {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkStructureType = i32;
pub type VkSubmitFlags = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSubmitInfo2 {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkSubmitFlags,
    pub waitSemaphoreInfoCount: u32,
    pub pWaitSemaphoreInfos: *const VkSemaphoreSubmitInfo,
    pub commandBufferInfoCount: u32,
    pub pCommandBufferInfos: *const VkCommandBufferSubmitInfo,
    pub signalSemaphoreInfoCount: u32,
    pub pSignalSemaphoreInfos: *const VkSemaphoreSubmitInfo,
}
impl Default for VkSubmitInfo2 {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSurfaceCapabilitiesKHR {
    pub minImageCount: u32,
    pub maxImageCount: u32,
    pub currentExtent: VkExtent2D,
    pub minImageExtent: VkExtent2D,
    pub maxImageExtent: VkExtent2D,
    pub maxImageArrayLayers: u32,
    pub supportedTransforms: VkSurfaceTransformFlagsKHR,
    pub currentTransform: VkSurfaceTransformFlagBitsKHR,
    pub supportedCompositeAlpha: VkCompositeAlphaFlagsKHR,
    pub supportedUsageFlags: VkImageUsageFlags,
}
impl Default for VkSurfaceCapabilitiesKHR {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSurfaceFormatKHR {
    pub format: VkFormat,
    pub colorSpace: VkColorSpaceKHR,
}
impl Default for VkSurfaceFormatKHR {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkSurfaceKHR = u64;
pub type VkSurfaceTransformFlagBitsKHR = i32;
pub type VkSurfaceTransformFlagsKHR = VkFlags;
pub type VkSwapchainCreateFlagsKHR = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkSwapchainCreateInfoKHR {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkSwapchainCreateFlagsKHR,
    pub surface: VkSurfaceKHR,
    pub minImageCount: u32,
    pub imageFormat: VkFormat,
    pub imageColorSpace: VkColorSpaceKHR,
    pub imageExtent: VkExtent2D,
    pub imageArrayLayers: u32,
    pub imageUsage: VkImageUsageFlags,
    pub imageSharingMode: VkSharingMode,
    pub queueFamilyIndexCount: u32,
    pub pQueueFamilyIndices: *const u32,
    pub preTransform: VkSurfaceTransformFlagBitsKHR,
    pub compositeAlpha: VkCompositeAlphaFlagBitsKHR,
    pub presentMode: VkPresentModeKHR,
    pub clipped: VkBool32,
    pub oldSwapchain: VkSwapchainKHR,
}
impl Default for VkSwapchainCreateInfoKHR {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkSwapchainKHR = u64;
pub type VkSystemAllocationScope = i32;
pub type VkValidationFeatureDisableEXT = i32;
pub type VkValidationFeatureEnableEXT = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkValidationFeaturesEXT {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub enabledValidationFeatureCount: u32,
    pub pEnabledValidationFeatures: *const VkValidationFeatureEnableEXT,
    pub disabledValidationFeatureCount: u32,
    pub pDisabledValidationFeatures: *const VkValidationFeatureDisableEXT,
}
impl Default for VkValidationFeaturesEXT {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkVertexInputAttributeDescription {
    pub location: u32,
    pub binding: u32,
    pub format: VkFormat,
    pub offset: u32,
}
impl Default for VkVertexInputAttributeDescription {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkVertexInputBindingDescription {
    pub binding: u32,
    pub stride: u32,
    pub inputRate: VkVertexInputRate,
}
impl Default for VkVertexInputBindingDescription {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkVertexInputRate = i32;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkViewport {
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
    pub minDepth: f32,
    pub maxDepth: f32,
}
impl Default for VkViewport {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
pub type VkWin32SurfaceCreateFlagsKHR = VkFlags;
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkWin32SurfaceCreateInfoKHR {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub flags: VkWin32SurfaceCreateFlagsKHR,
    pub hinstance: *mut c_void,
    pub hwnd: *mut c_void,
}
impl Default for VkWin32SurfaceCreateInfoKHR {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
#[repr(C)]
#[derive(Clone, Copy)]
pub struct VkWriteDescriptorSet {
    pub sType: VkStructureType,
    pub pNext: *const c_void,
    pub dstSet: VkDescriptorSet,
    pub dstBinding: u32,
    pub dstArrayElement: u32,
    pub descriptorCount: u32,
    pub descriptorType: VkDescriptorType,
    pub pImageInfo: *const VkDescriptorImageInfo,
    pub pBufferInfo: *const VkDescriptorBufferInfo,
    pub pTexelBufferView: *const VkBufferView,
}
impl Default for VkWriteDescriptorSet {
    fn default() -> Self {
        unsafe { core::mem::zeroed() }
    }
}
/// Every Vulkan command the engine uses.
#[derive(Default)]
pub struct Fns {
    pub vkAcquireNextImageKHR: PFN_vkAcquireNextImageKHR,
    pub vkAllocateCommandBuffers: PFN_vkAllocateCommandBuffers,
    pub vkAllocateDescriptorSets: PFN_vkAllocateDescriptorSets,
    pub vkAllocateMemory: PFN_vkAllocateMemory,
    pub vkBeginCommandBuffer: PFN_vkBeginCommandBuffer,
    pub vkBindBufferMemory: PFN_vkBindBufferMemory,
    pub vkBindImageMemory: PFN_vkBindImageMemory,
    pub vkCmdBeginQuery: PFN_vkCmdBeginQuery,
    pub vkCmdBeginRendering: PFN_vkCmdBeginRendering,
    pub vkCmdBindDescriptorSets: PFN_vkCmdBindDescriptorSets,
    pub vkCmdBindIndexBuffer: PFN_vkCmdBindIndexBuffer,
    pub vkCmdBindPipeline: PFN_vkCmdBindPipeline,
    pub vkCmdBindVertexBuffers: PFN_vkCmdBindVertexBuffers,
    pub vkCmdBlitImage: PFN_vkCmdBlitImage,
    pub vkCmdClearAttachments: PFN_vkCmdClearAttachments,
    pub vkCmdCopyBuffer: PFN_vkCmdCopyBuffer,
    pub vkCmdCopyBufferToImage: PFN_vkCmdCopyBufferToImage,
    pub vkCmdCopyImageToBuffer: PFN_vkCmdCopyImageToBuffer,
    pub vkCmdDraw: PFN_vkCmdDraw,
    pub vkCmdDrawIndexed: PFN_vkCmdDrawIndexed,
    pub vkCmdDrawIndexedIndirect: PFN_vkCmdDrawIndexedIndirect,
    pub vkCmdEndQuery: PFN_vkCmdEndQuery,
    pub vkCmdEndRendering: PFN_vkCmdEndRendering,
    pub vkCmdPipelineBarrier2: PFN_vkCmdPipelineBarrier2,
    pub vkCmdPushConstants: PFN_vkCmdPushConstants,
    pub vkCmdSetCullMode: PFN_vkCmdSetCullMode,
    pub vkCmdSetDepthBias: PFN_vkCmdSetDepthBias,
    pub vkCmdSetDepthBiasEnable: PFN_vkCmdSetDepthBiasEnable,
    pub vkCmdSetDepthBoundsTestEnable: PFN_vkCmdSetDepthBoundsTestEnable,
    pub vkCmdSetDepthCompareOp: PFN_vkCmdSetDepthCompareOp,
    pub vkCmdSetDepthTestEnable: PFN_vkCmdSetDepthTestEnable,
    pub vkCmdSetDepthWriteEnable: PFN_vkCmdSetDepthWriteEnable,
    pub vkCmdSetFrontFace: PFN_vkCmdSetFrontFace,
    pub vkCmdSetLineWidth: PFN_vkCmdSetLineWidth,
    pub vkCmdSetPrimitiveRestartEnable: PFN_vkCmdSetPrimitiveRestartEnable,
    pub vkCmdSetPrimitiveTopology: PFN_vkCmdSetPrimitiveTopology,
    pub vkCmdSetRasterizerDiscardEnable: PFN_vkCmdSetRasterizerDiscardEnable,
    pub vkCmdSetScissor: PFN_vkCmdSetScissor,
    pub vkCmdSetStencilCompareMask: PFN_vkCmdSetStencilCompareMask,
    pub vkCmdSetStencilOp: PFN_vkCmdSetStencilOp,
    pub vkCmdSetStencilReference: PFN_vkCmdSetStencilReference,
    pub vkCmdSetStencilTestEnable: PFN_vkCmdSetStencilTestEnable,
    pub vkCmdSetStencilWriteMask: PFN_vkCmdSetStencilWriteMask,
    pub vkCmdSetViewport: PFN_vkCmdSetViewport,
    pub vkCmdWriteTimestamp2: PFN_vkCmdWriteTimestamp2,
    pub vkCreateBuffer: PFN_vkCreateBuffer,
    pub vkCreateCommandPool: PFN_vkCreateCommandPool,
    pub vkCreateDebugUtilsMessengerEXT: PFN_vkCreateDebugUtilsMessengerEXT,
    pub vkCreateDescriptorPool: PFN_vkCreateDescriptorPool,
    pub vkCreateDescriptorSetLayout: PFN_vkCreateDescriptorSetLayout,
    pub vkCreateDevice: PFN_vkCreateDevice,
    pub vkCreateGraphicsPipelines: PFN_vkCreateGraphicsPipelines,
    pub vkCreateImage: PFN_vkCreateImage,
    pub vkCreateImageView: PFN_vkCreateImageView,
    pub vkCreateInstance: PFN_vkCreateInstance,
    pub vkCreatePipelineCache: PFN_vkCreatePipelineCache,
    pub vkCreatePipelineLayout: PFN_vkCreatePipelineLayout,
    pub vkCreateQueryPool: PFN_vkCreateQueryPool,
    pub vkCreateSampler: PFN_vkCreateSampler,
    pub vkCreateSemaphore: PFN_vkCreateSemaphore,
    pub vkCreateShaderModule: PFN_vkCreateShaderModule,
    pub vkCreateSwapchainKHR: PFN_vkCreateSwapchainKHR,
    pub vkCreateWin32SurfaceKHR: PFN_vkCreateWin32SurfaceKHR,
    pub vkDestroyBuffer: PFN_vkDestroyBuffer,
    pub vkDestroyImage: PFN_vkDestroyImage,
    pub vkDestroyImageView: PFN_vkDestroyImageView,
    pub vkDestroyInstance: PFN_vkDestroyInstance,
    pub vkDestroyPipeline: PFN_vkDestroyPipeline,
    pub vkDestroySemaphore: PFN_vkDestroySemaphore,
    pub vkDestroyShaderModule: PFN_vkDestroyShaderModule,
    pub vkDestroySurfaceKHR: PFN_vkDestroySurfaceKHR,
    pub vkDestroySwapchainKHR: PFN_vkDestroySwapchainKHR,
    pub vkDeviceWaitIdle: PFN_vkDeviceWaitIdle,
    pub vkEndCommandBuffer: PFN_vkEndCommandBuffer,
    pub vkEnumerateDeviceExtensionProperties: PFN_vkEnumerateDeviceExtensionProperties,
    pub vkEnumeratePhysicalDevices: PFN_vkEnumeratePhysicalDevices,
    pub vkFreeMemory: PFN_vkFreeMemory,
    pub vkGetBufferDeviceAddress: PFN_vkGetBufferDeviceAddress,
    pub vkGetBufferMemoryRequirements: PFN_vkGetBufferMemoryRequirements,
    pub vkGetDeviceProcAddr: PFN_vkGetDeviceProcAddr,
    pub vkGetDeviceQueue: PFN_vkGetDeviceQueue,
    pub vkGetImageMemoryRequirements: PFN_vkGetImageMemoryRequirements,
    pub vkGetInstanceProcAddr: PFN_vkGetInstanceProcAddr,
    pub vkGetPhysicalDeviceFeatures2: PFN_vkGetPhysicalDeviceFeatures2,
    pub vkGetPhysicalDeviceFormatProperties: PFN_vkGetPhysicalDeviceFormatProperties,
    pub vkGetPhysicalDeviceMemoryProperties: PFN_vkGetPhysicalDeviceMemoryProperties,
    pub vkGetPhysicalDeviceProperties: PFN_vkGetPhysicalDeviceProperties,
    pub vkGetPhysicalDeviceProperties2: PFN_vkGetPhysicalDeviceProperties2,
    pub vkGetPhysicalDeviceQueueFamilyProperties: PFN_vkGetPhysicalDeviceQueueFamilyProperties,
    pub vkGetPhysicalDeviceSurfaceCapabilitiesKHR: PFN_vkGetPhysicalDeviceSurfaceCapabilitiesKHR,
    pub vkGetPhysicalDeviceSurfaceFormatsKHR: PFN_vkGetPhysicalDeviceSurfaceFormatsKHR,
    pub vkGetPhysicalDeviceSurfacePresentModesKHR: PFN_vkGetPhysicalDeviceSurfacePresentModesKHR,
    pub vkGetPhysicalDeviceSurfaceSupportKHR: PFN_vkGetPhysicalDeviceSurfaceSupportKHR,
    pub vkGetPhysicalDeviceWin32PresentationSupportKHR: PFN_vkGetPhysicalDeviceWin32PresentationSupportKHR,
    pub vkGetPipelineCacheData: PFN_vkGetPipelineCacheData,
    pub vkGetQueryPoolResults: PFN_vkGetQueryPoolResults,
    pub vkGetSemaphoreCounterValue: PFN_vkGetSemaphoreCounterValue,
    pub vkGetSwapchainImagesKHR: PFN_vkGetSwapchainImagesKHR,
    pub vkMapMemory: PFN_vkMapMemory,
    pub vkQueuePresentKHR: PFN_vkQueuePresentKHR,
    pub vkQueueSubmit2: PFN_vkQueueSubmit2,
    pub vkQueueWaitIdle: PFN_vkQueueWaitIdle,
    pub vkResetCommandPool: PFN_vkResetCommandPool,
    pub vkResetDescriptorPool: PFN_vkResetDescriptorPool,
    pub vkResetQueryPool: PFN_vkResetQueryPool,
    pub vkUpdateDescriptorSets: PFN_vkUpdateDescriptorSets,
    pub vkWaitSemaphores: PFN_vkWaitSemaphores,
}
impl Fns {
    /// `get` returns the address of a command or null.
    pub unsafe fn load(&mut self, get: &dyn Fn(&CStr) -> *const c_void) {
        unsafe {
            let p = get(c"vkAcquireNextImageKHR");
            if !p.is_null() { self.vkAcquireNextImageKHR = core::mem::transmute(p); }
            let p = get(c"vkAllocateCommandBuffers");
            if !p.is_null() { self.vkAllocateCommandBuffers = core::mem::transmute(p); }
            let p = get(c"vkAllocateDescriptorSets");
            if !p.is_null() { self.vkAllocateDescriptorSets = core::mem::transmute(p); }
            let p = get(c"vkAllocateMemory");
            if !p.is_null() { self.vkAllocateMemory = core::mem::transmute(p); }
            let p = get(c"vkBeginCommandBuffer");
            if !p.is_null() { self.vkBeginCommandBuffer = core::mem::transmute(p); }
            let p = get(c"vkBindBufferMemory");
            if !p.is_null() { self.vkBindBufferMemory = core::mem::transmute(p); }
            let p = get(c"vkBindImageMemory");
            if !p.is_null() { self.vkBindImageMemory = core::mem::transmute(p); }
            let p = get(c"vkCmdBeginQuery");
            if !p.is_null() { self.vkCmdBeginQuery = core::mem::transmute(p); }
            let p = get(c"vkCmdBeginRendering");
            if !p.is_null() { self.vkCmdBeginRendering = core::mem::transmute(p); }
            let p = get(c"vkCmdBindDescriptorSets");
            if !p.is_null() { self.vkCmdBindDescriptorSets = core::mem::transmute(p); }
            let p = get(c"vkCmdBindIndexBuffer");
            if !p.is_null() { self.vkCmdBindIndexBuffer = core::mem::transmute(p); }
            let p = get(c"vkCmdBindPipeline");
            if !p.is_null() { self.vkCmdBindPipeline = core::mem::transmute(p); }
            let p = get(c"vkCmdBindVertexBuffers");
            if !p.is_null() { self.vkCmdBindVertexBuffers = core::mem::transmute(p); }
            let p = get(c"vkCmdBlitImage");
            if !p.is_null() { self.vkCmdBlitImage = core::mem::transmute(p); }
            let p = get(c"vkCmdClearAttachments");
            if !p.is_null() { self.vkCmdClearAttachments = core::mem::transmute(p); }
            let p = get(c"vkCmdCopyBuffer");
            if !p.is_null() { self.vkCmdCopyBuffer = core::mem::transmute(p); }
            let p = get(c"vkCmdCopyBufferToImage");
            if !p.is_null() { self.vkCmdCopyBufferToImage = core::mem::transmute(p); }
            let p = get(c"vkCmdCopyImageToBuffer");
            if !p.is_null() { self.vkCmdCopyImageToBuffer = core::mem::transmute(p); }
            let p = get(c"vkCmdDraw");
            if !p.is_null() { self.vkCmdDraw = core::mem::transmute(p); }
            let p = get(c"vkCmdDrawIndexed");
            if !p.is_null() { self.vkCmdDrawIndexed = core::mem::transmute(p); }
            let p = get(c"vkCmdDrawIndexedIndirect");
            if !p.is_null() { self.vkCmdDrawIndexedIndirect = core::mem::transmute(p); }
            let p = get(c"vkCmdEndQuery");
            if !p.is_null() { self.vkCmdEndQuery = core::mem::transmute(p); }
            let p = get(c"vkCmdEndRendering");
            if !p.is_null() { self.vkCmdEndRendering = core::mem::transmute(p); }
            let p = get(c"vkCmdPipelineBarrier2");
            if !p.is_null() { self.vkCmdPipelineBarrier2 = core::mem::transmute(p); }
            let p = get(c"vkCmdPushConstants");
            if !p.is_null() { self.vkCmdPushConstants = core::mem::transmute(p); }
            let p = get(c"vkCmdSetCullMode");
            if !p.is_null() { self.vkCmdSetCullMode = core::mem::transmute(p); }
            let p = get(c"vkCmdSetDepthBias");
            if !p.is_null() { self.vkCmdSetDepthBias = core::mem::transmute(p); }
            let p = get(c"vkCmdSetDepthBiasEnable");
            if !p.is_null() { self.vkCmdSetDepthBiasEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetDepthBoundsTestEnable");
            if !p.is_null() { self.vkCmdSetDepthBoundsTestEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetDepthCompareOp");
            if !p.is_null() { self.vkCmdSetDepthCompareOp = core::mem::transmute(p); }
            let p = get(c"vkCmdSetDepthTestEnable");
            if !p.is_null() { self.vkCmdSetDepthTestEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetDepthWriteEnable");
            if !p.is_null() { self.vkCmdSetDepthWriteEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetFrontFace");
            if !p.is_null() { self.vkCmdSetFrontFace = core::mem::transmute(p); }
            let p = get(c"vkCmdSetLineWidth");
            if !p.is_null() { self.vkCmdSetLineWidth = core::mem::transmute(p); }
            let p = get(c"vkCmdSetPrimitiveRestartEnable");
            if !p.is_null() { self.vkCmdSetPrimitiveRestartEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetPrimitiveTopology");
            if !p.is_null() { self.vkCmdSetPrimitiveTopology = core::mem::transmute(p); }
            let p = get(c"vkCmdSetRasterizerDiscardEnable");
            if !p.is_null() { self.vkCmdSetRasterizerDiscardEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetScissor");
            if !p.is_null() { self.vkCmdSetScissor = core::mem::transmute(p); }
            let p = get(c"vkCmdSetStencilCompareMask");
            if !p.is_null() { self.vkCmdSetStencilCompareMask = core::mem::transmute(p); }
            let p = get(c"vkCmdSetStencilOp");
            if !p.is_null() { self.vkCmdSetStencilOp = core::mem::transmute(p); }
            let p = get(c"vkCmdSetStencilReference");
            if !p.is_null() { self.vkCmdSetStencilReference = core::mem::transmute(p); }
            let p = get(c"vkCmdSetStencilTestEnable");
            if !p.is_null() { self.vkCmdSetStencilTestEnable = core::mem::transmute(p); }
            let p = get(c"vkCmdSetStencilWriteMask");
            if !p.is_null() { self.vkCmdSetStencilWriteMask = core::mem::transmute(p); }
            let p = get(c"vkCmdSetViewport");
            if !p.is_null() { self.vkCmdSetViewport = core::mem::transmute(p); }
            let p = get(c"vkCmdWriteTimestamp2");
            if !p.is_null() { self.vkCmdWriteTimestamp2 = core::mem::transmute(p); }
            let p = get(c"vkCreateBuffer");
            if !p.is_null() { self.vkCreateBuffer = core::mem::transmute(p); }
            let p = get(c"vkCreateCommandPool");
            if !p.is_null() { self.vkCreateCommandPool = core::mem::transmute(p); }
            let p = get(c"vkCreateDebugUtilsMessengerEXT");
            if !p.is_null() { self.vkCreateDebugUtilsMessengerEXT = core::mem::transmute(p); }
            let p = get(c"vkCreateDescriptorPool");
            if !p.is_null() { self.vkCreateDescriptorPool = core::mem::transmute(p); }
            let p = get(c"vkCreateDescriptorSetLayout");
            if !p.is_null() { self.vkCreateDescriptorSetLayout = core::mem::transmute(p); }
            let p = get(c"vkCreateDevice");
            if !p.is_null() { self.vkCreateDevice = core::mem::transmute(p); }
            let p = get(c"vkCreateGraphicsPipelines");
            if !p.is_null() { self.vkCreateGraphicsPipelines = core::mem::transmute(p); }
            let p = get(c"vkCreateImage");
            if !p.is_null() { self.vkCreateImage = core::mem::transmute(p); }
            let p = get(c"vkCreateImageView");
            if !p.is_null() { self.vkCreateImageView = core::mem::transmute(p); }
            let p = get(c"vkCreateInstance");
            if !p.is_null() { self.vkCreateInstance = core::mem::transmute(p); }
            let p = get(c"vkCreatePipelineCache");
            if !p.is_null() { self.vkCreatePipelineCache = core::mem::transmute(p); }
            let p = get(c"vkCreatePipelineLayout");
            if !p.is_null() { self.vkCreatePipelineLayout = core::mem::transmute(p); }
            let p = get(c"vkCreateQueryPool");
            if !p.is_null() { self.vkCreateQueryPool = core::mem::transmute(p); }
            let p = get(c"vkCreateSampler");
            if !p.is_null() { self.vkCreateSampler = core::mem::transmute(p); }
            let p = get(c"vkCreateSemaphore");
            if !p.is_null() { self.vkCreateSemaphore = core::mem::transmute(p); }
            let p = get(c"vkCreateShaderModule");
            if !p.is_null() { self.vkCreateShaderModule = core::mem::transmute(p); }
            let p = get(c"vkCreateSwapchainKHR");
            if !p.is_null() { self.vkCreateSwapchainKHR = core::mem::transmute(p); }
            let p = get(c"vkCreateWin32SurfaceKHR");
            if !p.is_null() { self.vkCreateWin32SurfaceKHR = core::mem::transmute(p); }
            let p = get(c"vkDestroyBuffer");
            if !p.is_null() { self.vkDestroyBuffer = core::mem::transmute(p); }
            let p = get(c"vkDestroyImage");
            if !p.is_null() { self.vkDestroyImage = core::mem::transmute(p); }
            let p = get(c"vkDestroyImageView");
            if !p.is_null() { self.vkDestroyImageView = core::mem::transmute(p); }
            let p = get(c"vkDestroyInstance");
            if !p.is_null() { self.vkDestroyInstance = core::mem::transmute(p); }
            let p = get(c"vkDestroyPipeline");
            if !p.is_null() { self.vkDestroyPipeline = core::mem::transmute(p); }
            let p = get(c"vkDestroySemaphore");
            if !p.is_null() { self.vkDestroySemaphore = core::mem::transmute(p); }
            let p = get(c"vkDestroyShaderModule");
            if !p.is_null() { self.vkDestroyShaderModule = core::mem::transmute(p); }
            let p = get(c"vkDestroySurfaceKHR");
            if !p.is_null() { self.vkDestroySurfaceKHR = core::mem::transmute(p); }
            let p = get(c"vkDestroySwapchainKHR");
            if !p.is_null() { self.vkDestroySwapchainKHR = core::mem::transmute(p); }
            let p = get(c"vkDeviceWaitIdle");
            if !p.is_null() { self.vkDeviceWaitIdle = core::mem::transmute(p); }
            let p = get(c"vkEndCommandBuffer");
            if !p.is_null() { self.vkEndCommandBuffer = core::mem::transmute(p); }
            let p = get(c"vkEnumerateDeviceExtensionProperties");
            if !p.is_null() { self.vkEnumerateDeviceExtensionProperties = core::mem::transmute(p); }
            let p = get(c"vkEnumeratePhysicalDevices");
            if !p.is_null() { self.vkEnumeratePhysicalDevices = core::mem::transmute(p); }
            let p = get(c"vkFreeMemory");
            if !p.is_null() { self.vkFreeMemory = core::mem::transmute(p); }
            let p = get(c"vkGetBufferDeviceAddress");
            if !p.is_null() { self.vkGetBufferDeviceAddress = core::mem::transmute(p); }
            let p = get(c"vkGetBufferMemoryRequirements");
            if !p.is_null() { self.vkGetBufferMemoryRequirements = core::mem::transmute(p); }
            let p = get(c"vkGetDeviceProcAddr");
            if !p.is_null() { self.vkGetDeviceProcAddr = core::mem::transmute(p); }
            let p = get(c"vkGetDeviceQueue");
            if !p.is_null() { self.vkGetDeviceQueue = core::mem::transmute(p); }
            let p = get(c"vkGetImageMemoryRequirements");
            if !p.is_null() { self.vkGetImageMemoryRequirements = core::mem::transmute(p); }
            let p = get(c"vkGetInstanceProcAddr");
            if !p.is_null() { self.vkGetInstanceProcAddr = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceFeatures2");
            if !p.is_null() { self.vkGetPhysicalDeviceFeatures2 = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceFormatProperties");
            if !p.is_null() { self.vkGetPhysicalDeviceFormatProperties = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceMemoryProperties");
            if !p.is_null() { self.vkGetPhysicalDeviceMemoryProperties = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceProperties");
            if !p.is_null() { self.vkGetPhysicalDeviceProperties = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceProperties2");
            if !p.is_null() { self.vkGetPhysicalDeviceProperties2 = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceQueueFamilyProperties");
            if !p.is_null() { self.vkGetPhysicalDeviceQueueFamilyProperties = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceSurfaceCapabilitiesKHR");
            if !p.is_null() { self.vkGetPhysicalDeviceSurfaceCapabilitiesKHR = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceSurfaceFormatsKHR");
            if !p.is_null() { self.vkGetPhysicalDeviceSurfaceFormatsKHR = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceSurfacePresentModesKHR");
            if !p.is_null() { self.vkGetPhysicalDeviceSurfacePresentModesKHR = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceSurfaceSupportKHR");
            if !p.is_null() { self.vkGetPhysicalDeviceSurfaceSupportKHR = core::mem::transmute(p); }
            let p = get(c"vkGetPhysicalDeviceWin32PresentationSupportKHR");
            if !p.is_null() { self.vkGetPhysicalDeviceWin32PresentationSupportKHR = core::mem::transmute(p); }
            let p = get(c"vkGetPipelineCacheData");
            if !p.is_null() { self.vkGetPipelineCacheData = core::mem::transmute(p); }
            let p = get(c"vkGetQueryPoolResults");
            if !p.is_null() { self.vkGetQueryPoolResults = core::mem::transmute(p); }
            let p = get(c"vkGetSemaphoreCounterValue");
            if !p.is_null() { self.vkGetSemaphoreCounterValue = core::mem::transmute(p); }
            let p = get(c"vkGetSwapchainImagesKHR");
            if !p.is_null() { self.vkGetSwapchainImagesKHR = core::mem::transmute(p); }
            let p = get(c"vkMapMemory");
            if !p.is_null() { self.vkMapMemory = core::mem::transmute(p); }
            let p = get(c"vkQueuePresentKHR");
            if !p.is_null() { self.vkQueuePresentKHR = core::mem::transmute(p); }
            let p = get(c"vkQueueSubmit2");
            if !p.is_null() { self.vkQueueSubmit2 = core::mem::transmute(p); }
            let p = get(c"vkQueueWaitIdle");
            if !p.is_null() { self.vkQueueWaitIdle = core::mem::transmute(p); }
            let p = get(c"vkResetCommandPool");
            if !p.is_null() { self.vkResetCommandPool = core::mem::transmute(p); }
            let p = get(c"vkResetDescriptorPool");
            if !p.is_null() { self.vkResetDescriptorPool = core::mem::transmute(p); }
            let p = get(c"vkResetQueryPool");
            if !p.is_null() { self.vkResetQueryPool = core::mem::transmute(p); }
            let p = get(c"vkUpdateDescriptorSets");
            if !p.is_null() { self.vkUpdateDescriptorSets = core::mem::transmute(p); }
            let p = get(c"vkWaitSemaphores");
            if !p.is_null() { self.vkWaitSemaphores = core::mem::transmute(p); }
        }
    }
    #[inline(always)]
    pub unsafe fn acquireNextImageKHR(&self, a0: VkDevice, a1: VkSwapchainKHR, a2: u64, a3: VkSemaphore, a4: VkFence, a5: *mut u32) -> VkResult {
        unsafe { self.vkAcquireNextImageKHR.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn allocateCommandBuffers(&self, a0: VkDevice, a1: *const VkCommandBufferAllocateInfo, a2: *mut VkCommandBuffer) -> VkResult {
        unsafe { self.vkAllocateCommandBuffers.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn allocateDescriptorSets(&self, a0: VkDevice, a1: *const VkDescriptorSetAllocateInfo, a2: *mut VkDescriptorSet) -> VkResult {
        unsafe { self.vkAllocateDescriptorSets.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn allocateMemory(&self, a0: VkDevice, a1: *const VkMemoryAllocateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkDeviceMemory) -> VkResult {
        unsafe { self.vkAllocateMemory.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn beginCommandBuffer(&self, a0: VkCommandBuffer, a1: *const VkCommandBufferBeginInfo) -> VkResult {
        unsafe { self.vkBeginCommandBuffer.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn bindBufferMemory(&self, a0: VkDevice, a1: VkBuffer, a2: VkDeviceMemory, a3: VkDeviceSize) -> VkResult {
        unsafe { self.vkBindBufferMemory.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn bindImageMemory(&self, a0: VkDevice, a1: VkImage, a2: VkDeviceMemory, a3: VkDeviceSize) -> VkResult {
        unsafe { self.vkBindImageMemory.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn cmdBeginQuery(&self, a0: VkCommandBuffer, a1: VkQueryPool, a2: u32, a3: VkQueryControlFlags) {
        unsafe { self.vkCmdBeginQuery.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn cmdBeginRendering(&self, a0: VkCommandBuffer, a1: *const VkRenderingInfo) {
        unsafe { self.vkCmdBeginRendering.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdBindDescriptorSets(&self, a0: VkCommandBuffer, a1: VkPipelineBindPoint, a2: VkPipelineLayout, a3: u32, a4: u32, a5: *const VkDescriptorSet, a6: u32, a7: *const u32) {
        unsafe { self.vkCmdBindDescriptorSets.unwrap_unchecked()(a0, a1, a2, a3, a4, a5, a6, a7) }
    }
    #[inline(always)]
    pub unsafe fn cmdBindIndexBuffer(&self, a0: VkCommandBuffer, a1: VkBuffer, a2: VkDeviceSize, a3: VkIndexType) {
        unsafe { self.vkCmdBindIndexBuffer.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn cmdBindPipeline(&self, a0: VkCommandBuffer, a1: VkPipelineBindPoint, a2: VkPipeline) {
        unsafe { self.vkCmdBindPipeline.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn cmdBindVertexBuffers(&self, a0: VkCommandBuffer, a1: u32, a2: u32, a3: *const VkBuffer, a4: *const VkDeviceSize) {
        unsafe { self.vkCmdBindVertexBuffers.unwrap_unchecked()(a0, a1, a2, a3, a4) }
    }
    #[inline(always)]
    pub unsafe fn cmdBlitImage(&self, a0: VkCommandBuffer, a1: VkImage, a2: VkImageLayout, a3: VkImage, a4: VkImageLayout, a5: u32, a6: *const VkImageBlit, a7: VkFilter) {
        unsafe { self.vkCmdBlitImage.unwrap_unchecked()(a0, a1, a2, a3, a4, a5, a6, a7) }
    }
    #[inline(always)]
    pub unsafe fn cmdClearAttachments(&self, a0: VkCommandBuffer, a1: u32, a2: *const VkClearAttachment, a3: u32, a4: *const VkClearRect) {
        unsafe { self.vkCmdClearAttachments.unwrap_unchecked()(a0, a1, a2, a3, a4) }
    }
    #[inline(always)]
    pub unsafe fn cmdCopyBuffer(&self, a0: VkCommandBuffer, a1: VkBuffer, a2: VkBuffer, a3: u32, a4: *const VkBufferCopy) {
        unsafe { self.vkCmdCopyBuffer.unwrap_unchecked()(a0, a1, a2, a3, a4) }
    }
    #[inline(always)]
    pub unsafe fn cmdCopyBufferToImage(&self, a0: VkCommandBuffer, a1: VkBuffer, a2: VkImage, a3: VkImageLayout, a4: u32, a5: *const VkBufferImageCopy) {
        unsafe { self.vkCmdCopyBufferToImage.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn cmdCopyImageToBuffer(&self, a0: VkCommandBuffer, a1: VkImage, a2: VkImageLayout, a3: VkBuffer, a4: u32, a5: *const VkBufferImageCopy) {
        unsafe { self.vkCmdCopyImageToBuffer.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn cmdDraw(&self, a0: VkCommandBuffer, a1: u32, a2: u32, a3: u32, a4: u32) {
        unsafe { self.vkCmdDraw.unwrap_unchecked()(a0, a1, a2, a3, a4) }
    }
    #[inline(always)]
    pub unsafe fn cmdDrawIndexed(&self, a0: VkCommandBuffer, a1: u32, a2: u32, a3: u32, a4: i32, a5: u32) {
        unsafe { self.vkCmdDrawIndexed.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn cmdDrawIndexedIndirect(&self, a0: VkCommandBuffer, a1: VkBuffer, a2: VkDeviceSize, a3: u32, a4: u32) {
        unsafe { self.vkCmdDrawIndexedIndirect.unwrap_unchecked()(a0, a1, a2, a3, a4) }
    }
    #[inline(always)]
    pub unsafe fn cmdEndQuery(&self, a0: VkCommandBuffer, a1: VkQueryPool, a2: u32) {
        unsafe { self.vkCmdEndQuery.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn cmdEndRendering(&self, a0: VkCommandBuffer) {
        unsafe { self.vkCmdEndRendering.unwrap_unchecked()(a0) }
    }
    #[inline(always)]
    pub unsafe fn cmdPipelineBarrier2(&self, a0: VkCommandBuffer, a1: *const VkDependencyInfo) {
        unsafe { self.vkCmdPipelineBarrier2.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdPushConstants(&self, a0: VkCommandBuffer, a1: VkPipelineLayout, a2: VkShaderStageFlags, a3: u32, a4: u32, a5: *const c_void) {
        unsafe { self.vkCmdPushConstants.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetCullMode(&self, a0: VkCommandBuffer, a1: VkCullModeFlags) {
        unsafe { self.vkCmdSetCullMode.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetDepthBias(&self, a0: VkCommandBuffer, a1: f32, a2: f32, a3: f32) {
        unsafe { self.vkCmdSetDepthBias.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetDepthBiasEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetDepthBiasEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetDepthBoundsTestEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetDepthBoundsTestEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetDepthCompareOp(&self, a0: VkCommandBuffer, a1: VkCompareOp) {
        unsafe { self.vkCmdSetDepthCompareOp.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetDepthTestEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetDepthTestEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetDepthWriteEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetDepthWriteEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetFrontFace(&self, a0: VkCommandBuffer, a1: VkFrontFace) {
        unsafe { self.vkCmdSetFrontFace.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetLineWidth(&self, a0: VkCommandBuffer, a1: f32) {
        unsafe { self.vkCmdSetLineWidth.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetPrimitiveRestartEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetPrimitiveRestartEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetPrimitiveTopology(&self, a0: VkCommandBuffer, a1: VkPrimitiveTopology) {
        unsafe { self.vkCmdSetPrimitiveTopology.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetRasterizerDiscardEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetRasterizerDiscardEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetScissor(&self, a0: VkCommandBuffer, a1: u32, a2: u32, a3: *const VkRect2D) {
        unsafe { self.vkCmdSetScissor.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetStencilCompareMask(&self, a0: VkCommandBuffer, a1: VkStencilFaceFlags, a2: u32) {
        unsafe { self.vkCmdSetStencilCompareMask.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetStencilOp(&self, a0: VkCommandBuffer, a1: VkStencilFaceFlags, a2: VkStencilOp, a3: VkStencilOp, a4: VkStencilOp, a5: VkCompareOp) {
        unsafe { self.vkCmdSetStencilOp.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetStencilReference(&self, a0: VkCommandBuffer, a1: VkStencilFaceFlags, a2: u32) {
        unsafe { self.vkCmdSetStencilReference.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetStencilTestEnable(&self, a0: VkCommandBuffer, a1: VkBool32) {
        unsafe { self.vkCmdSetStencilTestEnable.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetStencilWriteMask(&self, a0: VkCommandBuffer, a1: VkStencilFaceFlags, a2: u32) {
        unsafe { self.vkCmdSetStencilWriteMask.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn cmdSetViewport(&self, a0: VkCommandBuffer, a1: u32, a2: u32, a3: *const VkViewport) {
        unsafe { self.vkCmdSetViewport.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn cmdWriteTimestamp2(&self, a0: VkCommandBuffer, a1: VkPipelineStageFlags2, a2: VkQueryPool, a3: u32) {
        unsafe { self.vkCmdWriteTimestamp2.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createBuffer(&self, a0: VkDevice, a1: *const VkBufferCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkBuffer) -> VkResult {
        unsafe { self.vkCreateBuffer.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createCommandPool(&self, a0: VkDevice, a1: *const VkCommandPoolCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkCommandPool) -> VkResult {
        unsafe { self.vkCreateCommandPool.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createDebugUtilsMessengerEXT(&self, a0: VkInstance, a1: *const VkDebugUtilsMessengerCreateInfoEXT, a2: *const VkAllocationCallbacks, a3: *mut VkDebugUtilsMessengerEXT) -> VkResult {
        unsafe { self.vkCreateDebugUtilsMessengerEXT.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createDescriptorPool(&self, a0: VkDevice, a1: *const VkDescriptorPoolCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkDescriptorPool) -> VkResult {
        unsafe { self.vkCreateDescriptorPool.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createDescriptorSetLayout(&self, a0: VkDevice, a1: *const VkDescriptorSetLayoutCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkDescriptorSetLayout) -> VkResult {
        unsafe { self.vkCreateDescriptorSetLayout.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createDevice(&self, a0: VkPhysicalDevice, a1: *const VkDeviceCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkDevice) -> VkResult {
        unsafe { self.vkCreateDevice.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createGraphicsPipelines(&self, a0: VkDevice, a1: VkPipelineCache, a2: u32, a3: *const VkGraphicsPipelineCreateInfo, a4: *const VkAllocationCallbacks, a5: *mut VkPipeline) -> VkResult {
        unsafe { self.vkCreateGraphicsPipelines.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn createImage(&self, a0: VkDevice, a1: *const VkImageCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkImage) -> VkResult {
        unsafe { self.vkCreateImage.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createImageView(&self, a0: VkDevice, a1: *const VkImageViewCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkImageView) -> VkResult {
        unsafe { self.vkCreateImageView.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createInstance(&self, a0: *const VkInstanceCreateInfo, a1: *const VkAllocationCallbacks, a2: *mut VkInstance) -> VkResult {
        unsafe { self.vkCreateInstance.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn createPipelineCache(&self, a0: VkDevice, a1: *const VkPipelineCacheCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkPipelineCache) -> VkResult {
        unsafe { self.vkCreatePipelineCache.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createPipelineLayout(&self, a0: VkDevice, a1: *const VkPipelineLayoutCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkPipelineLayout) -> VkResult {
        unsafe { self.vkCreatePipelineLayout.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createQueryPool(&self, a0: VkDevice, a1: *const VkQueryPoolCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkQueryPool) -> VkResult {
        unsafe { self.vkCreateQueryPool.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createSampler(&self, a0: VkDevice, a1: *const VkSamplerCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkSampler) -> VkResult {
        unsafe { self.vkCreateSampler.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createSemaphore(&self, a0: VkDevice, a1: *const VkSemaphoreCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkSemaphore) -> VkResult {
        unsafe { self.vkCreateSemaphore.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createShaderModule(&self, a0: VkDevice, a1: *const VkShaderModuleCreateInfo, a2: *const VkAllocationCallbacks, a3: *mut VkShaderModule) -> VkResult {
        unsafe { self.vkCreateShaderModule.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createSwapchainKHR(&self, a0: VkDevice, a1: *const VkSwapchainCreateInfoKHR, a2: *const VkAllocationCallbacks, a3: *mut VkSwapchainKHR) -> VkResult {
        unsafe { self.vkCreateSwapchainKHR.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn createWin32SurfaceKHR(&self, a0: VkInstance, a1: *const VkWin32SurfaceCreateInfoKHR, a2: *const VkAllocationCallbacks, a3: *mut VkSurfaceKHR) -> VkResult {
        unsafe { self.vkCreateWin32SurfaceKHR.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn destroyBuffer(&self, a0: VkDevice, a1: VkBuffer, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroyBuffer.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroyImage(&self, a0: VkDevice, a1: VkImage, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroyImage.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroyImageView(&self, a0: VkDevice, a1: VkImageView, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroyImageView.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroyInstance(&self, a0: VkInstance, a1: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroyInstance.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn destroyPipeline(&self, a0: VkDevice, a1: VkPipeline, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroyPipeline.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroySemaphore(&self, a0: VkDevice, a1: VkSemaphore, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroySemaphore.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroyShaderModule(&self, a0: VkDevice, a1: VkShaderModule, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroyShaderModule.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroySurfaceKHR(&self, a0: VkInstance, a1: VkSurfaceKHR, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroySurfaceKHR.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn destroySwapchainKHR(&self, a0: VkDevice, a1: VkSwapchainKHR, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkDestroySwapchainKHR.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn deviceWaitIdle(&self, a0: VkDevice) -> VkResult {
        unsafe { self.vkDeviceWaitIdle.unwrap_unchecked()(a0) }
    }
    #[inline(always)]
    pub unsafe fn endCommandBuffer(&self, a0: VkCommandBuffer) -> VkResult {
        unsafe { self.vkEndCommandBuffer.unwrap_unchecked()(a0) }
    }
    #[inline(always)]
    pub unsafe fn enumerateDeviceExtensionProperties(&self, a0: VkPhysicalDevice, a1: *const c_char, a2: *mut u32, a3: *mut VkExtensionProperties) -> VkResult {
        unsafe { self.vkEnumerateDeviceExtensionProperties.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn enumeratePhysicalDevices(&self, a0: VkInstance, a1: *mut u32, a2: *mut VkPhysicalDevice) -> VkResult {
        unsafe { self.vkEnumeratePhysicalDevices.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn freeMemory(&self, a0: VkDevice, a1: VkDeviceMemory, a2: *const VkAllocationCallbacks) {
        unsafe { self.vkFreeMemory.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getBufferDeviceAddress(&self, a0: VkDevice, a1: *const VkBufferDeviceAddressInfo) -> VkDeviceAddress {
        unsafe { self.vkGetBufferDeviceAddress.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getBufferMemoryRequirements(&self, a0: VkDevice, a1: VkBuffer, a2: *mut VkMemoryRequirements) {
        unsafe { self.vkGetBufferMemoryRequirements.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getDeviceProcAddr(&self, a0: VkDevice, a1: *const c_char) -> PFN_vkVoidFunction {
        unsafe { self.vkGetDeviceProcAddr.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getDeviceQueue(&self, a0: VkDevice, a1: u32, a2: u32, a3: *mut VkQueue) {
        unsafe { self.vkGetDeviceQueue.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn getImageMemoryRequirements(&self, a0: VkDevice, a1: VkImage, a2: *mut VkMemoryRequirements) {
        unsafe { self.vkGetImageMemoryRequirements.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getInstanceProcAddr(&self, a0: VkInstance, a1: *const c_char) -> PFN_vkVoidFunction {
        unsafe { self.vkGetInstanceProcAddr.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceFeatures2(&self, a0: VkPhysicalDevice, a1: *mut VkPhysicalDeviceFeatures2) {
        unsafe { self.vkGetPhysicalDeviceFeatures2.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceFormatProperties(&self, a0: VkPhysicalDevice, a1: VkFormat, a2: *mut VkFormatProperties) {
        unsafe { self.vkGetPhysicalDeviceFormatProperties.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceMemoryProperties(&self, a0: VkPhysicalDevice, a1: *mut VkPhysicalDeviceMemoryProperties) {
        unsafe { self.vkGetPhysicalDeviceMemoryProperties.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceProperties(&self, a0: VkPhysicalDevice, a1: *mut VkPhysicalDeviceProperties) {
        unsafe { self.vkGetPhysicalDeviceProperties.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceProperties2(&self, a0: VkPhysicalDevice, a1: *mut VkPhysicalDeviceProperties2) {
        unsafe { self.vkGetPhysicalDeviceProperties2.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceQueueFamilyProperties(&self, a0: VkPhysicalDevice, a1: *mut u32, a2: *mut VkQueueFamilyProperties) {
        unsafe { self.vkGetPhysicalDeviceQueueFamilyProperties.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceSurfaceCapabilitiesKHR(&self, a0: VkPhysicalDevice, a1: VkSurfaceKHR, a2: *mut VkSurfaceCapabilitiesKHR) -> VkResult {
        unsafe { self.vkGetPhysicalDeviceSurfaceCapabilitiesKHR.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceSurfaceFormatsKHR(&self, a0: VkPhysicalDevice, a1: VkSurfaceKHR, a2: *mut u32, a3: *mut VkSurfaceFormatKHR) -> VkResult {
        unsafe { self.vkGetPhysicalDeviceSurfaceFormatsKHR.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceSurfacePresentModesKHR(&self, a0: VkPhysicalDevice, a1: VkSurfaceKHR, a2: *mut u32, a3: *mut VkPresentModeKHR) -> VkResult {
        unsafe { self.vkGetPhysicalDeviceSurfacePresentModesKHR.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceSurfaceSupportKHR(&self, a0: VkPhysicalDevice, a1: u32, a2: VkSurfaceKHR, a3: *mut VkBool32) -> VkResult {
        unsafe { self.vkGetPhysicalDeviceSurfaceSupportKHR.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn getPhysicalDeviceWin32PresentationSupportKHR(&self, a0: VkPhysicalDevice, a1: u32) -> VkBool32 {
        unsafe { self.vkGetPhysicalDeviceWin32PresentationSupportKHR.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn getPipelineCacheData(&self, a0: VkDevice, a1: VkPipelineCache, a2: *mut usize, a3: *mut c_void) -> VkResult {
        unsafe { self.vkGetPipelineCacheData.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn getQueryPoolResults(&self, a0: VkDevice, a1: VkQueryPool, a2: u32, a3: u32, a4: usize, a5: *mut c_void, a6: VkDeviceSize, a7: VkQueryResultFlags) -> VkResult {
        unsafe { self.vkGetQueryPoolResults.unwrap_unchecked()(a0, a1, a2, a3, a4, a5, a6, a7) }
    }
    #[inline(always)]
    pub unsafe fn getSemaphoreCounterValue(&self, a0: VkDevice, a1: VkSemaphore, a2: *mut u64) -> VkResult {
        unsafe { self.vkGetSemaphoreCounterValue.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn getSwapchainImagesKHR(&self, a0: VkDevice, a1: VkSwapchainKHR, a2: *mut u32, a3: *mut VkImage) -> VkResult {
        unsafe { self.vkGetSwapchainImagesKHR.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn mapMemory(&self, a0: VkDevice, a1: VkDeviceMemory, a2: VkDeviceSize, a3: VkDeviceSize, a4: VkMemoryMapFlags, a5: *mut *mut c_void) -> VkResult {
        unsafe { self.vkMapMemory.unwrap_unchecked()(a0, a1, a2, a3, a4, a5) }
    }
    #[inline(always)]
    pub unsafe fn queuePresentKHR(&self, a0: VkQueue, a1: *const VkPresentInfoKHR) -> VkResult {
        unsafe { self.vkQueuePresentKHR.unwrap_unchecked()(a0, a1) }
    }
    #[inline(always)]
    pub unsafe fn queueSubmit2(&self, a0: VkQueue, a1: u32, a2: *const VkSubmitInfo2, a3: VkFence) -> VkResult {
        unsafe { self.vkQueueSubmit2.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn queueWaitIdle(&self, a0: VkQueue) -> VkResult {
        unsafe { self.vkQueueWaitIdle.unwrap_unchecked()(a0) }
    }
    #[inline(always)]
    pub unsafe fn resetCommandPool(&self, a0: VkDevice, a1: VkCommandPool, a2: VkCommandPoolResetFlags) -> VkResult {
        unsafe { self.vkResetCommandPool.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn resetDescriptorPool(&self, a0: VkDevice, a1: VkDescriptorPool, a2: VkDescriptorPoolResetFlags) -> VkResult {
        unsafe { self.vkResetDescriptorPool.unwrap_unchecked()(a0, a1, a2) }
    }
    #[inline(always)]
    pub unsafe fn resetQueryPool(&self, a0: VkDevice, a1: VkQueryPool, a2: u32, a3: u32) {
        unsafe { self.vkResetQueryPool.unwrap_unchecked()(a0, a1, a2, a3) }
    }
    #[inline(always)]
    pub unsafe fn updateDescriptorSets(&self, a0: VkDevice, a1: u32, a2: *const VkWriteDescriptorSet, a3: u32, a4: *const VkCopyDescriptorSet) {
        unsafe { self.vkUpdateDescriptorSets.unwrap_unchecked()(a0, a1, a2, a3, a4) }
    }
    #[inline(always)]
    pub unsafe fn waitSemaphores(&self, a0: VkDevice, a1: *const VkSemaphoreWaitInfo, a2: u64) -> VkResult {
        unsafe { self.vkWaitSemaphores.unwrap_unchecked()(a0, a1, a2) }
    }
}
