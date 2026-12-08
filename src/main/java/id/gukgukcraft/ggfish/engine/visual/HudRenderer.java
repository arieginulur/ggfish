package id.gukgukcraft.ggfish.engine.visual;

import id.gukgukcraft.ggfish.config.MainSettings.MinigameHudMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession.FightPhase;
import id.gukgukcraft.ggfish.hook.font.FontProvider;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Optional;

/**
 * Minigame HUD Renderer dengan dukungan 2 mode konfigurasi ({@code hud.minigame-mode}):
 * <ul>
 *     <li><b>{@code BOTTOM_ONLY} (Default):</b> 2-Tier Stacked Bottom Widget di ActionBar —
 *         Catch Progress Bar (6px, warna dinamis sesuai fase) melayang presisi 3px tepat di atas
 *         Tension Bar proporsional (14px × 24 segmen = 104px), diapit Fase/Jarak/Stamina di kiri
 *         dan Hint/Drag di kanan — <b>0 BossBar</b> (anti-bentrok HUD atas server lain!).</li>
 *     <li><b>{@code SPLIT_BOSSBAR}:</b> Fase/Jarak/Stamina di BossBar atas + Tension Bar di bawah.</li>
 * </ul>
 * Java + ItemsAdder otomatis memakai 19 custom pixel glyph ({@code ggfish:hud_*}), sedangkan Bedrock
 * memakai Clean Unicode kontras tinggi.
 */
public final class HudRenderer {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int BAR_SEGMENTS = 36;
    // 38 glyph (4px+1px = 5px) dengan 37x neg1 (-2px efektif) = tepat 116px lebar bar (45% lebih lega & halus!)
    private static final int STACK_RETURN_PX = -(BAR_SEGMENTS * 3 + 8); // -116px presisi!

    private static final String HUD_BAR_LEFT = "ggfish:hud_bar_left";
    private static final String HUD_BAR_MID = "ggfish:hud_bar_mid";
    private static final String HUD_BAR_RIGHT = "ggfish:hud_bar_right";
    private static final String HUD_FILL_SAFE = "ggfish:hud_fill_safe";
    private static final String HUD_FILL_WARN = "ggfish:hud_fill_warn";
    private static final String HUD_FILL_OVERLOAD = "ggfish:hud_fill_overload";
    private static final String HUD_CURSOR = "ggfish:hud_cursor";
    private static final String HUD_PROG_LEFT = "ggfish:hud_prog_left";
    private static final String HUD_PROG_EMPTY = "ggfish:hud_prog_empty";
    private static final String HUD_PROG_RIGHT = "ggfish:hud_prog_right";
    private static final String HUD_PROG_GREEN = "ggfish:hud_prog_green";
    private static final String HUD_PROG_RED = "ggfish:hud_prog_red";
    private static final String HUD_PROG_YELLOW = "ggfish:hud_prog_yellow";
    private static final String HUD_PROG_PURPLE = "ggfish:hud_prog_purple";
    private static final String HUD_PHASE_TIRED = "ggfish:hud_phase_tired";
    private static final String HUD_PHASE_RUN = "ggfish:hud_phase_run";
    private static final String HUD_PHASE_THRASH = "ggfish:hud_phase_thrash";
    private static final String HUD_STEER_LEFT = "ggfish:hud_steer_left";
    private static final String HUD_STEER_RIGHT = "ggfish:hud_steer_right";

    private HudRenderer() {}

    public static BossBar createFightBossBar() {
        return BossBar.bossBar(
            Component.empty(),
            0.0f,
            BossBar.Color.GREEN,
            BossBar.Overlay.NOTCHED_10
        );
    }

