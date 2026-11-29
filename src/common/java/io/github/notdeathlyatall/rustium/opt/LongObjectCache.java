package io.github.notdeathlyatall.rustium.opt;

import java.util.Arrays;

/**
 * A small open-addressing map from packed block positions to objects.
 *
 * <p>Written for Rustium's per-explosion block cache: it is allocated once per
 * thread, cleared between explosions, and never touched from another thread.
 * Keys are {@code long}s because packed block positions are the natural key, and
 * a {@code HashMap<Long, V>} would box a value on every lookup — which is more
 * expensive than the lookup being saved.
 *
 * <p>Values must not be {@code null}; {@code null} marks an empty slot.
 */
public final class LongObjectCache<V> {
	private long[] keys;
	private Object[] values;
	private int mask;
	private int size;
	private int resizeAt;

	public LongObjectCache(int expectedEntries) {
		int capacity = 16;

		while (capacity < expectedEntries * 2) {
			capacity <<= 1;
		}

		allocate(capacity);
	}

	@SuppressWarnings("unchecked")
	public V get(long key) {
		int index = spread(key) & mask;

		while (true) {
			Object value = values[index];

			if (value == null) {
				return null;
			}

			if (keys[index] == key) {
				return (V) value;
			}

			index = (index + 1) & mask;
		}
	}

	public void put(long key, V value) {
		if (size >= resizeAt) {
			grow();
		}

		int index = spread(key) & mask;

		while (true) {
			Object existing = values[index];

			if (existing == null) {
				keys[index] = key;
				values[index] = value;
				size++;
				return;
			}

			if (keys[index] == key) {
				values[index] = value;
				return;
			}

			index = (index + 1) & mask;
		}
	}

	public int size() {
		return size;
	}

	/** Drops every entry without releasing the table, ready for the next use. */
	public void clear() {
		if (size == 0) {
			return;
		}

		Arrays.fill(values, null);
		size = 0;
	}

	private void allocate(int capacity) {
		keys = new long[capacity];
		values = new Object[capacity];
		mask = capacity - 1;
		// 60% load keeps probe chains short without wasting much memory.
		resizeAt = capacity * 3 / 5;
	}

	@SuppressWarnings("unchecked")
	private void grow() {
		long[] oldKeys = keys;
		Object[] oldValues = values;

		allocate(oldKeys.length * 2);

		for (int i = 0; i < oldKeys.length; i++) {
			Object value = oldValues[i];

			if (value != null) {
				put(oldKeys[i], (V) value);
			}
		}
	}

	private static int spread(long key) {
		// Packed positions put x in the high bits and y in the low bits, so mixing
		// the halves keeps the bucket index independent of the y coordinate.
		long mixed = (key ^ (key >>> 32)) * 0x9E3779B97F4A7C15L;
		return (int) (mixed >>> 32);
	}
}
