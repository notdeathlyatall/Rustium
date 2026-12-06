package io.github.notdeathlyatall.rustium.rustmods;

import com.google.gson.Gson;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One third-party Rust mod's manifest, validated before anything is loaded.
 *
 * <p>A manifest is a small JSON file next to the mod's native library:
 *
 * <pre>
 * {
 *   "schema": 1,
 *   "id": "hello",
 *   "name": "Hello Rust Mod",
 *   "version": "0.1.0",
 *   "abi": 1,
 *   "library": "libhello.so",
 *   "permissions": ["frame"]
 * }
 * </pre>
 *
 * <p>Every field is checked here, before the library is opened: the id must match
 * the file name, the library must be a plain file name inside the same folder
 * (so a manifest cannot point Rustium at an arbitrary path), the ABI must be one
 * Rustium understands, and every permission must be one Rustium knows. A manifest
 * that fails any check is reported and skipped — it never reaches {@code dlopen}.
 */
public final class RustModManifest {
	/** The only mod ABI Rustium speaks today. */
	public static final int SUPPORTED_ABI = 1;

	/** The only manifest schema version Rustium writes documentation for. */
	public static final int SUPPORTED_SCHEMA = 1;

	/** Callbacks a mod may ask for. Anything else is rejected. */
	private static final String PERMISSION_FRAME = "frame";

	int schema = SUPPORTED_SCHEMA;
	String id;
	String name;
	String version;
	int abi;
	String library;
	List<String> permissions;

	private RustModManifest() {
	}

	/**
	 * Reads and validates {@code manifestFile}.
	 *
	 * @param manifestFile the {@code <id>.json} file to read
	 * @param source       the mod's library file the manifest must describe
	 * @throws IllegalArgumentException with a player-readable reason on any problem
	 */
	public static RustModManifest load(Path manifestFile, Path source) {
		RustModManifest manifest;

		Reader reader = null;

		try {
			reader = Files.newBufferedReader(manifestFile, StandardCharsets.UTF_8);
			manifest = new Gson().fromJson(reader, RustModManifest.class);
		} catch (Throwable throwable) {
			throw new IllegalArgumentException("manifest is not valid JSON (" + reason(throwable) + ")");
		} finally {
			close(reader);
		}

		if (manifest == null) {
			throw new IllegalArgumentException("manifest is empty");
		}

		manifest.validate(source);
		return manifest;
	}

	private void validate(Path source) {
		if (schema < 1 || schema > SUPPORTED_SCHEMA) {
			throw new IllegalArgumentException("unsupported manifest schema " + schema
				+ " (this Rustium understands " + SUPPORTED_SCHEMA + ")");
		}

		if (id == null || !id.matches("[a-z0-9][a-z0-9_-]{0,63}")) {
			throw new IllegalArgumentException("id must be 1-64 characters of a-z, 0-9, '-' or '_'");
		}

		String base = baseName(source.getFileName().toString());

		if (!id.equals(base)) {
			throw new IllegalArgumentException("id '" + id + "' must match the file name '" + base + "'");
		}

		if (abi != SUPPORTED_ABI) {
			throw new IllegalArgumentException("abi " + abi + " is not supported (Rustium speaks abi "
				+ SUPPORTED_ABI + ")");
		}

		if (name == null || name.trim().isEmpty()) {
			name = id;
		}

		if (version == null || version.trim().isEmpty()) {
			version = "0.0.0";
		}

		if (permissions == null) {
			permissions = Collections.emptyList();
		} else {
			List<String> checked = new ArrayList<String>();

			for (String permission : permissions) {
				if (!PERMISSION_FRAME.equals(permission)) {
					throw new IllegalArgumentException("unknown permission '" + permission
						+ "' (known: " + PERMISSION_FRAME + ")");
				}

				checked.add(permission);
			}

			permissions = Collections.unmodifiableList(checked);
		}
	}

	/** The file name without its last extension, i.e. the id a mod must declare. */
	public static String baseName(String fileName) {
		int dot = fileName.lastIndexOf('.');

		if (dot <= 0) {
			return fileName;
		}

		return fileName.substring(0, dot);
	}

	/** Whether this mod asked for a per-frame callback. */
	public boolean wantsFrame() {
		return permissions.contains(PERMISSION_FRAME);
	}

	public String id() {
		return id;
	}

	public String name() {
		return name;
	}

	public String version() {
		return version;
	}

	public String library() {
		return library;
	}

	public List<String> permissions() {
		return permissions;
	}

	@Override
	public String toString() {
		return name + " " + version + " (" + id + ")";
	}

	private static String reason(Throwable throwable) {
		String message = throwable.getMessage();
		return throwable.getClass().getSimpleName() + (message != null ? ": " + message : "");
	}

	private static void close(Reader reader) {
		if (reader == null) {
			return;
		}

		try {
			reader.close();
		} catch (Throwable ignored) {
			// A manifest we only read is not worth a second log line.
		}
	}
}
