package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.PieceSet;
import dev.sirbepy.mc.almanac.reward.Blessing;
import dev.sirbepy.mc.almanac.reward.Reward;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Tells a player what they found, and when it finished a set. */
public final class Announcer {

    private final AlmanacService service;

    public Announcer(AlmanacService service) {
        this.service = service;
    }

    public void announce(Player player, AlmanacService.Grant grant) {
        var messages = service.config().messages();
        Piece piece = grant.piece();
        PieceSet set = service.catalog().set(piece.setId()).orElseThrow();
        var owned = service.collection(player.getUniqueId());
        long ownedInSet = set.pieces().stream().filter(p -> owned.owns(p.id())).count();
        messages.send(player, grant.isNew() ? "found" : "duplicate",
                prefix(),
                Placeholder.component("piece", Component.text(piece.name(), piece.tier().color())),
                Placeholder.unparsed("set", set.name()),
                Placeholder.unparsed("owned", String.valueOf(ownedInSet)),
                Placeholder.unparsed("total", String.valueOf(set.pieces().size())),
                Placeholder.unparsed("count", String.valueOf(grant.count())));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
        grant.completed().ifPresent(done -> setCompleted(player, done));
    }

    public void setCompleted(Player player, PieceSet done) {
        service.config().messages().send(player, "set-complete", prefix(),
                Placeholder.unparsed("set", done.name()),
                Placeholder.unparsed("bonus", done.bonus()));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        Reward.forSet(done.id()).ifPresent(reward -> rewardReady(player, reward));
    }

    public void rewardReady(Player player, Reward reward) {
        send(player, "reward-ready", Placeholder.unparsed("reward", reward.label()));
    }

    public void blessing(Player player, Blessing blessing) {
        send(player, "blessing-earned", Placeholder.unparsed("title", blessing.title()));
        if (blessing == Blessing.BREEDING) {
            send(player, "pet-skin-ready");
        }
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.8f);
    }

    public void send(Audience audience, String key, TagResolver... extra) {
        TagResolver[] all = new TagResolver[extra.length + 1];
        all[0] = prefix();
        System.arraycopy(extra, 0, all, 1, extra.length);
        service.config().messages().send(audience, key, all);
    }

    private TagResolver prefix() {
        return Placeholder.component("prefix", service.config().messages().render("prefix"));
    }
}
