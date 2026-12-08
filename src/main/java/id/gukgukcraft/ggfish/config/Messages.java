package id.gukgukcraft.ggfish.config;

import dev.dejvokep.boostedyaml.YamlDocument;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;

/**
 * Helper teks berbasis Adventure {@link MiniMessage} dari {@code messages.yml}.
 * Mendukung judul GUI terpisah untuk Java (opsional glyph ItemsAdder) vs Bedrock (teks bersih).
 */
public final class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final YamlDocument doc;

    public Messages(YamlDocument doc) {
        this.doc = doc;
    }

    public String raw(String route, String fallback) {
        return doc.getString(route, fallback);
    }

    public Component format(String route, TagResolver... resolvers) {
        String template = doc.getString(route, "<red>Missing message: " + route + "</red>");
        String prefix = doc.getString("prefix", "");
        TagResolver all = TagResolver.builder()
            .resolver(Placeholder.parsed("prefix", prefix))
            .resolvers(resolvers)
            .build();
        return MM.deserialize(template, all);
    }

    public Component parse(String miniMessageText, TagResolver... resolvers) {
        return MM.deserialize(miniMessageText, resolvers);
    }

    public void send(CommandSender target, String route, TagResolver... resolvers) {
        target.sendMessage(format(route, resolvers));
    }

    /**
     * Mengembalikan judul GUI: pemain Bedrock selalu menerima versi teks bersih ({@code bedrock}),
     * sedangkan pemain Java dapat memakai glyph/texture ItemsAdder ({@code java}) jika dikonfigurasi.
     */
    public Component guiTitle(String guiKey, boolean bedrock, TagResolver... resolvers) {
        String clean = doc.getString("gui-titles." + guiKey + ".bedrock",
            doc.getString("gui-titles." + guiKey + ".default", guiKey));
        if (bedrock) {
            return MM.deserialize(clean, resolvers);
        }
        String javaTitle = doc.getString("gui-titles." + guiKey + ".java", "");
        return MM.deserialize(javaTitle.isBlank() ? clean : javaTitle, resolvers);
    }
}
