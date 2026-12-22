package dev.biosplice.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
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

    private static <V> Lookup<V> wrap(@Nullable V value) {
        return value != null ? new Lookup.Hit<>(value) : Lookup.Miss.instance();
    }

    public synchronized Lookup<V> lookup(K key) {
        return wrap(map.get(key));
    }

    public synchronized @Nullable V get(K key) {
        return map.get(key);
    }

    public synchronized V getOrDefault(K key, V defaultValue) {
        return switch (wrap(map.get(key))) {
            case Lookup.Hit<V>(V value) -> value;
            case Lookup.Miss<V> _ -> defaultValue;
        };
    }

    public @Nullable V put(K key, V value) {
        Lookup<V> previous;
        List<V> evicted = List.of();
        synchronized (this) {
            previous = wrap(map.put(key, value));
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
        if (previous instanceof Lookup.Hit<V>(V prevVal) && !Objects.equals(prevVal, value)) {
            safeDispose(prevVal);
        }
        for (V v : evicted) {
            safeDispose(v);
        }
        return previous instanceof Lookup.Hit<V>(V prevVal) ? prevVal : null;
    }

    public @Nullable V computeIfAbsent(K key, Function<? super K, ? extends @Nullable V> mappingFunction) {
        Objects.requireNonNull(mappingFunction, "mappingFunction");
        synchronized (this) {
            if (wrap(map.get(key)) instanceof Lookup.Hit<V>(V existing)) {
                return existing;
            }
        }
        Lookup<V> computedLookup = wrap(mappingFunction.apply(key));
        if (!(computedLookup instanceof Lookup.Hit<V>(V computed))) {
            return null;
        }
        List<V> toDispose = List.of();
        synchronized (this) {
            if (wrap(map.get(key)) instanceof Lookup.Hit<V>(V existing)) {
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
        Lookup<V> removed;
        synchronized (this) {
            removed = wrap(map.remove(key));
        }
        if (removed instanceof Lookup.Hit<V>(V val)) {
            safeDispose(val);
            return val;
        }
        return null;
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
