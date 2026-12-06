package io.github.notdeathlyatall.rustium.compat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.notdeathlyatall.rustium.log.Log;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Rustium's own config file: {@code config/rustium.json}.
 *
 * <p>Rules this class follows so a world stays safe:
 * <ul>
 *   <li>it is the only file Rustium ever writes;</li>
 *   <li>it lives in the config directory, never in a save, a chunk or a packet;</li>
 *   <li>it contains nothing but feature on/off switches, so deleting it (or the
 *       whole mod) simply restores vanilla behaviour on the next launch;</li>
 *   <li>a malformed file is reported once and ignored, and is not overwritten,
 *       so a player's hand-written file is never silently destroyed.</li>
 * </ul>
 */
public final class RustiumConfig {
	public static final int SCHEMA_VERSION = 1;
	private static final String FILE_NAME = "rustium.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path path;
	private final Map<String, Boolean> overrides;
	private final boolean needsInitialWrite;

	private RustiumConfig(Path path, Map<String, Boolean> overrides, boolean needsInitialWrite) {
		this.path = path;
		this.overrides = overrides;
		this.needsInitialWrite = needsInitialWrite;
	}

	public static RustiumConfig load() {
		Path path = configPath();
		Map<String, Boolean> overrides = new LinkedHashMap<String, Boolean>();
		boolean needsWrite = false;

		if (path == null) {
			Log.warn("No config directory is available; Rustium is using built-in defaults.");
			return new RustiumConfig(null, overrides, false);
		}

		if (!Files.isRegularFile(path)) {
			RustiumConfig config = new RustiumConfig(path, overrides, true);
			config.save();
			return config;
		}

		Reader reader = null;

		try {
			reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
			JsonElement root = new JsonParser().parse(reader);
			ConfigData data = GSON.fromJson(root, ConfigData.class);

			if (data == null) {
				Log.warn("Config " + FILE_NAME + " is empty; using defaults and leaving the file untouched.");
				return new RustiumConfig(path, overrides, false);
			}

			if (data.features != null) {
				for (Map.Entry<String, Boolean> entry : data.features.entrySet()) {
					if (entry.getKey() != null && entry.getValue() != null) {
						overrides.put(entry.getKey(), entry.getValue());
					}
				}
			}

			if (data.schema < SCHEMA_VERSION) {
				needsWrite = true;
			}
		} catch (Throwable throwable) {
			Log.warn("Could not read " + FILE_NAME + "; using defaults and leaving the file untouched. "
				+ "Delete it to let Rustium write a fresh one.", throwable);
		} finally {
			close(reader);
		}

		return new RustiumConfig(path, overrides, needsWrite);
	}

	/** True only when the player explicitly set this feature to {@code false}. */
	public boolean isDisabled(String featureId) {
		Boolean value = overrides.get(featureId);
		return value != null && !value.booleanValue();
	}

	/** True only when the player explicitly set this feature to {@code true}. */
	public boolean isEnabled(String featureId) {
		Boolean value = overrides.get(featureId);
		return value != null && value.booleanValue();
	}

	/** Writes the current file, atomically where the filesystem allows it. */
	public void save() {
		if (path == null) {
			return;
		}

		ConfigData data = new ConfigData();
		data.schema = SCHEMA_VERSION;
		data.note = "Rustium settings. Delete this file (or the mod) at any time; your worlds are untouched.";
		data.features = overrides;

		Writer writer = null;
		Path temporary = null;

		try {
			Files.createDirectories(path.getParent());
			temporary = path.resolveSibling(FILE_NAME + ".tmp");
			writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8);
			GSON.toJson(data, writer);
			writer.close();
			writer = null;

			try {
				Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException unsupported) {
				Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
			}
			temporary = null;
		} catch (Throwable throwable) {
			Log.warn("Could not write " + FILE_NAME + "; Rustium keeps running with its defaults.", throwable);
		} finally {
			close(writer);

			if (temporary != null) {
				try {
					Files.deleteIfExists(temporary);
				} catch (Throwable ignored) {
					// Nothing useful to do about a leftover temp file.
				}
			}
		}
	}

	private static Path configPath() {
		try {
			return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
		} catch (Throwable throwable) {
			Log.warn("Could not locate the config directory.", throwable);
			return null;
		}
	}

	private static void close(java.io.Closeable closeable) {
		if (closeable == null) {
			return;
		}

		try {
			closeable.close();
		} catch (Throwable ignored) {
			// Closing a file we only read is not worth a second log line.
		}
	}

	/** Serialised shape of {@code rustium.json}; kept tiny and additive-only. */
	static final class ConfigData {
		int schema = SCHEMA_VERSION;
		String note;
		Map<String, Boolean> features = new LinkedHashMap<String, Boolean>();
	}
}
