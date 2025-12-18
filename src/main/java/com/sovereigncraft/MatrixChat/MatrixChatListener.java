package com.sovereigncraft.MatrixChat;

import org.bukkit.Bukkit;

public class MatrixChatListener implements MatrixListener {

    private final MatrixChat plugin;

    public MatrixChatListener(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onMessageReceived(String roomId, String sender, String message) {
        String generalRoom = plugin.getConfig().getString("matrix.generalRoom");
        String botUsername = plugin.getConfig().getString("matrix.username");
        if (roomId.equals(generalRoom) && !sender.equals(botUsername)) {
            Bukkit.broadcastMessage("[Matrix] " + sender + ": " + message);
        }
    }
}
