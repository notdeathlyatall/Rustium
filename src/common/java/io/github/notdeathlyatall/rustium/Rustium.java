package io.github.notdeathlyatall.rustium;

import io.github.notdeathlyatall.rustium.compat.Feature;
import io.github.notdeathlyatall.rustium.compat.RustiumCompat;
import io.github.notdeathlyatall.rustium.log.Log;
import io.github.notdeathlyatall.rustium.nativebridge.NativeKernels;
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
