package id.gukgukcraft.ggfish.database.model;

/** Enum preferensi pemain yang tersimpan di tabel {@code gf_players}. */
public final class PlayerSettingsEnums {

    private PlayerSettingsEnums() {}

    public enum CatchMode {
        AUTO_KEEP,
        AUTO_RELEASE
    }

    /**
     * {@code AUTO}: Java otomatis memakai {@code SNEAK} (Hold Shift),
     * Bedrock otomatis memakai {@code LEFT_CLICK} (Tap/Click ramah layar sentuh & Boat).
     */
    public enum ControlMode {
        AUTO,
        SNEAK,
        LEFT_CLICK;

        public ControlMode resolveFor(boolean bedrock) {
            if (this == AUTO) {
                return bedrock ? LEFT_CLICK : SNEAK;
            }
            return this;
        }
    }

    public enum EventAlertMode {
        ACTIVE_ONLY,
        ALL,
        OFF
    }
}
