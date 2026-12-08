package id.gukgukcraft.ggfish.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Line;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Reel;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.mechanics.storage.TackleStockHelper;
import id.gukgukcraft.ggfish.database.PlayerDataAdminService;
import id.gukgukcraft.ggfish.database.PlayerDataAdminService.MigrateMode;
import id.gukgukcraft.ggfish.database.PlayerDataAdminService.ResetScope;
import id.gukgukcraft.ggfish.database.model.OwnedReel;
import id.gukgukcraft.ggfish.database.model.OwnedRod;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import id.gukgukcraft.ggfish.engine.event.EventManager;
import id.gukgukcraft.ggfish.engine.loot.LootEngine;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.engine.zone.WaterEnvironment;
import id.gukgukcraft.ggfish.engine.zone.ZoneResult;
import id.gukgukcraft.ggfish.mechanics.progression.XpScaler;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import id.gukgukcraft.ggfish.ui.npc.FishMerchantGui;
import id.gukgukcraft.ggfish.ui.npc.TackleShopGui;
import id.gukgukcraft.ggfish.ui.npc.TrophyTradeGui;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Command admin {@code /ggfish} menggunakan Paper Brigadier API. */
public final class GGFishCommand {

    private record PendingConfirm(String signature, long expiresAtMs) {}
    private static final Map<String, PendingConfirm> PENDING_CONFIRMS = new ConcurrentHashMap<>();
    private static final long CONFIRM_WINDOW_MS = 20_000L;

    private GGFishCommand() {}

