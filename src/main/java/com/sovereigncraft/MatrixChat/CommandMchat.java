package com.sovereigncraft.MatrixChat;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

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
            MatrixAdminClient adminClient = plugin.getMatrixAdminClient();
            if (adminClient == null) {
                player.sendMessage("The admin client is not configured. Please contact an administrator.");
                return true;
            }
            String username = player.getName();
            adminClient.registerUser(username, password);
            String homeserver = plugin.getConfig().getString("matrix.homeserver");
            String userId = "@" + username + ":" + homeserver.substring(homeserver.indexOf("://") + 3);
            String avatarUrl = "https://crafatar.com/avatars/" + player.getUniqueId().toString() + "?overlay";
            adminClient.setAvatarUrl(userId, avatarUrl);
            player.sendMessage("Your Matrix account has been registered and your avatar has been set!");
            return true;
        }

        if (args[0].equalsIgnoreCase("setavatar")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("This command can only be run by a player.");
                return true;
            }
            Player player = (Player) sender;
            MatrixAdminClient adminClient = plugin.getMatrixAdminClient();
            if (adminClient == null) {
                player.sendMessage("The admin client is not configured. Please contact an administrator.");
                return true;
            }
            String username = player.getName();
            String homeserver = plugin.getConfig().getString("matrix.homeserver");
            String userId = "@" + username + ":" + homeserver.substring(homeserver.indexOf("://") + 3);
            String avatarUrl = "https://crafatar.com/avatars/" + player.getUniqueId().toString() + "?overlay";
            adminClient.setAvatarUrl(userId, avatarUrl);
            player.sendMessage("Your Matrix avatar has been set to your Minecraft skin!");
            return true;
        }

        sender.sendMessage("Unknown subcommand. Use /mchat help for a list of commands.");
        return true;
    }
}
