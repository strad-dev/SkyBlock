package commands;

import help.HelpMenu;
import misc.Utils;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;

public class SkyblockHelp implements CommandExecutor {
	@Override
	public boolean onCommand(CommandSender sender, @NonNull Command command, @NonNull String label, String @NonNull [] args) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Utils.msg("<red>Only players can open the help menu."));
			return true;
		}
		HelpMenu.open(player);
		return true;
	}
}
