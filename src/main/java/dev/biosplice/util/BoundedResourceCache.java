package dev.biosplice.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

public final class BoundedResourceCache<K, V> {
    private static final Consumer<Object> NO_OP_DISPOSER = value -> {};

    private final int maxEntries;
    private final CacheScope scope;
    private final Consumer<V> disposer;
    private final LinkedHashMap<K, V> map;

    @SuppressWarnings("unchecked")
    public static <V> Consumer<V> noOpDisposer() {
        return (Consumer<V>) NO_OP_DISPOSER;
    }

    public BoundedResourceCache(int maxEntries, CacheScope scope, Consumer<V> disposer) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive: " + maxEntries);
        }
        this.maxEntries = maxEntries;
        this.scope = Objects.requireNonNull(scope, "scope");
        this.disposer = Objects.requireNonNull(disposer, "disposer");
        this.map = new LinkedHashMap<>(Math.min(maxEntries, 64), 0.75f, true);
        ScopedCacheRegistry.register(this.scope, this::clear);
    }

    public int maxEntries() {
        return maxEntries;
    }

    public CacheScope scope() {
        return scope;
    }

    public synchronized int size() {
        return map.size();
    }

    public synchronized boolean containsKey(K key) {
        return map.containsKey(key);
    }

    public sealed interface Lookup<V> permits Lookup.Miss, Lookup.Hit {
        record Miss<V>() implements Lookup<V> {
            private static final Miss<?> INSTANCE = new Miss<>();
            @SuppressWarnings("unchecked")
            public static <V> Miss<V> instance() {
                return (Miss<V>) INSTANCE;
            }
        }
        record Hit<V>(V value) implements Lookup<V> {}
    }

    public synchronized Lookup<V> lookup(K key) {
        V v = map.get(key);
        return v != null ? new Lookup.Hit<>(v) : Lookup.Miss.instance();
    }

    public synchronized @Nullable V get(K key) {
        return map.get(key);
    }

    public synchronized V getOrDefault(K key, V defaultValue) {
        V v = map.get(key);
        return v != null ? v : defaultValue;
    }

    public V put(K key, V value) {
        V previous;
        List<V> evicted = List.of();
        synchronized (this) {
            previous = map.put(key, value);
            if (map.size() > maxEntries) {
                List<V> batch = new ArrayList<>(map.size() - maxEntries);
                var it = map.entrySet().iterator();
                while (map.size() > maxEntries && it.hasNext()) {
                    batch.add(it.next().getValue());
                    it.remove();
                }
                evicted = batch;
            }
        }
        if (previous != null && !Objects.equals(previous, value)) {
            safeDispose(previous);
        }
        for (V v : evicted) {
            safeDispose(v);
        }
        return previous;
    }

    public @Nullable V computeIfAbsent(K key, Function<? super K, ? extends V> mappingFunction) {
        Objects.requireNonNull(mappingFunction, "mappingFunction");
        synchronized (this) {
            V existing = map.get(key);
            if (existing != null) {
                return existing;
            }
        }
        V computed = mappingFunction.apply(key);
        if (computed == null) {
            return null;
        }
        List<V> toDispose = List.of();
        synchronized (this) {
            V existing = map.get(key);
            if (existing != null) {
                toDispose = List.of(computed);
                computed = existing;
            } else {
                map.put(key, computed);
                if (map.size() > maxEntries) {
                    List<V> batch = new ArrayList<>(map.size() - maxEntries);
                    var it = map.entrySet().iterator();
                    while (map.size() > maxEntries && it.hasNext()) {
                        batch.add(it.next().getValue());
                        it.remove();
                    }
                    toDispose = batch;
                }
            }
        }
        for (V v : toDispose) {
            safeDispose(v);
        }
        return computed;
    }

    public @Nullable V remove(K key) {
        V removed;
        synchronized (this) {
            removed = map.remove(key);
        }
        if (removed != null) {
            safeDispose(removed);
        }
        return removed;
    }

    public void removeIf(Predicate<? super Map.Entry<K, V>> filter) {
        Objects.requireNonNull(filter, "filter");
        List<V> removed = new ArrayList<>();
        synchronized (this) {
            var it = map.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<K, V> entry = it.next();
                if (filter.test(entry)) {
                    removed.add(entry.getValue());
                    it.remove();
                }
            }
        }
        for (V v : removed) {
            safeDispose(v);
        }
    }

    public void clear() {
        List<V> snapshot;
        synchronized (this) {
            if (map.isEmpty()) {
                return;
            }
            snapshot = new ArrayList<>(map.values());
            map.clear();
        }
        for (V v : snapshot) {
            safeDispose(v);
        }
    }

    private void safeDispose(V value) {
        try {
            disposer.accept(value);
        } catch (Throwable ignored) {
        }
    }
}
