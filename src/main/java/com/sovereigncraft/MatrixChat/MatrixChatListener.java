package com.sovereigncraft.MatrixChat;

import org.bukkit.Bukkit;

public class MatrixChatListener implements MatrixListener {

    private final MatrixChat plugin;

    public MatrixChatListener(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onMessageReceived(String roomId, String sender, String message) {
        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");
        String botUsername = plugin.getConfig().getString("matrix.username");
        String homeserver = plugin.getConfig().getString("matrix.homeserver");
        int maxLength = plugin.getConfig().getInt("matrix.maxMessageLength", 256);
        
        // Basic checks: must be the bridge room and not the bot itself
        if (!roomId.equals(bridgeRoom) || sender.equals(botUsername)) {
            return;
        }

        // Ignore messages that start with [MC] as they are echoes from the bridge
        if (message.startsWith("[MC] ")) {
            return;
        }

        // Check message length
        if (message.length() > maxLength) {
            // Message is too long, ignore it to prevent flooding
            return;
        }

        // Clean up the sender name
        String displayName = sender;
        if (homeserver != null) {
            String serverName = homeserver.substring(homeserver.indexOf("://") + 3);
            if (serverName.endsWith("/")) {
                serverName = serverName.substring(0, serverName.length() - 1);
            }
            
            // If the sender ID ends with :serverName, strip it
            String suffix = ":" + serverName;
            if (sender.endsWith(suffix)) {
                // Also strip the leading @
                displayName = sender.substring(1, sender.length() - suffix.length());
                
                // Handle Bedrock suffix -> prefix conversion
                String bedrockPrefix = plugin.getConfig().getString("matrix.bedrock.prefix", ".");
                String matrixSuffix = plugin.getConfig().getString("matrix.bedrock.matrixSuffix", ".b");
                
                if (displayName.endsWith(matrixSuffix)) {
                    displayName = bedrockPrefix + displayName.substring(0, displayName.length() - matrixSuffix.length());
                }
            }
        }

        Bukkit.broadcastMessage("[Matrix] " + displayName + ": " + message);
    }
}
