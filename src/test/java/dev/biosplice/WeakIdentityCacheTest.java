package dev.biosplice;

import dev.biosplice.util.WeakIdentityCache;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class WeakIdentityCacheTest {
    private static final class ThrowingHashKey {
        @Override
        public int hashCode() {
            throw new IllegalStateException("Tried to access entity ID before ID assignment");
        }

        @Override
        public boolean equals(Object obj) {
            throw new IllegalStateException("Tried to access entity ID before ID assignment");
        }
    }

    private static final class SharedIdKey {
        private final int id;

        private SharedIdKey(int id) {
            this.id = id;
        }

        @Override
        public int hashCode() {
            return id;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof SharedIdKey other && this.id == other.id;
        }
    }

    @Test
    void neverCallsHashCodeOrEqualsOnKeys() {
        WeakIdentityCache<ThrowingHashKey, String> cache = new WeakIdentityCache<>();
        ThrowingHashKey first = new ThrowingHashKey();
        ThrowingHashKey second = new ThrowingHashKey();

        assertInstanceOf(WeakIdentityCache.Lookup.Miss.class, cache.lookup(first));
        cache.put(first, "dracovish");
        cache.put(second, "pikachu");

        assertEquals(new WeakIdentityCache.Lookup.Hit<>("dracovish"), cache.lookup(first));
        assertEquals(new WeakIdentityCache.Lookup.Hit<>("pikachu"), cache.lookup(second));
        assertEquals("dracovish", cache.getOrDefault(first, "fallback"));

        cache.remove(first);
        assertInstanceOf(WeakIdentityCache.Lookup.Miss.class, cache.lookup(first));
        assertEquals("fallback", cache.getOrDefault(first, "fallback"));
    }

    @Test
    void distinguishesSeparateInstancesSharingNumericEntityId() {
        WeakIdentityCache<SharedIdKey, String> cache = new WeakIdentityCache<>();
        SharedIdKey serverShape = new SharedIdKey(2587);
        SharedIdKey clientShape = new SharedIdKey(2587);

        cache.put(serverShape, "server");
        cache.put(clientShape, "client");

        assertEquals(2, cache.size());
        assertEquals(new WeakIdentityCache.Lookup.Hit<>("server"), cache.lookup(serverShape));
        assertEquals(new WeakIdentityCache.Lookup.Hit<>("client"), cache.lookup(clientShape));
    }
}
