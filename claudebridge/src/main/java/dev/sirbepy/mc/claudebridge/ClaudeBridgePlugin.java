package dev.sirbepy.mc.claudebridge;

import dev.sirbepy.mc.claudebridge.command.ClaudeCommand;
import dev.sirbepy.mc.claudebridge.command.CommandRegistrar;
import dev.sirbepy.mc.claudebridge.command.HeartbeatCommand;
import dev.sirbepy.mc.claudebridge.config.ClaudeBridgeConfig;
import dev.sirbepy.mc.claudebridge.cooldown.CooldownTracker;
import dev.sirbepy.mc.claudebridge.data.TalkMode;
import dev.sirbepy.mc.claudebridge.heartbeat.HeartbeatTracker;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class ClaudeBridgePlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ClaudeBridgeConfig config = new ClaudeBridgeConfig(this);
        CooldownTracker cooldown = new CooldownTracker(System::currentTimeMillis);
        HeartbeatTracker heartbeat = new HeartbeatTracker(System::currentTimeMillis);
        File inboxFile = new File(getDataFolder(), "inbox.jsonl");

        // One cooldown per command: a player who just used /shenron can still use /claude.
        ClaudeCommand shenronCommand = new ClaudeCommand(this, config, cooldown, inboxFile, heartbeat, TalkMode.SHENRON);
        ClaudeCommand claudeCommand = new ClaudeCommand(this, config, new CooldownTracker(System::currentTimeMillis),
                inboxFile, heartbeat, TalkMode.CLAUDE);
        HeartbeatCommand heartbeatCommand = new HeartbeatCommand(heartbeat);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                CommandRegistrar.register(event.registrar(), shenronCommand, claudeCommand, heartbeatCommand));
    }
}
