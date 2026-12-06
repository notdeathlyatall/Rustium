//! Host side of Rustium's third-party Rust mod SDK.
//!
//! A Rust mod is an ordinary native library that exports exactly one symbol,
//! `rustium_mod_v1`, returning a pointer to a [`ModV1`] descriptor. Rustium opens
//! it with `dlopen`/`LoadLibrary`, validates the descriptor, calls the mod's
//! `init` with a pointer to a [`HostV1`] table, and from then on calls `frame`
//! once per rendered frame.
//!
//! The contract is deliberately plain C: `#[repr(C)]` structs, no Rust types, no
//! allocator crossing the boundary, no threads and no callbacks into Java from the
//! mod. A mod receives only the host functions listed in [`HostV1`], and it owns
//! the strings it returns for as long as it is loaded (Rustium copies them).
//!
//! # What this cannot do
//!
//! There is no sandbox. A mod runs in the game process with the game's privileges,
//! so a mod that segfaults or panics takes the game with it (`panic = "abort"` is
//! set for this crate, so a panic cannot be unwound and reported). That is why the
//! feature that enables this is opt-in and off by default.

use jni::objects::{JClass, JString};
use jni::sys::jint;
use jni::JNIEnv;
use libloading::{Library, Symbol};
use std::sync::{Mutex, OnceLock};
use std::time::Instant;

/// The mod ABI described by this file. Bumped only if the structs change shape.
pub const MOD_ABI: u32 = 1;

/// Host functions handed to a mod. Add fields only at the end, and bump
/// [`MOD_ABI`] when you do: mods check `struct_size` before touching a field.
#[repr(C)]
pub struct HostV1 {
	/// Must equal [`MOD_ABI`].
	abi: u32,
	/// `size_of::<HostV1>()`, so a mod built against a newer Rustium can detect a
	/// host it does not fully understand.
	struct_size: u32,
	/// Logs one UTF-8 message. Level: 0 info, 1 warning, 2 error.
	log: extern "C" fn(u32, *const u8, usize),
	/// How many frames have been rendered since Rustium started.
	frame_index: extern "C" fn() -> u64,
	/// Milliseconds since Rustium started.
	elapsed_millis: extern "C" fn() -> u64,
}

/// A mod's descriptor, returned by its `rustium_mod_v1` export.
#[repr(C)]
pub struct ModV1 {
	abi: u32,
	struct_size: u32,
	name: *const u8,
	name_len: usize,
	version: *const u8,
	version_len: usize,
	/// Called once, before any frame callback. Returns 0 on success.
	init: Option<extern "C" fn(*const HostV1) -> i32>,
	/// Called once per rendered frame.
	frame: Option<extern "C" fn()>,
	/// Called once at exit.
	shutdown: Option<extern "C" fn()>,
}

type ModEntry = extern "C" fn() -> *const ModV1;

struct LoadedMod {
	// Kept only so the library is not unloaded while its callbacks are in use.
	_library: Library,
	_name: String,
	frame: Option<extern "C" fn()>,
	shutdown: Option<extern "C" fn()>,
}

static MODS: Mutex<Vec<LoadedMod>> = Mutex::new(Vec::new());
static HOST: OnceLock<HostV1> = OnceLock::new();
static JAVA_VM: OnceLock<jni::JavaVM> = OnceLock::new();
static START: OnceLock<Instant> = OnceLock::new();
static FRAMES: OnceLock<Mutex<u64>> = OnceLock::new();

fn log_target() -> &'static str {
	"io/github/notdeathlyatall/rustium/log/Log"
}

extern "C" fn host_log(level: u32, ptr: *const u8, len: usize) {
	if ptr.is_null() || len == 0 {
		return;
	}

	let bytes = unsafe { std::slice::from_raw_parts(ptr, len) };
	let message = String::from_utf8_lossy(bytes);
	let method = match level {
		0 => "info",
		1 => "warn",
		_ => "error",
	};

	let vm = match JAVA_VM.get() {
		Some(vm) => vm,
		None => return,
	};

	let mut env = match vm.attach_current_thread() {
		Ok(env) => env,
		Err(_) => return,
	};

	let text = match env.new_string(&*message) {
		Ok(text) => text,
		Err(_) => return,
	};

	let _ = env.call_static_method(
		log_target(),
		method,
		"(Ljava/lang/String;)V",
		&[jni::objects::JValue::Object(&text)],
	);

	// A logging call is best effort. If it failed (no logger yet, for example), the
	// pending exception must be cleared here, or it would surface from whichever
	// Rustium call happened to be on the stack and look like that call's failure.
	if env.exception_check().unwrap_or(false) {
		let _ = env.exception_clear();
	}
}

extern "C" fn host_frame_index() -> u64 {
	FRAMES
		.get()
		.and_then(|frames| frames.lock().ok().map(|value| *value))
		.unwrap_or(0)
}

