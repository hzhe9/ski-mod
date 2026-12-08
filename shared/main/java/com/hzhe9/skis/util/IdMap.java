package com.hzhe9.skis.util;

import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;

public final class IdMap<T> {
	public static final int DEFAULT_CAPACITY = 64;

	private final Map<Integer, T> entries = new ConcurrentHashMap<>();
	private final Deque<Integer> insertionOrder = new ConcurrentLinkedDeque<>();

	public T put(int id, T value) {
		T previous = entries.put(id, value);
		if (previous == null) {
			insertionOrder.addLast(id);
			trim();
		}
		return previous;
	}

	public T putIfAbsent(int id, T value) {
		T previous = entries.putIfAbsent(id, value);
		if (previous == null) {
			insertionOrder.addLast(id);
			trim();
		}
		return previous;
	}

	public T get(int id) {
		return entries.get(id);
	}

	public T getOrDefault(int id, T fallback) {
		return entries.getOrDefault(id, fallback);
	}

	public T remove(int id) {
		return entries.remove(id);
	}

	public T computeIfPresent(int id, BiFunction<Integer, T, T> remapping) {
		return entries.computeIfPresent(id, remapping);
	}

	public T merge(int id, T value, BinaryOperator<T> remapping) {
		boolean absent = !entries.containsKey(id);
		T merged = entries.merge(id, value, remapping);
		if (absent && merged != null) {
			insertionOrder.addLast(id);
			trim();
		}
		return merged;
	}

	public void forEach(BiConsumer<Integer, T> action) {
		entries.forEach(action);
	}

	public void clear() {
		entries.clear();
		insertionOrder.clear();
	}

	private void trim() {
		while (entries.size() > DEFAULT_CAPACITY) {
			Integer oldest = insertionOrder.pollFirst();
			if (oldest == null) {
				return;
			}
			entries.remove(oldest);
		}
	}
}
