package io.github.notdeathlyatall.rustium.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The resolved state of every Rustium feature for this launch.
 *
 * <p>Resolution order, highest priority first:
 * <ol>
 *   <li>a mod that already does this job is installed &rarr; feature off;</li>
 *   <li>the player disabled it in the config &rarr; feature off;</li>
 *   <li>otherwise &rarr; feature on.</li>
 * </ol>
 * Compatibility always wins over a config value: asking for a feature does not
 * override a conflict, because running two implementations of the same hook is
 * exactly what this mod refuses to do.
 */
public final class FeatureRegistry {
	private final Map<Feature, FeatureState> states;
	private final Map<Feature, String> conflictNotes;

	private FeatureRegistry(Map<Feature, FeatureState> states, Map<Feature, String> conflictNotes) {
		this.states = states;
		this.conflictNotes = conflictNotes;
	}

	public static FeatureRegistry resolve(RustiumConfig config, InstalledMods mods) {
		Map<Feature, FeatureState> states = new EnumMap<Feature, FeatureState>(Feature.class);
		Map<Feature, String> notes = new EnumMap<Feature, String>(Feature.class);

		for (Feature feature : Feature.values()) {
			List<String> present = new ArrayList<String>();

			for (String modId : feature.conflicts()) {
				if (mods.isLoaded(modId)) {
					present.add(ModIds.friendlyName(modId) + " " + mods.versionOf(modId));
				}
			}

			if (!present.isEmpty()) {
				states.put(feature, FeatureState.DISABLED_BY_CONFLICT);
				notes.put(feature, join(present));
			} else if (config.isDisabled(feature.id())) {
				states.put(feature, FeatureState.DISABLED_BY_CONFIG);
			} else if (!feature.enabledByDefault() && !config.isEnabled(feature.id())) {
				// Opt-in features run code Rustium did not write; silence means off.
				states.put(feature, FeatureState.DISABLED_BY_CONFIG);
			} else {
				states.put(feature, FeatureState.ENABLED);
			}
		}

		return new FeatureRegistry(Collections.unmodifiableMap(states), Collections.unmodifiableMap(notes));
	}

	/** Every feature off; used when compatibility setup itself failed. */
	public static FeatureRegistry allDisabled() {
		Map<Feature, FeatureState> states = new EnumMap<Feature, FeatureState>(Feature.class);

		for (Feature feature : Feature.values()) {
			states.put(feature, FeatureState.DISABLED_AFTER_FAILURE);
		}

		return new FeatureRegistry(Collections.unmodifiableMap(states), Collections.<Feature, String>emptyMap());
	}

	public boolean isEnabled(Feature feature) {
		return stateOf(feature).isEnabled();
	}

	public FeatureState stateOf(Feature feature) {
		FeatureState state = states.get(feature);
		return state != null ? state : FeatureState.DISABLED_AFTER_FAILURE;
	}

	public Map<Feature, FeatureState> states() {
		return states;
	}

	/** The mods that caused a conflict, keyed by feature, for log/issue reports. */
	public Map<Feature, String> conflictNotes() {
		return conflictNotes;
	}

	public int enabledCount() {
		int count = 0;

		for (FeatureState state : states.values()) {
			if (state.isEnabled()) {
				count++;
			}
		}

		return count;
	}

	private static String join(List<String> parts) {
		StringBuilder builder = new StringBuilder();

		for (int i = 0; i < parts.size(); i++) {
			if (i > 0) {
				builder.append(", ");
			}
			builder.append(parts.get(i));
		}

		return builder.toString();
	}
}
