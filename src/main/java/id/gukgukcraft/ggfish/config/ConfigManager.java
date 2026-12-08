package id.gukgukcraft.ggfish.config;

import dev.dejvokep.boostedyaml.YamlDocument;
import dev.dejvokep.boostedyaml.dvs.versioning.BasicVersioning;
import dev.dejvokep.boostedyaml.settings.dumper.DumperSettings;
import dev.dejvokep.boostedyaml.settings.general.GeneralSettings;
import dev.dejvokep.boostedyaml.settings.loader.LoaderSettings;
import dev.dejvokep.boostedyaml.settings.updater.UpdaterSettings;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Mengelola seluruh file konfigurasi GGFish:
 * <ul>
 *     <li>{@code config.yml} dan {@code messages.yml} dengan BoostedYAML auto-update</li>
 *     <li>Ekstraksi file starter ({@code zones.yml}, {@code tackle/*.yml}, {@code fish/*.yml}) pada run pertama</li>
 *     <li>Auto-scan &amp; atomic swap {@link ContentRegistry} saat startup maupun {@code /ggfish reload}</li>
 * </ul>
 */
public final class ConfigManager {

    public record ReloadResult(ContentRegistry registry, int errors, int warnings, long elapsedMs) {}

    private static final List<String> STARTER_RESOURCES = List.of(
        "zones.yml",
        "npcs.yml",
        "missions.yml",
        "badges.yml",
        "events.yml",
        "tackle/rods.yml",
        "tackle/reels.yml",
        "tackle/lines.yml",
        "tackle/hooks_lures.yml",
        "tackle/baits.yml",
        "fish/home_island.yml",
        "fish/deepwood.yml",
        "fish/coastal_bay.yml",
        "fish/mirefen.yml",
        "fish/deep_sea.yml",
        "fish/events/event_species.yml"
    );

    private final JavaPlugin plugin;
    private final AtomicReference<MainSettings> settingsRef = new AtomicReference<>();
    private final AtomicReference<Messages> messagesRef = new AtomicReference<>();
    private final AtomicReference<ContentRegistry> registryRef = new AtomicReference<>(ContentRegistry.empty());

    private YamlDocument mainConfigDoc;
    private YamlDocument messagesDoc;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public ReloadResult loadAll() throws IOException {
        long start = System.currentTimeMillis();

        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            throw new IOException("Unable to create plugin data folder: " + plugin.getDataFolder());
        }

        this.mainConfigDoc = loadVersionedYaml("config.yml", "config-version");
        this.messagesDoc = loadVersionedYaml("messages.yml", "messages-version");
        this.settingsRef.set(MainSettings.fromYaml(this.mainConfigDoc));
        this.messagesRef.set(new Messages(this.messagesDoc));

        extractStartersIfAbsent();

        ContentLoader loader = new ContentLoader(plugin.getSLF4JLogger(), plugin.getDataFolder());
        ContentRegistry loaded = loader.load();
        this.registryRef.set(loaded);

        long elapsed = System.currentTimeMillis() - start;
        plugin.getSLF4JLogger().info("Loaded content ({}) in {}ms [errors={}, warnings={}].",
            loaded.summary(), elapsed, loader.errorCount(), loader.warningCount());

        return new ReloadResult(loaded, loader.errorCount(), loader.warningCount(), elapsed);
    }

    private YamlDocument loadVersionedYaml(String resourcePath, String versionKey) throws IOException {
        File targetFile = new File(plugin.getDataFolder(), resourcePath);
        try (InputStream defaults = plugin.getResource(resourcePath)) {
            if (defaults == null) {
                throw new IOException("Default resource '" + resourcePath + "' not found inside plugin JAR.");
            }
            YamlDocument doc = YamlDocument.create(
                targetFile,
                defaults,
                GeneralSettings.DEFAULT,
                LoaderSettings.builder().setAutoUpdate(true).build(),
                DumperSettings.DEFAULT,
                UpdaterSettings.builder()
                    .setVersioning(new BasicVersioning(versionKey))
                    .build()
            );
            doc.update();
            doc.save();
            return doc;
        }
    }

    /**
     * Hanya mengekstrak file starter jika folder/file belum ada agar admin bebas
     * menghapus atau mengganti nama file tanpa dibuat ulang setiap restart.
     */
    private void extractStartersIfAbsent() {
        File tackleDir = new File(plugin.getDataFolder(), "tackle");
        File fishDir = new File(plugin.getDataFolder(), "fish");
        boolean extractTackle = !tackleDir.exists();
        boolean extractFish = !fishDir.exists();

        for (String path : STARTER_RESOURCES) {
            if (path.startsWith("tackle/") && !extractTackle) continue;
            if (path.startsWith("fish/") && !extractFish) continue;

            File outFile = new File(plugin.getDataFolder(), path);
            if (!outFile.exists() && plugin.getResource(path) != null) {
                plugin.saveResource(path, false);
            }
        }
    }

    public MainSettings settings() { return settingsRef.get(); }
    public Messages messages() { return messagesRef.get(); }
    public ContentRegistry registry() { return registryRef.get(); }
    public YamlDocument mainConfigDocument() { return mainConfigDoc; }
}
