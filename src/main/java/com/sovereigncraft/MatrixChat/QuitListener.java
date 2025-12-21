package com.sovereigncraft.MatrixChat;

import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class QuitListener implements Listener {

    private final MatrixChat plugin;

    public QuitListener(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (!plugin.getConfig().getBoolean("matrix.announcements.quit", true)) {
            return;
        }

        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            String quitMsg = event.getQuitMessage();
            if (quitMsg == null) {
                quitMsg = event.getPlayer().getName() + " left the game";
            }
            plugin.getMatrixBot().sendMessage(bridgeRoom, ChatColor.stripColor(quitMsg));
        }
    }
}
