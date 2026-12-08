package id.gukgukcraft.ggfish.hook.skills;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter soft-depend AuraSkills 2.x berbasis cached reflection (0 hard dependency di compile-time):
 * <ul>
 *     <li>Menyalurkan XP Fishing ke {@code Skills.FISHING} ({@code addSkillXp} / {@code addSkillXpRaw})</li>
 *     <li>Membaca stat {@code Stats.LUCK} untuk sinergi Luck ringan &amp; berbatas</li>
 *     <li>Menjeda sementara ActionBar idle AuraSkills selama duel minigame (non-persisten, tanpa ubah {@code /abtoggle})</li>
 * </ul>
 */
public final class AuraSkillsProvider implements SkillsProvider {

    private final Logger logger;
    private final Method apiGetMethod;
    private final Method getUserMethod;
    private final Method addSkillXpMethod;
    private final Method addSkillXpRawMethod;
    private final Method getStatLevelMethod;
    private final Object fishingSkillEnum;
    private final Object luckStatEnum;

    // Optional non-persistent ActionBar pause handles (probe across AuraSkills 2.0–2.4+ safely)
    private final Method userPauseActionBarMethod;
    private final Object internalActionBarManager;
    private final Method internalSetPausedMethod;
    private final Method internalGetUserMethod;

    private AuraSkillsProvider(
        Logger logger,
        Method apiGetMethod,
        Method getUserMethod,
        Method addSkillXpMethod,
        Method addSkillXpRawMethod,
        Method getStatLevelMethod,
        Object fishingSkillEnum,
        Object luckStatEnum,
        Method userPauseActionBarMethod,
        Object internalActionBarManager,
        Method internalSetPausedMethod,
        Method internalGetUserMethod
    ) {
        this.logger = logger;
        this.apiGetMethod = apiGetMethod;
        this.getUserMethod = getUserMethod;
        this.addSkillXpMethod = addSkillXpMethod;
        this.addSkillXpRawMethod = addSkillXpRawMethod;
        this.getStatLevelMethod = getStatLevelMethod;
        this.fishingSkillEnum = fishingSkillEnum;
        this.luckStatEnum = luckStatEnum;
        this.userPauseActionBarMethod = userPauseActionBarMethod;
        this.internalActionBarManager = internalActionBarManager;
        this.internalSetPausedMethod = internalSetPausedMethod;
        this.internalGetUserMethod = internalGetUserMethod;
    }

