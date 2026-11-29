package io.github.notdeathlyatall.rustium.compat;

import io.github.notdeathlyatall.rustium.log.Log;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * A read-only snapshot of the mods installed in this instance.
 *
 * <p>Detection can never take the game down: if the loader API misbehaves (a
 * broken mod, an unusual launch setup, a loader fork), the snapshot is simply
 * empty, which makes Rustium treat every optional feature as "unknown, keep the
 * conservative default" instead of crashing.
 */
public final class InstalledMods {
	private final Map<String, String> versions;

	private InstalledMods(Map<String, String> versions) {
		this.versions = versions;
	}

	public static InstalledMods detect() {
		Map<String, String> found = new TreeMap<String, String>();

		try {
			for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
				String id = container.getMetadata().getId();
				String version = container.getMetadata().getVersion().getFriendlyString();
				found.put(id, version);
			}
		} catch (Throwable throwable) {
			Log.warn("Could not read the installed mod list. Rustium will keep its safe defaults.", throwable);
		}

		return new InstalledMods(Collections.unmodifiableMap(found));
	}

	public boolean isLoaded(String modId) {
		return versions.containsKey(modId);
	}

	/** The installed version, or {@code null} when the mod is absent. */
	public String versionOf(String modId) {
		return versions.get(modId);
	}

	public Map<String, String> all() {
		return versions;
	}
}
