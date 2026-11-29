package io.github.notdeathlyatall.rustium;

import io.github.notdeathlyatall.rustium.compat.RustiumCompat;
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
	}
}
