package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChamberLogBufferTest {
    @Test
    void ringBufferCapsAtSixtyFourAndPreservesLatest() {
        ChamberLogBuffer buf = new ChamberLogBuffer();
        for (int i = 0; i < 80; i++) {
            buf.append(i * 20L, ChamberLogBuffer.EventType.ANALYSIS_STARTED, "Event #" + i);
        }
        List<ChamberLogBuffer.LogEntry> snap = buf.snapshot();
        assertEquals(ChamberLogBuffer.CAPACITY, snap.size());
        assertEquals("Event #16", snap.get(0).message());
        assertEquals("Event #79", snap.get(snap.size() - 1).message());
    }

    @Test
    void formatsMinecraftDayAndClockTimestamp() {
        String formatted = ChamberLogBuffer.formatDayTime(24000L * 3L + 6000L);
        assertTrue(formatted.startsWith("D4 "), "Expected day 4 prefix, got " + formatted);
        assertEquals("D4 06:00:00", formatted);
    }

    @Test
    void replaceAllClampsOversizedInputToSixtyFour() {
        ChamberLogBuffer buf = new ChamberLogBuffer();
        List<ChamberLogBuffer.LogEntry> many = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) {
            many.add(new ChamberLogBuffer.LogEntry(i, i, ChamberLogBuffer.EventType.PROCESS_ABORTED, ChamberLogBuffer.Severity.WARN, "W" + i));
        }
        buf.replaceAll(many);
        assertEquals(ChamberLogBuffer.CAPACITY, buf.size());
        assertEquals("W99", buf.snapshot().get(ChamberLogBuffer.CAPACITY - 1).message());
    }
}
