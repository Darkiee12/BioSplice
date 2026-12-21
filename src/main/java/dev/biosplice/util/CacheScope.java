package dev.biosplice.util;

public sealed interface CacheScope permits
        CacheScope.ClientSession,
        CacheScope.ServerLifecycle,
        CacheScope.WorldInstance {
    ClientSession CLIENT_SESSION = new ClientSession();
    ServerLifecycle SERVER_LIFECYCLE = new ServerLifecycle();
    WorldInstance WORLD_INSTANCE = new WorldInstance();

    record ClientSession() implements CacheScope {}
    record ServerLifecycle() implements CacheScope {}
    record WorldInstance() implements CacheScope {}
}
