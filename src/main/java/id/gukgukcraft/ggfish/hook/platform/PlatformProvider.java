package id.gukgukcraft.ggfish.hook.platform;

import org.bukkit.entity.Player;

import java.util.UUID;

/** Abstraksi deteksi platform Java Edition vs Bedrock Edition (Floodgate / Geyser). */
public interface PlatformProvider {

    String providerName();

    boolean isBedrock(UUID playerUuid);

    default boolean isBedrock(Player player) {
        return player != null && isBedrock(player.getUniqueId());
    }

    static PlatformProvider javaOnly() {
        return new PlatformProvider() {
            @Override
            public String providerName() { return "Java-Only"; }

            @Override
            public boolean isBedrock(UUID playerUuid) { return false; }
        };
    }
}
