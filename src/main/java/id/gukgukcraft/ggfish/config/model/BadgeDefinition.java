package id.gukgukcraft.ggfish.config.model;

/** Definisi Achievement Badge dari {@code badges.yml} (tampil di bawah nametag via {@code %ggfish_badge%}). */
public record BadgeDefinition(
    String id,
    String displayText,
    String description,
    ItemRef icon
) {}
