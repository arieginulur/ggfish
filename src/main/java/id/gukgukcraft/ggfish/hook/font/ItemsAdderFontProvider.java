package id.gukgukcraft.ggfish.hook.font;

import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Adapter ItemsAdder {@code FontImageWrapper} berbasis cached reflection handle + glyph cache.
 * Hanya dipanggil untuk pemain Java (pemain Bedrock selalu memakai teks bersih via {@code PlatformProvider}).
 */
public final class ItemsAdderFontProvider implements FontProvider {

    private static final Pattern LEGACY_CODE = Pattern.compile("§.");

    private final Constructor<?> wrapperCtor;
    private final Method existsMethod;
    private final Method getStringMethod;
    private final Method applyPixelsOffsetMethod;
    private final Logger logger;

    private final ConcurrentHashMap<String, String> glyphCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, String> negSpaceCache = new ConcurrentHashMap<>();

    private ItemsAdderFontProvider(
        Constructor<?> wrapperCtor,
        Method existsMethod,
        Method getStringMethod,
        Method applyPixelsOffsetMethod,
        Logger logger
    ) {
        this.wrapperCtor = wrapperCtor;
        this.existsMethod = existsMethod;
        this.getStringMethod = getStringMethod;
        this.applyPixelsOffsetMethod = applyPixelsOffsetMethod;
        this.logger = logger;
    }

    public static Optional<ItemsAdderFontProvider> create(Logger logger) {
        try {
            Class<?> clazz = Class.forName("dev.lone.itemsadder.api.FontImages.FontImageWrapper");
            Constructor<?> ctor = clazz.getConstructor(String.class);
            Method exists = clazz.getMethod("exists");
            Method getString = clazz.getMethod("getString");
            Method applyOffset = null;
            try {
                applyOffset = clazz.getMethod("applyPixelsOffsetToString", String.class, int.class);
            } catch (NoSuchMethodException ignored) {
                // fallback jika versi IA berbeda
            }
            return Optional.of(new ItemsAdderFontProvider(ctor, exists, getString, applyOffset, logger));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        } catch (ReflectiveOperationException e) {
            logger.warn("ItemsAdder detected but failed to bind FontImageWrapper API: {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String providerName() {
        return "ItemsAdder-Font";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public boolean exists(String fontImageId) {
        if (fontImageId == null || fontImageId.isBlank()) return false;
        if (glyphCache.containsKey(fontImageId)) return true;
        try {
            Object wrapper = wrapperCtor.newInstance(fontImageId);
            return Boolean.TRUE.equals(existsMethod.invoke(wrapper));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    @Override
    public Optional<String> glyph(String fontImageId) {
        if (fontImageId == null || fontImageId.isBlank()) return Optional.empty();
        String cached = glyphCache.get(fontImageId);
        if (cached != null) return Optional.of(cached);

        try {
            Object wrapper = wrapperCtor.newInstance(fontImageId);
            if (!Boolean.TRUE.equals(existsMethod.invoke(wrapper))) return Optional.empty();
            Object str = getStringMethod.invoke(wrapper);
            if (str == null) return Optional.empty();
            String clean = stripLegacy(str.toString());
            if (!clean.isEmpty()) {
                glyphCache.put(fontImageId, clean);
            }
            return Optional.of(clean);
        } catch (ReflectiveOperationException e) {
            logger.debug("ItemsAdder FontImage lookup failed for '{}': {}", fontImageId, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public Optional<String> shiftedGlyph(String fontImageId, int pixelOffset) {
        Optional<String> rawOpt = glyph(fontImageId);
        if (rawOpt.isEmpty()) return Optional.empty();
        String raw = rawOpt.get();
        if (pixelOffset == 0 || applyPixelsOffsetMethod == null) {
            return Optional.of(raw);
        }
        try {
            Object shifted = applyPixelsOffsetMethod.invoke(null, raw, pixelOffset);
            return shifted != null ? Optional.of(stripLegacy(shifted.toString())) : Optional.of(raw);
        } catch (ReflectiveOperationException e) {
            return Optional.of(raw);
        }
    }

    @Override
    public String negativeSpace(int pixels) {
        if (pixels == 0 || applyPixelsOffsetMethod == null) return "";
        return negSpaceCache.computeIfAbsent(pixels, this::computePixelOffset);
    }

    private String computePixelOffset(int pixels) {
        String direct = rawOffset(pixels);
        if (!direct.isEmpty()) return direct;

        // Jika ItemsAdder membatasi angka offset besar sekaligus (mis. -105), komposisikan dari langkah yang didukung (-16/-8/-4/-1)
        int sign = pixels < 0 ? -1 : 1;
        int remaining = Math.abs(pixels);
        int[] steps = {64, 32, 16, 8, 4, 2, 1};
        StringBuilder sb = new StringBuilder();
        for (int step : steps) {
            if (remaining < step) continue;
            String unit = rawOffset(sign * step);
            if (unit.isEmpty()) continue;
            int count = remaining / step;
            for (int i = 0; i < count; i++) {
                sb.append(unit);
            }
            remaining %= step;
            if (remaining == 0) break;
        }
        return sb.toString();
    }

    private String rawOffset(int px) {
        try {
            // Gunakan marker sementara agar API ItemsAdder tidak melewatkan string kosong, lalu ambil prefix offset-nya saja
            final String marker = "#";
            Object res = applyPixelsOffsetMethod.invoke(null, marker, px);
            if (res == null) return "";
            String s = stripLegacy(res.toString());
            int idx = s.indexOf(marker);
            return idx > 0 ? s.substring(0, idx) : "";
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    private static String stripLegacy(String raw) {
        return LEGACY_CODE.matcher(raw).replaceAll("");
    }
}
