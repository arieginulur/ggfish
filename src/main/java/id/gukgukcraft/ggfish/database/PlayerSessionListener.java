package id.gukgukcraft.ggfish.database;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Memuat profil pemain secara async saat join dan menyimpannya saat quit. */
public final class PlayerSessionListener implements Listener {

    private final PlayerDataCache cache;

    public PlayerSessionListener(PlayerDataCache cache) {
        this.cache = cache;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        cache.loadAsync(player.getUniqueId(), player.getName());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        cache.saveAndUnloadAsync(event.getPlayer().getUniqueId());
    }
}
