//! A minimal Rustium Rust mod.
//!
//! Build it with `cargo build --release`, copy `libhello.so` (or the `.dll` /
//! `.dylib` your platform produces) and `hello.json` into
//! `config/rustium/rustmods/`, set `"rust_mods": true` in `config/rustium.json`,
//! and Rustium will call [`rustium_mod_frame`] once per rendered frame.
//!
//! The whole ABI is the three `#[repr(C)]` structs and one exported function
//! below; there is no crate to depend on, and the file is meant to be copied and
//! edited. `docs/RUST_MODS.md` explains every field.

use std::sync::OnceLock;

pub const MOD_ABI: u32 = 1;

#[repr(C)]
pub struct HostV1 {
    pub abi: u32,
    pub struct_size: u32,
    pub log: extern "C" fn(u32, *const u8, usize),
    pub frame_index: extern "C" fn() -> u64,
    pub elapsed_millis: extern "C" fn() -> u64,
}

#[repr(C)]
pub struct ModV1 {
    pub abi: u32,
    pub struct_size: u32,
    pub name: *const u8,
    pub name_len: usize,
    pub version: *const u8,
    pub version_len: usize,
    pub init: Option<extern "C" fn(*const HostV1) -> i32>,
    pub frame: Option<extern "C" fn()>,
    pub shutdown: Option<extern "C" fn()>,
}

// The descriptor is shared as a `static`, and it points at immutable string
// literals for the whole life of the process, so sending or sharing it is sound.
unsafe impl Sync for ModV1 {}
unsafe impl Send for ModV1 {}

static HOST: OnceLock<&'static HostV1> = OnceLock::new();
static LOGGED: OnceLock<u64> = OnceLock::new();

fn log(level: u32, message: &str) {
    if let Some(host) = HOST.get() {
        (host.log)(level, message.as_ptr(), message.len());
    }
}

extern "C" fn rustium_mod_init(host: *const HostV1) -> i32 {
    if host.is_null() {
        return 1;
    }

    let host = unsafe { &*host };

    if host.abi != MOD_ABI {
        return 2;
    }

    let _ = HOST.set(host);
    log(0, "hello from the example Rust mod");
    0
}

extern "C" fn rustium_mod_frame() {
    let host = match HOST.get() {
        Some(host) => *host,
        None => return,
    };

    let frame = (host.frame_index)();

    // Log once a minute of frames rather than every frame: host calls cross into
    // Java and are not free.
    if frame % 3600 == 0 && LOGGED.set(frame).is_ok() {
        let message = format!(
            "example mod: frame {} after {} ms",
            frame,
            (host.elapsed_millis)()
        );
        log(0, &message);
    }
}

extern "C" fn rustium_mod_shutdown() {
    log(0, "goodbye from the example Rust mod");
}

static NAME: &str = "hello";
static VERSION: &str = "0.1.0";

static DESCRIPTOR: ModV1 = ModV1 {
    abi: MOD_ABI,
    struct_size: std::mem::size_of::<ModV1>() as u32,
    name: NAME.as_ptr(),
    name_len: NAME.len(),
    version: VERSION.as_ptr(),
    version_len: VERSION.len(),
    init: Some(rustium_mod_init),
    frame: Some(rustium_mod_frame),
    shutdown: Some(rustium_mod_shutdown),
};

/// The one symbol Rustium looks for.
#[no_mangle]
pub extern "C" fn rustium_mod_v1() -> *const ModV1 {
    &DESCRIPTOR
}
