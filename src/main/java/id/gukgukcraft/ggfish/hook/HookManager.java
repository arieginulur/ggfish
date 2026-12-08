package id.gukgukcraft.ggfish.hook;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.hook.economy.EconomyProvider;
import id.gukgukcraft.ggfish.hook.economy.VaultEconomyProvider;
import id.gukgukcraft.ggfish.hook.font.FontProvider;
import id.gukgukcraft.ggfish.hook.font.ItemsAdderFontProvider;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.hook.item.ItemsAdderItemProvider;
import id.gukgukcraft.ggfish.hook.placeholder.PlaceholderBridge;
import id.gukgukcraft.ggfish.hook.platform.FloodgatePlatformProvider;
import id.gukgukcraft.ggfish.hook.platform.PlatformProvider;
import id.gukgukcraft.ggfish.hook.region.RegionProvider;
import id.gukgukcraft.ggfish.hook.region.WorldGuardRegionProvider;
import id.gukgukcraft.ggfish.hook.skills.AuraSkillsProvider;
import id.gukgukcraft.ggfish.hook.skills.SkillsProvider;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Deteksi &amp; registrasi terpusat seluruh soft-depend plugin pihak ketiga.
 * Tidak boleh ada import plugin eksternal di luar package {@code hook.*}.
 */
public final class HookManager {

    private final JavaPlugin plugin;
    private final Logger logger;
    private final ItemResolver itemResolver = new ItemResolver();
    private final List<String> activeHooks = new ArrayList<>();

    private PlatformProvider platformProvider = PlatformProvider.javaOnly();
    private RegionProvider regionProvider = RegionProvider.none();
    private EconomyProvider economyProvider = EconomyProvider.none();
    private FontProvider fontProvider = FontProvider.none();
    private SkillsProvider skillsProvider = SkillsProvider.none();
    private Runnable placeholderUnregisterAction;

    public HookManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.logger = plugin.getSLF4JLogger();
    }

    public void initialize() {
        PluginManager pm = plugin.getServer().getPluginManager();

        // 1. Cross-Platform Bedrock Detection (Floodgate / Geyser)
        if (pm.isPluginEnabled("floodgate") || pm.isPluginEnabled("Geyser-Spigot")) {
            this.platformProvider = FloodgatePlatformProvider.detect(logger);
            if (!"Java-Only".equals(this.platformProvider.providerName())) {
                activeHooks.add(this.platformProvider.providerName());
            }
        }

        // 2. Primary Resource Pack & Custom Items + Font Images (ItemsAdder)
        if (pm.isPluginEnabled("ItemsAdder")) {
            ItemsAdderItemProvider.create(logger).ifPresent(provider -> {
                itemResolver.register(provider);
                activeHooks.add("ItemsAdder");
            });
            ItemsAdderFontProvider.create(logger).ifPresent(fp -> this.fontProvider = fp);
        }

        // 3. Regions (WorldGuard)
        if (pm.isPluginEnabled("WorldGuard")) {
            WorldGuardRegionProvider.create(logger).ifPresent(provider -> {
                this.regionProvider = provider;
                activeHooks.add("WorldGuard");
            });
        }

        // 4. Economy (Vault)
        if (pm.isPluginEnabled("Vault")) {
            VaultEconomyProvider.create(logger).ifPresent(provider -> {
                this.economyProvider = provider;
                activeHooks.add("Vault");
            });
        }

        // 5. RPG Skills (AuraSkills 2.x — XP Fishing, Luck Synergy, & ActionBar Pause)
        if (pm.isPluginEnabled("AuraSkills")) {
            AuraSkillsProvider.create(logger).ifPresent(provider -> {
                this.skillsProvider = provider;
                activeHooks.add("AuraSkills");
            });
        }

        logger.info("HookManager initialized: platform={}, activeHooks={}",
            platformProvider.providerName(), activeHooks.isEmpty() ? "none (Vanilla Fallback)" : activeHooks);
    }

    /** Dipanggil setelah seluruh service GGFish siap agar PlaceholderAPI dapat membaca cache &amp; forecast. */
    public void registerPlaceholders(GGFish ggFish) {
        PluginManager pm = plugin.getServer().getPluginManager();
        if (!pm.isPluginEnabled("PlaceholderAPI")) return;
        try {
            PlaceholderBridge.register(ggFish).ifPresent(unregister -> {
                this.placeholderUnregisterAction = unregister;
                if (!activeHooks.contains("PlaceholderAPI")) {
                    activeHooks.add("PlaceholderAPI");
                }
                logger.info("Registered PlaceholderAPI expansion (%ggfish_*%).");
            });
        } catch (Throwable t) {
            logger.warn("Failed registering PlaceholderAPI expansion: {}", t.getMessage());
        }
    }

    public void unregisterPlaceholders() {
        if (this.placeholderUnregisterAction != null) {
            try {
                this.placeholderUnregisterAction.run();
            } catch (Throwable ignored) {}
            this.placeholderUnregisterAction = null;
        }
    }

    public PlatformProvider platform() {
        return platformProvider;
    }

    public ItemResolver items() {
        return itemResolver;
    }

    public RegionProvider regions() {
        return regionProvider;
    }

    public EconomyProvider economy() {
        return economyProvider;
    }

    public FontProvider fonts() {
        return fontProvider;
    }

    public SkillsProvider skills() {
        return skillsProvider;
    }

    public List<String> activeHooks() {
        return Collections.unmodifiableList(activeHooks);
    }

    public String summary() {
        return activeHooks.isEmpty() ? "Vanilla Fallback" : String.join(", ", activeHooks);
    }
}
