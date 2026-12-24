package dev.biosplice.client.trait;

import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@NullMarked
public final class ClientChamberCache {
    private static final Map<BlockPos, ChamberStateSyncS2CPayload> STATES = new ConcurrentHashMap<>();
    private static final Map<BlockPos, ChamberLogBuffer> LOGS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Integer> UNREAD_ALERTS = new ConcurrentHashMap<>();

    private ClientChamberCache() {}

    public static void putState(ChamberStateSyncS2CPayload payload) {
        STATES.put(payload.pos().immutable(), payload);
    }

    public static @Nullable ChamberStateSyncS2CPayload getState(BlockPos pos) {
        return STATES.get(pos);
    }

    public static void putLogSnapshot(BlockPos pos, java.util.List<ChamberLogBuffer.LogEntry> entries) {
        ChamberLogBuffer buf = LOGS.computeIfAbsent(pos.immutable(), k -> new ChamberLogBuffer());
        buf.replaceAll(entries);
    }

    public static void appendLog(BlockPos pos, ChamberLogBuffer.LogEntry entry) {
        BlockPos key = pos.immutable();
        ChamberLogBuffer buf = LOGS.computeIfAbsent(key, k -> new ChamberLogBuffer());
        buf.appendSynced(entry);
        if (entry.severity() == ChamberLogBuffer.Severity.WARN || entry.severity() == ChamberLogBuffer.Severity.ERR) {
            UNREAD_ALERTS.merge(key, 1, Integer::sum);
        }
    }

    public static ChamberLogBuffer getLog(BlockPos pos) {
        return LOGS.computeIfAbsent(pos.immutable(), k -> new ChamberLogBuffer());
    }

    public static int unreadAlerts(BlockPos pos) {
        return UNREAD_ALERTS.getOrDefault(pos, 0);
    }

    public static void clearUnread(BlockPos pos) {
        UNREAD_ALERTS.remove(pos);
    }

    public static void clearAll() {
        STATES.clear();
        LOGS.clear();
        UNREAD_ALERTS.clear();
    }
}
