package com.sovereigncraft.MatrixChat;

import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.List;

public class JoinListener implements Listener {

    private final MatrixChat plugin;

    public JoinListener(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String matrixUsername = getMatrixUsername(player.getName());
        String botUsername = plugin.getConfig().getString("matrix.username");
        String serverDomain = botUsername.substring(botUsername.indexOf(":") + 1);
        String userId = "@" + matrixUsername + ":" + serverDomain;
        
        MatrixBot bot = plugin.getMatrixBot();
        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");

        // Announcements
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            if (!player.hasPlayedBefore() && plugin.getConfig().getBoolean("matrix.announcements.firstJoin", true)) {
                bot.sendMessage(bridgeRoom, "Welcome " + player.getName() + " to the server!");
            } else if (plugin.getConfig().getBoolean("matrix.announcements.join", true)) {
                String joinMsg = event.getJoinMessage();
                if (joinMsg == null) {
                    joinMsg = player.getName() + " joined the game";
                }
                bot.sendMessage(bridgeRoom, ChatColor.stripColor(joinMsg));
            }
        }
        
        // Check if user exists asynchronously
        bot.doesUserExist(userId).thenAccept(exists -> {
            if (exists) {
                // User exists, just sync avatar and rooms
                syncUser(player, userId, bot);
            } else {
                // User does not exist, create account first
                bot.createAccount(matrixUsername).thenAccept(created -> {
                    if (created) {
                        syncUser(player, userId, bot);
                    }
                });
            }
        });
    }

    private void syncUser(Player player, String userId, MatrixBot bot) {
        // Update Avatar (only if changed)
        String avatarUrl = "https://mc-heads.net/avatar/" + player.getUniqueId().toString();
        bot.setAvatarFromExternalUrl(userId, avatarUrl, true);
        
        // Sync Rooms
        syncRooms(player, userId, bot);
    }

    private String getMatrixUsername(String playerName) {
        String bedrockPrefix = plugin.getConfig().getString("matrix.bedrock.prefix", ".");
        String matrixSuffix = plugin.getConfig().getString("matrix.bedrock.matrixSuffix", ".b");
        
        if (playerName.startsWith(bedrockPrefix)) {
            return playerName.substring(bedrockPrefix.length()).toLowerCase() + matrixSuffix;
        }
        return playerName.toLowerCase();
    }

    private void syncRooms(Player player, String userId, MatrixBot bot) {
        // 1. Bridge Room
        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            bot.forceJoinUser(bridgeRoom, userId);
        }

        // 2. Default Rooms
        List<String> defaultRooms = plugin.getConfig().getStringList("matrix.rooms.default");
        for (String roomId : defaultRooms) {
            bot.forceJoinUser(roomId, userId);
        }

        // 3. Role-Based Rooms
        ConfigurationSection rolesSection = plugin.getConfig().getConfigurationSection("matrix.rooms.roles");
        if (rolesSection != null) {
            for (String permission : rolesSection.getKeys(false)) {
                if (player.hasPermission(permission)) {
                    List<String> roleRooms = rolesSection.getStringList(permission);
                    for (String roomId : roleRooms) {
                        bot.forceJoinUser(roomId, userId);
                    }
                }
            }
        }
    }
}
