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
        
        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");
        String homeserver = plugin.getConfig().getString("matrix.homeserver");
        
        if (bridgeRoom != null && !bridgeRoom.isEmpty() && homeserver != null) {
            String serverName = homeserver.substring(homeserver.indexOf("://") + 3);
            if (serverName.endsWith("/")) {
                serverName = serverName.substring(0, serverName.length() - 1);
            }
            
            String username = getMatrixUsername(playerName);
            String userId = "@" + username + ":" + serverName;
            
            // Fallback prefix if impersonation fails
            String fallbackPrefix = playerName + ": ";
            
            plugin.getMatrixBot().sendMessageAsUser(bridgeRoom, userId, message, fallbackPrefix);
        }
    }

    private String getMatrixUsername(String playerName) {
        String bedrockPrefix = plugin.getConfig().getString("matrix.bedrock.prefix", ".");
        String matrixSuffix = plugin.getConfig().getString("matrix.bedrock.matrixSuffix", ".b");
        
        if (playerName.startsWith(bedrockPrefix)) {
            return playerName.substring(bedrockPrefix.length()).toLowerCase() + matrixSuffix;
        }
        return playerName.toLowerCase();
    }
}
