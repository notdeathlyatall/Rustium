package io.github.notdeathlyatall.rustium.compat;

import io.github.notdeathlyatall.rustium.log.Log;
import java.util.Map;

/**
 * The only place where Rustium decides what it is allowed to touch.
 *
 * <p>Called once from the mod entrypoint and once from the mixin config plugin
 * (whichever happens first). Bootstrap is idempotent, never throws, and on any
 * failure falls back to "every optional feature off", which is the state that
 * cannot conflict with anything.
 */
public final class RustiumCompat {
	private static final String MIXIN_PACKAGE = "io.github.notdeathlyatall.rustium.mixin.";
	private static final Object LOCK = new Object();

	private static volatile FeatureRegistry features = FeatureRegistry.allDisabled();
	private static volatile boolean bootstrapped;

	private RustiumCompat() {
	}

	public static void bootstrap() {
		synchronized (LOCK) {
			if (bootstrapped) {
				return;
			}
			bootstrapped = true;
		}

		try {
			InstalledMods mods = InstalledMods.detect();
			RustiumConfig config = RustiumConfig.load();
			FeatureRegistry resolved = FeatureRegistry.resolve(config, mods);
			features = resolved;
			report(mods, resolved);
		} catch (Throwable throwable) {
			features = FeatureRegistry.allDisabled();
			Log.error("Rustium compatibility setup failed. All optional Rustium features are disabled for this "
				+ "session; the game keeps running normally. Please report this log line.", throwable);
		}
	}

	/** The resolved feature states for this launch. */
	public static FeatureRegistry features() {
		return features;
	}

	/**
	 * Gate used by {@link RustiumMixinPlugin} for every Rustium mixin.
	 *
	 * <p>Mixins live under {@code ...rustium.mixin.<feature id>} so a disabled
	 * feature can be skipped before Mixin touches a single class. Mixins outside
	 * that layout are Rustium's compatibility-neutral core and always apply.
	 */
	public static boolean shouldApplyMixin(String mixinClassName) {
		try {
			Feature feature = featureOf(mixinClassName);

			if (feature == null) {
				return true;
			}

			boolean enabled = features.isEnabled(feature);

			if (!enabled) {
				Log.info("Skipping mixin " + mixinClassName + ": feature '" + feature.id() + "' is "
					+ features.stateOf(feature).description() + ".");
			}

			return enabled;
		} catch (Throwable throwable) {
			// A gate must never be the reason a game fails to start.
			Log.warn("Could not evaluate mixin " + mixinClassName + "; skipping it to stay safe.", throwable);
			return false;
		}
	}

	private static Feature featureOf(String mixinClassName) {
		if (mixinClassName == null) {
			return null;
		}

		for (Feature feature : Feature.values()) {
			if (mixinClassName.startsWith(MIXIN_PACKAGE + feature.id() + ".")) {
				return feature;
			}
		}

		return null;
	}

	private static void report(InstalledMods mods, FeatureRegistry resolved) {
		Log.info("Compatibility scan: " + mods.all().size() + " mods installed.");

		for (String modId : ModIds.watched()) {
			if (mods.isLoaded(modId)) {
				Log.info("Detected " + ModIds.friendlyName(modId) + " " + mods.versionOf(modId) + ".");
			}
		}

		for (Map.Entry<Feature, String> conflict : resolved.conflictNotes().entrySet()) {
			Feature feature = conflict.getKey();
			Log.info("Detected " + conflict.getValue() + " -> Rustium feature '" + feature.id()
				+ "' (" + feature.displayName() + ") auto-disabled: that mod already optimises this.");
		}

		for (Map.Entry<Feature, FeatureState> state : resolved.states().entrySet()) {
			if (state.getValue() == FeatureState.DISABLED_BY_CONFIG) {
				if (state.getKey().enabledByDefault()) {
					Log.info("Rustium feature '" + state.getKey().id() + "' disabled in config/rustium.json.");
				} else {
					Log.info("Rustium feature '" + state.getKey().id() + "' is opt-in and not enabled in "
						+ "config/rustium.json; set it to true to use it.");
				}
			}
		}

		Log.info("Rustium features enabled: " + resolved.enabledCount() + "/" + Feature.values().length + ".");

		if (resolved.enabledCount() == 0) {
			Log.info("No Rustium feature is active. Rustium will not hook anything this session.");
		}
	}
}
