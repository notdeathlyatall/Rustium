package io.github.notdeathlyatall.rustium;

import io.github.notdeathlyatall.rustium.compat.Feature;
import io.github.notdeathlyatall.rustium.compat.RustiumCompat;
import io.github.notdeathlyatall.rustium.log.Log;
import io.github.notdeathlyatall.rustium.nativebridge.NativeKernels;
import io.github.notdeathlyatall.rustium.rustmods.RustMods;
import net.fabricmc.api.ModInitializer;

/**
 * Rustium entrypoint.
 *
 * <p>All compatibility decisions happen exactly once, here, before any Rustium
 * mixin is applied. Nothing in this class (or anywhere else in Rustium) writes
 * to a world save, a chunk, a packet or another mod's files.
 */
public final class Rustium implements ModInitializer {
	public static final String MOD_ID = "rustium";

	@Override
	public void onInitialize() {
		RustiumCompat.bootstrap();
		startNativeKernels();
		startRustMods();
	}

	/**
	 * Arranges the third-party Rust mods' shutdown.
	 *
	 * <p>The mods themselves load on the first rendered frame, not here: a target
	 * without a frame hook then never initialises a mod it could never call. The
	 * shutdown hook is registered unconditionally because it is a no-op when nothing
	 * loaded.
	 */
	private static void startRustMods() {
		try {
			Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
				@Override
				public void run() {
					RustMods.shutdown();
				}
			}, "rustium-rustmods-shutdown"));
		} catch (Throwable throwable) {
			// Third-party mods must never be the reason a launch fails.
			Log.warn("Rust mods could not register their shutdown; Rustium continues.", throwable);
		}
	}

	/**
	 * Starts the Rust kernels when the feature is enabled. A failure here is
	 * reported and nothing else: Rustium keeps running on the Java kernel.
	 *
	 * <p>The load itself runs off the launch thread (see
	 * {@link #startNativeKernelsInBackground()}) unless third-party Rust mods are
	 * enabled, because those need the library before the first frame.
	 */
	private static void startNativeKernels() {
		try {
			Feature feature = Feature.NATIVE_KERNELS;

			if (!RustiumCompat.features().isEnabled(feature)) {
				Log.info("Rust acceleration skipped: feature '" + feature.id() + "' is "
					+ RustiumCompat.features().stateOf(feature).description() + ".");
				return;
			}

			if (RustiumCompat.features().isEnabled(Feature.RUST_MODS)) {
				// Rust mods must exist before the first frame, so the library is loaded
				// here rather than waited for later.
				NativeKernels.init();
				Log.info("Rust acceleration: " + NativeKernels.status() + ".");
				return;
			}

			startNativeKernelsInBackground();
		} catch (Throwable throwable) {
			// Native acceleration is optional; it must never be why a launch fails.
			Log.warn("Rust acceleration could not be started; Rustium will use the Java kernel.", throwable);
		}
	}

	/**
	 * Loads the native library on a low-priority daemon thread.
	 *
	 * <p>Loading is not free: the library is written out of the jar into a temporary
	 * directory, mapped into the process, and then used once to sort a 65 536-element
	 * array so Rustium can prove it agrees with the Java kernel. None of that is
	 * needed to reach the title screen, and the kernel is first used during play, so
	 * it is done here instead of on the launch thread.
	 *
	 * <p>Until the thread finishes, {@link NativeKernels#sort(int[])} uses the Java
	 * kernel, which returns the identical result — the only difference is that a very
	 * large sort in the first moment of play runs in Java. If the load fails, the
	 * message says why and the Java kernel stays in use.
	 */
	private static void startNativeKernelsInBackground() {
		Thread loader = new Thread(new Runnable() {
			@Override
			public void run() {
				try {
					NativeKernels.init();
					Log.info("Rust acceleration: " + NativeKernels.status() + ".");
				} catch (Throwable throwable) {
					Log.warn("Rust acceleration could not be loaded; Rustium will use the Java kernel.", throwable);
				}
			}
		}, "rustium-native-loader");

		loader.setDaemon(true);
		loader.setPriority(Thread.MIN_PRIORITY);
		loader.start();
	}
}
