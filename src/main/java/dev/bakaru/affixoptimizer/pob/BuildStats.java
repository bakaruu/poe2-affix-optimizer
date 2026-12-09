package dev.bakaru.affixoptimizer.pob;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The numbers PoB calculated for a build, keyed by PoB's output names (Life, FireResist, TotalEHP...).
 * {@code DPS} is added by the bridge: Full DPS when the build uses it, else the main skill's combined DPS.
 */
public record BuildStats(Map<String, Double> values) {

    public static final String DPS = "DPS";
    public static final String TOTAL_EHP = "TotalEHP";
    public static final String LIFE = "Life";
    public static final String ENERGY_SHIELD = "EnergyShield";
    public static final String ARMOUR = "Armour";
    public static final String EVASION = "Evasion";

    public BuildStats {
        values = java.util.Collections.unmodifiableMap(new TreeMap<>(values));
    }

    public double get(String key) {
        return values.getOrDefault(key, 0.0);
    }

    public boolean has(String key) {
        return values.containsKey(key);
    }

    public double dps() {
        return get(DPS);
    }

    public double totalEhp() {
        return get(TOTAL_EHP);
    }

    public double resist(Element element) {
        return get(element.pobName() + "Resist");
    }

    /** The cap for a resistance: PoB's ...ResistMax when known, else the default 75 (chaos too). */
    public double resistCap(Element element) {
        String key = element.pobName() + "ResistMax";
        return has(key) ? get(key) : 75.0;
    }

    /** New minus this, for every key in either. */
    public Map<String, Double> diff(BuildStats newer) {
        Map<String, Double> result = new LinkedHashMap<>();
        TreeMap<String, Double> keys = new TreeMap<>(values);
        keys.putAll(newer.values);
        for (String key : keys.keySet()) {
            double delta = newer.get(key) - get(key);
            if (Math.abs(delta) > 1e-9) {
                result.put(key, delta);
            }
        }
        return result;
    }

    public enum Element {
        FIRE("Fire"), COLD("Cold"), LIGHTNING("Lightning"), CHAOS("Chaos");

        private final String pobName;

        Element(String pobName) {
            this.pobName = pobName;
        }

        public String pobName() {
            return pobName;
        }

        public static final Element[] ELEMENTAL = {FIRE, COLD, LIGHTNING};
    }
}
