package com.sovereigncraft.MatrixChat;

import org.bstats.bukkit.Metrics;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.logging.Level;

public class MatrixChat extends JavaPlugin {

    private MatrixBot matrixBot;
    private File avatarsFile;
    private FileConfiguration avatarsConfig;

    @Override
    public void onEnable() {
        int pluginId = 29609;
        Metrics metrics = new Metrics(this, pluginId);

        saveDefaultConfig();
        loadAvatarsConfig();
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
        
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            matrixBot.joinRoom(bridgeRoom);
        }

        matrixBot.addListener(new MatrixChatListener(this));

        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getServer().getPluginManager().registerEvents(new JoinListener(this), this);
        getServer().getPluginManager().registerEvents(new QuitListener(this), this);
        getServer().getPluginManager().registerEvents(new DeathListener(this), this);
        
        getCommand("mchat").setExecutor(new CommandMchat(this));
        getCommand("mchat").setTabCompleter(new TabCompleterMchat());

        getLogger().info("MatrixChat enabled!");
        getLogger().info("-----------------------------------------------------");
        getLogger().info("Enjoying the plugin? Consider buying me a coffee! ☕");
        getLogger().info("⚡ Lightning Address: sovtoshi@sovereigncraft.com");
        getLogger().info("-----------------------------------------------------");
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

    public void loadAvatarsConfig() {
        if (avatarsFile == null) {
            avatarsFile = new File(getDataFolder(), "avatars.yml");
        }
        if (!avatarsFile.exists()) {
            try {
                avatarsFile.createNewFile();
            } catch (IOException e) {
                getLogger().log(Level.SEVERE, "Could not create avatars.yml", e);
            }
        }
        avatarsConfig = YamlConfiguration.loadConfiguration(avatarsFile);
    }

    public FileConfiguration getAvatarsConfig() {
        if (avatarsConfig == null) {
            loadAvatarsConfig();
        }
        return avatarsConfig;
    }

    public void saveAvatarsConfig() {
        if (avatarsConfig == null || avatarsFile == null) {
            return;
        }
        try {
            getAvatarsConfig().save(avatarsFile);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not save config to " + avatarsFile, e);
        }
    }
}
