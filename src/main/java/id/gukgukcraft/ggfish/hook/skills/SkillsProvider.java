package id.gukgukcraft.ggfish.hook.skills;

import org.bukkit.entity.Player;

/**
 * Interface modular untuk integrasi plugin RPG/Skills pihak ketiga (mis. AuraSkills 2.x).
 * Tidak boleh ada import langsung plugin eksternal di luar package {@code hook.*}.
 */
public interface SkillsProvider {

    boolean isAvailable();

    String providerName();

    /** Menambahkan XP ke skill Fishing milik pemain pada plugin Skills eksternal. */
    void awardFishingXp(Player player, double xpAmount, boolean applyMultipliers);

    /** Membaca nilai stat LUCK pemain saat ini (0.0 jika tidak tersedia). */
    double getLuckStat(Player player);

    /** Menjeda sementara ActionBar idle milik plugin Skills eksternal (non-persisten, aman saat crash). */
    void pauseActionBar(Player player, int ticks);

    static SkillsProvider none() {
        return new SkillsProvider() {
            @Override
            public boolean isAvailable() { return false; }

            @Override
            public String providerName() { return "None"; }

            @Override
            public void awardFishingXp(Player player, double xpAmount, boolean applyMultipliers) {}

            @Override
            public double getLuckStat(Player player) { return 0.0; }

            @Override
            public void pauseActionBar(Player player, int ticks) {}
        };
    }
}
