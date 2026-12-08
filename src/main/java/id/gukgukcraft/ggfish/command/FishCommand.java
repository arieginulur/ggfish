package id.gukgukcraft.ggfish.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.mechanics.progression.LeaderboardService;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import id.gukgukcraft.ggfish.ui.BaitBagGui;
import id.gukgukcraft.ggfish.ui.BestiaryGui;
import id.gukgukcraft.ggfish.ui.FishNetGui;
import id.gukgukcraft.ggfish.ui.ForecastGui;
import id.gukgukcraft.ggfish.ui.MainMenuGui;
import id.gukgukcraft.ggfish.ui.MissionsGui;
import id.gukgukcraft.ggfish.ui.ProfileBadgesGui;
import id.gukgukcraft.ggfish.ui.RigWorkbenchGui;
import id.gukgukcraft.ggfish.ui.SettingsGui;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.function.BiConsumer;

/** Command pemain {@code /fish} (Central Hub Menu &amp; shortcut langsung ke setiap fitur). */
public final class FishCommand {

    private FishCommand() {}

    public static LiteralCommandNode<CommandSourceStack> build(GGFish plugin) {
        return Commands.literal("fish")
            .requires(src -> src.getSender().hasPermission("ggfish.use"))
            .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new MainMenuGui(plugin, p, prof).open(p)))
            .then(Commands.literal("menu")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new MainMenuGui(plugin, p, prof).open(p))))
            .then(Commands.literal("workbench")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new RigWorkbenchGui(plugin, p, prof).open(p))))
            .then(Commands.literal("net")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new FishNetGui(plugin, p, prof).open(p))))
            .then(Commands.literal("bait")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new BaitBagGui(plugin, p, prof).open(p))))
            .then(Commands.literal("forecast")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new ForecastGui(plugin, p, prof).open(p))))
            .then(Commands.literal("bestiary")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new BestiaryGui(plugin, p, prof).open(p))))
            .then(Commands.literal("missions")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new MissionsGui(plugin, p, prof).open(p))))
            .then(Commands.literal("profile")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new ProfileBadgesGui(plugin, p, prof).open(p))))
            .then(Commands.literal("settings")
                .executes(ctx -> open(plugin, ctx.getSource().getSender(), (p, prof) -> new SettingsGui(plugin, p, prof).open(p))))
            .then(Commands.literal("equip")
                .executes(ctx -> equip(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("unequip")
                .executes(ctx -> unequip(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("help")
                .executes(ctx -> showHelp(plugin, ctx.getSource().getSender())))
            .then(Commands.literal("top")
                .executes(ctx -> showLeaderboard(plugin, ctx.getSource().getSender(), "level"))
                .then(Commands.argument("category", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (LeaderboardService.Category c : LeaderboardService.Category.values()) {
                            builder.suggest(c.key());
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> showLeaderboard(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "category")))))
            .then(Commands.literal("leaderboard")
                .executes(ctx -> showLeaderboard(plugin, ctx.getSource().getSender(), "level"))
                .then(Commands.argument("category", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (LeaderboardService.Category c : LeaderboardService.Category.values()) {
                            builder.suggest(c.key());
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> showLeaderboard(plugin, ctx.getSource().getSender(), StringArgumentType.getString(ctx, "category")))))
            .build();
    }

    private static int open(GGFish plugin, CommandSender sender, BiConsumer<Player, PlayerProfile> opener) {
        Player player = requirePlayer(plugin, sender);
        if (player == null) return Command.SINGLE_SUCCESS;
        Optional<PlayerProfile> opt = plugin.getPlayerDataCache().get(player.getUniqueId());
        if (opt.isEmpty()) {
            plugin.getConfigManager().messages().send(player, "general.profile-loading");
            return Command.SINGLE_SUCCESS;
        }
        opener.accept(player, opt.get());
        return Command.SINGLE_SUCCESS;
    }

    private static int equip(GGFish plugin, CommandSender sender) {
        Player player = requirePlayer(plugin, sender);
        if (player == null) return Command.SINGLE_SUCCESS;

        Messages msg = plugin.getConfigManager().messages();
        Optional<PlayerProfile> opt = plugin.getPlayerDataCache().get(player.getUniqueId());
        if (opt.isEmpty()) {
            msg.send(player, "general.profile-loading");
            return Command.SINGLE_SUCCESS;
        }
        PlayerProfile profile = opt.get();
        RigItemService.EquipResult res = plugin.getRigItemService().equipRod(player, profile, profile.activeRigSlot());
        switch (res) {
            case EQUIPPED -> msg.send(player, "rig.equipped", Placeholder.unparsed("slot", String.valueOf(profile.activeRigSlot())));
            case UPDATED_IN_PLACE -> msg.send(player, "rig.updated", Placeholder.unparsed("slot", String.valueOf(profile.activeRigSlot())));
            case NO_ROD_IN_RIG -> msg.send(player, "rig.no-rod-selected");
            case INVENTORY_FULL -> msg.send(player, "rig.inventory-full");
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int unequip(GGFish plugin, CommandSender sender) {
        Player player = requirePlayer(plugin, sender);
        if (player == null) return Command.SINGLE_SUCCESS;

        Messages msg = plugin.getConfigManager().messages();
        if (plugin.getRigItemService().unequipRod(player)) {
            msg.send(player, "rig.unequipped");
        } else {
            msg.send(player, "rig.not-equipped");
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int showHelp(GGFish plugin, CommandSender sender) {
        Messages msg = plugin.getConfigManager().messages();
        boolean bedrock = sender instanceof Player p && plugin.getHookManager().platform().isBedrock(p);
        sender.sendMessage(msg.parse("<aqua><bold>━━━ Panduan Singkat GGFish ━━━</bold></aqua>"));
        sender.sendMessage(msg.parse(" <yellow>/fish</yellow> <gray>— Buka Hub Utama (Workbench, Fish Net, Bait Bag, Forecast, Bestiary, Missions, Settings)</gray>"));
        sender.sendMessage(msg.parse(" <yellow>/fish equip</yellow> <dark_gray>|</dark_gray> <yellow>/fish unequip</yellow> <gray>— Pasang/simpan Alat Pancing aktif</gray>"));
        sender.sendMessage(msg.parse(" <yellow>/fish top [kategori]</yellow> <gray>— Lihat peringkat memancing (level, caught, weight, bestiary, heaviest)</gray>"));
        sender.sendMessage(msg.parse("<aqua><bold>Kontrol Memancing:</bold></aqua>"));
        sender.sendMessage(msg.parse(" <gray>• Atur Kedalaman (Depth):</gray> <white>Shift + Klik Kiri</white> <gray>saat memegang Alat Pancing</gray>"));
        sender.sendMessage(msg.parse(" <gray>• Atur Drag Reel:</gray> <white>Shift + Scroll</white> <gray>(atau Klik Kiri saat bertarung)</gray>"));
        sender.sendMessage(msg.parse(" <gray>• Saat <gold><bold>STRIKE!</bold></gold>:</gray> <white>Klik Kanan / Tarik Cepat</white> <gray>untuk Hook-Set</gray>"));
        if (bedrock) {
            sender.sendMessage(msg.parse(" <gray>• Kontrol Minigame (Bedrock):</gray> <green>Tap / Klik Layar</green> <gray>untuk menjaga bar tetap di zona hijau!</gray>"));
        } else {
            sender.sendMessage(msg.parse(" <gray>• Kontrol Minigame (Java):</gray> <green>Tahan / Lepas Shift</green> <gray>untuk menjaga bar tetap di zona hijau (aman di atas Boat/Nautilus)!</gray>"));
        }
        if (plugin.getConfigManager().settings().fishStorage().isPhysical()) {
            sender.sendMessage(msg.parse(" <gray>• Ikan Fisik:</gray> <white>Masuk Fish Net → Overflow ke Inventory</white> <gray>(bisa disimpan/diambil di <yellow>/fish net</yellow>).</gray>"));
        } else {
            sender.sendMessage(msg.parse(" <gray>• Hold Fish (Flex Mode):</gray> <white>Tekan [Q]</white> <gray>untuk mengembalikan ikan ke Fish Net.</gray>"));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int showLeaderboard(GGFish plugin, CommandSender sender, String rawCategory) {
        Messages msg = plugin.getConfigManager().messages();
        LeaderboardService.Category cat = LeaderboardService.Category.parse(rawCategory)
            .orElse(LeaderboardService.Category.LEVEL);
        var entries = plugin.getLeaderboardService().top(cat, 10);

        sender.sendMessage(msg.parse("<aqua><bold>━━━ " + cat.title() + " (Top 10) ━━━</bold></aqua>"));
        if (entries.isEmpty()) {
            sender.sendMessage(msg.parse(" <gray>Belum ada data peringkat untuk kategori ini.</gray>"));
        } else {
            for (LeaderboardService.Entry e : entries) {
                String rankColor = switch (e.rank()) {
                    case 1 -> "<gold><bold>";
                    case 2 -> "<white><bold>";
                    case 3 -> "<#cd7f32><bold>";
                    default -> "<gray>";
                };
                String closeTag = e.rank() <= 3 ? "</bold></" + (e.rank() == 1 ? "gold" : (e.rank() == 2 ? "white" : "#cd7f32")) + ">" : "</gray>";
                sender.sendMessage(msg.parse(
                    " " + rankColor + "#" + e.rank() + closeTag + " <white><name></white> <dark_gray>—</dark_gray> <yellow><val></yellow>",
                    Placeholder.unparsed("name", e.username()),
                    Placeholder.unparsed("val", e.formattedValue())
                ));
            }
        }
        if (sender instanceof Player player) {
            int selfRank = plugin.getLeaderboardService().rankOf(cat, player.getUniqueId());
            sender.sendMessage(msg.parse(" <gray>Peringkat Kamu: "
                + (selfRank > 0 ? "<green><bold>#" + selfRank + "</bold></green>" : "<dark_gray>Belum masuk Top 50</dark_gray>")
                + " <dark_gray>|</dark_gray> <gray>Kategori: <aqua>level, caught, weight, bestiary, heaviest</aqua></gray>"));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static Player requirePlayer(GGFish plugin, CommandSender sender) {
        if (sender instanceof Player player) return player;
        plugin.getConfigManager().messages().send(sender, "general.player-only");
        return null;
    }
}