    public static void updateFightHud(
        Player player,
        FishingSession session,
        boolean bedrock,
        FontProvider fonts,
        MinigameHudMode mode
    ) {
        boolean useCustomHud = !bedrock && fonts != null && fonts.isAvailable() && fonts.exists(HUD_BAR_LEFT);
        boolean bottomOnly = mode == MinigameHudMode.BOTTOM_ONLY;
        boolean bossbarOnly = mode == MinigameHudMode.BOSSBAR_ONLY;
        float catchProgress = (float) Math.max(0.0, Math.min(1.0,
            1.0 - (session.distanceMeters() / Math.max(1.0, session.initialDistanceMeters()))));

        // 1. Mode BOSSBAR_ONLY (100% di BossBar — 0 ActionBar, kebal total dari kedap-kedip bentrok plugin ActionBar lain!)
        BossBar bar = session.bossBar();
        if (bossbarOnly && bar != null) {
            FightPhase phase = session.fightPhase();
            bar.color(bossColorFor(phase));
            bar.progress(catchProgress);

            Component title = buildFixedFightStrip(session, bedrock, fonts, useCustomHud, true, false, catchProgress);
            bar.name(title);
            return;
        }

        // 2. BossBar Atas (khusus mode SPLIT_BOSSBAR)
        if (!bottomOnly && bar != null) {
            FightPhase phase = session.fightPhase();
            String phaseBadge = switch (phase) {
                case TIRED -> "<green><bold>TIRED</bold></green>";
                case RUN -> "<red><bold>RUN!</bold></red>";
                case THRASH -> "<yellow><bold>THRASH!</bold></yellow>";
                case LAST_STAND -> "<light_purple><bold>★ LAST STAND!</bold></light_purple>";
            };
            bar.color(bossColorFor(phase));
            bar.progress(catchProgress);

            Component title = Component.empty();
            if (useCustomHud) {
                Optional<String> phaseGlyph = phaseGlyph(phase, fonts);
                if (phaseGlyph.isPresent()) {
                    title = title.append(Component.text(phaseGlyph.get(), NamedTextColor.WHITE)).append(Component.text(" "));
                }
            }
            title = title.append(MM.deserialize(
                phaseBadge
                    + " <dark_gray>|</dark_gray> <aqua>" + String.format(Locale.US, "%4.1fm", session.distanceMeters()) + "</aqua>"
                    + " <dark_gray>|</dark_gray> <gray>STM</gray> <white>" + String.format(Locale.US, "%3d%%", (int) Math.round(session.fishStamina())) + "</white>"
                    + " <dark_gray>|</dark_gray> <gold>" + fixedDragLabel(session) + "</gold>"
            ));
            bar.name(title);
        }

        // 3. ActionBar Bawah (Fixed-Width simetris -> 0 jitter/loncatan horizontal!)
        Component actionBar = buildFixedFightStrip(session, bedrock, fonts, useCustomHud, bottomOnly, bottomOnly, catchProgress);
        player.sendActionBar(actionBar);
    }

    private static BossBar.Color bossColorFor(FightPhase phase) {
        return switch (phase) {
            case TIRED -> BossBar.Color.GREEN;
            case RUN -> BossBar.Color.RED;
            case THRASH -> BossBar.Color.YELLOW;
            case LAST_STAND -> BossBar.Color.PURPLE;
        };
    }

    /**
     * Merender strip HUD pertarungan dengan lebar kiri &amp; kanan yang simetris/stabil agar bar piksel
     * tidak pernah bergeser atau berkedip horizontal ketika angka jarak/stamina/arah berubah!
     */
    private static Component buildFixedFightStrip(
        FishingSession session,
        boolean bedrock,
        FontProvider fonts,
        boolean useCustomHud,
        boolean showLeftTelemetry,
        boolean includeTopProgressStack,
        float catchProgress
    ) {
        Component line = Component.empty();
        FightPhase phase = session.fightPhase();

        if (showLeftTelemetry) {
            if (useCustomHud) {
                Optional<String> pg = phaseGlyph(phase, fonts);
                if (pg.isPresent()) {
                    line = line.append(Component.text(pg.get(), NamedTextColor.WHITE)).append(Component.text(" "));
                }
            } else {
                String shortPhase = switch (phase) {
                    case TIRED -> "<green><bold>T</bold></green> ";
                    case RUN -> "<red><bold>R</bold></red> ";
                    case THRASH -> "<yellow><bold>!</bold></yellow> ";
                    case LAST_STAND -> "<light_purple><bold>★</bold></light_purple> ";
                };
                line = line.append(MM.deserialize(shortPhase));
            }
            String distColor = phase == FightPhase.LAST_STAND ? "<light_purple><bold>" : "<aqua>";
            String distClose = phase == FightPhase.LAST_STAND ? "</bold></light_purple>" : "</aqua>";
            line = line.append(MM.deserialize(
                distColor + String.format(Locale.US, "%4.1fm", session.distanceMeters()) + distClose
                    + " <dark_gray>·</dark_gray> <gray>" + String.format(Locale.US, "%3d%%", (int) Math.round(session.fishStamina())) + "</gray> "
            ));
        }

        // Slot Steer Kiri (SELALU terisi agar posisi bar tidak melompat!)
        if (phase == FightPhase.RUN && session.swimDirection() < 0) {
            if (session.isCounterSteering()) {
                line = line.append(MM.deserialize("<green><bold>✔</bold></green> "));
            } else if (useCustomHud && fonts.glyph(HUD_STEER_LEFT).isPresent()) {
                line = line.append(Component.text(fonts.glyph(HUD_STEER_LEFT).get(), NamedTextColor.WHITE)).append(Component.text(" "));
            } else {
                line = line.append(MM.deserialize("<gold><bold>◀</bold></gold> "));
            }
        } else {
            line = line.append(MM.deserialize("<dark_gray>·</dark_gray> "));
        }

        // Core Bar: 2-Tier Stacked (Progress + Tension) di Java BOTTOM_ONLY, atau single Tension Bar
        if (useCustomHud) {
            boolean canStackProg = includeTopProgressStack && fonts.exists(HUD_PROG_LEFT);
            if (canStackProg) {
                line = line.append(buildStackedBottomBars(
                    catchProgress,
                    phase,
                    session.tension(),
                    session.overloadThreshold(),
                    fonts
                ));
            } else {
                line = line.append(buildPixelTensionBar(session.tension(), session.overloadThreshold(), fonts));
            }
        } else {
            line = line.append(MM.deserialize(buildUnicodeTensionBar(session.tension(), session.overloadThreshold(), includeTopProgressStack ? 18 : 24)));
        }

        // Slot Steer Kanan (SELALU terisi simetris dengan kiri!)
        if (phase == FightPhase.RUN && session.swimDirection() > 0) {
            if (session.isCounterSteering()) {
                line = line.append(MM.deserialize(" <green><bold>✔</bold></green>"));
            } else if (useCustomHud && fonts.glyph(HUD_STEER_RIGHT).isPresent()) {
                line = line.append(Component.text(" ")).append(Component.text(fonts.glyph(HUD_STEER_RIGHT).get(), NamedTextColor.WHITE));
            } else {
                line = line.append(MM.deserialize(" <gold><bold>▶</bold></gold>"));
            }
        } else {
            line = line.append(MM.deserialize(" <dark_gray>·</dark_gray>"));
        }

        String hint = buildControlHint(session, bedrock);
        line = line.append(MM.deserialize(
            " " + hint + " <dark_gray>·</dark_gray> <gold>" + fixedDragLabel(session) + "</gold>"
        ));
        return line;
    }

