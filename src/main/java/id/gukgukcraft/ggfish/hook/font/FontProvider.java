package id.gukgukcraft.ggfish.hook.font;

import java.util.Optional;

/** Abstraksi Custom Bitmap Font / GUI Overlay / Minigame HUD (ItemsAdder FontImage — khusus pemain Java). */
public interface FontProvider {

    String providerName();

    boolean isAvailable();

    boolean exists(String fontImageId);

    /** Mengembalikan string unicode glyph bersih (tanpa kode warna legacy) untuk {@code fontImageId}. */
    Optional<String> glyph(String fontImageId);

    /** Mengembalikan string unicode glyph dengan pergeseran piksel (mis. {@code -8} untuk Chest GUI overlay). */
    Optional<String> shiftedGlyph(String fontImageId, int pixelOffset);

    /** Mengembalikan karakter negative-space untuk menggeser piksel antar segmen HUD (mis. {@code -1}). */
    default String negativeSpace(int pixels) {
        return "";
    }

    static FontProvider none() {
        return new FontProvider() {
            @Override public String providerName() { return "None"; }
            @Override public boolean isAvailable() { return false; }
            @Override public boolean exists(String fontImageId) { return false; }
            @Override public Optional<String> glyph(String fontImageId) { return Optional.empty(); }
            @Override public Optional<String> shiftedGlyph(String fontImageId, int pixelOffset) { return Optional.empty(); }
        };
    }
}