    public static Optional<AuraSkillsProvider> create(Logger logger) {
        try {
            Class<?> apiClass = Class.forName("dev.aurelium.auraskills.api.AuraSkillsApi");
            Class<?> userClass = Class.forName("dev.aurelium.auraskills.api.user.SkillsUser");
            Class<?> skillInterface = Class.forName("dev.aurelium.auraskills.api.skill.Skill");
            Class<?> skillsEnum = Class.forName("dev.aurelium.auraskills.api.skill.Skills");
            Class<?> statInterface = Class.forName("dev.aurelium.auraskills.api.stat.Stat");
            Class<?> statsEnum = Class.forName("dev.aurelium.auraskills.api.stat.Stats");

            Method apiGet = apiClass.getMethod("get");
            Method getUser = apiClass.getMethod("getUser", UUID.class);
            Method addXp = userClass.getMethod("addSkillXp", skillInterface, double.class);
            Method addXpRaw = findMethodOrNull(userClass, "addSkillXpRaw", skillInterface, double.class);
            Method getStat = userClass.getMethod("getStatLevel", statInterface);

            Object fishingSkill = skillsEnum.getField("FISHING").get(null);
            Object luckStat = statsEnum.getField("LUCK").get(null);

            // Probe 1: SkillsUser#pauseActionBar(int) jika tersedia di versi AuraSkills 2.2+
            Method userPause = findMethodOrNull(userClass, "pauseActionBar", int.class);

            // Probe 2: Internal AuraSkills ActionBarManager#setPaused(User, int) (non-persisten, 100% aman!)
            Object abManager = null;
            Method setPaused = null;
            Method internalGetUser = null;
            if (userPause == null) {
                try {
                    Plugin rawPlugin = Bukkit.getPluginManager().getPlugin("AuraSkills");
                    if (rawPlugin != null) {
                        Method getUi = findMethodOrNull(rawPlugin.getClass(), "getUiProvider");
                        Object uiProvider = getUi != null ? getUi.invoke(rawPlugin) : null;
                        if (uiProvider != null) {
                            Method getAbm = findMethodOrNull(uiProvider.getClass(), "getActionBarManager");
                            abManager = getAbm != null ? getAbm.invoke(uiProvider) : null;
                        }
                        Method getUm = findMethodOrNull(rawPlugin.getClass(), "getUserManager");
                        Object um = getUm != null ? getUm.invoke(rawPlugin) : null;
                        if (abManager != null && um != null) {
                            internalGetUser = findMethodOrNull(um.getClass(), "getUser", Player.class);
                            for (Method m : abManager.getClass().getMethods()) {
                                if (m.getName().equals("setPaused") && m.getParameterCount() == 2
                                    && (m.getParameterTypes()[1] == int.class || m.getParameterTypes()[1] == long.class)) {
                                    setPaused = m;
                                    break;
                                }
                            }
                            if (setPaused == null || internalGetUser == null) {
                                abManager = null;
                                setPaused = null;
                                internalGetUser = null;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    abManager = null;
                    setPaused = null;
                    internalGetUser = null;
                }
            }

            return Optional.of(new AuraSkillsProvider(
                logger, apiGet, getUser, addXp, addXpRaw, getStat, fishingSkill, luckStat,
                userPause, abManager, setPaused, internalGetUser
            ));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        } catch (Throwable t) {
            logger.warn("AuraSkills detected but failed to bind API: {}", t.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String providerName() {
        return "AuraSkills";
    }

    @Override
    public void awardFishingXp(Player player, double xpAmount, boolean applyMultipliers) {
        if (player == null || !player.isOnline() || xpAmount <= 0.0) return;
        try {
            Object user = resolveSkillsUser(player.getUniqueId());
            if (user == null) return;
            Method target = (!applyMultipliers && addSkillXpRawMethod != null) ? addSkillXpRawMethod : addSkillXpMethod;
            target.invoke(user, fishingSkillEnum, xpAmount);
        } catch (Throwable t) {
            logger.debug("AuraSkills awardFishingXp failed for {}: {}", player.getName(), t.getMessage());
        }
    }

    @Override
    public double getLuckStat(Player player) {
        if (player == null || !player.isOnline()) return 0.0;
        try {
            Object user = resolveSkillsUser(player.getUniqueId());
            if (user == null) return 0.0;
            Object val = getStatLevelMethod.invoke(user, luckStatEnum);
            if (val instanceof Number n) {
                double d = n.doubleValue();
                return Double.isFinite(d) ? Math.max(0.0, d) : 0.0;
            }
            return 0.0;
        } catch (Throwable t) {
            logger.debug("AuraSkills getLuckStat failed for {}: {}", player.getName(), t.getMessage());
            return 0.0;
        }
    }

    @Override
    public void pauseActionBar(Player player, int ticks) {
        if (player == null || !player.isOnline() || ticks <= 0) return;
        try {
            if (userPauseActionBarMethod != null) {
                Object user = resolveSkillsUser(player.getUniqueId());
                if (user != null) {
                    userPauseActionBarMethod.invoke(user, ticks);
                }
                return;
            }
            if (internalActionBarManager != null && internalSetPausedMethod != null && internalGetUserMethod != null) {
                Plugin rawPlugin = Bukkit.getPluginManager().getPlugin("AuraSkills");
                if (rawPlugin == null) return;
                Method getUm = findMethodOrNull(rawPlugin.getClass(), "getUserManager");
                Object um = getUm != null ? getUm.invoke(rawPlugin) : null;
                if (um == null) return;
                Object internalUser = internalGetUserMethod.invoke(um, player);
                if (internalUser == null) return;
                if (internalSetPausedMethod.getParameterTypes()[1] == long.class) {
                    internalSetPausedMethod.invoke(internalActionBarManager, internalUser, (long) ticks);
                } else {
                    internalSetPausedMethod.invoke(internalActionBarManager, internalUser, ticks);
                }
            }
        } catch (Throwable ignored) {
            // Aman diabaikan: AuraSkills + ProtocolLib juga otomatis yield ActionBar
        }
    }

    private Object resolveSkillsUser(UUID uuid) throws ReflectiveOperationException {
        Object api = apiGetMethod.invoke(null);
        if (api == null) return null;
        return getUserMethod.invoke(api, uuid);
    }

    private static Method findMethodOrNull(Class<?> clazz, String name, Class<?>... params) {
        try {
            return clazz.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }
}
