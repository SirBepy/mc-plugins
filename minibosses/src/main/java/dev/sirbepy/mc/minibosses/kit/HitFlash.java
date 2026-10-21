package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.engine.FightTicker;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import org.bukkit.Color;
import org.bukkit.entity.ItemDisplay;

/**
 * Makes the body show a hit. The base mob is invisible, so vanilla's red hurt tint never reaches the
 * item displays that draw the colossus; instead they glow red for a few ticks. A hit that lands while
 * the glow is up does not restart it, so the displays are updated at most once on and once off per
 * glow however fast the boss is being hit.
 */
public final class HitFlash implements FightTicker {

    /** Ticks the body glows red after a hit; hits during the glow do not restart it. */
    public static final int TICKS = 3;

    private final RigBody body;
    private int left;

    public HitFlash(RigBody body) {
        this.body = body;
    }

    public void hit() {
        if (left > 0) {
            return;
        }
        left = TICKS;
        for (ItemDisplay part : body.rig().displays().values()) {
            if (part.isValid()) {
                part.setGlowColorOverride(Color.RED);
                part.setGlowing(true);
            }
        }
    }

    @Override
    public boolean tick() {
        if (left > 0 && --left == 0) {
            for (ItemDisplay part : body.rig().displays().values()) {
                if (part.isValid()) {
                    part.setGlowing(false);
                }
            }
        }
        return false;
    }
}
