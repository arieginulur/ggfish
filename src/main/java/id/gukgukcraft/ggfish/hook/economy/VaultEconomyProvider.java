package id.gukgukcraft.ggfish.hook.economy;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Adapter Vault Economy berbasis cached reflection handle agar 100% aman sebagai soft-depend.
 */
public final class VaultEconomyProvider implements EconomyProvider {

    private final Object economy;
    private final Method getBalanceMethod;
    private final Method hasMethod;
    private final Method withdrawMethod;
    private final Method depositMethod;
    private final Method formatMethod;
    private final Method responseSuccessMethod;
    private final Logger logger;

    private VaultEconomyProvider(
        Object economy,
        Method getBalanceMethod,
        Method hasMethod,
        Method withdrawMethod,
        Method depositMethod,
        Method formatMethod,
        Method responseSuccessMethod,
        Logger logger
    ) {
        this.economy = economy;
        this.getBalanceMethod = getBalanceMethod;
        this.hasMethod = hasMethod;
        this.withdrawMethod = withdrawMethod;
        this.depositMethod = depositMethod;
        this.formatMethod = formatMethod;
        this.responseSuccessMethod = responseSuccessMethod;
        this.logger = logger;
    }

    public static Optional<VaultEconomyProvider> create(Logger logger) {
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null || rsp.getProvider() == null) {
                logger.warn("Vault detected, but no Economy provider plugin (e.g. EssentialsX/CMI) is registered.");
                return Optional.empty();
            }
            Object provider = rsp.getProvider();
            Class<?> responseClass = Class.forName("net.milkbowl.vault.economy.EconomyResponse");

            return Optional.of(new VaultEconomyProvider(
                provider,
                econClass.getMethod("getBalance", OfflinePlayer.class),
                econClass.getMethod("has", OfflinePlayer.class, double.class),
                econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class),
                econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class),
                econClass.getMethod("format", double.class),
                responseClass.getMethod("transactionSuccess"),
                logger
            ));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        } catch (ReflectiveOperationException e) {
            logger.warn("Vault detected but failed to bind Economy API: {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String providerName() {
        return "Vault";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public double balance(OfflinePlayer player) {
        try {
            Object res = getBalanceMethod.invoke(economy, player);
            return res instanceof Number n ? n.doubleValue() : 0.0;
        } catch (ReflectiveOperationException e) {
            logger.debug("Vault getBalance failed: {}", e.getMessage());
            return 0.0;
        }
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        if (amount <= 0.0) return true;
        try {
            return Boolean.TRUE.equals(hasMethod.invoke(economy, player, amount));
        } catch (ReflectiveOperationException e) {
            logger.debug("Vault has failed: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean withdraw(OfflinePlayer player, double amount) {
        if (amount <= 0.0) return true;
        try {
            Object resp = withdrawMethod.invoke(economy, player, amount);
            return resp != null && Boolean.TRUE.equals(responseSuccessMethod.invoke(resp));
        } catch (ReflectiveOperationException e) {
            logger.debug("Vault withdraw failed: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean deposit(OfflinePlayer player, double amount) {
        if (amount <= 0.0) return true;
        try {
            Object resp = depositMethod.invoke(economy, player, amount);
            return resp != null && Boolean.TRUE.equals(responseSuccessMethod.invoke(resp));
        } catch (ReflectiveOperationException e) {
            logger.debug("Vault deposit failed: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public String format(double amount) {
        try {
            Object res = formatMethod.invoke(economy, amount);
            return res != null ? res.toString() : String.format("$%.1f", amount);
        } catch (ReflectiveOperationException e) {
            return String.format("$%.1f", amount);
        }
    }
}
