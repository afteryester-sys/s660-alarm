package ru.afteryester.s660alarm;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class AlarmItem {
    public String id;
    public boolean enabled;
    public int hour;
    public int minute;
    public String label;
    public List<Integer> days; // ISO 1=Mon .. 7=Sun; empty = one-time
    public boolean sunrise;
    public boolean vibrate;
    public int snoozeMin;
    public String ringtoneId; // "default" or "rt_xxx"

    private static final String[] DAY_NAMES = new String[] { "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс" };

    public AlarmItem() {
        this.id = "a_" + UUID.randomUUID().toString().substring(0, 8);
        this.enabled = false;
        this.hour = 7;
        this.minute = 30;
        this.label = "Подъём";
        this.days = new ArrayList<Integer>();
        this.sunrise = true;
        this.vibrate = true;
        this.snoozeMin = 9;
        this.ringtoneId = "default";
    }

    public static AlarmItem fromJson(JSONObject j) {
        AlarmItem a = new AlarmItem();
        if (j == null) return a;
        a.id = j.optString("id", a.id);
        if (a.id == null || a.id.trim().length() == 0) {
            a.id = "a_" + UUID.randomUUID().toString().substring(0, 8);
        }
        a.enabled = j.optBoolean("enabled", false);
        a.hour = Math.max(0, Math.min(23, j.optInt("hour", 7)));
        a.minute = Math.max(0, Math.min(59, j.optInt("minute", 30)));
        a.label = j.optString("label", "Будильник").trim();
        if (a.label.length() == 0) a.label = "Будильник";
        a.sunrise = j.optBoolean("sunrise", true);
        a.vibrate = j.optBoolean("vibrate", true);
        a.snoozeMin = Math.max(1, Math.min(30, j.optInt("snoozeMin", 9)));
        a.ringtoneId = j.optString("ringtoneId", "default");
        if (a.ringtoneId == null || a.ringtoneId.trim().length() == 0) a.ringtoneId = "default";
        a.days = new ArrayList<Integer>();
        JSONArray arr = j.optJSONArray("days");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                int d = arr.optInt(i, 0);
                if (d >= 1 && d <= 7 && !a.days.contains(d)) a.days.add(d);
            }
            Collections.sort(a.days);
        }
        return a;
    }

    public JSONObject toJson() {
        JSONObject j = new JSONObject();
        try {
            j.put("id", id);
            j.put("enabled", enabled);
            j.put("hour", hour);
            j.put("minute", minute);
            j.put("label", label != null ? label : "Будильник");
            JSONArray arr = new JSONArray();
            if (days != null) {
                for (Integer d : days) arr.put(d);
            }
            j.put("days", arr);
            j.put("sunrise", sunrise);
            j.put("vibrate", vibrate);
            j.put("snoozeMin", snoozeMin);
            j.put("ringtoneId", ringtoneId != null ? ringtoneId : "default");
        } catch (Exception ignored) {}
        return j;
    }

    public String getTimeString() {
        return String.format("%02d:%02d", hour, minute);
    }

    public String getDaysSummary() {
        if (days == null || days.isEmpty()) return "Один раз";
        if (days.size() == 7) return "Каждый день";
        if (days.size() == 5 && days.contains(1) && days.contains(2) && days.contains(3) && days.contains(4) && days.contains(5)) {
            return "Будни";
        }
        if (days.size() == 2 && days.contains(6) && days.contains(7)) {
            return "Выходные";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < days.size(); i++) {
            int d = days.get(i);
            if (d < 1 || d > 7) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(DAY_NAMES[d - 1]);
        }
        return sb.length() > 0 ? sb.toString() : "Один раз";
    }

    public long computeNextTriggerMillis(long nowMs) {
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(nowMs);
        target.set(Calendar.HOUR_OF_DAY, hour);
        target.set(Calendar.MINUTE, minute);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);

        for (int add = 0; add <= 7; add++) {
            Calendar cand = (Calendar) target.clone();
            if (add > 0) cand.add(Calendar.DAY_OF_MONTH, add);
            if (cand.getTimeInMillis() <= nowMs + 1000L) continue;
            if (days == null || days.isEmpty()) {
                return cand.getTimeInMillis();
            }
            int calDow = cand.get(Calendar.DAY_OF_WEEK); // 1=Sun .. 7=Sat
            int isoDow = (calDow == Calendar.SUNDAY) ? 7 : (calDow - 1); // 1=Mon .. 7=Sun
            if (days.contains(isoDow)) {
                return cand.getTimeInMillis();
            }
        }
        target.add(Calendar.DAY_OF_MONTH, 1);
        return target.getTimeInMillis();
    }
}
