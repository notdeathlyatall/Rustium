package io.github.notdeathlyatall.rustium.compat;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mod ids Rustium knows about and deliberately shares work with.
 *
 * <p>Ids are the Fabric mod ids (the {@code id} field of {@code fabric.mod.json}),
 * never the display name, so a renamed jar or a fork still gets detected.
 */
public final class ModIds {
	public static final String SODIUM = "sodium";
	public static final String LITHIUM = "lithium";
	public static final String IRIS = "iris";
	public static final String FERRITECORE = "ferritecore";
	public static final String C2ME = "c2me";
	public static final String STARLIGHT = "starlight";
	public static final String SCALABLELUX = "scalablelux";
	public static final String KRYPTON = "krypton";
	public static final String ALTERNATE_CURRENT = "alternate_current";
	public static final String ENTITYCULLING = "entityculling";
	public static final String VULKANMOD = "vulkanmod";

	private static final Map<String, String> FRIENDLY_NAMES;
	private static final List<String> WATCHED;

	static {
		Map<String, String> names = new LinkedHashMap<String, String>();
		names.put(SODIUM, "Sodium");
		names.put(LITHIUM, "Lithium");
		names.put(IRIS, "Iris");
		names.put(FERRITECORE, "FerriteCore");
		names.put(C2ME, "C2ME");
		names.put(STARLIGHT, "Starlight");
		names.put(SCALABLELUX, "ScalableLux");
		names.put(KRYPTON, "Krypton");
		names.put(ALTERNATE_CURRENT, "Alternate Current");
		names.put(ENTITYCULLING, "Entity Culling");
		names.put(VULKANMOD, "VulkanMod");
		FRIENDLY_NAMES = Collections.unmodifiableMap(names);
		WATCHED = Collections.unmodifiableList(Arrays.asList(
			SODIUM, LITHIUM, IRIS, FERRITECORE, C2ME,
			STARLIGHT, SCALABLELUX, KRYPTON, ALTERNATE_CURRENT, ENTITYCULLING, VULKANMOD
		));
	}

	private ModIds() {
	}

	/** Human-readable name for a watched mod id, or the id itself for unknown mods. */
	public static String friendlyName(String modId) {
		String name = FRIENDLY_NAMES.get(modId);
		return name != null ? name : modId;
	}

	/** The mods Rustium checks on every startup, in log order. */
	public static List<String> watched() {
		return WATCHED;
	}
}