extern "C" fn host_elapsed_millis() -> u64 {
	START
		.get()
		.map(|start| start.elapsed().as_millis() as u64)
		.unwrap_or(0)
}

fn host() -> &'static HostV1 {
	HOST.get_or_init(|| {
		START.get_or_init(Instant::now);
		FRAMES.get_or_init(|| Mutex::new(0));
		HostV1 {
			abi: MOD_ABI,
			struct_size: std::mem::size_of::<HostV1>() as u32,
			log: host_log,
			frame_index: host_frame_index,
			elapsed_millis: host_elapsed_millis,
		}
	})
}

fn read_string(ptr: *const u8, len: usize) -> Option<String> {
	if ptr.is_null() {
		return None;
	}

	if len > 4096 {
		return None;
	}

	let bytes = unsafe { std::slice::from_raw_parts(ptr, len) };
	String::from_utf8(bytes.to_vec()).ok()
}

/// `NativeKernels.nativeLoadRustMod(id, path) -> int`.
///
/// `0` on success; `-1` library could not be opened, `-2` symbol missing, `-3`
/// ABI mismatch, `-4` malformed descriptor, `-5` the mod's `init` failed.
#[no_mangle]
pub extern "system" fn Java_io_github_notdeathlyatall_rustium_nativebridge_NativeKernels_nativeLoadRustMod(
	mut env: JNIEnv,
	_class: JClass,
	id: JString,
	path: JString,
) -> jint {
	// Host functions log through Java, so the JVM has to be reachable from here.
	remember_vm(&env);

	let path_string = match env.get_string(&path) {
		Ok(value) => String::from(value),
		Err(_) => return -1,
	};

	let expected_id = match env.get_string(&id) {
		Ok(value) => String::from(value),
		Err(_) => return -4,
	};

	let library = match unsafe { Library::new(&path_string) } {
		Ok(library) => library,
		Err(_) => return -1,
	};

	// The symbol borrows the library, so copy the function pointer out before the
	// library is moved into the registry.
	let entry: ModEntry = {
		let symbol: Symbol<ModEntry> = match unsafe { library.get(b"rustium_mod_v1\0") } {
			Ok(symbol) => symbol,
			Err(_) => return -2,
		};

		*symbol
	};

	let descriptor = entry();

	if descriptor.is_null() {
		return -4;
	}

	let descriptor = unsafe { &*descriptor };

	if descriptor.abi != MOD_ABI {
		return -3;
	}

	if descriptor.struct_size < std::mem::size_of::<ModV1>() as u32 {
		return -4;
	}

	let name = match read_string(descriptor.name, descriptor.name_len) {
		Some(name) => name,
		None => return -4,
	};

	if !name.eq_ignore_ascii_case(&expected_id) && !name.contains(&expected_id) {
		// A descriptor that talks about a different mod than its manifest is a
		// mistake worth refusing, not guessing about.
		return -4;
	}

	let init = match descriptor.init {
		Some(init) => init,
		None => return -4,
	};

	if init(host() as *const HostV1) != 0 {
		return -5;
	}

	let mut mods = match MODS.lock() {
		Ok(mods) => mods,
		Err(_) => return -4,
	};

	mods.push(LoadedMod {
		_library: library,
		_name: name,
		frame: descriptor.frame,
		shutdown: descriptor.shutdown,
	});

	0
}

/// `NativeKernels.nativeFrameRustMods()`: runs every mod's frame callback.
#[no_mangle]
pub extern "system" fn Java_io_github_notdeathlyatall_rustium_nativebridge_NativeKernels_nativeFrameRustMods(
	_env: JNIEnv,
	_class: JClass,
) {
	let counter = FRAMES.get_or_init(|| Mutex::new(0));

	if let Ok(mut frames) = counter.lock() {
		*frames = frames.wrapping_add(1);
	}

	let mods = match MODS.lock() {
		Ok(mods) => mods,
		Err(_) => return,
	};

	for loaded in mods.iter() {
		if let Some(frame) = loaded.frame {
			frame();
		}
	}
}

/// `NativeKernels.nativeShutdownRustMods()`: calls every shutdown callback.
#[no_mangle]
pub extern "system" fn Java_io_github_notdeathlyatall_rustium_nativebridge_NativeKernels_nativeShutdownRustMods(
	_env: JNIEnv,
	_class: JClass,
) {
	let mut mods = match MODS.lock() {
		Ok(mods) => mods,
		Err(_) => return,
	};

	for loaded in mods.iter() {
		if let Some(shutdown) = loaded.shutdown {
			shutdown();
		}
	}

	mods.clear();
}

/// Remembers the JVM so host functions can log. Called from the loader entry
/// point, which runs on a thread that already has a JNI environment.
pub(crate) fn remember_vm(env: &JNIEnv) {
	if JAVA_VM.get().is_some() {
		return;
	}

	if let Ok(vm) = env.get_java_vm() {
		let _ = JAVA_VM.set(vm);
	}
}
