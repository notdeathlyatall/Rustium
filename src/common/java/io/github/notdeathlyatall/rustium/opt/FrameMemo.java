package io.github.notdeathlyatall.rustium.opt;

/**
 * A cache whose lifetime is exactly one rendered frame.
 *
 * <p>Written for Rustium's render optimisations, which reuse two answers that
 * vanilla recomputes for the same object several times in a frame:
 *
 * <ul>
 *   <li>the pixel width of a piece of text (a name tag measures its background
 *       box and then its text, and the GUI measures the same lines again);</li>
 *   <li>the wrapped lines of a piece of text (a hovered tooltip or a chat line is
 *       re-wrapped to the same width on every frame it is drawn);</li>
 *   <li>the skin of a player (a player's texture, cape layer, elytra layer and
 *       name tag all ask for it separately).</li>
 * </ul>
 *
 * <p>Both are pure functions of their argument for the duration of a frame: the
 * font cannot change its metrics and a player cannot change their skin between
 * two draws of the same frame. Caching them therefore returns the value the
 * caller would have computed anyway — this removes work, never an answer.
 *
 * <p>Keyed by <em>identity</em>, never {@code equals}: the point is to recognise
 * the very same object being asked about again, and an identity check cannot
 * confuse two objects that merely compare equal.
 *
 * <h2>Why it cannot go stale or grow</h2>
 *
 * <p>Every entry is stamped with the frame that wrote it. {@link #beginFrame()}
 * starts a new frame by advancing that stamp, which retires every entry at once:
 * a slot written by an older frame reads as empty, so nothing survives into a
 * frame where the input could have changed and no entry is retained after it
 * stops being useful. Advancing one counter is constant-time, where clearing
 * every slot would cost a write per slot on every frame.
 *
 * <p>{@link #beginFrame()} also records the thread that drew the frame, and every
 * lookup is refused on any other thread. That matters if the hook that marks a
 * frame boundary fails to apply on some target: the caches then never become
 * active and Rustium simply does nothing, instead of serving one frame's answers
 * forever or being touched from two threads at once.
 *
 * <p>Being frame-scoped, this class holds no Minecraft type and needs no game
 * class to test.
 */
public final class FrameMemo {
	/** Returned by {@link #width(Object)} when the width is not cached. */
	public static final int MISS = Integer.MIN_VALUE;

	private static final int WIDTH_CAPACITY = 1024;
	private static final int SKIN_CAPACITY = 256;
	private static final int LINES_CAPACITY = 256;
	private static final int WIDTH_MASK = WIDTH_CAPACITY - 1;
	private static final int SKIN_MASK = SKIN_CAPACITY - 1;
	private static final int LINES_MASK = LINES_CAPACITY - 1;

	private static final Object[] WIDTH_KEYS = new Object[WIDTH_CAPACITY];
	private static final int[] WIDTHS = new int[WIDTH_CAPACITY];
	private static final long[] WIDTH_FRAMES = new long[WIDTH_CAPACITY];
	private static final Object[] SKIN_KEYS = new Object[SKIN_CAPACITY];
	private static final Object[] SKINS = new Object[SKIN_CAPACITY];
	private static final long[] SKIN_FRAMES = new long[SKIN_CAPACITY];
	private static final Object[] LINE_KEYS = new Object[LINES_CAPACITY];
	private static final int[] LINE_WIDTHS = new int[LINES_CAPACITY];
	private static final Object[] LINES = new Object[LINES_CAPACITY];
	private static final long[] LINE_FRAMES = new long[LINES_CAPACITY];

	private static volatile long frame;
	private static volatile Thread frameThread;

	private FrameMemo() {
	}

	/**
	 * Starts a new frame: retires everything the previous one cached and claims the
	 * calling thread as the only one allowed to use the caches.
	 *
	 * <p>Called from the render loop's per-frame entry point, so it is deliberately
	 * two stores: one counter advance retires the whole table, and no slot has to be
	 * touched until it is written again.
	 */
	public static void beginFrame() {
		frame++;
		frameThread = Thread.currentThread();
	}

	/**
	 * Whether the caches may be used right now.
	 *
	 * <p>False until a frame has begun and false on any thread other than the one
	 * that began it, which is what keeps a failed frame hook harmless.
	 */
	public static boolean active() {
		return frameThread == Thread.currentThread();
	}

