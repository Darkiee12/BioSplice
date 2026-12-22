package dev.biosplice.client.compat.figura;

import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientPreviewEntityRegistry {
    public sealed interface Lookup permits Lookup.Absent, Lookup.Present {
        enum Absent implements Lookup { INSTANCE }
        record Present(Entity entity) implements Lookup {}
    }

    private static final Map<Integer, Entity> ENTITIES = new ConcurrentHashMap<>();

    private ClientPreviewEntityRegistry() {}

    public static void register(Entity entity) {
        ENTITIES.put(entity.getId(), entity);
    }

    public static void unregister(int entityId) {
        ENTITIES.remove(entityId);
    }

    public static Lookup lookup(int entityId) {
        Entity entity = ENTITIES.get(entityId);
        return entity instanceof Entity ? new Lookup.Present(entity) : Lookup.Absent.INSTANCE;
    }
}
