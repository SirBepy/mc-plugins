package dev.sirbepy.mc.minibosses.arena;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Raised by {@link ArenaFights} just before it removes a Guardian whose fight ran past the hour limit.
 * Removing an entity fires no death event, so each Guardian's fight listens for this to drop the boss
 * bar and bookkeeping it would otherwise only clear on death.
 */
public final class GuardianTimedOutEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String guardianId;
    private final UUID boss;

    public GuardianTimedOutEvent(String guardianId, UUID boss) {
        this.guardianId = guardianId;
        this.boss = boss;
    }

    public String guardianId() {
        return guardianId;
    }

    public UUID boss() {
        return boss;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
