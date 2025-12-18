package com.sovereigncraft.MatrixChat;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

public class ChatListener implements Listener {

    private final MatrixChat plugin;

    public ChatListener(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        String message = event.getMessage();
        String playerName = event.getPlayer().getName();
        String matrixMessage = playerName + ": " + message;

        String generalRoom = plugin.getConfig().getString("matrix.generalRoom");
        if (generalRoom != null && !generalRoom.isEmpty()) {
            plugin.getMatrixBot().sendMessage(generalRoom, matrixMessage);
        }
    }
}