    private static String fixedDragLabel(FishingSession session) {
        return switch (session.dragLevel()) {
            case LOW -> "D-1";
            case MEDIUM -> "D-2";
            case HIGH -> "D-3";
        };
    }

    public static void showWaitingActionBar(Player player, FishingSession session, boolean isLure, boolean bedrock) {
        if (isLure) {
            String retrieveCue = bedrock ? "Tap" : "Tap Shift";
            player.sendActionBar(MM.deserialize(
                "<aqua>Lure</aqua> <dark_gray>·</dark_gray> <gray>" + retrieveCue + "</gray>"
            ));
        } else {
            player.sendActionBar(Component.empty());
        }
    }

    public static void showStrikeActionBar(Player player) {
        player.sendActionBar(MM.deserialize("<gold><bold>⚡ STRIKE! ⚡</bold></gold>"));
    }

    private static Optional<String> phaseGlyph(FightPhase phase, FontProvider fonts) {
        String iconId = switch (phase) {
            case TIRED -> HUD_PHASE_TIRED;
            case RUN, LAST_STAND -> HUD_PHASE_RUN;
            case THRASH -> HUD_PHASE_THRASH;
        };
        return fonts.glyph(iconId);
    }

    /**
     * Merender 2 bar bertumpuk presisi 104px di ActionBar:
     * Baris atas = Catch Progress Bar (6px, ascent 19); mundur -105px; Baris bawah = Tension Bar (14px, ascent 10).
     */
    private static Component buildStackedBottomBars(
        float catchProgress,
        FightPhase phase,
        double tension,
        double overloadStart,
        FontProvider fonts
    ) {
        String neg1 = fonts.negativeSpace(-1);
        String pLeft = fonts.glyph(HUD_PROG_LEFT).orElse("");
        String pEmpty = fonts.glyph(HUD_PROG_EMPTY).orElse("");
        String pRight = fonts.glyph(HUD_PROG_RIGHT).orElse("");
        String pFillId = switch (phase) {
            case TIRED -> HUD_PROG_GREEN;
            case RUN -> HUD_PROG_RED;
            case THRASH -> HUD_PROG_YELLOW;
            case LAST_STAND -> HUD_PROG_PURPLE;
        };
        String pFill = fonts.glyph(pFillId).orElse(pEmpty);

        int filledSegs = Math.round(Math.max(0.0f, Math.min(1.0f, catchProgress)) * BAR_SEGMENTS);

        StringBuilder sb = new StringBuilder(280);
        // 1. Top Catch Progress Bar (104px)
        sb.append(pLeft);
        for (int i = 0; i < BAR_SEGMENTS; i++) {
            sb.append(neg1).append(i < filledSegs ? pFill : pEmpty);
        }
        sb.append(neg1).append(pRight);

        // 2. Return cursor exactly to bar start X (-105px)
        sb.append(fonts.negativeSpace(STACK_RETURN_PX));

        // 3. Bottom Proportional 14px Tension Bar (104px)
        appendPixelTensionBar(sb, tension, overloadStart, fonts, neg1);

        return Component.text(sb.toString(), NamedTextColor.WHITE);
    }

