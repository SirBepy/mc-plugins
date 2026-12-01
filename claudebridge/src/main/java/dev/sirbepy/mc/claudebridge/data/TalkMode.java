package dev.sirbepy.mc.claudebridge.data;

/**
 * Which persona a message is addressed to. The id is what lands in inbox.jsonl's {@code mode}
 * field and what the listener (server/deploy/player-claude-events.mjs) switches on; an inbox
 * line without the field predates /claude and is read as {@link #SHENRON}.
 */
public enum TalkMode {
    /** {@code /shenron}: open to every player, answered fully in character as Shenron. */
    SHENRON("shenron"),
    /** {@code /claude}: only the UUIDs in config's claude-allowed-uuids, answered as plain Claude. */
    CLAUDE("claude");

    private final String id;

    TalkMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
