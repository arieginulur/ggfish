package id.gukgukcraft.ggfish.hook.economy;

import org.bukkit.OfflinePlayer;

/** Abstraksi ekonomi (Vault) untuk jual ikan, beli gear, upgrade tas, dan repair durability. */
public interface EconomyProvider {

    String providerName();

    boolean isAvailable();

    double balance(OfflinePlayer player);

    boolean has(OfflinePlayer player, double amount);

    boolean withdraw(OfflinePlayer player, double amount);

    boolean deposit(OfflinePlayer player, double amount);

    String format(double amount);

    static EconomyProvider none() {
        return new EconomyProvider() {
            @Override public String providerName() { return "None"; }
            @Override public boolean isAvailable() { return false; }
            @Override public double balance(OfflinePlayer player) { return 0.0; }
            @Override public boolean has(OfflinePlayer player, double amount) { return false; }
            @Override public boolean withdraw(OfflinePlayer player, double amount) { return false; }
            @Override public boolean deposit(OfflinePlayer player, double amount) { return false; }
            @Override public String format(double amount) { return String.format("$%.1f", amount); }
        };
    }
}
