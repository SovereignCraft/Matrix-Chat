package com.sovereigncraft.MatrixChat;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class CommandMchat implements CommandExecutor {

    private final MatrixChat plugin;

    public CommandMchat(MatrixChat plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Usage: /mchat <subcommand>");
            return true;
        }

        if (args[0].equalsIgnoreCase("help")) {
            sender.sendMessage("MatrixChat commands:");
            sender.sendMessage("/mchat help - Shows this help message");
            sender.sendMessage("/mchat register <password> - Sets the password for your Matrix account");
            return true;
        }

        if (args[0].equalsIgnoreCase("register")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("This command can only be run by a player.");
                return true;
            }
            if (args.length != 2) {
                sender.sendMessage("Usage: /mchat register <password>");
                return true;
            }
            Player player = (Player) sender;
            String password = args[1];
            MatrixBot bot = plugin.getMatrixBot();
            
            String matrixUsername = getMatrixUsername(player.getName());
            String botUsername = plugin.getConfig().getString("matrix.username");
            String serverDomain = botUsername.substring(botUsername.indexOf(":") + 1);
            String userId = "@" + matrixUsername + ":" + serverDomain;
            
            player.sendMessage("Attempting to set password for " + userId + "...");
            
            // Check if user exists. If not, create it first.
            bot.doesUserExist(userId).thenCompose(exists -> {
                if (!exists) {
                    player.sendMessage("Account not found, creating it first...");
                    return bot.createAccount(matrixUsername);
                } else {
                    return CompletableFuture.completedFuture(true); // User exists, proceed
                }
            }).thenCompose(createdOrExists -> {
                if (createdOrExists) {
                    return bot.updatePassword(userId, password);
                } else {
                    return CompletableFuture.completedFuture(false); // Creation failed
                }
            }).thenAccept(passwordSet -> {
                if (passwordSet) {
                    player.sendMessage("Password set successfully! You can now log in to Matrix clients.");
                    // Also ensure avatar and rooms are synced
                    String avatarUrl = "https://mc-heads.net/avatar/" + player.getUniqueId().toString();
                    bot.setAvatarFromExternalUrl(userId, avatarUrl, true);
                    joinPlayerToRooms(player, userId);
                } else {
                    player.sendMessage("Failed to set password. Account might not exist or bot lacks permissions.");
                }
            });
            return true;
        }

        sender.sendMessage("Unknown subcommand. Use /mchat help for a list of commands.");
        return true;
    }

    private String getMatrixUsername(String playerName) {
        String bedrockPrefix = plugin.getConfig().getString("matrix.bedrock.prefix", ".");
        String matrixSuffix = plugin.getConfig().getString("matrix.bedrock.matrixSuffix", ".b");
        
        if (playerName.startsWith(bedrockPrefix)) {
            return playerName.substring(bedrockPrefix.length()).toLowerCase() + matrixSuffix;
        }
        return playerName.toLowerCase();
    }

    private CompletableFuture<Boolean> joinPlayerToRooms(Player player, String userId) {
        MatrixBot bot = plugin.getMatrixBot();
        List<CompletableFuture<Boolean>> futures = new ArrayList<>();
        
        // 1. Force join to Bridge Room
        String bridgeRoom = plugin.getConfig().getString("matrix.bridgeRoom");
        if (bridgeRoom != null && !bridgeRoom.isEmpty()) {
            futures.add(bot.forceJoinUser(bridgeRoom, userId));
        }
        
        // 2. Force join to default rooms
        List<String> defaultRooms = plugin.getConfig().getStringList("matrix.rooms.default");
        for (String roomId : defaultRooms) {
            futures.add(bot.forceJoinUser(roomId, userId));
        }

        // 3. Force join to role-based rooms
        ConfigurationSection rolesSection = plugin.getConfig().getConfigurationSection("matrix.rooms.roles");
        if (rolesSection != null) {
            for (String permission : rolesSection.getKeys(false)) {
                if (player.hasPermission(permission)) {
                    List<String> roleRooms = rolesSection.getStringList(permission);
                    for (String roomId : roleRooms) {
                        futures.add(bot.forceJoinUser(roomId, userId));
                    }
                }
            }
        }
        
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).thenApply(v -> true);
    }
}