    public static LiteralCommandNode<CommandSourceStack> build(GGFish plugin) {
        return Commands.literal("ggfish")
            .requires(src -> src.getSender().hasPermission("ggfish.admin"))
            .executes(ctx -> showInfo(plugin, ctx.getSource().getSender()))
            .then(Commands.literal("info")
                .executes(ctx -> showInfo(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("reload")
                .executes(ctx -> reload(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("debug")
                .executes(ctx -> showSelfDebug(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("zone")
                .executes(ctx -> showZoneDebug(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("simcatch")
                .executes(ctx -> simulateCatch(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("giverod")
                .then(Commands.argument("rod_id", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (String id : plugin.getConfigManager().registry().rods().keySet()) {
                            builder.suggest(id);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> giveRod(
                        plugin,
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "rod_id"),
                        null
                    ))
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> giveRod(
                            plugin,
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "rod_id"),
                            StringArgumentType.getString(ctx, "player")
                        )))))
            .then(Commands.literal("givereel")
                .then(Commands.argument("reel_id", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (String id : plugin.getConfigManager().registry().reels().keySet()) {
                            builder.suggest(id);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> giveReel(
                        plugin,
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "reel_id"),
                        null
                    ))
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> giveReel(
                            plugin,
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "reel_id"),
                            StringArgumentType.getString(ctx, "player")
                        )))))
            .then(Commands.literal("givebait")
                .then(Commands.argument("bait_id", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (String id : plugin.getConfigManager().registry().baits().keySet()) {
                            builder.suggest(id);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> giveBait(
                        plugin,
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "bait_id"),
                        16,
                        null
                    ))
                    .then(Commands.argument("amount", IntegerArgumentType.integer(1, 1024))
                        .executes(ctx -> giveBait(
                            plugin,
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "bait_id"),
                            IntegerArgumentType.getInteger(ctx, "amount"),
                            null
                        ))
                        .then(Commands.argument("player", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                for (Player online : Bukkit.getOnlinePlayers()) {
                                    builder.suggest(online.getName());
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> giveBait(
                                plugin,
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "bait_id"),
                                IntegerArgumentType.getInteger(ctx, "amount"),
                                StringArgumentType.getString(ctx, "player")
                            ))))))
            .then(Commands.literal("giveline")
                .then(Commands.argument("line_id", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (String id : plugin.getConfigManager().registry().lines().keySet()) {
                            builder.suggest(id);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> giveLine(
                        plugin,
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "line_id"),
                        TackleStockHelper.SPOOL_METERS,
                        null
                    ))
                    .then(Commands.argument("meters", IntegerArgumentType.integer(1, TackleStockHelper.MAX_LINE_METERS))
                        .executes(ctx -> giveLine(
                            plugin,
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "line_id"),
                            IntegerArgumentType.getInteger(ctx, "meters"),
                            null
                        ))
                        .then(Commands.argument("player", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                for (Player online : Bukkit.getOnlinePlayers()) {
                                    builder.suggest(online.getName());
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> giveLine(
                                plugin,
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "line_id"),
                                IntegerArgumentType.getInteger(ctx, "meters"),
                                StringArgumentType.getString(ctx, "player")
                            ))))))
            .then(Commands.literal("givehook")
                .then(Commands.argument("hook_id", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (String id : plugin.getConfigManager().registry().hooksLures().keySet()) {
                            builder.suggest(id);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> giveHook(
                        plugin,
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "hook_id"),
                        5,
                        null
                    ))
                    .then(Commands.argument("amount", IntegerArgumentType.integer(1, TackleStockHelper.MAX_HOOK_LURE_STOCK))
                        .executes(ctx -> giveHook(
                            plugin,
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "hook_id"),
                            IntegerArgumentType.getInteger(ctx, "amount"),
                            null
                        ))
                        .then(Commands.argument("player", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                for (Player online : Bukkit.getOnlinePlayers()) {
                                    builder.suggest(online.getName());
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> giveHook(
                                plugin,
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "hook_id"),
                                IntegerArgumentType.getInteger(ctx, "amount"),
                                StringArgumentType.getString(ctx, "player")
                            ))))))
            .then(Commands.literal("open")
                .then(Commands.argument("npc_type", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        builder.suggest("tackle");
                        builder.suggest("merchant");
                        builder.suggest("trophy");
                        return builder.buildFuture();
                    })
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> openNpcGui(
                            plugin,
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "npc_type"),
                            StringArgumentType.getString(ctx, "player"),
                            "P1"
                        ))
                        .then(Commands.argument("harbour_id", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                for (String h : plugin.getConfigManager().registry().harbours().keySet()) {
                                    builder.suggest(h);
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> openNpcGui(
                                plugin,
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "npc_type"),
                                StringArgumentType.getString(ctx, "player"),
                                StringArgumentType.getString(ctx, "harbour_id")
                            ))))))
            .then(Commands.literal("event")
                .then(Commands.literal("list")
                    .executes(ctx -> listEvents(plugin, ctx.getSource().getSender())))
                .then(Commands.literal("start")
                    .then(Commands.argument("event_id", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (String id : plugin.getConfigManager().registry().events().keySet()) {
                                builder.suggest(id);
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> startEvent(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "event_id"), false))
                        .then(Commands.literal("here")
                            .executes(ctx -> startEvent(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "event_id"), true)))))
                .then(Commands.literal("stop")
                    .then(Commands.literal("all")
                        .executes(ctx -> stopAllEvents(plugin, ctx.getSource().getSender())))
                    .then(Commands.argument("event_id", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            builder.suggest("all");
                            for (EventManager.ActiveEvent ae : plugin.getEventManager().activeEvents()) {
                                builder.suggest(ae.definition().id());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> stopEvent(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "event_id"))))))
            .then(Commands.literal("antimacro")
                .then(Commands.literal("test")
                    .executes(ctx -> testAntiMacro(plugin, ctx.getSource().getSender(), null))
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> testAntiMacro(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("status")
                    .executes(ctx -> statusAntiMacro(plugin, ctx.getSource().getSender(), null))
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> statusAntiMacro(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("clear")
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> clearAntiMacro(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "player"))))))
            .then(Commands.literal("addxp")
                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10_000_000))
                    .executes(ctx -> addXp(
                        plugin,
                        ctx.getSource().getSender(),
                        IntegerArgumentType.getInteger(ctx, "amount"),
                        null
                    ))
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> addXp(
                            plugin,
                            ctx.getSource().getSender(),
                            IntegerArgumentType.getInteger(ctx, "amount"),
                            StringArgumentType.getString(ctx, "player")
                        )))))
            .then(Commands.literal("setlevel")
                .then(Commands.argument("level", IntegerArgumentType.integer(1, 500))
                    .executes(ctx -> setLevel(
                        plugin,
                        ctx.getSource().getSender(),
                        IntegerArgumentType.getInteger(ctx, "level"),
                        null
                    ))
                    .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) {
                                builder.suggest(online.getName());
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> setLevel(
                            plugin,
                            ctx.getSource().getSender(),
                            IntegerArgumentType.getInteger(ctx, "level"),
                            StringArgumentType.getString(ctx, "player")
                        )))))
            .then(Commands.literal("admin")
                .then(Commands.literal("reset")
                    .then(Commands.argument("target", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (Player online : Bukkit.getOnlinePlayers()) builder.suggest(online.getName());
                            return builder.buildFuture();
                        })
                        .executes(ctx -> adminReset(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "target"), "all"))
                        .then(Commands.argument("scope", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                for (ResetScope s : ResetScope.values()) builder.suggest(s.key());
                                return builder.buildFuture();
                            })
                            .executes(ctx -> adminReset(
                                plugin,
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "target"),
                                StringArgumentType.getString(ctx, "scope")
                            )))))
                .then(Commands.literal("migrate")
                    .then(Commands.argument("old_account", StringArgumentType.word())
                        .then(Commands.argument("new_account", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                for (Player online : Bukkit.getOnlinePlayers()) builder.suggest(online.getName());
                                return builder.buildFuture();
                            })
                            .executes(ctx -> adminMigrate(
                                plugin,
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "old_account"),
                                StringArgumentType.getString(ctx, "new_account"),
                                "progress"
                            ))
                            .then(Commands.argument("mode", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    for (MigrateMode m : MigrateMode.values()) builder.suggest(m.key());
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> adminMigrate(
                                    plugin,
                                    ctx.getSource().getSender(),
                                    StringArgumentType.getString(ctx, "old_account"),
                                    StringArgumentType.getString(ctx, "new_account"),
                                    StringArgumentType.getString(ctx, "mode")
                                ))))))
                .then(Commands.literal("refreshlb")
                    .executes(ctx -> {
                        plugin.getLeaderboardService().refreshAsync().thenRun(() ->
                            Bukkit.getScheduler().runTask(plugin, () ->
                                ctx.getSource().getSender().sendMessage(plugin.getConfigManager().messages().parse(
                                    plugin.getConfigManager().messages().raw("prefix", "") + "<green>Cache Leaderboard Fishing berhasil di-refresh dari MySQL!</green>"
                                ))
                            )
                        );
                        return Command.SINGLE_SUCCESS;
                    })))
            .build();
    }

    private static int listEvents(GGFish plugin, CommandSender sender) {
        Messages msg = plugin.getConfigManager().messages();
        var active = plugin.getEventManager().activeEvents();
        sender.sendMessage(msg.parse("<aqua><bold>GGFish World Events</bold></aqua> <gray>(Terdaftar: "
            + plugin.getConfigManager().registry().events().size() + ", Aktif: " + active.size() + ")</gray>"));
        for (var def : plugin.getConfigManager().registry().events().values()) {
            var act = active.stream().filter(a -> a.definition().id().equals(def.id())).findFirst();
            String status = act.isPresent()
                ? "<green><bold>AKTIF (" + act.get().formattedRemaining() + ")</bold></green>"
                : "<dark_gray>Idle</dark_gray>";
            sender.sendMessage(msg.parse(" <gray>• <white>" + def.id() + "</white> — </gray>" + def.displayName()
                + " <dark_gray>|</dark_gray> " + status));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int startEvent(GGFish plugin, CommandSender sender, String eventId, boolean spawnHere) {
        Messages msg = plugin.getConfigManager().messages();
        Location forcedLoc = null;
        if (spawnHere) {
            if (!(sender instanceof Player p)) {
                msg.send(sender, "general.player-only");
                return Command.SINGLE_SUCCESS;
            }
            forcedLoc = plugin.getZoneEngine().findPreviewWater(p);
        }
        if (plugin.getConfigManager().registry().event(eventId).isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Event ID '<id>' tidak ditemukan di events.yml.</red>",
                Placeholder.unparsed("id", eventId)));
            return Command.SINGLE_SUCCESS;
        }
        if (plugin.getEventManager().startEvent(eventId, forcedLoc)) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<green>Event <white>" + eventId + "</white> berhasil dimulai!</green>"));
        } else {
            sender.sendMessage(msg.parse(msg.raw("prefix", "")
                + "<yellow>Tidak ditemukan perairan yang cocok untuk pusaran <white>" + eventId
                + "</white>. Coba pakai <aqua>/ggfish event start " + eventId + " here</aqua> di dekat air.</yellow>"));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int stopEvent(GGFish plugin, CommandSender sender, String eventId) {
        Messages msg = plugin.getConfigManager().messages();
        if (plugin.getEventManager().stopEvent(eventId)) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Event <white>" + eventId + "</white> dihentikan.</yellow>"));
        } else {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<gray>Event '<id>' sedang tidak aktif.</gray>",
                Placeholder.unparsed("id", eventId)));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int stopAllEvents(GGFish plugin, CommandSender sender) {
        Messages msg = plugin.getConfigManager().messages();
        int count = plugin.getEventManager().activeEvents().size();
        if (count == 0) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<gray>Tidak ada event yang sedang aktif.</gray>"));
            return Command.SINGLE_SUCCESS;
        }
        plugin.getEventManager().stopAll(true);
        sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Seluruh <white>" + count + "</white> event aktif telah dihentikan.</yellow>"));
        return Command.SINGLE_SUCCESS;
    }

    private static int testAntiMacro(GGFish plugin, CommandSender sender, String targetName) {
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;
        plugin.getAntiMacroService().triggerLineTangled(target, "Admin manual test");
        return Command.SINGLE_SUCCESS;
    }

    private static int statusAntiMacro(GGFish plugin, CommandSender sender, String targetName) {
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;
        Messages msg = plugin.getConfigManager().messages();
        var s = plugin.getAntiMacroService().status(target.getUniqueId());
        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<aqua><bold>Anti-Macro Status — " + target.getName() + "</bold></aqua>\n"
                + "<gray>Tangled: " + (s.tangled() ? "<red>YA</red> <dark_gray>(" + s.reason() + ")</dark_gray>" : "<green>TIDAK</green>") + "</gray>\n"
                + "<gray>Suspicion: <yellow>" + s.suspicionPoints() + "/3</yellow> <dark_gray>|</dark_gray> Stationary: <white>"
                + s.stationaryStreak() + "</white> <dark_gray>|</dark_gray> Fails: <red>" + s.consecutiveFails() + "</red></gray>\n"
                + "<gray>Samples: Cast <white>" + s.castSamples() + "</white> · Hook-Set <white>" + s.reactionSamples() + "</white></gray>"
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int clearAntiMacro(GGFish plugin, CommandSender sender, String targetName) {
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;
        Messages msg = plugin.getConfigManager().messages();
        plugin.getAntiMacroService().forceClear(target);
        sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<green>Status Anti-Macro milik <white>"
            + target.getName() + "</white> telah dibersihkan.</green>"));
        return Command.SINGLE_SUCCESS;
    }

    private static int addXp(GGFish plugin, CommandSender sender, int amount, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }
        PlayerProfile profile = profileOpt.get();
        var res = plugin.getLevelService().awardXp(target, profile, amount);
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Menambahkan <yellow>+" + amount + " Fishing XP</yellow> ke <white><name></white> "
                + "<gray>(Lv " + res.oldLevel() + " → <green>Lv " + res.newLevel() + "</green>, XP: " + profile.fishingXp() + ")</gray>.</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int setLevel(GGFish plugin, CommandSender sender, int level, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }
        PlayerProfile profile = profileOpt.get();
        var res = plugin.getLevelService().setLevel(target, profile, level);
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Fishing Level <white><name></white> diubah: <gray>Lv "
                + res.oldLevel() + "</gray> → <yellow><bold>Lv " + res.newLevel() + "</bold></yellow>.</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int adminReset(GGFish plugin, CommandSender sender, String targetQuery, String rawScope) {
        Messages msg = plugin.getConfigManager().messages();
        Optional<ResetScope> scopeOpt = ResetScope.parse(rawScope);
        if (scopeOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "")
                + "<red>Scope reset tidak valid! Gunakan: <white>all, level, gear, fishnet, bestiary</white>.</red>"));
            return Command.SINGLE_SUCCESS;
        }
        ResetScope scope = scopeOpt.get();
        String sig = "reset:" + targetQuery.toLowerCase(java.util.Locale.ROOT) + ":" + scope.key();
        if (!consumeConfirmation(sender, sig)) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "")
                + "<red><bold>⚠ KONFIRMASI RESET:</bold></red> Target <white><t></white> | Scope: <yellow>"
                + scope.key() + "</yellow>", Placeholder.unparsed("t", targetQuery)));
            sender.sendMessage(msg.parse(" <gray>Efek: " + scope.description() + "</gray>"));
            sender.sendMessage(msg.parse(" <yellow>Ketik ulang perintah yang sama dalam 20 detik untuk eksekusi!</yellow>"));
            return Command.SINGLE_SUCCESS;
        }
        sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<gray>Memproses reset database secara async...</gray>"));
        plugin.getPlayerDataAdminService().resetPlayerAsync(targetQuery, scope).thenAccept(res ->
            Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(msg.parse(
                msg.raw("prefix", "") + (res.success() ? "<green>" : "<red>") + "<m>" + (res.success() ? "</green>" : "</red>"),
                Placeholder.unparsed("m", res.message())
            )))
        );
        return Command.SINGLE_SUCCESS;
    }

    private static int adminMigrate(GGFish plugin, CommandSender sender, String oldAccount, String newAccount, String rawMode) {
        Messages msg = plugin.getConfigManager().messages();
        Optional<MigrateMode> modeOpt = MigrateMode.parse(rawMode);
        if (modeOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "")
                + "<red>Mode migrasi tidak valid! Gunakan: <white>progress, gear, full</white>.</red>"));
            return Command.SINGLE_SUCCESS;
        }
        MigrateMode mode = modeOpt.get();
        String sig = "migrate:" + oldAccount.toLowerCase(java.util.Locale.ROOT)
            + "->" + newAccount.toLowerCase(java.util.Locale.ROOT) + ":" + mode.key();
        if (!consumeConfirmation(sender, sig)) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "")
                + "<gold><bold>⚠ KONFIRMASI MIGRASI AKUN:</bold></gold> <white><old></white> → <green><new></green> <yellow>["
                + mode.key().toUpperCase(java.util.Locale.ROOT) + "]</yellow>",
                Placeholder.unparsed("old", oldAccount),
                Placeholder.unparsed("new", newAccount)));
            sender.sendMessage(msg.parse(" <gray>Cakupan: " + mode.description() + "</gray>"));
            sender.sendMessage(msg.parse(" <gray>Anti-Dupe: Data pada akun lama akan dipindahkan/dihapus secara atomik.</gray>"));
            sender.sendMessage(msg.parse(" <yellow>Ketik ulang perintah yang sama dalam 20 detik untuk eksekusi!</yellow>"));
            return Command.SINGLE_SUCCESS;
        }
        sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<gray>Memproses migrasi akun di MySQL secara async...</gray>"));
        plugin.getPlayerDataAdminService().migrateAccountAsync(oldAccount, newAccount, mode).thenAccept(res ->
            Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(msg.parse(
                msg.raw("prefix", "") + (res.success() ? "<green>" : "<red>") + "<m>" + (res.success() ? "</green>" : "</red>"),
                Placeholder.unparsed("m", res.message())
            )))
        );
        return Command.SINGLE_SUCCESS;
    }

    private static boolean consumeConfirmation(CommandSender sender, String signature) {
        String key = sender.getName();
        long now = System.currentTimeMillis();
        PendingConfirm existing = PENDING_CONFIRMS.get(key);
        if (existing != null && existing.signature().equals(signature) && now <= existing.expiresAtMs()) {
            PENDING_CONFIRMS.remove(key);
            return true;
        }
        PENDING_CONFIRMS.put(key, new PendingConfirm(signature, now + CONFIRM_WINDOW_MS));
        return false;
    }

    private static int giveRod(GGFish plugin, CommandSender sender, String rodId, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<Rod> defOpt = plugin.getConfigManager().registry().rod(rodId);
        if (defOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Rod ID '<id>' tidak ditemukan.</red>",
                Placeholder.unparsed("id", rodId)));
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }

        Rod def = defOpt.get();
        PlayerProfile profile = profileOpt.get();
        if (profile.ownsRod(def.id())) {
            sender.sendMessage(msg.parse(
                msg.raw("prefix", "") + "<yellow><name> sudah memiliki Rod </yellow>" + def.displayName() + " <yellow>di Rod Locker (tidak bisa double).</yellow>",
                Placeholder.unparsed("name", target.getName())
            ));
            return Command.SINGLE_SUCCESS;
        }

        profile.putRod(new OwnedRod(def.id(), def.maxDurability(), 0));
        profile.markDirty();
        plugin.getPlayerDataCache().saveProfileAsync(profile);

        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Berhasil menambahkan Rod </green>" + def.displayName() + " <green>ke Rod Locker <white><name></white>.</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        if (!sender.equals(target)) {
            target.sendMessage(msg.parse(
                msg.raw("prefix", "") + "<green>Kamu menerima Rod baru: </green>" + def.displayName() + " <gray>(cek di /fish)</gray>"
            ));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int giveReel(GGFish plugin, CommandSender sender, String reelId, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<Reel> defOpt = plugin.getConfigManager().registry().reel(reelId);
        if (defOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Reel ID '<id>' tidak ditemukan.</red>",
                Placeholder.unparsed("id", reelId)));
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }

        Reel def = defOpt.get();
        PlayerProfile profile = profileOpt.get();
        if (profile.ownsReel(def.id())) {
            sender.sendMessage(msg.parse(
                msg.raw("prefix", "") + "<yellow><name> sudah memiliki Reel </yellow>" + def.displayName() + " <yellow>di Reel Locker (tidak bisa double).</yellow>",
                Placeholder.unparsed("name", target.getName())
            ));
            return Command.SINGLE_SUCCESS;
        }

        profile.putReel(new OwnedReel(def.id(), def.maxDurability()));
        profile.markDirty();
        plugin.getPlayerDataCache().saveProfileAsync(profile);

        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Berhasil menambahkan Reel </green>" + def.displayName() + " <green>ke Reel Locker <white><name></white>.</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        if (!sender.equals(target)) {
            target.sendMessage(msg.parse(
                msg.raw("prefix", "") + "<green>Kamu menerima Reel baru: </green>" + def.displayName() + " <gray>(cek di /fish)</gray>"
            ));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int giveBait(GGFish plugin, CommandSender sender, String baitId, int amount, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<Bait> defOpt = plugin.getConfigManager().registry().bait(baitId);
        if (defOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Bait ID '<id>' tidak ditemukan.</red>",
                Placeholder.unparsed("id", baitId)));
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }

        Bait def = defOpt.get();
        PlayerProfile profile = profileOpt.get();
        int added = plugin.getBaitBagService().addBait(profile, def.id(), amount);
        if (added <= 0) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Bait Bag milik <name> sudah penuh untuk umpan ini.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Menambahkan <white>" + added + "x</white> </green>" + def.displayName()
                + " <green>ke Bait Bag <white><name></white>.</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int giveLine(GGFish plugin, CommandSender sender, String lineId, int meters, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<Line> defOpt = plugin.getConfigManager().registry().line(lineId);
        if (defOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Line ID '<id>' tidak ditemukan.</red>",
                Placeholder.unparsed("id", lineId)));
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }

        Line def = defOpt.get();
        PlayerProfile profile = profileOpt.get();
        int added = TackleStockHelper.addLineMeters(profile, def.id(), meters);
        if (added <= 0) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Stok Line milik <name> sudah penuh (maks "
                + TackleStockHelper.MAX_LINE_METERS + "m).</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Menambahkan <white>+" + added + "m</white> </green>" + def.displayName()
                + " <green>ke Line Locker <white><name></white> (<aqua>" + profile.lineMeters(def.id()) + "m</aqua>).</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int giveHook(GGFish plugin, CommandSender sender, String hookId, int amount, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<HookLure> defOpt = plugin.getConfigManager().registry().hookLure(hookId);
        if (defOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Hook/Lure ID '<id>' tidak ditemukan.</red>",
                Placeholder.unparsed("id", hookId)));
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Profil <name> sedang dimuat dari database.</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }

        HookLure def = defOpt.get();
        PlayerProfile profile = profileOpt.get();
        int added = TackleStockHelper.addHookLure(profile, def.id(), amount);
        if (added <= 0) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Stok Hook/Lure milik <name> sudah penuh (maks "
                + TackleStockHelper.MAX_HOOK_LURE_STOCK + ").</yellow>",
                Placeholder.unparsed("name", target.getName())));
            return Command.SINGLE_SUCCESS;
        }
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sender.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<green>Menambahkan <white>+" + added + "x</white> </green>" + def.displayName()
                + " <green>ke Hook Locker <white><name></white> (<aqua>x" + profile.hookLureAmount(def.id()) + "</aqua>).</green>",
            Placeholder.unparsed("name", target.getName())
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int openNpcGui(
        GGFish plugin,
        CommandSender sender,
        String npcType,
        String targetName,
        String harbourId
    ) {
        Messages msg = plugin.getConfigManager().messages();
        Player target = resolveTarget(plugin, sender, targetName);
        if (target == null) return Command.SINGLE_SUCCESS;

        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(target.getUniqueId());
        if (profileOpt.isEmpty()) {
            msg.send(target, "general.profile-loading");
            return Command.SINGLE_SUCCESS;
        }
        PlayerProfile profile = profileOpt.get();
        switch (npcType.toLowerCase(java.util.Locale.ROOT)) {
            case "tackle" -> new TackleShopGui(plugin, target, profile).open(target);
            case "merchant" -> new FishMerchantGui(plugin, target, profile, harbourId).open(target);
            case "trophy" -> new TrophyTradeGui(plugin, target, profile).open(target);
            default -> sender.sendMessage(msg.parse(
                msg.raw("prefix", "") + "<red>Tipe NPC tidak valid (gunakan: tackle, merchant, trophy).</red>"
            ));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static Player resolveTarget(GGFish plugin, CommandSender sender, String targetName) {
        Messages msg = plugin.getConfigManager().messages();
        if (targetName == null || targetName.isBlank()) {
            if (sender instanceof Player player) return player;
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Dari console, wajib sertakan nama pemain: <white>/ggfish giverod (id) (player)</white></red>"));
            return null;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            sender.sendMessage(msg.parse(msg.raw("prefix", "") + "<red>Pemain '<name>' tidak sedang online.</red>",
                Placeholder.unparsed("name", targetName)));
        }
        return target;
    }

    private static int showZoneDebug(GGFish plugin, CommandSender sender) {
        Messages msg = plugin.getConfigManager().messages();
        if (!(sender instanceof Player player)) {
            msg.send(sender, "general.player-only");
            return Command.SINGLE_SUCCESS;
        }
        int level = plugin.getPlayerDataCache().get(player.getUniqueId())
            .map(PlayerProfile::fishingLevel).orElse(1);
        Location target = plugin.getZoneEngine().findPreviewWater(player);
        ZoneResult res = plugin.getZoneEngine().evaluate(player, target, level);
        WaterEnvironment w = res.water();

        player.sendMessage(msg.parse("<aqua><bold>GGFish Zone Debug</bold></aqua>"));
        player.sendMessage(msg.parse(" <gray>Zone:</gray> " + (res.hasZone()
            ? res.zone().displayName() + " <dark_gray>(" + res.zone().id() + ", " + res.zone().gateMode() + " Lv " + res.zone().recommendedLevel() + "+)</dark_gray>"
            : "<gray>Unmapped (Perairan Bebas)</gray>")));
        player.sendMessage(msg.parse(
            " <gray>Biome:</gray> <white><biome></white> <dark_gray>|</dark_gray> <gray>InWater:</gray> <white><inw></white> <dark_gray>|</dark_gray> <gray>Depth:</gray> <aqua><d>m</aqua>",
            Placeholder.unparsed("biome", target.getBlock().getBiome().key().asString()),
            Placeholder.unparsed("inw", String.valueOf(w.inWater())),
            Placeholder.unparsed("d", String.valueOf(w.depth()))
        ));
        player.sendMessage(msg.parse(
            " <gray>OpenWater:</gray> <white><ow></white> <dark_gray>|</dark_gray> <gray>SkyLight:</gray> <white><sky></white> <dark_gray>|</dark_gray> <gray>Boat/Mount:</gray> <white><boat></white>",
            Placeholder.unparsed("ow", String.valueOf(w.openWater())),
            Placeholder.unparsed("sky", String.valueOf(w.hasSkyLight())),
            Placeholder.unparsed("boat", String.valueOf(w.onAquaticMount()))
        ));
        if (res.isBlocked()) {
            player.sendMessage(msg.parse(" <red>Blocked:</red> <white><r></white>",
                Placeholder.unparsed("r", res.blockReason())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int simulateCatch(GGFish plugin, CommandSender sender) {
        Messages msg = plugin.getConfigManager().messages();
        if (!(sender instanceof Player player)) {
            msg.send(sender, "general.player-only");
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(player.getUniqueId());
        if (profileOpt.isEmpty()) {
            msg.send(player, "general.profile-loading");
            return Command.SINGLE_SUCCESS;
        }
        PlayerProfile profile = profileOpt.get();
        RigBalanceEvaluator.Assessment rig = RigBalanceEvaluator.evaluate(
            profile,
            profile.activeRig(),
            plugin.getConfigManager().registry(),
            plugin.getConfigManager().settings().rig().lowDurabilityWarnPct()
        );
        Location target = plugin.getZoneEngine().findPreviewWater(player);
        ZoneResult zoneRes = plugin.getZoneEngine().evaluate(player, target, profile.fishingLevel());
        DepthLayer effectiveDepth = plugin.getDepthSelector().resolveEffective(
            player.getUniqueId(), Math.max(1, zoneRes.water().depth())
        );

        var auraCfg = plugin.getConfigManager().settings().auraSkills();
        var skills = plugin.getHookManager().skills();
        double auraLuck = (auraCfg.enabled() && skills.isAvailable())
            ? auraCfg.computeLuckBonus(skills.getLuckStat(player))
            : 0.0;

        LootEngine.Context lootCtx = new LootEngine.Context(
            zoneRes.zone(),
            LootEngine.inferWaterType(target),
            zoneRes.water(),
            effectiveDepth,
            LootEngine.detectWeather(player.getWorld()),
            rig,
            1.0,
            LootEngine.currentWorldMinuteOfDay(player.getWorld()),
            java.util.Set.of(),
            auraLuck
        );
        Optional<RolledFish> rolledOpt = plugin.getLootEngine().roll(lootCtx);
        if (rolledOpt.isEmpty()) {
            player.sendMessage(msg.parse(msg.raw("prefix", "")
                + "<yellow>Tidak ada spesies yang cocok untuk kombinasi Zona/Depth/Hook/Bait saat ini.</yellow>"));
            return Command.SINGLE_SUCCESS;
        }
        RolledFish fish = rolledOpt.get();
        XpScaler.Result xp = XpScaler.calculate(
            fish, rig.rod(), zoneRes.zone(), profile.fishingLevel(), false,
            plugin.getConfigManager().settings().progression()
        );
        player.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<aqua>[SimCatch]</aqua> " + fish.definition().displayName()
                + " <gold>[" + fish.weightTier().name() + "]</gold>"
                + " <white>" + fish.formattedWeight() + "</white> <gray>(" + fish.formattedLength() + ")</gray>"
                + " <dark_gray>|</dark_gray> <green>Val: " + String.format("%.1f", fish.baseValue()) + "</green>"
                + " <dark_gray>|</dark_gray> <yellow>+" + xp.finalXp() + " XP</yellow> " + xp.rating().displayTag()
                + (xp.outOfZoneCapped() ? " <red>[Zone XP Cap]</red>" : "")
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int showInfo(GGFish plugin, CommandSender sender) {
        ConfigManager cfg = plugin.getConfigManager();
        cfg.messages().send(sender, "general.info-header",
            Placeholder.unparsed("version", plugin.getPluginMeta().getVersion()),
            Placeholder.unparsed("summary", cfg.registry().summary()));
        sender.sendMessage(cfg.messages().parse(
            "<gray>Hooks:</gray> <white><hooks></white> <dark_gray>|</dark_gray> <gray>Cached Players:</gray> <white><cached></white>",
            Placeholder.unparsed("hooks", plugin.getHookManager().summary()),
            Placeholder.unparsed("cached", String.valueOf(plugin.getPlayerDataCache().cachedCount()))
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static int showSelfDebug(GGFish plugin, CommandSender sender) {
        Messages msg = plugin.getConfigManager().messages();
        if (!(sender instanceof Player player)) {
            msg.send(sender, "general.player-only");
            return Command.SINGLE_SUCCESS;
        }
        Optional<PlayerProfile> opt = plugin.getPlayerDataCache().get(player.getUniqueId());
        if (opt.isEmpty()) {
            msg.send(player, "general.profile-loading");
            return Command.SINGLE_SUCCESS;
        }
        PlayerProfile profile = opt.get();
        boolean bedrock = plugin.getHookManager().platform().isBedrock(player);
        RigLoadout rig = profile.activeRig();

        player.sendMessage(msg.parse(
            "<aqua><bold>GGFish Profile Debug</bold></aqua> <gray>(<name>)</gray>",
            Placeholder.unparsed("name", player.getName())
        ));
        player.sendMessage(msg.parse(
            " <gray>Platform:</gray> <white><plat></white> <dark_gray>|</dark_gray> <gray>Control:</gray> <white><ctrl></white> <dark_gray>(setting: <raw>)</dark_gray>",
            Placeholder.unparsed("plat", bedrock ? "Bedrock" : "Java"),
            Placeholder.unparsed("ctrl", profile.effectiveControlMode(bedrock).name()),
            Placeholder.unparsed("raw", profile.controlMode().name())
        ));
        player.sendMessage(msg.parse(
            " <gray>Level:</gray> <green><lvl></green> <gray>(XP: <xp>)</gray> <dark_gray>|</dark_gray> <gray>Rods:</gray> <white><rods></white> <dark_gray>|</dark_gray> <gray>Reels:</gray> <white><reels></white>",
            Placeholder.unparsed("lvl", String.valueOf(profile.fishingLevel())),
            Placeholder.unparsed("xp", String.valueOf(profile.fishingXp())),
            Placeholder.unparsed("rods", String.valueOf(profile.ownedRods().size())),
            Placeholder.unparsed("reels", String.valueOf(profile.ownedReels().size()))
        ));
        player.sendMessage(msg.parse(
            " <gray>Active Rig #<slot>:</gray> <white>Rod=<rod>, Reel=<reel>, Line=<line>, Hook=<hook>, Bait=<bait>x<amt></white>",
            Placeholder.unparsed("slot", String.valueOf(rig.slot())),
            Placeholder.unparsed("rod", str(rig.rodId())),
            Placeholder.unparsed("reel", str(rig.reelId())),
            Placeholder.unparsed("line", str(rig.lineId())),
            Placeholder.unparsed("hook", str(rig.hookOrLureId())),
            Placeholder.unparsed("bait", str(rig.baitId())),
            Placeholder.unparsed("amt", String.valueOf(rig.baitAmount()))
        ));
        return Command.SINGLE_SUCCESS;
    }

    private static String str(String value) {
        return value == null ? "none" : value;
    }

    private static int reload(GGFish plugin, CommandSender sender) {
        ConfigManager cfg = plugin.getConfigManager();
        try {
            ConfigManager.ReloadResult res = cfg.loadAll();
            plugin.getEventManager().initializeSchedules();
            Messages msg = cfg.messages();
            if (res.errors() > 0 || res.warnings() > 0) {
                msg.send(sender, "general.reloaded-with-issues",
                    Placeholder.unparsed("ms", String.valueOf(res.elapsedMs())),
                    Placeholder.unparsed("errors", String.valueOf(res.errors())),
                    Placeholder.unparsed("warnings", String.valueOf(res.warnings())));
            } else {
                msg.send(sender, "general.reloaded",
                    Placeholder.unparsed("ms", String.valueOf(res.elapsedMs())),
                    Placeholder.unparsed("summary", res.registry().summary()));
            }
        } catch (IOException e) {
            plugin.getSLF4JLogger().error("Failed to reload GGFish configuration", e);
            cfg.messages().send(sender, "general.reload-failed",
                Placeholder.unparsed("reason", e.getMessage() == null ? "IOException" : e.getMessage()));
        }
        return Command.SINGLE_SUCCESS;
    }
}
