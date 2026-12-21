package dev.biosplice.util;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ScopedCacheRegistry {
    private static final List<Runnable> CLIENT_SESSION_HOOKS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> SERVER_LIFECYCLE_HOOKS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> WORLD_INSTANCE_HOOKS = new CopyOnWriteArrayList<>();

    private ScopedCacheRegistry() {
    }

    public static void register(CacheScope scope, Runnable clearAction) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(clearAction, "clearAction");
        hooksFor(scope).add(clearAction);
    }

    public static void clearScope(CacheScope scope) {
        Objects.requireNonNull(scope, "scope");
        for (Runnable hook : hooksFor(scope)) {
            try {
                hook.run();
            } catch (Throwable ignored) {
            }
        }
    }

    private static List<Runnable> hooksFor(CacheScope scope) {
        return switch (scope) {
            case CacheScope.ClientSession ignored -> CLIENT_SESSION_HOOKS;
            case CacheScope.ServerLifecycle ignored -> SERVER_LIFECYCLE_HOOKS;
            case CacheScope.WorldInstance ignored -> WORLD_INSTANCE_HOOKS;
        };
    }
}
