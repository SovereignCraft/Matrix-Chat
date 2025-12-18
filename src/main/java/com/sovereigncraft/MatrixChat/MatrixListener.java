package com.sovereigncraft.MatrixChat;

public interface MatrixListener {
    void onMessageReceived(String roomId, String sender, String message);
}
