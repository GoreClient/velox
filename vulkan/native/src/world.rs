//! The order of the world pass. Terrain is drawn first, then the sky and the clouds only where they can be seen.
//! The client marks what belongs to what (DeferredSkyMixin) and keeps a stencil mark: 0 where terrain is in front, else 1.
//! Fancy clouds come as depth only, then colour. The sky has to go between the two, which only the engine can do.
use crate::frame::Cmd;
use crate::gl::*;
use crate::vk::*;

/// Where the parts start in the commands of frame `serial`.
#[derive(Default)]
pub struct Order {
    serial: u64,
    sky: usize,
    clouds: usize,
    /// The first cloud draw that writes colour; 0 while there was none.
    pub colour: usize,
    pub open: bool,
}



/// The vignette darkens the finished picture: window * (1 - texture * colour). While the world is drawn every pixel can
/// be darkened right away instead, which saves a layer over the whole window. Java (ShadedVignette in the renderer)
/// decides when that gives the same picture.
pub struct Shade {
    /// A grey, see ShadedVignette.begin.
    pub color: f32,
    /// Table number of the vignette's picture.
    pub slot: u32,
    pub size: [u32; 2],
}

impl Gl {
    /// How the next draw's colour has to be darkened so that the blended pixel comes out right: 0 not, 1 by v, 2 by its root.
    pub fn shading(&self) -> u32 {
        if self.shade.is_none() || self.fbo != 0 || self.st.mask == 0 {
            return 0;
        }
        if self.st.on & BLEND == 0 {
            return 1;
        }
        match self.st.blend[0] as i32 {
            // The pixel underneath is dark already, so what multiplies it must not be.
            VK_BLEND_FACTOR_ZERO | VK_BLEND_FACTOR_DST_COLOR => 0,
            // The enchantment glint adds the square of its colour.
            VK_BLEND_FACTOR_SRC_COLOR => 2,
            _ => 1,
        }
    }

    pub fn shade(&mut self, texture: u32, color: f32, size: [u32; 2]) {
        self.unshaded = false;
        self.sample(texture);
        self.shade = self.slot(texture).map(|slot| Shade { color, slot, size: size.map(|x| x.max(1)) });
        self.unshaded = self.shade.is_none();
        self.push_base();
        self.dirty |= D_PIPE;
    }

    /// True if something was drawn without the vignette, so that the next frame should not try.
    pub fn unshade(&mut self) -> bool {
        self.shade = None;
        self.dirty |= D_PIPE;
        std::mem::take(&mut self.unshaded)
    }

    /// The next draw says everything again, so that the commands from here on can move.
    fn forget(&mut self) {
        self.sent = Sent::new();
        self.last = (!0, !0);
        self.dirty |= D_VIEW | D_RASTER | D_PIPE | D_DEPTH | D_TEX;
    }

    /// step 0: the sky follows; 1: the clouds follow; 2: the clouds are finished.
    pub fn order(&mut self, step: i32) {
        match step {
            0 => {
                self.forget();
                self.order = Order { serial: self.serial, sky: self.frame.cmds.len(), ..Default::default() };
            }
            1 => {
                self.forget();
                self.order.clouds = self.frame.cmds.len();
                self.order.open = self.order.serial == self.serial;
            }
            _ => {
                let o = std::mem::take(&mut self.order);
                if !o.open || o.serial != self.serial || o.colour == 0 {
                    return;
                }
                let part = &mut self.frame.cmds[o.sky..o.colour];
                // Only plain drawing can change places.
                let plain = part.iter().all(|c| !matches!(c, Cmd::Window { .. } | Cmd::Offscreen { .. } | Cmd::End | Cmd::Push { .. } | Cmd::Model { .. } | Cmd::Block(_) | Cmd::Bindless | Cmd::Set { .. } | Cmd::Barrier { .. } | Cmd::CopyWindow { .. } | Cmd::DownloadWindow { .. }));
                if plain {
                    part.rotate_left(o.clouds - o.sky);
                }
            }
        }
    }

    /// Before each draw while the clouds are open.
    #[cold]
    pub fn cloud_draw(&mut self) {
        if self.st.mask != 0 {
            self.forget();
            self.order.colour = self.frame.cmds.len();
            self.order.open = true;
        }
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_World_order(_e: *mut core::ffi::c_void, _c: *mut core::ffi::c_void, step: i32) {
    if unsafe { GL.is_null() } {
        return;
    }
    crate::guard(|| gl().order(step))
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_World_marks(_e: *mut core::ffi::c_void, _c: *mut core::ffi::c_void) -> u8 {
    if unsafe { GL.is_null() } {
        return 1;
    }
    crate::guard(|| std::mem::take(&mut gl().high) as u8)
}

/// From here on the world is darkened while it is drawn. Called by the renderer before the world pass.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_shade(_e: *mut core::ffi::c_void, _c: *mut core::ffi::c_void, texture: i32, red: f32, _green: f32, _blue: f32, w: i32, h: i32) {
    if unsafe { GL.is_null() } {
        return;
    }
    crate::guard(|| { gl().shade(texture as u32, red, [w.max(1) as u32, h.max(1) as u32]) })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_unshade(_e: *mut core::ffi::c_void, _c: *mut core::ffi::c_void) -> u8 {
    if unsafe { GL.is_null() } {
        return 1;
    }
    crate::guard(|| gl().unshade() as u8)
}
