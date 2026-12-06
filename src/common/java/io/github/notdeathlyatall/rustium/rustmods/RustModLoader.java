package io.github.notdeathlyatall.rustium.rustmods;

import io.github.notdeathlyatall.rustium.log.Log;
import io.github.notdeathlyatall.rustium.nativebridge.NativeKernels;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Finds, validates and loads third-party Rust mods from a folder.
 *
 * <p>The layout is one manifest and one library per mod, side by side:
 *
 * <pre>
 * config/rustium/rustmods/
 *   hello.json        {"id":"hello", ...}
 *   hello.so          (or .dll / .dylib)
 * </pre>
 *
 * <p>Loading is deliberately boring and never fatal: every mod is handled on its
 * own, a rejected mod gets one log line saying why, and a rejection cannot stop
 * the mods after it from loading or the game from starting. Nothing here writes a
 * file, touches a world or calls into another mod.
 */
public final class RustModLoader {
	private RustModLoader() {
	}

	/** Result of one scan: what loaded and what did not. */
	public static final class Result {
		private final List<RustModManifest> loaded;
		private final List<String> rejected;

		Result(List<RustModManifest> loaded, List<String> rejected) {
			this.loaded = Collections.unmodifiableList(loaded);
			this.rejected = Collections.unmodifiableList(rejected);
		}

		public List<RustModManifest> loaded() {
			return loaded;
		}

		public List<String> rejected() {
			return rejected;
		}
	}

	/**
	 * Loads every mod in {@code directory}.
	 *
	 * <p>A missing directory is not an error: it means the player has not written a
	 * mod yet. Any other failure is reported per mod, never thrown.
	 */
	public static Result load(Path directory) {
		List<RustModManifest> loaded = new ArrayList<RustModManifest>();
		List<String> rejected = new ArrayList<String>();

		if (!Files.isDirectory(directory)) {
			return new Result(loaded, rejected);
		}

		List<Path> manifests = new ArrayList<Path>();
		DirectoryStream<Path> stream = null;

		try {
			stream = Files.newDirectoryStream(directory, "*.json");

			for (Path path : stream) {
				if (Files.isRegularFile(path)) {
					manifests.add(path);
				}
			}
		} catch (Throwable throwable) {
			Log.warn("Could not list " + directory + "; no Rust mods were loaded.", throwable);
			return new Result(loaded, rejected);
		} finally {
			close(stream);
		}

		Collections.sort(manifests);

		for (Path manifestFile : manifests) {
			String fileName = manifestFile.getFileName().toString();

			try {
				Path library = findLibrary(directory, RustModManifest.baseName(fileName));

				if (library == null) {
					rejected.add(fileName + ": no matching library next to it");
					continue;
				}

				RustModManifest manifest = RustModManifest.load(manifestFile, library);
				int status = NativeKernels.loadRustMod(manifest.id(), library.toAbsolutePath().toString());

				if (status != 0) {
					rejected.add(fileName + ": " + NativeKernels.rustModError(status));
					continue;
				}

				loaded.add(manifest);
				Log.info("Loaded Rust mod " + manifest + " from " + library.getFileName() + ".");
			} catch (IllegalArgumentException invalid) {
				rejected.add(fileName + ": " + invalid.getMessage());
			} catch (Throwable throwable) {
				rejected.add(fileName + ": " + throwable.getClass().getSimpleName()
					+ (throwable.getMessage() != null ? ": " + throwable.getMessage() : ""));
			}
		}

		for (String reason : rejected) {
			Log.warn("Skipped Rust mod " + reason + ".");
		}

		return new Result(loaded, rejected);
	}

	/** The library for {@code id} in {@code directory}, or {@code null} if there is none. */
	private static Path findLibrary(Path directory, String id) {
		String[] extensions = { ".so", ".dylib", ".dll" };

		for (int i = 0; i < extensions.length; i++) {
			Path candidate = directory.resolve(id + extensions[i]);

			if (Files.isRegularFile(candidate)) {
				return candidate;
			}
		}

		return null;
	}

	private static void close(DirectoryStream<Path> stream) {
		if (stream == null) {
			return;
		}

		try {
			stream.close();
		} catch (IOException ignored) {
			// Closing a directory listing cannot fail in a way worth reporting.
		}
	}
}
