package io.github.notdeathlyatall.rustium.rustmods;

import io.github.notdeathlyatall.rustium.compat.Feature;
import io.github.notdeathlyatall.rustium.compat.RustiumCompat;
import io.github.notdeathlyatall.rustium.log.Log;
import io.github.notdeathlyatall.rustium.nativebridge.NativeKernels;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Rustium's host for third-party Rust mods (the {@code rust_mods} feature).
 *
 * <p>This is the only part of Rustium that runs code it did not ship, so it is
 * opt-in, it loads nothing unless the player enabled it, and every failure is
 * contained: a missing folder, a bad manifest or a library that will not open is
 * one log line and no mod, never a crash.
 *
 * <p>What it cannot contain: a native mod that crashes or panics. Once its code
 * runs it is inside the same process with the same privileges, which is why the
 * feature is off by default and why {@code docs/RUST_MODS.md} says so in plain
 * words.
 *
 * <p>Third-party mods are outside Rustium's compatibility guarantees. Rustium
 * itself still never touches draw order or shaders, but a Rust mod is free to.
 */
public final class RustMods {
	private static final Object LOCK = new Object();

	private static boolean bootstrapped;
	private static int loaded;

	private RustMods() {
	}

	/** Loads the mods once, from the first frame. Never throws. */
	public static void load() {
		synchronized (LOCK) {
			if (bootstrapped) {
				return;
			}

			bootstrapped = true;

			try {
				if (!RustiumCompat.features().isEnabled(Feature.RUST_MODS)) {
					Log.info("Rust mods: feature 'rust_mods' is "
						+ RustiumCompat.features().stateOf(Feature.RUST_MODS).description()
						+ "; no third-party Rust mod was loaded.");
					return;
				}

				Path directory = FabricLoader.getInstance().getConfigDir()
					.resolve("rustium")
					.resolve("rustmods");

				RustModLoader.Result result = RustModLoader.load(directory);
				loaded = result.loaded().size();

				if (loaded == 0) {
					Log.info("Rust mods: nothing to load in " + directory
						+ " (see docs/RUST_MODS.md to write one).");
				} else {
					Log.info("Rust mods: " + loaded + " loaded, " + result.rejected().size()
						+ " skipped, from " + directory + ".");
				}
			} catch (Throwable throwable) {
				loaded = 0;
				Log.warn("Rust mods could not be loaded; Rustium continues without them.", throwable);
			}
		}
	}

	/**
	 * Runs every loaded mod's per-frame callback. Called once per frame.
	 *
	 * <p>The first call does the loading, which means a target without a frame hook
	 * never loads a mod at all: nothing is initialised that would never be called.
	 */
	public static void frame() {
		if (!bootstrapped) {
			load();
		}

		if (loaded <= 0) {
			return;
		}

		try {
			NativeKernels.frameRustMods();
		} catch (Throwable throwable) {
			// Stop calling into native mods for the rest of the session rather than
			// repeating a failure sixty times a second.
			loaded = 0;
			Log.warn("A Rust mod failed during its frame callback; Rust mods are stopped for this "
				+ "session. Rustium itself keeps running.", throwable);
		}
	}

	/** Tells every loaded mod to shut down. Best effort, called at exit. */
	public static void shutdown() {
		if (loaded <= 0) {
			return;
		}

		loaded = 0;

		try {
			NativeKernels.shutdownRustMods();
		} catch (Throwable ignored) {
			// Exiting anyway; a native shutdown hook cannot be repaired from here.
		}
	}

	/** How many mods are currently loaded, for the log and for documentation checks. */
	public static int loadedCount() {
		return loaded;
	}
}
