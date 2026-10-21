package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.reward.AuraService;
import dev.sirbepy.mc.almanac.reward.Reward;
import dev.sirbepy.mc.almanac.reward.TitleService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** On join: queue rewards for sets completed earlier, re-apply the title and aura, and say if something is waiting. */
public final class JoinListener implements Listener {

    private final AlmanacService service;
    private final TitleService titles;
    private final Announcer announcer;
    private final AuraService auras;

    public JoinListener(AlmanacService service, TitleService titles, AuraService auras, Announcer announcer) {
        this.service = service;
        this.titles = titles;
        this.auras = auras;
        this.announcer = announcer;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        service.syncRewards(player.getUniqueId());
        titles.refresh(player.getUniqueId());
        auras.refresh(player.getUniqueId());
        service.collection(player.getUniqueId()).rewards().pending().stream()
                .flatMap(id -> Reward.byId(id).stream())
                .forEach(reward -> announcer.rewardReady(player, reward));
    }
}
