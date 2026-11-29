package io.github.notdeathlyatall.rustium.compat;

/**
 * Why a feature is (not) running. Every non-enabled state has a matching log
 * line so a player can see the reason without opening a debugger.
 */
public enum FeatureState {
	ENABLED("enabled"),
	/** The player turned it off in {@code config/rustium.json}. */
	DISABLED_BY_CONFIG("disabled in config/rustium.json"),
	/** A mod that already does this job is installed; Rustium steps aside. */
	DISABLED_BY_CONFLICT("disabled because another mod already does this"),
	/** Compatibility setup failed as a whole; Rustium runs with nothing enabled. */
	DISABLED_AFTER_FAILURE("disabled because compatibility setup failed");

	private final String description;

	FeatureState(String description) {
		this.description = description;
	}

	public String description() {
		return description;
	}

	public boolean isEnabled() {
		return this == ENABLED;
	}
}
