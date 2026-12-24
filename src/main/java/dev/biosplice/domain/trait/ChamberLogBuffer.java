package dev.biosplice.domain.trait;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

public final class ChamberLogBuffer {
    public static final int CAPACITY = 64;
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_MESSAGE_LENGTH = 180;

    public enum Severity {
        INFO("INFO", 0xFF38BDF8),
        OK("OK", 0xFF34D399),
        WARN("WARN", 0xFFFBBF24),
        ERR("ERR", 0xFFF87171);

        public static final StreamCodec<ByteBuf, Severity> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(
                Severity::fromName,
                Enum::name
        );

        private final String tag;
        private final int colorArgb;

        Severity(String tag, int colorArgb) {
            this.tag = tag;
            this.colorArgb = colorArgb;
        }

        public String tag() {
            return tag;
        }

        public int colorArgb() {
            return colorArgb;
        }

        public static Severity fromName(String raw) {
            if (raw == null) {
                return INFO;
            }
            for (Severity s : values()) {
                if (s.name().equalsIgnoreCase(raw) || s.tag.equalsIgnoreCase(raw)) {
                    return s;
                }
            }
            return INFO;
        }
    }

    public enum EventType {
        SUBJECT_ENTERED(Severity.INFO),
        SUBJECT_LEFT(Severity.INFO),
        ANALYSIS_STARTED(Severity.INFO),
        ANALYSIS_COMPLETED(Severity.OK),
        VIAL_INSERTED(Severity.INFO),
        CONFLICT_WARNING(Severity.WARN),
        CONFLICT_OVERRIDE(Severity.WARN),
        TRAINING_STARTED(Severity.INFO),
        TRAINING_COMPLETED(Severity.OK),
        TRAIT_ACQUIRED(Severity.OK),
        TRAIT_REPLACED(Severity.WARN),
        TRAIT_PURGED(Severity.WARN),
        PROCESS_ABORTED(Severity.ERR),
        ERROR(Severity.ERR);

        public static final StreamCodec<ByteBuf, EventType> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(
                EventType::fromName,
                Enum::name
        );

        private final Severity defaultSeverity;

        EventType(Severity defaultSeverity) {
            this.defaultSeverity = defaultSeverity;
        }

        public Severity defaultSeverity() {
            return defaultSeverity;
        }

        public static EventType fromName(String raw) {
            if (raw == null) {
                return ERROR;
            }
            for (EventType e : values()) {
                if (e.name().equalsIgnoreCase(raw)) {
                    return e;
                }
            }
            return ERROR;
        }
    }

