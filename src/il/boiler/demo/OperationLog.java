package il.boiler.demo;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.json.*;

/** One page of Tuya's device log: timer events (type 10) or switch reports (type 7). */
final class OperationLog {
    static final int REPORTS = 7, TIMERS = 10;
    static final long WINDOW_MS = 24 * 60 * 60 * 1000L;

    static final class Entry {
        final Instant at;
        /** What the switch reported; null for a timer event. */
        final Boolean on;
        Entry(Instant at, Boolean on) { this.at = at; this.on = on; }
    }

    final List<Entry> entries;
    final boolean truncated;

    OperationLog(List<Entry> entries, boolean truncated) {
        this.entries = entries;
        this.truncated = truncated;
    }

    static OperationLog parse(JSONObject response, String device, int type, long from, long until) throws IOException {
        JSONObject result = response.optJSONObject("result");
        JSONArray rows = result == null ? null : result.optJSONArray("logs");
        if (rows == null || !device.equals(result.optString("device_id"))) throw new IOException("Invalid operation log");
        List<Entry> found = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null || row.optInt("event_id") != type) continue;
            long at = row.optLong("event_time");
            if (at < from || at > until) continue;
            if (type == TIMERS) {
                found.add(new Entry(Instant.ofEpochMilli(at), null));
                continue;
            }
            String code = row.optString("code"), value = row.optString("value");
            // event_from 1 is the device itself; other sources are requests, not reports.
            if (!"switch".equals(code) && !"switch_1".equals(code)) continue;
            if (!"1".equals(row.optString("event_from")) || !"1".equals(row.optString("status"))) continue;
            if ("true".equals(value) || "false".equals(value)) found.add(new Entry(Instant.ofEpochMilli(at), "true".equals(value)));
        }
        found.sort(Comparator.comparing((Entry e) -> e.at).reversed());
        return new OperationLog(found, !"false".equals(result.optString("has_next")));
    }
}
