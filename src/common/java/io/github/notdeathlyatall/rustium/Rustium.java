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
	 * Loads the Rust kernels when the feature is enabled. A failure here is
	 * reported and nothing else: Rustium keeps running on the Java kernel.
	 */
	private static void startNativeKernels() {
		try {
			Feature feature = Feature.NATIVE_KERNELS;

			if (!RustiumCompat.features().isEnabled(feature)) {
				Log.info("Rust acceleration skipped: feature '" + feature.id() + "' is "
					+ RustiumCompat.features().stateOf(feature).description() + ".");
				return;
			}

			NativeKernels.init();
			Log.info("Rust acceleration: " + NativeKernels.status() + ".");
		} catch (Throwable throwable) {
			// Native acceleration is optional; it must never be why a launch fails.
			Log.warn("Rust acceleration could not be started; Rustium will use the Java kernel.", throwable);
		}
	}
}
