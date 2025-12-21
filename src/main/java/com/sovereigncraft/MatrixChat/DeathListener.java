package com.sovereigncraft.MatrixChat;

import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

public class DeathListener implements Listener {

    private final MatrixChat plugin;

    public DeathListener(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!plugin.getConfig().getBoolean("matrix.announcements.death", true)) {
            return;
        }

        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            String deathMsg = event.getDeathMessage();
            if (deathMsg != null && !deathMsg.isEmpty()) {
                plugin.getMatrixBot().sendMessage(bridgeRoom, ChatColor.stripColor(deathMsg));
            }
        }
    }
}
