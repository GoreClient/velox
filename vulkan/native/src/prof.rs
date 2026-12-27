//! Test help: stops a thread a thousand times a second and notes where it is. GORE_VK_PROFILE=file; tools/profile.py names the places.
use core::ffi::c_void;
use std::io::Write;
#[link(name = "kernel32")]
unsafe extern "system" {
    fn GetCurrentThreadId() -> u32;
    fn OpenThread(access: u32, inherit: i32, id: u32) -> *mut c_void;
    fn SuspendThread(t: *mut c_void) -> u32;
    fn ResumeThread(t: *mut c_void) -> u32;
    fn GetThreadContext(t: *mut c_void, c: *mut u8) -> i32;
    fn GetModuleHandleExW(flags: u32, at: *const c_void, out: *mut usize) -> i32;
    fn GetModuleFileNameW(m: usize, out: *mut u16, n: u32) -> u32;
}
/// Watches the calling thread from now on.
pub fn watch(name: &'static str) {
    let Some(file) = std::env::var_os("GORE_VK_PROFILE") else { return };
    let id = unsafe { GetCurrentThreadId() };
    std::thread::spawn(move || unsafe {
        let t = OpenThread(0x1FFFFF, 0, id) as usize;
        let mut path = file.into_string().unwrap();
        path.push('.');
        path.push_str(name);
        #[repr(align(16))]
        struct Context([u8; 1232]);
        let mut c = Context([0; 1232]);
        c.0[0x30..0x34].copy_from_slice(&0x100001u32.to_le_bytes());
        std::thread::sleep(std::time::Duration::from_secs(15)); // start-up is not interesting
        loop {
            let mut seen: std::collections::HashMap<usize, u32> = Default::default();
            for _ in 0..3000 {
                std::thread::sleep(std::time::Duration::from_millis(1));
                SuspendThread(t as _);
                let ok = GetThreadContext(t as _, c.0.as_mut_ptr());
                ResumeThread(t as _);
                if ok != 0 {
                    *seen.entry(usize::from_le_bytes(c.0[0xF8..0x100].try_into().unwrap())).or_default() += 1;
                }
            }
            let Ok(mut f) = std::fs::File::create(&path) else { return };
            for (at, n) in seen {
                let mut m = 0;
                let mut name = [0u16; 260];
                let k = if GetModuleHandleExW(6, at as _, &mut m) != 0 { GetModuleFileNameW(m, name.as_mut_ptr(), 260) } else { 0 };
                let text = String::from_utf16_lossy(&name[..k as usize]);
                let _ = writeln!(f, "{n}\t{}\t{:x}", text.rsplit('\\').next().unwrap(), at - m);
            }
        }
    });
}
