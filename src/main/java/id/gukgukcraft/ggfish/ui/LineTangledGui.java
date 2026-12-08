package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.antimacro.AntiMacroService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Verifikasi Anti-Macro ringan 27-slot (1-tap ramah Java &amp; Bedrock, anti-bot sweep):
 * pemain cukup klik 1x ikon {@code ui_line_tangled} yang bersinar di posisi acak (di antara beberapa decoy ranting/rumput laut).
 * Jika salah klik atau klik instan &lt; 180ms, posisi langsung diacak ulang!
 */
public final class LineTangledGui extends MenuHolder {

    private static final int[] CANDIDATE_SLOTS = {
        1, 2, 3, 4, 5, 6, 7,
        10, 11, 12, 13, 14, 15, 16,
        19, 20, 21, 22, 23, 24, 25
    };

    private static final Material[] DECOY_MATERIALS = {
        Material.KELP, Material.STICK, Material.SEAGRASS, Material.BONE
    };

    private static final String[] DECOY_NAMES = {
        "<dark_gray>Rumput Laut (Bukan Senar)</dark_gray>",
        "<dark_gray>Ranting Kayu (Bukan Senar)</dark_gray>",
        "<dark_gray>Lamun Air (Bukan Senar)</dark_gray>",
        "<dark_gray>Tulang Ikan (Bukan Senar)</dark_gray>"
    };

    private final GGFish plugin;
    private final AntiMacroService antiMacro;
    private int targetSlot;
    private final Map<Integer, Integer> decoyBySlot = new HashMap<>();
    private long openedAtMs;

    public LineTangledGui(GGFish plugin, Player player, AntiMacroService antiMacro) {
        super(3, plugin.getConfigManager().messages().parse("<gold><bold>⚠ Senar Kusut — Urai Senar!</bold></gold>"));
        this.plugin = plugin;
        this.antiMacro = antiMacro;
        reshuffle();
    }

    private void reshuffle() {
        List<Integer> pool = new ArrayList<>(CANDIDATE_SLOTS.length);
        for (int s : CANDIDATE_SLOTS) pool.add(s);
        Collections.shuffle(pool);

        this.targetSlot = pool.get(0);
        this.decoyBySlot.clear();
        for (int i = 0; i < DECOY_MATERIALS.length && (i + 1) < pool.size(); i++) {
            this.decoyBySlot.put(pool.get(i + 1), i);
        }
    }

    @Override
    protected void render(Player player) {
        this.openedAtMs = System.currentTimeMillis();
        ItemResolver r = plugin.getHookManager().items();

        for (int s = 0; s < 27; s++) {
            if (s == targetSlot) {
                setButton(s, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.LINE_TANGLED))
                    .name("<gold><bold>▶ KLIK UNTUK MENGURAI SENAR!</bold></gold>")
                    .line("<gray>Senar pancinganmu kusut sementara.</gray>")
                    .line("<green>Klik ikon ini 1x untuk melanjutkannya.</green>")
                    .glint(true)
                    .build(),
                    e -> {
                        if (antiMacro.tryUntangle(player, openedAtMs)) {
                            player.closeInventory();
                        } else {
                            reshuffle();
                            open(player);
                        }
                    });
            } else if (decoyBySlot.containsKey(s)) {
                int idx = decoyBySlot.get(s);
                setButton(s, GuiItemBuilder.of(DECOY_MATERIALS[idx])
                    .name(DECOY_NAMES[idx])
                    .line("<gray>Cari ikon <gold>Senar Kusut yang bersinar</gold>.</gray>")
                    .build(),
                    e -> {
                        antiMacro.markWrongClick(player);
                        reshuffle();
                        open(player);
                    });
            } else {
                setButton(s, GuiItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE)
                    .name("<dark_gray>Klik ikon Senar Kusut yang bersinar</dark_gray>")
                    .build(),
                    e -> {
                        antiMacro.markWrongClick(player);
                        reshuffle();
                        open(player);
                    });
            }
        }
    }
}
