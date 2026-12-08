package id.gukgukcraft.ggfish.hook.platform;

import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Adapter deteksi Bedrock untuk Floodgate (prioritas utama) atau Geyser-Spigot
 * tanpa hard-dependency agar plugin tetap dapat di-compile & dijalankan di lingkungan dev minimal.
 */
public final class FloodgatePlatformProvider implements PlatformProvider {

    private final String name;
    private final Object apiInstance;
    private final Method checkMethod;
    private final Logger logger;

    private FloodgatePlatformProvider(String name, Object apiInstance, Method checkMethod, Logger logger) {
        this.name = name;
        this.apiInstance = apiInstance;
        this.checkMethod = checkMethod;
        this.logger = logger;
    }

    public static PlatformProvider detect(Logger logger) {
        PlatformProvider floodgate = tryReflect(
            "Floodgate",
            "org.geysermc.floodgate.api.FloodgateApi",
            "getInstance",
            "isFloodgatePlayer",
            logger
        );
        if (floodgate != null) return floodgate;

        PlatformProvider geyser = tryReflect(
            "Geyser",
            "org.geysermc.geyser.api.GeyserApi",
            "api",
            "isBedrockPlayer",
            logger
        );
        if (geyser != null) return geyser;

        return PlatformProvider.javaOnly();
    }

    private static PlatformProvider tryReflect(
        String label,
        String className,
        String instanceMethodName,
        String checkMethodName,
        Logger logger
    ) {
        try {
            Class<?> apiClass = Class.forName(className);
            Method getInstance = apiClass.getMethod(instanceMethodName);
            Object instance = getInstance.invoke(null);
            if (instance == null) return null;
            Method check = apiClass.getMethod(checkMethodName, UUID.class);
            return new FloodgatePlatformProvider(label, instance, check, logger);
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (ReflectiveOperationException e) {
            logger.warn("Detected {} classes but failed to bind API: {}", label, e.getMessage());
            return null;
        }
    }

    @Override
    public String providerName() {
        return name;
    }

    @Override
    public boolean isBedrock(UUID playerUuid) {
        if (playerUuid == null) return false;
        try {
            Object result = checkMethod.invoke(apiInstance, playerUuid);
            return Boolean.TRUE.equals(result);
        } catch (ReflectiveOperationException e) {
            logger.debug("Bedrock check failed via {}: {}", name, e.getMessage());
            return false;
        }
    }
}
