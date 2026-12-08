package id.gukgukcraft.ggfish.config;

/** Error validasi satu entri konfigurasi. Entri dilewati, plugin tetap berjalan. */
public final class ConfigException extends Exception {

    public ConfigException(String message) {
        super(message);
    }
}
