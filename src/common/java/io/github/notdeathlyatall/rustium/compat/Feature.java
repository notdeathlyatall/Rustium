package io.github.notdeathlyatall.rustium.compat;

/**
 * One independently switchable area of Rustium.
 *
 * <p>A feature owns at most one mixin package
 * ({@code io.github.notdeathlyatall.rustium.mixin.<id>}). Keeping the feature id
 * and the mixin package name identical is what lets
 * {@link RustiumMixinPlugin} skip exactly that package when the feature is off.
 */
public enum Feature {
	/**
	 * The Rust kernels in {@code io.github.notdeathlyatall.rustium.nativebridge}.
	 *
	 * <p>Has no counterpart mod: it is Rustium's own native library, and it falls
	 * back to the identical Java implementation whenever it cannot be loaded.
	 */
	NATIVE_KERNELS("native_kernels", "native (Rust) kernels", new String[0]),

	/** Server-side tick loops and entity/mob ticking. */
	SERVER_TICK_OPTIMIZATIONS("server_tick_optimizations", "server tick loops", new String[] {ModIds.LITHIUM}),

	/**
	 * Dropped-item merging: the neighbour scan every item runs each tick.
	 *
	 * <p>Lithium already restructures entity ticking, so Rustium leaves items
	 * alone when it is installed.
	 */
	ITEM_ENTITY_OPTIMIZATIONS("item_entity_optimizations", "dropped item merging", new String[] {ModIds.LITHIUM}),

	/**
	 * Explosion block scanning: TNT, end crystals, beds, anchors and every other
	 * blast. Lithium ships its own explosion work, so it wins when present.
	 */
	EXPLOSION_OPTIMIZATIONS("explosion_optimizations", "explosion block scanning", new String[] {ModIds.LITHIUM}),

	/** World generation and chunk population. */
	CHUNK_GENERATION("chunk_generation", "chunk generation", new String[] {ModIds.C2ME}),

	/** Light engine work (sky/block light propagation). */
	LIGHTING_ENGINE("lighting_engine", "lighting engine", new String[] {ModIds.STARLIGHT, ModIds.SCALABLELUX}),

	/**
	 * Chunk meshing and draw submission.
	 *
	 * <p>VulkanMod replaces the whole renderer, so it owns this job just as Sodium
	 * and Iris do.
	 */
	CHUNK_RENDER_PIPELINE("chunk_render_pipeline", "chunk rendering", new String[] {ModIds.SODIUM, ModIds.IRIS, ModIds.VULKANMOD}),

	/** Data layout and allocation strategy for long-lived world objects. */
	OBJECT_MEMORY_LAYOUT("object_memory_layout", "object memory layout", new String[] {ModIds.FERRITECORE}),

	/** Packet encoding/decoding and connection handling. */
	NETWORK_PIPELINE("network_pipeline", "network pipeline", new String[] {ModIds.KRYPTON}),

	/** Redstone/wire update ordering. */
	REDSTONE_UPDATES("redstone_updates", "redstone update ordering", new String[] {ModIds.ALTERNATE_CURRENT}),

	/** Client-side entity visibility checks. */
	ENTITY_RENDER_CULLING("entity_render_culling", "entity render culling", new String[] {ModIds.ENTITYCULLING}),

	/**
	 * Repeated per-frame answers in the entity render path: text measurements
	 * (name tags, chat, list overlays) and player skin lookups (body, cape,
	 * elytra). Frame-scoped, so nothing can outlive the frame that produced it.
	 *
	 * <p>No counterpart mod does this job: the render mods on Rustium's list own
	 * draw submission, culling and chunk meshing, and Rustium still never touches
	 * draw order, shaders or GPU state here.
	 */
	RENDER_OPTIMIZATIONS("render_optimizations", "name tag text and player skin reuse", new String[0]),

	/**
	 * Third-party mods written in Rust and loaded from {@code config/rustium/rustmods}.
	 *
	 * <p>Opt-in, because loading a native library runs arbitrary code with the
	 * game's privileges. It has no counterpart mod to defer to: the point is that
	 * Rustium hosts these mods itself. They are deliberately outside Rustium's
	 * compatibility guarantees — a third-party Rust mod may draw, may touch GPU
	 * state and may break Iris or VulkanMod, because it is not Rustium that does
	 * those things.
	 */
	RUST_MODS("rust_mods", "third-party Rust mods", new String[0], false);

	private final String id;
	private final String displayName;
	private final String[] conflicts;
	private final boolean enabledByDefault;

	Feature(String id, String displayName, String[] conflicts) {
		this(id, displayName, conflicts, true);
	}

	Feature(String id, String displayName, String[] conflicts, boolean enabledByDefault) {
		this.id = id;
		this.displayName = displayName;
		this.conflicts = conflicts;
		this.enabledByDefault = enabledByDefault;
	}

	/**
	 * Whether this feature is on when the config says nothing about it.
	 *
	 * <p>Everything is on by default except features that run code Rustium did not
	 * write, which a player has to ask for explicitly.
	 */
	public boolean enabledByDefault() {
		return enabledByDefault;
	}

	public String id() {
		return id;
	}

	public String displayName() {
		return displayName;
	}

	/** Mod ids whose presence means Rustium must leave this job to them. */
	public String[] conflicts() {
		return conflicts.clone();
	}

	
}
