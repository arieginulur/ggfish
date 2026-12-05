package id.gukgukcraft.ggfish;

import dev.dejvokep.boostedyaml.YamlDocument;
import dev.dejvokep.boostedyaml.dvs.versioning.BasicVersioning;
import dev.dejvokep.boostedyaml.settings.dumper.DumperSettings;
import dev.dejvokep.boostedyaml.settings.general.GeneralSettings;
import dev.dejvokep.boostedyaml.settings.loader.LoaderSettings;
import dev.dejvokep.boostedyaml.settings.updater.UpdaterSettings;
import id.gukgukcraft.ggfish.database.DatabaseManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;

public final class GGFish extends JavaPlugin {

    private YamlDocument mainConfig;
    private DatabaseManager databaseManager;

    @Override
    public void onEnable() {
        long startTime = System.currentTimeMillis();

        try {
            loadMainConfig();
        } catch (IOException e) {
            getSLF4JLogger().error("Failed to load config.yml. Disabling GGFish.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.databaseManager = new DatabaseManager(getSLF4JLogger());
        try {
            DatabaseManager.Config dbConfig = new DatabaseManager.Config(
                mainConfig.getString("database.host", "127.0.0.1"),
                mainConfig.getInt("database.port", 3306),
                mainConfig.getString("database.name", "ggfish_dev"),
                mainConfig.getString("database.username", "root"),
                mainConfig.getString("database.password", ""),
                mainConfig.getBoolean("database.use-ssl", false),
                mainConfig.getInt("database.pool.maximum-pool-size", 10),
                mainConfig.getInt("database.pool.minimum-idle", 2),
                mainConfig.getLong("database.pool.connection-timeout-ms", 5000L),
                mainConfig.getLong("database.pool.max-lifetime-ms", 1800000L),
                mainConfig.getLong("database.pool.keepalive-time-ms", 300000L)
            );
            this.databaseManager.initialize(dbConfig);
        } catch (SQLException e) {
            getSLF4JLogger().error("Failed to initialize MySQL database connection. Disabling GGFish.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        long elapsed = System.currentTimeMillis() - startTime;
        getSLF4JLogger().info("GGFish v{} enabled successfully in {}ms (Author: Ardgin).",
            getPluginMeta().getVersion(), elapsed);
    }

    @Override
    public void onDisable() {
        if (this.databaseManager != null) {
            this.databaseManager.shutdown();
        }
        getSLF4JLogger().info("GGFish disabled cleanly.");
    }

    private void loadMainConfig() throws IOException {
        File configFile = new File(getDataFolder(), "config.yml");
        try (InputStream defaults = getResource("config.yml")) {
            if (defaults == null) {
                throw new IOException("Default config.yml not found inside plugin JAR.");
            }
            this.mainConfig = YamlDocument.create(
                configFile,
                defaults,
                GeneralSettings.DEFAULT,
                LoaderSettings.builder().setAutoUpdate(true).build(),
                DumperSettings.DEFAULT,
                UpdaterSettings.builder()
                    .setVersioning(new BasicVersioning("config-version"))
                    .build()
            );
            this.mainConfig.update();
            this.mainConfig.save();
        }
    }

    public YamlDocument getMainConfig() {
        return mainConfig;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }
}