    private static Component buildPixelTensionBar(double tension, double overloadStart, FontProvider fonts) {
        StringBuilder sb = new StringBuilder(140);
        appendPixelTensionBar(sb, tension, overloadStart, fonts, fonts.negativeSpace(-1));
        return Component.text(sb.toString(), NamedTextColor.WHITE);
    }

    private static void appendPixelTensionBar(
        StringBuilder sb,
        double tension,
        double overloadStart,
        FontProvider fonts,
        String neg1
    ) {
        String left = fonts.glyph(HUD_BAR_LEFT).orElse("");
        String mid = fonts.glyph(HUD_BAR_MID).orElse("");
        String right = fonts.glyph(HUD_BAR_RIGHT).orElse("");
        String safe = fonts.glyph(HUD_FILL_SAFE).orElse(mid);
        String warn = fonts.glyph(HUD_FILL_WARN).orElse(safe);
        String over = fonts.glyph(HUD_FILL_OVERLOAD).orElse(warn);
        String cursor = fonts.glyph(HUD_CURSOR).orElse(warn);

        int cursorIdx = (int) Math.round((Math.max(0.0, Math.min(100.0, tension)) / 100.0) * (BAR_SEGMENTS - 1));
        int warnIdx = (int) Math.floor((Math.max(45.0, overloadStart - 16.0) / 100.0) * BAR_SEGMENTS);
        int overloadIdx = (int) Math.floor((overloadStart / 100.0) * BAR_SEGMENTS);

        sb.append(left);
        for (int i = 0; i < BAR_SEGMENTS; i++) {
            sb.append(neg1);
            if (i == cursorIdx) {
                sb.append(cursor);
            } else if (i >= overloadIdx) {
                sb.append(over);
            } else if (i < cursorIdx) {
                sb.append(i >= warnIdx ? warn : safe);
            } else {
                sb.append(mid);
            }
        }
        sb.append(neg1).append(right);
    }

    private static String buildUnicodeTensionBar(double tension, double overloadStart, int segments) {
        int cursorIdx = (int) Math.round((Math.max(0.0, Math.min(100.0, tension)) / 100.0) * (segments - 1));
        int slackEndIdx = (int) Math.floor(0.12 * segments);
        int overloadIdx = (int) Math.floor((overloadStart / 100.0) * segments);

        StringBuilder sb = new StringBuilder("<dark_gray>[</dark_gray>");
        for (int i = 0; i < segments; i++) {
            if (i == cursorIdx) {
                String c = tension >= overloadStart ? "<red>" : (tension <= 12.0 ? "<yellow>" : "<white>");
                sb.append(c).append("<bold>◆</bold></").append(strip(c)).append(">");
            } else if (i < slackEndIdx) {
                sb.append("<dark_gray>▬</dark_gray>");
            } else if (i >= overloadIdx) {
                sb.append("<dark_red>▬</dark_red>");
            } else {
                sb.append("<green>▬</green>");
            }
        }
        sb.append("<dark_gray>]</dark_gray>");
        return sb.toString();
    }

    /** Hint seragam 5 karakter agar lebar kanan bar konstan (tanpa loncatan horizontal!). */
    private static String buildControlHint(FishingSession session, boolean bedrock) {
        if (session.isPeakOverload() || session.overloadElapsedSeconds() > 0.08) {
            // Hanya kedip warna (bukan ganti teks/lebar) agar bar tidak bergeser 1px pun!
            boolean pulse = (session.tickCount() / 4) % 2 == 0;
            return pulse ? "<dark_red><bold>SNAP!</bold></dark_red>" : "<red><bold>SNAP!</bold></red>";
        }
        if (session.isSurgeBannerActive()) {
            return "<red><bold>SURGE</bold></red>";
        }
        if (session.isNearSpoolOut()) {
            return "<gold><bold>SPOOL</bold></gold>";
        }
        if (session.tension() >= session.overloadThreshold()) {
            return "<red><bold>STOP!</bold></red>";
        }
        if (session.fightPhase() == FightPhase.THRASH) {
            return "<yellow><bold>EASE!</bold></yellow>";
        }
        if (session.tension() <= 14.0) {
            return "<yellow><bold>REEL!</bold></yellow>";
        }
        if (session.fightPhase() == FightPhase.TIRED) {
            return "<green><bold>REEL!</bold></green>";
        }
        return "<aqua>PACE!</aqua>";
    }

    private static String strip(String tag) {
        return tag.substring(1, tag.length() - 1);
    }
}
