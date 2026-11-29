package io.github.notdeathlyatall.rustium.opt;

/**
 * Throttles the "can I merge with a neighbour?" scan that every dropped item
 * runs on every tick.
 *
 * <p>That scan is the reason a large pile of dropped items costs more than the
 * items' own physics: each item asks its level for every item entity in a box
 * around itself, so {@code n} items cost {@code n} queries per tick and each
 * query walks everything in the surrounding entity sections.
 *
 * <p>The scan only ever <em>combines</em> stacks; it never moves, ages, despawns,
 * damages or saves anything. So running it for a quarter of the population per
 * tick — a rotating quarter, so every item is visited once every
 * {@link #INTERVAL} ticks — leaves the resulting stacks and their contents
 * identical and only moves the tick on which two stacks combine by at most
 * {@code INTERVAL - 1}. Nothing else in the item's tick is skipped.
 *
 * <p>This class holds no Minecraft types, so it is exercised directly by the
 * self-check in {@code docs/COMPATIBILITY.md}'s unit notes.
 */
public final class ItemMergeThrottle {
	/** How many ticks may pass between two merge scans of the same item. */
	public static final int INTERVAL = 4;

	private static final int MASK = INTERVAL - 1;

	/**
	 * Rotating cursor shared by all item entities. Item ticks are single
	 * threaded, and a lost increment on another thread would only cost one extra
	 * or one skipped scan, which is why this is a plain field rather than an
	 * atomic.
	 */
	private static int cursor;

	private ItemMergeThrottle() {
	}

	/** {@code true} when this call is the one that should perform a merge scan. */
	public static boolean shouldScan() {
		return (cursor++ & MASK) == 0;
	}

	/** Number of scans skipped so far this session, for the startup log. */
	public static void reset() {
		cursor = 0;
	}
}
