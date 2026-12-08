package id.gukgukcraft.ggfish.hook.discord;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.MainSettings;
import id.gukgukcraft.ggfish.config.model.EventDefinition;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.slf4j.Logger;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Pengirim Discord Webhook 100% asynchronous menggunakan Java 21 {@link HttpClient}.
 * <p>
 * Format embed bergaya modern (Watchdog-style): author badge, thumbnail kepala skin Minecraft
 * ({@code mc-heads.net}), detail bold, field code-block (Server &amp; Player/Lokasi), serta footer timestamp.
 */
public final class DiscordWebhookService {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private record EmbedField(String name, String value, boolean inline) {}

    private final ConfigManager configManager;
    private final Logger logger;
    private final HttpClient http;

    public DiscordWebhookService(ConfigManager configManager, Logger logger) {
        this.configManager = configManager;
        this.logger = logger;
        this.http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    }

    public void sendUniqueCatch(String playerName, RolledFish fish, String zonePlain) {
        String url = webhooks().broadcastUrl();
        if (isBlank(url)) return;
        String species = stripMini(fish.definition().displayName());
        String desc = "**Spesies:** " + species + "\n"
            + "**Berat:** " + fish.formattedWeight() + " (" + fish.formattedLength() + ")\n"
            + "**Kelas:** UNIQUE";
        List<EmbedField> fields = List.of(
            new EmbedField("Server", "`" + serverLabel() + "`", false),
            new EmbedField("Player", "`" + playerName + "`", true),
            new EmbedField("Lokasi", "`" + zonePlain + "`", true)
        );
        sendRichEmbedAsync(
            url,
            "GGFish Frontier",
            "🟣 ★ Unique Catch",
            playerName + " menaklukkan " + species + "!",
            desc,
            0xC084FC,
            playerAvatarUrl(playerName),
            fields,
            "GGFish • Unique Tier"
        );
    }

    public void sendGlobalRecord(String playerName, RolledFish fish, String zonePlain) {
        String url = webhooks().broadcastUrl();
        if (isBlank(url)) return;
        String species = stripMini(fish.definition().displayName());
        String desc = "**Spesies:** " + species + "\n"
            + "**Rekor Baru:** " + fish.formattedWeight() + " (" + fish.formattedLength() + ")\n"
            + "**Kelas:** " + fish.weightTier().name();
        List<EmbedField> fields = List.of(
            new EmbedField("Server", "`" + serverLabel() + "`", false),
            new EmbedField("Pemegang Rekor", "`" + playerName + "`", true),
            new EmbedField("Zona", "`" + zonePlain + "`", true)
        );
        sendRichEmbedAsync(
            url,
            "GGFish Frontier",
            "🟡 🏆 Global Record",
            playerName + " memecahkan rekor " + species + "!",
            desc,
            0xFBBF24,
            playerAvatarUrl(playerName),
            fields,
            "GGFish • Server Record"
        );
    }

    /** Mengirim notifikasi event aktif (Otomatis, Musiman, maupun Manual Admin) ke channel Discord. */
    public void sendEventStart(EventDefinition def, String zoneScopePlain, String triggerSource, Instant endsAt) {
        String url = webhooks().effectiveEventsUrl();
        if (isBlank(url)) return;
        if (!webhooks().announceAllEvents() && !def.major()) return;

        String name = stripMini(def.displayName());
        StringBuilder desc = new StringBuilder();
        desc.append("**Tipe:** ").append(def.hasHuntVortex() ? "Rare Hunt Vortex" : def.type().name()).append("\n");
        desc.append("**Pemicu:** ").append(triggerSource).append("\n");
        desc.append("**Bonus:** Bite `").append(String.format(java.util.Locale.US, "%.2fx", def.biteSpeedBonus()))
            .append("` · Weight `").append(String.format(java.util.Locale.US, "%.2fx", def.weightBonus())).append("`\n");
        if (endsAt != null) {
            desc.append("**Berakhir:** <t:").append(endsAt.getEpochSecond()).append(":R>");
            if (!def.isSeasonalCalendar()) {
                desc.append(" (").append(def.durationMinutes()).append(" menit)");
            }
        } else {
            desc.append("**Durasi:** ").append(def.durationMinutes()).append(" menit");
        }
        if (def.hasCatchLimit()) {
            desc.append("\n**Stok Terbatas:** ").append(def.maxCatches()).append(" ekor — siapa cepat dia dapat!");
        }

        List<EmbedField> fields = new ArrayList<>();
        fields.add(new EmbedField("Server", "`" + serverLabel() + "`", false));
        fields.add(new EmbedField("Lokasi / Zona", "`" + zoneScopePlain + "`", false));

        int color = def.hasHuntVortex() ? 0xEF4444 : (def.major() ? 0x38BDF8 : 0x22C55E);
        String author = def.hasHuntVortex() ? "🔴 🦈 Rare Hunt Event" : "🔵 🌊 World Fishing Event";
        sendRichEmbedAsync(
            url,
            "GGFish World Event",
            author,
            name + " telah dimulai!",
            desc.toString(),
            color,
            null,
            fields,
            "Event ID: " + def.id()
        );
    }

    /** Mengirim notifikasi singkat ketika event selesai / dihentikan manual. */
    public void sendEventEnd(EventDefinition def, String reason) {
        if (!webhooks().announceEventEnd()) return;
        String url = webhooks().effectiveEventsUrl();
        if (isBlank(url)) return;
        if (!webhooks().announceAllEvents() && !def.major()) return;

        String name = stripMini(def.displayName());
        List<EmbedField> fields = List.of(
            new EmbedField("Server", "`" + serverLabel() + "`", true),
            new EmbedField("Status", "`" + reason + "`", true)
        );
        sendRichEmbedAsync(
            url,
            "GGFish World Event",
            "⚪ 🌊 Event Berakhir",
            name + " telah selesai",
            "Perairan kembali normal sampai event berikutnya dimulai.",
            0x64748B,
            null,
            fields,
            "Event ID: " + def.id()
        );
    }

