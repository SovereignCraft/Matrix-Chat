package com.sovereigncraft.MatrixChat;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.List;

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
            sender.sendMessage("/mchat register <password> - Registers a new Matrix account");
            sender.sendMessage("/mchat setavatar - Sets your Matrix avatar to your Minecraft skin");
            sender.sendMessage("/mchat sync - Syncs your room invites based on your permissions");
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
            
            String username = player.getName().toLowerCase();
            bot.registerUser(username, password);
            
            String homeserver = plugin.getConfig().getString("matrix.homeserver");
            String userId = "@" + username + ":" + homeserver.substring(homeserver.indexOf("://") + 3);
            String avatarUrl = "https://crafatar.com/avatars/" + player.getUniqueId().toString() + "?overlay";
            bot.setAvatarUrl(userId, avatarUrl);
            
            joinPlayerToRooms(player, userId);
            
            player.sendMessage("Your Matrix account has been registered, avatar set, and rooms synced!");
            return true;
        }

        if (args[0].equalsIgnoreCase("setavatar")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("This command can only be run by a player.");
                return true;
            }
            Player player = (Player) sender;
            MatrixBot bot = plugin.getMatrixBot();
            
            String username = player.getName().toLowerCase();
            String homeserver = plugin.getConfig().getString("matrix.homeserver");
            String userId = "@" + username + ":" + homeserver.substring(homeserver.indexOf("://") + 3);
            String avatarUrl = "https://crafatar.com/avatars/" + player.getUniqueId().toString() + "?overlay";
            bot.setAvatarUrl(userId, avatarUrl);
            player.sendMessage("Your Matrix avatar has been set to your Minecraft skin!");
            return true;
        }
        
        if (args[0].equalsIgnoreCase("sync")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("This command can only be run by a player.");
                return true;
            }
            Player player = (Player) sender;
            String username = player.getName().toLowerCase();
            String homeserver = plugin.getConfig().getString("matrix.homeserver");
            String userId = "@" + username + ":" + homeserver.substring(homeserver.indexOf("://") + 3);
            
            joinPlayerToRooms(player, userId);
            player.sendMessage("Room joins have been processed based on your permissions.");
            return true;
        }

        sender.sendMessage("Unknown subcommand. Use /mchat help for a list of commands.");
        return true;
    }

    private void joinPlayerToRooms(Player player, String userId) {
        MatrixBot bot = plugin.getMatrixBot();
        
        // Force join to default rooms
        List<String> defaultRooms = plugin.getConfig().getStringList("matrix.rooms.default");
        for (String roomId : defaultRooms) {
            bot.forceJoinUser(roomId, userId);
        }

        // Force join to role-based rooms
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
