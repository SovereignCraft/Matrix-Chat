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
            // Construct the Matrix User ID: @username:domain
            // We assume the homeserver URL is like "https://matrix.example.com" or "https://matrix.example.com:8448"
            // We need to extract "matrix.example.com"
            String domain = homeserver.substring(homeserver.indexOf("://") + 3);
            if (domain.contains(":")) {
                domain = domain.substring(0, domain.indexOf(":"));
            }
            // Or better, just use the part after :// and handle ports if they are part of the server name
            // But usually the server name in the ID is just the domain.
            // Let's try a simpler approach: assume the config might have the server name explicitly or we parse it.
            // For now, let's parse it from the URL, but keep the port if it's not 443/80? 
            // Actually, the server name in the ID is defined by the server config, not necessarily the URL.
            // But usually it matches the domain.
            // Let's re-parse carefully.
            String serverName = homeserver.substring(homeserver.indexOf("://") + 3);
             if (serverName.endsWith("/")) {
                serverName = serverName.substring(0, serverName.length() - 1);
            }
            
            String userId = "@" + playerName.toLowerCase() + ":" + serverName;
            
            // Fallback prefix if impersonation fails
            String fallbackPrefix = playerName + ": ";
            
            plugin.getMatrixBot().sendMessageAsUser(bridgeRoom, userId, message, fallbackPrefix);
        }
    }
}
