package il.boiler.demo;

import java.io.IOException;
import java.net.URL;
import java.util.*;
import org.json.*;

/** An in-memory Tuya timer service behind the real client, so tests cover routes and bodies too. */
final class FakeTuya {
    static final String TIMERS = "/v1.0/devices/" + TuyaClient.CONTROL_DEVICE + "/timers";
    final Map<String, List<JSONObject>> groups = new LinkedHashMap<>();
    /** Every request that is not a GET. */
    final List<String> writes = new ArrayList<>();
    int reads;
    boolean relay;
    String countdown = "countdown_1";
    /** Drops the countdown while saving, as a server that ignores a second command would. */
    boolean dropsCountdown;
    /** Keeps only the first task of a group. */
    boolean dropsBackup;
    /** How the switch behaves when power returns, and whether it obeys a change of that. */
    String outage = "off";
    boolean ignoresOutageChange;
    /** Method names whose reply is lost after the change was applied, or whose request never arrives. */
    final Set<String> loseReply = new HashSet<>(), loseRequest = new HashSet<>();
    private int next = 1;

    TuyaClient.Session open() throws Exception {
        return client().open(TuyaClientTest.keys(TuyaClient.CONTROL_DEVICE));
    }

    TuyaClient client() { return new TuyaClient(this::answer, (route, ok) -> {}); }

    String add(String alias, String time, String days, Boolean on, int seconds, int status) throws Exception {
        JSONArray functions = new JSONArray().put(new JSONObject().put("code", "switch").put("value", on));
        if (seconds > 0) functions.put(new JSONObject().put("code", countdown).put("value", seconds));
        String id = "g" + next++;
        List<JSONObject> timers = new ArrayList<>();
        timers.add(timer(alias, time, days, "00000000", functions, status));
        groups.put(id, timers);
        return id;
    }

    /** A heating schedule as the app saves it, with its backup OFF. */
    String heating(String time, String days, int seconds, int status) throws Exception {
        String id = add("Boiler", time, days, true, seconds, status);
        String backup = java.time.LocalTime.parse(time).plusSeconds(seconds + 120).toString();
        // Tuya does not promise an order inside a group.
        groups.get(id).add(0, timer("Boiler", backup, days, "00000000", new JSONArray().put(new JSONObject().put("code", "switch").put("value", false)), status));
        return id;
    }

    /** The status of every task in a group. */
    List<Integer> status(String id) throws Exception {
        List<Integer> all = new ArrayList<>();
        for (JSONObject timer : groups.get(id)) all.add(timer.getInt("status"));
        return all;
    }

    JSONObject timer(String alias, String time, String days, String date, JSONArray functions, int status) throws Exception {
        return new JSONObject().put("timer_id", 900 + next).put("alias_name", alias).put("time", time).put("loops", days).put("date", date)
            .put("timezone_id", "Asia/Jerusalem").put("status", status).put("is_app_push", false).put("functions", functions);
    }

    private static JSONObject ok(Object result) throws JSONException { return new JSONObject().put("success", true).put("result", result); }

    private JSONObject answer(URL url, Map<String, String> headers, String method, String body) throws Exception {
        String path = url.getPath();
        if (path.equals("/v1.0/token")) return TuyaClientTest.token();
        if (method.equals("GET")) {
            reads++;
            if (path.equals(TIMERS)) return list();
            if (path.endsWith("/functions")) return ok(new JSONObject().put("functions", new JSONArray()
                .put(new JSONObject().put("code", "switch")).put(new JSONObject().put("code", countdown))));
            long now = System.currentTimeMillis();
            JSONObject report = TuyaClientTest.payload(relay, now - 600_000, now - 600_000, 0).put("t", now);
            report.getJSONObject("result").getJSONArray("properties").getJSONObject(2).put("value", outage);
            return report;
        }
        writes.add(method + " " + path.replace(TIMERS, ""));
        if (loseRequest.contains(method)) throw new IOException("request lost");
        JSONObject reply = apply(method, path, body);
        if (loseReply.contains(method)) throw new IOException("reply lost");
        return reply;
    }

    private JSONObject list() throws Exception {
        JSONArray all = new JSONArray();
        for (Map.Entry<String, List<JSONObject>> g : groups.entrySet()) all.put(new JSONObject().put("id", g.getKey()).put("timers", new JSONArray(g.getValue())));
        return ok(new JSONArray().put(new JSONObject().put("category", new JSONObject().put("category", "scheduleCategory").put("status", 1)).put("groups", all)));
    }

    private JSONObject apply(String method, String path, String body) throws Exception {
        if (path.endsWith("/issue")) {
            JSONObject set = new JSONObject(new JSONObject(body).getString("properties"));
            if (!ignoresOutageChange) outage = set.getString("relay_status");
            return ok(true);
        }
        String id = path.replace("/status", "").replaceAll(".*/", "");
        if (method.equals("DELETE")) return ok(groups.remove(id) != null);
        if (path.endsWith("/status")) {
            for (JSONObject timer : groups.get(id)) timer.put("status", Integer.parseInt(new JSONObject(body).getString("value")));
            return ok(true);
        }
        JSONObject sent = new JSONObject(body);
        JSONArray tasks = sent.getJSONArray("instruct");
        boolean create = method.equals("POST");
        if (create) id = "g" + next++;
        int status = create ? 1 : groups.get(id).get(0).getInt("status");
        List<JSONObject> timers = new ArrayList<>();
        for (int i = 0; i < (dropsBackup ? 1 : tasks.length()); i++) {
            JSONObject task = tasks.getJSONObject(i);
            JSONArray functions = task.getJSONArray("functions");
            if (dropsCountdown) functions = new JSONArray().put(functions.get(0));
            timers.add(timer(sent.getString("alias_name"), task.getString("time"), sent.getString("loops"), task.optString("date", "00000000"), functions, status));
        }
        groups.put(id, timers);
        return create ? ok(new JSONObject().put("group_id", id)) : ok(true);
    }
}
