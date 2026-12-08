package id.gukgukcraft.ggfish.config.model;

import org.bukkit.Material;

/**
 * Referensi item lintas provider ({@code itemsadder:ggfish:rod_bamboo}, {@code nexo:...}, dll.)
 * dengan {@code fallback} vanilla yang WAJIB ada.
 *
 * @param ref      referensi provider, boleh {@code null} jika hanya memakai vanilla
 * @param fallback material vanilla bila provider tidak terpasang / item belum tersedia
 */
public record ItemRef(String ref, Material fallback) {

    public boolean hasProviderRef() {
        return ref != null && !ref.isBlank() && !ref.startsWith("minecraft:");
    }

    /** Prefix provider, mis. {@code itemsadder}. Kosong jika vanilla. */
    public String prefix() {
        if (!hasProviderRef()) return "";
        int idx = ref.indexOf(':');
        return idx < 0 ? "" : ref.substring(0, idx).toLowerCase(java.util.Locale.ROOT);
    }

    /** ID tanpa prefix, mis. {@code ggfish:rod_bamboo}. */
    public String providerId() {
        if (!hasProviderRef()) return "";
        int idx = ref.indexOf(':');
        return idx < 0 ? ref : ref.substring(idx + 1);
    }
}
