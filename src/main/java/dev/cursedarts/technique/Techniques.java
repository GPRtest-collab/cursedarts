package dev.cursedarts.technique;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Techniques {
    private static final Map<String, Technique> ALL = new LinkedHashMap<>();

    public static void bootstrap() {
        register(new BoogieWoogie());
        register(new Shrine());
        register(new IdleDeathGamble());
        register(new BloodManipulation());
        register(new DisasterFlames());
        register(new DisasterTides());
        register(new IceFormation());
    }

    public static void register(Technique t) { ALL.put(t.id(), t); }
    public static Technique get(String id) { return ALL.get(id); }

    public static List<String> ids() {
        List<String> list = new ArrayList<>(ALL.keySet());
        list.add("none");
        return list;
    }
}
