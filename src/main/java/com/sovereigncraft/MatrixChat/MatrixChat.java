package com.sovereigncraft.MatrixChat;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class MatrixChat extends JavaPlugin {

    private MatrixBot matrixBot;
    private MatrixAdminClient matrixAdminClient;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FileConfiguration config = getConfig();

        String homeserver = config.getString("matrix.homeserver");
        String username = config.getString("matrix.username");
        String password = config.getString("matrix.password");
        String adminUsername = config.getString("matrix.admin.username");
        String adminPassword = config.getString("matrix.admin.password");

        if (homeserver == null || username == null || password == null || homeserver.isEmpty() || username.isEmpty() || password.isEmpty()) {
            getLogger().severe("Matrix configuration is incomplete. Please fill in the config.yml file.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        matrixBot = new MatrixBot(this, homeserver, username, password);
        matrixBot.login();
        matrixBot.addListener(new MatrixChatListener(this));

        if (adminUsername != null && !adminUsername.isEmpty() && adminPassword != null && !adminPassword.isEmpty()) {
            matrixAdminClient = new MatrixAdminClient(this, homeserver, adminUsername, adminPassword);
            matrixAdminClient.login();
        }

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

    public MatrixAdminClient getMatrixAdminClient() {
        return matrixAdminClient;
    }
}
