package dev.biosplice.util;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class WeakIdentityCache<K, V> {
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

    private static final class IdentityKey<K> extends WeakReference<K> {
        private final int identityHash;

        private IdentityKey(K referent, ReferenceQueue<K> queue) {
            super(referent, queue);
            this.identityHash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return identityHash;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof IdentityKey<?> that)) {
                return false;
            }
            Object mine = get();
            Object theirs = that.get();
            return mine != null && mine == theirs;
        }
    }

    private static final class ProbeKey {
        private final Object target;
        private final int identityHash;

        private ProbeKey(Object target) {
            this.target = target;
            this.identityHash = System.identityHashCode(target);
        }

        @Override
        public int hashCode() {
            return identityHash;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (other instanceof IdentityKey<?> key) {
                return key.get() == target;
            }
            return other instanceof ProbeKey probe && probe.target == target;
        }
    }

    private final Map<Object, V> backing = new HashMap<>();
    private final ReferenceQueue<K> queue = new ReferenceQueue<>();

    public synchronized Lookup<V> lookup(K key) {
        expungeStaleEntries();
        V value = backing.get(new ProbeKey(key));
        return value != null ? new Lookup.Hit<>(value) : Lookup.Miss.instance();
    }

    public synchronized V getOrDefault(K key, V fallback) {
        expungeStaleEntries();
        V value = backing.get(new ProbeKey(key));
        return value != null ? value : fallback;
    }

    public synchronized void put(K key, V value) {
        expungeStaleEntries();
        backing.put(new IdentityKey<>(key, queue), value);
    }

    public synchronized void remove(K key) {
        expungeStaleEntries();
        backing.remove(new ProbeKey(key));
    }

    public synchronized int size() {
        expungeStaleEntries();
        return backing.size();
    }

    public synchronized void clear() {
        backing.clear();
        while (queue.poll() != null) {
        }
    }

    private void expungeStaleEntries() {
        Object ref;
        while ((ref = queue.poll()) != null) {
            backing.remove(ref);
        }
    }
}
