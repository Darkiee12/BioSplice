package dev.biosplice.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundedResourceCacheTest {

    @Test
    void evictsLeastRecentlyUsedAndInvokesDisposerOnEvictionRemoveAndClear() {
        List<String> disposed = new ArrayList<>();
        BoundedResourceCache<String, String> cache = new BoundedResourceCache<>(
                2,
                CacheScope.WORLD_INSTANCE,
                disposed::add
        );

        cache.put("a", "texA");
        cache.put("b", "texB");
        assertEquals("texA", cache.get("a"));

        cache.put("c", "texC");
        assertEquals(2, cache.size());
        assertFalse(cache.containsKey("b"));
        assertTrue(cache.containsKey("a"));
        assertTrue(cache.containsKey("c"));
        assertEquals(List.of("texB"), disposed);

        cache.put("a", "texA2");
        assertEquals(List.of("texB", "texA"), disposed);

        cache.remove("c");
        assertEquals(List.of("texB", "texA", "texC"), disposed);

        cache.clear();
        assertEquals(0, cache.size());
        assertEquals(List.of("texB", "texA", "texC", "texA2"), disposed);
    }

    @Test
    void scopedRegistryFlushesOnlyMatchingScope() {
        List<String> clientDisposed = new ArrayList<>();
        List<String> serverDisposed = new ArrayList<>();

        BoundedResourceCache<String, String> clientCache = new BoundedResourceCache<>(
                4, CacheScope.CLIENT_SESSION, clientDisposed::add
        );
        BoundedResourceCache<String, String> serverCache = new BoundedResourceCache<>(
                4, CacheScope.SERVER_LIFECYCLE, serverDisposed::add
        );

        clientCache.put("k1", "clientVal");
        serverCache.put("k2", "serverVal");

        ScopedCacheRegistry.clearScope(CacheScope.CLIENT_SESSION);
        assertEquals(0, clientCache.size());
        assertNull(clientCache.get("k1"));
        assertEquals(List.of("clientVal"), clientDisposed);
        assertEquals(1, serverCache.size());
        assertTrue(serverDisposed.isEmpty());

        ScopedCacheRegistry.clearScope(CacheScope.SERVER_LIFECYCLE);
        assertEquals(0, serverCache.size());
        assertEquals(List.of("serverVal"), serverDisposed);
    }

    @Test
    void rejectsInvalidConstructionParameters() {
        assertThrows(IllegalArgumentException.class, () ->
                new BoundedResourceCache<>(0, CacheScope.CLIENT_SESSION, BoundedResourceCache.noOpDisposer()));
        assertThrows(NullPointerException.class, () ->
                new BoundedResourceCache<>(4, null, BoundedResourceCache.noOpDisposer()));
        assertThrows(NullPointerException.class, () ->
                new BoundedResourceCache<>(4, CacheScope.CLIENT_SESSION, null));
    }

    @Test
    void worldBlockKeyDefensivelyCopiesMutableBlockPos() {
        ResourceKey<Level> overworld = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos(10, 64, -20);
        WorldBlockKey key = new WorldBlockKey(overworld, mutable);
        mutable.set(99, 99, 99);

        assertEquals(new BlockPos(10, 64, -20), key.pos());
        assertEquals(new WorldBlockKey(overworld, new BlockPos(10, 64, -20)), key);
    }

    @Test
    void doesNotDisposeWhenReplacingWithEqualDistinctInstance() {
        List<Identifier> disposed = new ArrayList<>();
        BoundedResourceCache<String, Identifier> cache = new BoundedResourceCache<>(
                4,
                CacheScope.CLIENT_SESSION,
                disposed::add
        );

        Identifier first = Identifier.fromNamespaceAndPath("biosplice", "dynamic/disguise_abc");
        Identifier second = Identifier.fromNamespaceAndPath("biosplice", "dynamic/disguise_abc");
        cache.put("url", first);
        cache.put("url", second);

        assertTrue(disposed.isEmpty());
        assertEquals(second, cache.get("url"));
    }
}