    public record LogEntry(
            long seq,
            long dayTime,
            EventType eventType,
            Severity severity,
            String message
    ) {
        public LogEntry {
            Objects.requireNonNull(eventType, "eventType");
            Objects.requireNonNull(severity, "severity");
            message = sanitizeMessage(message);
        }

        public String formattedTimestamp() {
            return formatDayTime(dayTime);
        }

        public String formattedLine() {
            return formattedTimestamp() + " | " + severity.tag() + " | " + message;
        }

        public static final StreamCodec<ByteBuf, LogEntry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, LogEntry::seq,
                ByteBufCodecs.VAR_LONG, LogEntry::dayTime,
                EventType.STREAM_CODEC, LogEntry::eventType,
                Severity.STREAM_CODEC, LogEntry::severity,
                ByteBufCodecs.STRING_UTF8, LogEntry::message,
                LogEntry::new
        );
    }

    private final Deque<LogEntry> entries = new ArrayDeque<>(CAPACITY);
    private long nextSeq = 1L;

    public LogEntry append(long dayTime, EventType type, String message) {
        return append(dayTime, type, type.defaultSeverity(), message);
    }

    public LogEntry append(long dayTime, EventType type, Severity severity, String message) {
        LogEntry entry = new LogEntry(nextSeq++, Math.max(0L, dayTime), type, severity, sanitizeMessage(message));
        if (entries.size() >= CAPACITY) {
            entries.removeFirst();
        }
        entries.addLast(entry);
        return entry;
    }

    public List<LogEntry> snapshot() {
        return new ArrayList<>(entries);
    }

    public int size() {
        return entries.size();
    }

    public long latestSeq() {
        return entries.isEmpty() ? 0L : entries.peekLast().seq();
    }

    public void replaceAll(List<LogEntry> incoming) {
        entries.clear();
        long maxSeq = 0L;
        int start = Math.max(0, incoming.size() - CAPACITY);
        for (int i = start; i < incoming.size(); i++) {
            LogEntry entry = incoming.get(i);
            entries.addLast(entry);
            if (entry.seq() > maxSeq) {
                maxSeq = entry.seq();
            }
        }
        this.nextSeq = Math.max(1L, maxSeq + 1L);
    }

    public void appendSynced(LogEntry entry) {
        if (!entries.isEmpty() && entries.peekLast().seq() >= entry.seq()) {
            return;
        }
        if (entries.size() >= CAPACITY) {
            entries.removeFirst();
        }
        entries.addLast(entry);
        this.nextSeq = Math.max(this.nextSeq, entry.seq() + 1L);
    }

    public CompoundTag toNbt() {
        CompoundTag root = new CompoundTag();
        root.putInt("version", FORMAT_VERSION);
        root.putLong("next_seq", nextSeq);
        ListTag list = new ListTag();
        for (LogEntry entry : entries) {
            CompoundTag tag = new CompoundTag();
            tag.putLong("seq", entry.seq());
            tag.putLong("day_time", entry.dayTime());
            tag.putString("event", entry.eventType().name());
            tag.putString("severity", entry.severity().name());
            tag.putString("msg", entry.message());
            list.add(tag);
        }
        root.put("entries", list);
        return root;
    }

    public void fromNbt(CompoundTag root) {
        entries.clear();
        nextSeq = 1L;
        if (root == null) {
            return;
        }
        ListTag list = root.getList("entries").orElse(new ListTag());
        int start = Math.max(0, list.size() - CAPACITY);
        long maxSeq = 0L;
        for (int i = start; i < list.size(); i++) {
            Tag raw = list.get(i);
            if (!(raw instanceof CompoundTag tag)) {
                continue;
            }
            long seq = Math.max(1L, tag.getLongOr("seq", maxSeq + 1L));
            long dayTime = Math.max(0L, tag.getLongOr("day_time", 0L));
            EventType event = EventType.fromName(tag.getStringOr("event", "ERROR"));
            Severity severity = Severity.fromName(tag.getStringOr("severity", event.defaultSeverity().name()));
            String msg = sanitizeMessage(tag.getStringOr("msg", ""));
            entries.addLast(new LogEntry(seq, dayTime, event, severity, msg));
            if (seq > maxSeq) {
                maxSeq = seq;
            }
        }
        long savedNext = root.getLongOr("next_seq", maxSeq + 1L);
        nextSeq = Math.max(maxSeq + 1L, Math.max(1L, savedNext));
    }

    public static String formatDayTime(long rawDayTime) {
        long safe = Math.max(0L, rawDayTime);
        long day = (safe / 24000L) + 1L;
        long tickOfDay = safe % 24000L;
        long totalSeconds = (tickOfDay * 86400L) / 24000L;
        long hours = (totalSeconds / 3600L) % 24L;
        long minutes = (totalSeconds / 60L) % 60L;
        long seconds = totalSeconds % 60L;
        return String.format("D%d %02d:%02d:%02d", day, hours, minutes, seconds);
    }

    public static String sanitizeMessage(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw.replace('\n', ' ').replace('\r', ' ').trim();
        if (cleaned.length() > MAX_MESSAGE_LENGTH) {
            return cleaned.substring(0, MAX_MESSAGE_LENGTH);
        }
        return cleaned;
    }
}
