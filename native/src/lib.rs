//! Rustium native kernels.
//!
//! The ABI is deliberately tiny and stateless: every function only touches the
//! array it was given. No globals, no threads, no heap allocation, no files, no
//! networking.
//!
//! Two rules every kernel follows:
//!
//! 1. It must produce exactly the result the Java reference produces — here, the
//!    same sorted array — so the Java side can self-test the library on startup
//!    and fall back to Java if a single element differs.
//! 2. It must be measurably faster for the sizes it is used on; otherwise
//!    Rustium keeps the Java path (see `NativeKernels`).

use jni::objects::{JClass, JIntArray, ReleaseMode};
use jni::sys::jint;
use jni::JNIEnv;

/// Must match `NativeKernels.ABI_VERSION` on the Java side. A mismatch means the
/// jar and the library came from different builds, so Java refuses to use it.
const ABI_VERSION: jint = 3;

/// Host side of the third-party Rust mod SDK (see `docs/RUST_MODS.md`).
mod rustmods;

/// ABI version, so Java can reject a stale library instead of crashing on it.
#[no_mangle]
pub extern "system" fn Java_io_github_notdeathlyatall_rustium_nativebridge_NativeKernels_abiVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    ABI_VERSION
}

/// One stable counting pass over `src`, writing the result to `dst`.
///
/// `shift`/`mask` select the digit, and the sign bit is flipped so that signed
/// order matches the unsigned order the passes rely on.
#[inline]
fn radix_pass(src: &[i32], dst: &mut [i32], shift: u32, mask: u32, counts: &mut [usize]) {
    for slot in counts.iter_mut() {
        *slot = 0;
    }

    for value in src.iter() {
        let digit = (((*value as u32) ^ 0x8000_0000) >> shift) & mask;
        counts[digit as usize] += 1;
    }

    let mut offset = 0usize;

    for slot in counts.iter_mut() {
        let count = *slot;
        *slot = offset;
        offset += count;
    }

    for value in src.iter() {
        let digit = (((*value as u32) ^ 0x8000_0000) >> shift) & mask;
        let bucket = digit as usize;
        dst[counts[bucket]] = *value;
        counts[bucket] += 1;
    }
}

/// LSD radix sort, ascending, in place.
///
/// Radix is O(passes × n) rather than O(n log n), so it beats a comparison sort
/// like Java's `Arrays.sort(int[])` while producing exactly the same array:
/// sorting is total on primitive ints and both are non-stable, so the resulting
/// array is the only observable output.
///
/// Two digit sizes are used because they have different crossover points:
///
/// * fewer than [`WIDE_RADIX_THRESHOLD`] elements: four passes of 8 bits, whose
///   256-entry counter stays in L1;
/// * above it: two passes of 16 bits, which halves the memory traffic that
///   dominates once the array no longer fits in cache.
///
/// Passes alternate between `values` and one scratch buffer, so an even number
/// of passes always ends in `values` and no extra copy is needed.
const WIDE_RADIX_THRESHOLD: usize = 32_768;

fn radix_sort(values: &mut [i32]) {
    let len = values.len();

    if len < 2 {
        return;
    }

    let mut scratch: Vec<i32> = vec![0; len];

    if len < WIDE_RADIX_THRESHOLD {
        let mut counts = [0usize; 256];

        radix_pass(values, &mut scratch, 0, 0xFF, &mut counts);
        radix_pass(&scratch, values, 8, 0xFF, &mut counts);
        radix_pass(values, &mut scratch, 16, 0xFF, &mut counts);
        radix_pass(&scratch, values, 24, 0xFF, &mut counts);
    } else {
        // Three 11-bit passes keep the counter small enough to stay in cache even
        // for arrays far larger than L3; an odd pass count ends in `scratch`.
        let mut counts: Vec<usize> = vec![0; 2048];

        radix_pass(values, &mut scratch, 0, 0x7FF, &mut counts);
        radix_pass(&scratch, values, 11, 0x7FF, &mut counts);
        radix_pass(values, &mut scratch, 22, 0x3FF, &mut counts);

        values.copy_from_slice(&scratch);
    }
}

/// Sorts `values` ascending, in place.
///
/// Accesses the array through a JNI critical section, so each element is read
/// and written once instead of being copied in and out of the JVM. Returns `0`
/// on success, `-1` when the array cannot be accessed, `-2` for a bad length.
/// The array is only written after the sort has completed, so a failure cannot
/// leave it half sorted.
#[no_mangle]
pub extern "system" fn Java_io_github_notdeathlyatall_rustium_nativebridge_NativeKernels_nativeSortInts(
    mut env: JNIEnv,
    _class: JClass,
    values: JIntArray,
) -> jint {
    let len = match env.get_array_length(&values) {
        Ok(len) => len,
        Err(_) => return -1,
    };

    if len < 0 {
        return -2;
    }

    if len < 2 {
        return 0;
    }

    // Critical section: no JNI calls and no blocking until the guard is dropped.
    let mut elements = match unsafe {
        env.get_array_elements_critical(&values, ReleaseMode::CopyBack)
    } {
        Ok(elements) => elements,
        Err(_) => return -1,
    };

    radix_sort(&mut elements);

    0
}
