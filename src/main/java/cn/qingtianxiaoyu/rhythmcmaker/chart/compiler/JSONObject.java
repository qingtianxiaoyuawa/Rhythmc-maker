package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import com.google.gson.*;
import java.util.*;

/** Ordered, mutable JSON for the compiler. Only the Maker Gson dependency is needed. */
final class JSONObject extends LinkedHashMap<String,Object> {
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    static JSONObject parse(String input) {
        return (JSONObject) convert(JsonParser.parseString(input));
    }

    static Object convert(JsonElement value) {
        if (value.isJsonNull()) return null;
        if (value.isJsonObject()) {
            var result = new JSONObject();
            value.getAsJsonObject().entrySet().forEach(e -> result.put(e.getKey(), convert(e.getValue())));
            return result;
        }
        if (value.isJsonArray()) {
            var result = new JSONArray();
            for (var child : value.getAsJsonArray()) result.add(convert(child));
            return result;
        }
        var p = value.getAsJsonPrimitive();
        if (p.isNumber()) return p.getAsBigDecimal();
        if (p.isBoolean()) return p.getAsBoolean();
        return p.getAsString();
    }

    String toJSONString() { return JSON.toJson(this); }
    String getString(String k) { return Objects.toString(get(k), null); }
    Boolean getBoolean(String k) { return (Boolean) get(k); }
    boolean getBooleanValue(String k) { return Boolean.TRUE.equals(get(k)); }
    Double getDouble(String k) { return get(k) == null ? null : getDoubleValue(k); }
    double getDoubleValue(String k) { return ((Number)getOrDefault(k,0)).doubleValue(); }
    int getIntValue(String k) { return ((Number)getOrDefault(k,0)).intValue(); }
    float getFloatValue(String k) { return ((Number)getOrDefault(k,0)).floatValue(); }
    JSONArray getJSONArray(String k) { return (JSONArray)get(k); }
    JSONObject getJSONObject(String k) { return (JSONObject)get(k); }
}

final class JSONArray extends ArrayList<Object> {
    JSONArray() {}
    JSONArray(Collection<?> values) { super(values); }
    JSONObject getJSONObject(int i) { return (JSONObject)get(i); }
    double getDoubleValue(int i) { return ((Number)get(i)).doubleValue(); }
    int getIntValue(int i) { return ((Number)get(i)).intValue(); }
    float getFloatValue(int i) { return ((Number)get(i)).floatValue(); }
}