	/** Cached text width for {@code text}, or {@link #MISS}. */
	public static int width(Object text) {
		if (text == null || !active()) {
			return MISS;
		}

		int index = hash(text) & WIDTH_MASK;

		for (int probe = 0; probe < WIDTH_CAPACITY; probe++) {
			if (WIDTH_FRAMES[index] != frame) {
				return MISS;
			}

			if (WIDTH_KEYS[index] == text) {
				return WIDTHS[index];
			}

			index = (index + 1) & WIDTH_MASK;
		}

		return MISS;
	}

	/** Remembers the width of {@code text} for the rest of this frame. */
	public static void putWidth(Object text, int width) {
		if (text == null || width == MISS || !active()) {
			return;
		}

		int index = hash(text) & WIDTH_MASK;

		for (int probe = 0; probe < WIDTH_CAPACITY; probe++) {
			if (WIDTH_FRAMES[index] != frame || WIDTH_KEYS[index] == text) {
				// Free (or reclaimed) slot, or the same key: write it and stop. The frame
				// is written last so a slot is never visible as current without its value.
				WIDTH_KEYS[index] = text;
				WIDTHS[index] = width;
				WIDTH_FRAMES[index] = frame;
				return;
			}

			index = (index + 1) & WIDTH_MASK;
		}
	}

	/**
	 * Cached wrapped lines for {@code text} at {@code width}, or {@code null}.
	 *
	 * <p>Wrapping walks the text and measures it piece by piece, so the same hovered
	 * tooltip or chat line is re-wrapped every frame it is visible. The width it was
	 * wrapped to is part of the key: the same text wrapped to a different width is a
	 * different answer, and a different width misses instead of returning it.
	 */
	public static Object lines(Object text, int width) {
		if (text == null || !active()) {
			return null;
		}

		int index = hash(text) & LINES_MASK;

		for (int probe = 0; probe < LINES_CAPACITY; probe++) {
			if (LINE_FRAMES[index] != frame) {
				return null;
			}

			if (LINE_KEYS[index] == text) {
				return LINE_WIDTHS[index] == width ? LINES[index] : null;
			}

			index = (index + 1) & LINES_MASK;
		}

		return null;
	}

	/** Remembers the wrapped lines of {@code text} at {@code width} for this frame. */
	public static void putLines(Object text, int width, Object lines) {
		if (text == null || lines == null || !active()) {
			return;
		}

		int index = hash(text) & LINES_MASK;

		for (int probe = 0; probe < LINES_CAPACITY; probe++) {
			if (LINE_FRAMES[index] != frame || LINE_KEYS[index] == text) {
				LINE_KEYS[index] = text;
				LINE_WIDTHS[index] = width;
				LINES[index] = lines;
				LINE_FRAMES[index] = frame;
				return;
			}

			index = (index + 1) & LINES_MASK;
		}
	}

	/** Cached skin for {@code player}, or {@code null}. */
	public static Object skin(Object player) {
		if (player == null || !active()) {
			return null;
		}

		int index = hash(player) & SKIN_MASK;

		for (int probe = 0; probe < SKIN_CAPACITY; probe++) {
			if (SKIN_FRAMES[index] != frame) {
				return null;
			}

			if (SKIN_KEYS[index] == player) {
				return SKINS[index];
			}

			index = (index + 1) & SKIN_MASK;
		}

		return null;
	}

	/** Remembers the skin of {@code player} for the rest of this frame. */
	public static void putSkin(Object player, Object skin) {
		if (player == null || skin == null || !active()) {
			return;
		}

		int index = hash(player) & SKIN_MASK;

		for (int probe = 0; probe < SKIN_CAPACITY; probe++) {
			if (SKIN_FRAMES[index] != frame || SKIN_KEYS[index] == player) {
				SKIN_KEYS[index] = player;
				SKINS[index] = skin;
				SKIN_FRAMES[index] = frame;
				return;
			}

			index = (index + 1) & SKIN_MASK;
		}
	}

	private static int hash(Object key) {
		int code = System.identityHashCode(key);
		// Spread the low bits: identity hashes are already varied, but the table
		// index must not depend on the object's alignment.
		code ^= code >>> 16;
		return code * 0x9E3779B1;
	}
}
