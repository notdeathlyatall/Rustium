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

	/** Chunk meshing and draw submission. */
	CHUNK_RENDER_PIPELINE("chunk_render_pipeline", "chunk rendering", new String[] {ModIds.SODIUM, ModIds.IRIS}),

	/** Data layout and allocation strategy for long-lived world objects. */
	OBJECT_MEMORY_LAYOUT("object_memory_layout", "object memory layout", new String[] {ModIds.FERRITECORE}),

	/** Packet encoding/decoding and connection handling. */
	NETWORK_PIPELINE("network_pipeline", "network pipeline", new String[] {ModIds.KRYPTON}),

	/** Redstone/wire update ordering. */
	REDSTONE_UPDATES("redstone_updates", "redstone update ordering", new String[] {ModIds.ALTERNATE_CURRENT}),

	/** Client-side entity visibility checks. */
	ENTITY_RENDER_CULLING("entity_render_culling", "entity render culling", new String[] {ModIds.ENTITYCULLING});

	private final String id;
	private final String displayName;
	private final String[] conflicts;

	Feature(String id, String displayName, String[] conflicts) {
		this.id = id;
		this.displayName = displayName;
		this.conflicts = conflicts;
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
