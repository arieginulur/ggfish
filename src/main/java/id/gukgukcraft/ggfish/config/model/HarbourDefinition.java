package id.gukgukcraft.ggfish.config.model;

import java.util.Set;

/** Definisi pelabuhan Frontier Map (P1–P8) dari {@code npcs.yml} untuk Daily Harbour Demand. */
public record HarbourDefinition(
    String id,
    String displayName,
    int demandSpeciesCount,
    Set<String> demandPoolZones
) {}
