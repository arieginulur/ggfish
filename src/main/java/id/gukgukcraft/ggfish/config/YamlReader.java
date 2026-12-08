package id.gukgukcraft.ggfish.config;

import dev.dejvokep.boostedyaml.block.implementation.Section;
import id.gukgukcraft.ggfish.config.model.ItemRef;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Helper pembacaan YAML yang toleran tipe (int/double/string) dan memberi pesan error jelas. */
final class YamlReader {

    private YamlReader() {}

    static String string(Section s, String route, String def) {
        Object value = s.get(route);
        return value == null ? def : value.toString();
    }

    static String requireString(Section s, String route) throws ConfigException {
        String value = string(s, route, null);
        if (value == null || value.isBlank()) {
            throw new ConfigException("missing required '" + route + "'");
        }
        return value;
    }

    static int integer(Section s, String route, int def) throws ConfigException {
        Object value = s.get(route);
        if (value == null) return def;
        if (value instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new ConfigException("'" + route + "' must be an integer (got '" + value + "')");
        }
    }

    static double decimal(Section s, String route, double def) throws ConfigException {
        Object value = s.get(route);
        if (value == null) return def;
        if (value instanceof Number n) return n.doubleValue();
        try {
            return Double.parseDouble(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new ConfigException("'" + route + "' must be a number (got '" + value + "')");
        }
    }

    static double requireDecimal(Section s, String route) throws ConfigException {
        if (s.get(route) == null) {
            throw new ConfigException("missing required '" + route + "'");
        }
        return decimal(s, route, 0.0);
    }

    static boolean bool(Section s, String route, boolean def) {
        Object value = s.get(route);
        if (value == null) return def;
        if (value instanceof Boolean b) return b;
        return Boolean.parseBoolean(value.toString().trim());
    }

    static List<String> stringList(Section s, String route) {
        Object value = s.get(route);
        if (value == null) return List.of();
        if (value instanceof List<?> list) {
            List<String> out = new ArrayList<>(list.size());
            for (Object o : list) {
                if (o != null && !o.toString().isBlank()) out.add(o.toString().trim());
            }
            return Collections.unmodifiableList(out);
        }
        String single = value.toString().trim();
        return single.isEmpty() ? List.of() : List.of(single);
    }

    /** Daftar string -> Set UPPERCASE (untuk tag). */
    static Set<String> upperSet(Section s, String route) {
        Set<String> out = new LinkedHashSet<>();
        for (String v : stringList(s, route)) out.add(v.toUpperCase(Locale.ROOT));
        return Collections.unmodifiableSet(out);
    }

    static <E extends Enum<E>> E enumValue(Section s, String route, Class<E> type, E def) throws ConfigException {
        String raw = string(s, route, null);
        if (raw == null || raw.isBlank()) return def;
        return parseEnum(raw, type, route);
    }

    static <E extends Enum<E>> Set<E> enumSet(Section s, String route, Class<E> type) throws ConfigException {
        Set<E> out = new LinkedHashSet<>();
        for (String raw : stringList(s, route)) out.add(parseEnum(raw, type, route));
        return Collections.unmodifiableSet(out);
    }

    static <E extends Enum<E>> E parseEnum(String raw, Class<E> type, String route) throws ConfigException {
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ConfigException("'" + route + "' has invalid value '" + raw + "' (allowed: "
                + java.util.Arrays.toString(type.getEnumConstants()) + ")");
        }
    }

    /** Membaca {@code item-ref} (opsional) + {@code fallback} (WAJIB). */
    static ItemRef itemRef(Section s, String refRoute, String fallbackRoute) throws ConfigException {
        String ref = string(s, refRoute, null);
        String fallbackRaw = requireString(s, fallbackRoute);
        Material fallback = Material.matchMaterial(fallbackRaw.trim());
        if (fallback == null || !fallback.isItem() || fallback.isAir()) {
            throw new ConfigException("'" + fallbackRoute + "' is not a valid vanilla item material: '" + fallbackRaw + "'");
        }
        return new ItemRef(ref == null || ref.isBlank() ? null : ref.trim(), fallback);
    }

    /** {@code RIVER} / {@code minecraft:river} -> {@code minecraft:river}. */
    static String normalizeKey(String raw) {
        String key = raw.trim().toLowerCase(Locale.ROOT);
        return key.contains(":") ? key : "minecraft:" + key;
    }
}
