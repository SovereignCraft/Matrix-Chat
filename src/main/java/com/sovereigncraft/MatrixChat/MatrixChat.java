package com.sovereigncraft.MatrixChat;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class MatrixChat extends JavaPlugin {

    private MatrixBot matrixBot;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FileConfiguration config = getConfig();

        String homeserver = config.getString("matrix.homeserver");
        String username = config.getString("matrix.username");
        String password = config.getString("matrix.password");
        String bridgeRoom = config.getString("matrix.bridgeRoom");

        if (homeserver == null || username == null || password == null || homeserver.isEmpty() || username.isEmpty() || password.isEmpty()) {
            getLogger().severe("Matrix configuration is incomplete. Please fill in the config.yml file.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        matrixBot = new MatrixBot(this, homeserver, username, password);
        matrixBot.login();
        
        // Attempt to join the bridge room. Note: login is async in the bot class but we call join immediately.
        // Ideally, we should chain this, but for now, let's add a small delay or just call it.
        // Since login() in MatrixBot is blocking for the initial auth request (it uses httpClient.send, not sendAsync),
        // we can safely call joinRoom right after.
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            matrixBot.joinRoom(bridgeRoom);
        }

        matrixBot.addListener(new MatrixChatListener(this));

        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getCommand("mchat").setExecutor(new CommandMchat(this));

        getLogger().info("MatrixChat enabled!");
    }

    @Override
    public void onDisable() {
        if (matrixBot != null) {
            matrixBot.logout();
        }
        getLogger().info("MatrixChat disabled!");
    }

    public MatrixBot getMatrixBot() {
        return matrixBot;
    }
}
