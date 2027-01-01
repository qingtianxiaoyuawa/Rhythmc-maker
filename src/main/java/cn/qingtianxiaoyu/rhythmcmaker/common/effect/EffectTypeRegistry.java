package cn.qingtianxiaoyu.rhythmcmaker.common.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Registry for built-in and project-defined effect types. */
public final class EffectTypeRegistry {
    private static final EffectTypeRegistry INSTANCE = new EffectTypeRegistry();
    // Registrations are rare. Publish order and lookup together; render frames only read.
    private record Index(List<EffectTypeDefinition> types, Map<String, Integer> order) {}
    private volatile Index index = new Index(List.of(), Map.of());

    private EffectTypeRegistry() {
        registerBuiltIns();
    }

    public static EffectTypeRegistry getInstance() {
        return INSTANCE;
    }

    public synchronized void register(EffectTypeDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        var snapshot = index;
        String key = definition.eventType();
        if (snapshot.order.containsKey(key)) throw new IllegalArgumentException("Effect type already registered: " + key);
        var definitions = new ArrayList<>(snapshot.types);
        var order = new HashMap<>(snapshot.order);
        order.put(key, definitions.size());
        definitions.add(definition);
        index = new Index(List.copyOf(definitions), Map.copyOf(order));
    }

    public EffectTypeDefinition find(String eventType) {
        if (eventType == null) return null;
        var snapshot = index;
        Integer position = snapshot.order.get(eventType);
        if (position == null) position = snapshot.order.get(eventType.trim().toUpperCase(Locale.ROOT));
        return position == null ? null : snapshot.types.get(position);
    }

    public List<EffectTypeDefinition> definitions() {
        return index.types;
    }

    public int orderOf(String canonicalType) {
        return canonicalType == null ? Integer.MAX_VALUE : index.order.getOrDefault(canonicalType, Integer.MAX_VALUE);
    }

    private void registerBuiltIns() {
        for (cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterType type
                : cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterSchema.getInstance().types()) register(type.definition());
    }
}
