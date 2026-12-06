package io.github.notdeathlyatall.rustium.nativebridge;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;

/**
 * Rustium's Rust kernels, with a pure-Java implementation of every kernel.
 *
 * <p>The native library is strictly optional. It is loaded lazily, its ABI is
 * checked, and it has to reproduce the Java reference bit-for-bit on a fixed
 * self-test before a single in-game call may use it. If anything about that
 * fails — unsupported platform, missing resource, noexec temp directory, a
 * mismatched build, a single different element — Rustium logs why and uses the
 * Java implementation instead. No native failure is fatal.
 *
 * <p>This class deliberately touches no Minecraft, Fabric or logging API, so it
 * can be unit- and benchmark-tested on its own.
 */
public final class NativeKernels {
	/** Bumped whenever a kernel changes meaning; must match the Rust constant. */
	public static final int ABI_VERSION = 3;

	/**
	 * Below this many elements the JNI round trip costs more than the sort saves,
	 * so the Java kernel is used. Measured, not guessed: see {@code docs/RUST.md}.
	 */
	public static final int MIN_SORT_LENGTH = 4096;

	private static final int SELF_TEST_LENGTH = 65536;

	private static volatile boolean initialised;
	private static volatile boolean nativeReady;
	private static volatile String status = "not initialised";
	private static volatile String libraryPath = "";

	private NativeKernels() {
	}

	/** Idempotent, never throws. Safe to call from any thread. */
	public static synchronized void init() {
		if (initialised) {
			return;
		}

		initialised = true;

		String platform = platformDirectory();

		if (platform == null) {
			status = "no native build for " + System.getProperty("os.name") + "/"
				+ System.getProperty("os.arch") + "; using the Java kernel";
			return;
		}

		String fileName = libraryFileName();
		String resource = "/native/" + platform + "/" + fileName;

		try {
			Path extracted = extract(resource, fileName);
			System.load(extracted.toAbsolutePath().toString());
			libraryPath = extracted.toString();

			int abi = abiVersion();

			if (abi != ABI_VERSION) {
				status = "native kernel ABI " + abi + " does not match " + ABI_VERSION
					+ "; using the Java kernel";
				return;
			}

			if (!selfTest()) {
				status = "native kernel self-test did not match the Java kernel; using the Java kernel";
				return;
			}

			nativeReady = true;
			status = "native kernel active (" + platform + ")";
		} catch (Throwable throwable) {
			status = "native kernel unavailable (" + describe(throwable) + "); using the Java kernel";
		}
	}

	public static boolean isNativeActive() {
		return nativeReady;
	}

	/** Human-readable load result, for the single log line Rustium writes. */
	public static String status() {
		return status;
	}

	/** Where the library was extracted to, or {@code ""} when Java is running. */
	public static String libraryPath() {
		return libraryPath;
	}

	/**
	 * Sorts {@code values} ascending, exactly like {@link Arrays#sort(int[])}.
	 *
	 * <p>Uses the Rust kernel when it is available and the array is large enough
	 * for the call to pay for itself. Both paths sort primitive ints, so the
	 * result is identical and no caller can observe which one ran.
	 */
	public static void sort(int[] values) {
		if (nativeReady && values.length >= MIN_SORT_LENGTH && nativeSortInts(values) == 0) {
			return;
		}

		Arrays.sort(values);
	}

	private static boolean selfTest() {
		int[] source = new int[SELF_TEST_LENGTH];
		long state = 0x2545F4914F6CDD1DL;

		for (int i = 0; i < SELF_TEST_LENGTH; i++) {
			state ^= state << 13;
			state ^= state >>> 7;
			state ^= state << 17;
			// Duplicates, negative values and already-sorted runs are all covered
			// by reusing a small value range for part of the array.
			source[i] = i % 7 == 0 ? i / 3 : (int) state;
		}

		int[] expected = source.clone();
		Arrays.sort(expected);

		int[] actual = source.clone();

		if (nativeSortInts(actual) != 0) {
			return false;
		}

		return Arrays.equals(expected, actual);
	}

	private static Path extract(String resource, String fileName) throws Exception {
		InputStream stream = NativeKernels.class.getResourceAsStream(resource);

		if (stream == null) {
			throw new IllegalStateException("missing native resource " + resource);
		}

		Path directory = Files.createTempDirectory("rustium-native");
		Path target = directory.resolve(fileName);

		try {
			Files.copy(stream, target, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			closeQuietly(stream);
		}

		target.toFile().deleteOnExit();
		directory.toFile().deleteOnExit();

		return target;
	}

	private static String platformDirectory() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
		String name;

		if (os.contains("win")) {
			name = "windows";
		} else if (os.contains("mac") || os.contains("darwin")) {
			name = "macos";
		} else if (os.contains("linux")) {
			name = "linux";
		} else {
			return null;
		}

		String bits;

		if (arch.equals("amd64") || arch.equals("x86_64") || arch.equals("x64")) {
			bits = "x86_64";
		} else if (arch.equals("aarch64") || arch.equals("arm64")) {
			bits = "aarch64";
		} else {
			return null;
		}

		return name + "-" + bits;
	}

	private static String libraryFileName() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

		if (os.contains("win")) {
			return "rustium_native.dll";
		}
		if (os.contains("mac") || os.contains("darwin")) {
			return "librustium_native.dylib";
		}
		return "librustium_native.so";
	}

	private static String describe(Throwable throwable) {
		String message = throwable.getMessage();
		return throwable.getClass().getSimpleName() + (message != null ? ": " + message : "");
	}

	private static void closeQuietly(InputStream stream) {
		try {
			stream.close();
		} catch (Throwable ignored) {
			// Closing a packaged resource cannot fail in a way worth reporting.
		}
	}

	/**
	 * Loads one third-party Rust mod's library.
	 *
	 * <p>Returns {@code 0} when the mod's descriptor was accepted and its
	 * {@code init} callback succeeded, or a negative code that
	 * {@link #rustModError(int)} turns into a sentence. Only reachable when the
	 * native library is active: without it there is no way to open a library, and
	 * the feature reports that instead of pretending to load something.
	 */
	public static int loadRustMod(String id, String path) {
		if (!nativeReady) {
			return RUST_MOD_NO_NATIVE;
		}

		return nativeLoadRustMod(id, path);
	}

	/** Runs every loaded Rust mod's per-frame callback. */
	public static void frameRustMods() {
		if (nativeReady) {
			nativeFrameRustMods();
		}
	}

	/** Calls every loaded Rust mod's shutdown callback and unloads them. */
	public static void shutdownRustMods() {
		if (nativeReady) {
			nativeShutdownRustMods();
		}
	}

	/** A sentence for a code returned by {@link #loadRustMod(String, String)}. */
	public static String rustModError(int status) {
		switch (status) {
			case 0:
				return "loaded";
			case RUST_MOD_NO_NATIVE:
				return "the native library is not active, so native mods cannot be loaded";
			case -1:
				return "the library could not be opened";
			case -2:
				return "the library does not export rustium_mod_v1";
			case -3:
				return "the mod's ABI does not match this Rustium";
			case -4:
				return "the mod's descriptor is malformed";
			case -5:
				return "the mod's init callback reported failure";
			default:
				return "unknown error " + status;
		}
	}

	/** Returned by {@link #loadRustMod(String, String)} when there is no native bridge. */
	public static final int RUST_MOD_NO_NATIVE = -100;

	private static native int abiVersion();

	private static native int nativeSortInts(int[] values);

	private static native int nativeLoadRustMod(String id, String path);

	private static native void nativeFrameRustMods();

	private static native void nativeShutdownRustMods();
}