    public void sendHuntConquered(String playerName, EventDefinition def, RolledFish fish) {
        String url = webhooks().effectiveEventsUrl();
        if (isBlank(url)) return;
        String eventName = stripMini(def.displayName());
        String species = stripMini(fish.definition().displayName());
        String desc = "**Event:** " + eventName + "\n"
            + "**Target:** " + species + " (" + fish.weightTier().name() + ")\n"
            + "**Berat:** " + fish.formattedWeight() + " (" + fish.formattedLength() + ")";
        List<EmbedField> fields = List.of(
            new EmbedField("Server", "`" + serverLabel() + "`", false),
            new EmbedField("Penakluk", "`" + playerName + "`", true),
            new EmbedField("Status Hunt", "`SELESAI`", true)
        );
        sendRichEmbedAsync(
            url,
            "GGFish Rare Hunt",
            "🔴 🦈 Rare Hunt Conquered",
            playerName + " menaklukkan " + species + "!",
            desc,
            0xEF4444,
            playerAvatarUrl(playerName),
            fields,
            "Event ID: " + def.id()
        );
    }

    public void sendAntiMacroAlert(String playerName, String reason, int failCount, String locationText) {
        String url = webhooks().staffAlertsUrl();
        if (isBlank(url)) return;
        String desc = "**Tindakan:** Staff Alert (tanpa auto-ban)\n"
            + "**Alasan:** " + reason + "\n"
            + "**Gagal Verifikasi:** " + failCount + "x";
        List<EmbedField> fields = List.of(
            new EmbedField("Server", "`" + serverLabel() + "`", false),
            new EmbedField("Player", "`" + playerName + "`", true),
            new EmbedField("Lokasi", "`" + locationText + "`", true)
        );
        sendRichEmbedAsync(
            url,
            "GGFish Watchdog",
            "🔴 ⛔ Anti-Macro Log",
            playerName + " gagal verifikasi Line Tangled!",
            desc,
            0xEF4444,
            playerAvatarUrl(playerName),
            fields,
            "GGFish Staff Monitor"
        );
    }

    private void sendRichEmbedAsync(
        String url,
        String webhookUsername,
        String authorName,
        String title,
        String description,
        int color,
        String thumbnailUrl,
        List<EmbedField> fields,
        String footerText
    ) {
        StringBuilder embed = new StringBuilder(512);
        embed.append("{");
        if (!isBlank(authorName)) {
            embed.append("\"author\":{\"name\":\"").append(esc(authorName)).append("\"},");
        }
        embed.append("\"title\":\"").append(esc(title)).append("\",");
        embed.append("\"description\":\"").append(esc(description)).append("\",");
        embed.append("\"color\":").append(color).append(",");
        if (!isBlank(thumbnailUrl)) {
            embed.append("\"thumbnail\":{\"url\":\"").append(esc(thumbnailUrl)).append("\"},");
        }
        if (fields != null && !fields.isEmpty()) {
            embed.append("\"fields\":[");
            for (int i = 0; i < fields.size(); i++) {
                EmbedField f = fields.get(i);
                if (i > 0) embed.append(",");
                embed.append("{\"name\":\"").append(esc(f.name()))
                    .append("\",\"value\":\"").append(esc(f.value()))
                    .append("\",\"inline\":").append(f.inline()).append("}");
            }
            embed.append("],");
        }
        if (!isBlank(footerText)) {
            embed.append("\"footer\":{\"text\":\"").append(esc(footerText)).append("\"},");
        }
        embed.append("\"timestamp\":\"").append(Instant.now()).append("\"");
        embed.append("}");

        String payload = "{\"username\":\"" + esc(webhookUsername) + "\",\"embeds\":[" + embed + "]}";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url.trim()))
                .timeout(Duration.ofSeconds(6))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

            CompletableFuture<HttpResponse<Void>> fut = http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
            fut.whenComplete((resp, err) -> {
                if (err != null) {
                    logger.warn("Discord webhook delivery failed: {}", err.getMessage());
                } else if (resp.statusCode() >= 400) {
                    logger.warn("Discord webhook returned HTTP {} — periksa URL webhook atau rate-limit Discord.", resp.statusCode());
                }
            });
        } catch (IllegalArgumentException e) {
            logger.warn("Invalid Discord webhook URL in config.yml: {}", e.getMessage());
        }
    }

    private String serverLabel() {
        String name = webhooks().serverName();
        String base = isBlank(name) ? "GukGukCraft" : name.trim();
        try {
            return base + " (MC " + Bukkit.getMinecraftVersion() + ")";
        } catch (RuntimeException ignored) {
            return base;
        }
    }

    private static String playerAvatarUrl(String playerName) {
        if (isBlank(playerName)) return null;
        // Strip prefix titik Floodgate (mis. ".Player") jika ada agar tetap ter-resolve atau fallback rapi
        String clean = playerName.startsWith(".") ? playerName.substring(1) : playerName;
        String enc = URLEncoder.encode(clean, StandardCharsets.UTF_8);
        return "https://mc-heads.net/avatar/" + enc + "/128";
    }

    private MainSettings.DiscordWebhooks webhooks() {
        return configManager.settings().discordWebhooks();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String stripMini(String mini) {
        return PLAIN.serialize(MM.deserialize(mini == null ? "" : mini));
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> {}
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format(java.util.Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
