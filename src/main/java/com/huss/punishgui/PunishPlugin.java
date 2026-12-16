package com.huss.punishgui;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class PunishPlugin extends JavaPlugin implements Listener {

    private static final String MAIN_GUI_PREFIX = ChatColor.DARK_RED + "Punish: ";
    private static final String MUTE_GUI_PREFIX = ChatColor.GOLD + "Mute Menu: ";
    private static final String REASON_GUI_PREFIX = ChatColor.YELLOW + "Mute Reason: ";

    private static class PendingMute {
        final String targetName;
        final long durationMillis;
        final String durationText;
        final boolean fromWarn;

        PendingMute(String targetName, long durationMillis, String durationText, boolean fromWarn) {
            this.targetName = targetName;
            this.durationMillis = durationMillis;
            this.durationText = durationText;
            this.fromWarn = fromWarn;
        }
    }

    private static class MuteInfo {
        final long untilMillis;
        final String durationText;
        final String reason;

        MuteInfo(long untilMillis, String durationText, String reason) {
            this.untilMillis = untilMillis;
            this.durationText = durationText;
            this.reason = reason;
        }
    }

    private final Map<UUID, String> openTargets = new HashMap<>();
    private final Map<UUID, PendingMute> pendingMutes = new HashMap<>();
    private final Map<UUID, MuteInfo> mutedPlayers = new HashMap<>();
    private final Map<UUID, Integer> warnCounts = new HashMap<>();

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("punish")) {
            return false;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "This command can only be used in-game.");
            return true;
        }

        Player admin = (Player) sender;
        if (!admin.hasPermission("punishgui.use") && !admin.isOp()) {
            admin.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }

        if (args.length < 1) {
            admin.sendMessage(ChatColor.YELLOW + "Usage: /punish <player> [warn|ban|mute|kick] [duration/reason] [reason]");
            return true;
        }

        String targetName = args[0];
        openTargets.put(admin.getUniqueId(), targetName);

        if (args.length == 1) {
            admin.openInventory(createMainPunishGui(targetName));
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        Player onlineTarget = Bukkit.getPlayerExact(targetName);

        switch (action) {
            case "warn": {
                String reason = args.length >= 3 ? joinArgs(args, 2) : "مخالفة قوانين السيرفر";
                applyWarn(admin, targetName, onlineTarget, reason);
                return true;
            }
            case "kick": {
                String reason = args.length >= 3 ? joinArgs(args, 2) : "You have been kicked by an administrator.";
                if (onlineTarget != null) {
                    onlineTarget.kickPlayer(ChatColor.RED + "Kicked from server\n" + ChatColor.YELLOW + "Reason: " + ChatColor.WHITE + reason);
                    admin.sendMessage(ChatColor.GREEN + "Kicked " + targetName + " | Reason: " + reason);
                } else {
                    admin.sendMessage(ChatColor.RED + "Player " + targetName + " is not online.");
                }
                return true;
            }
            case "ban": {
                if (args.length < 3) {
                    admin.sendMessage(ChatColor.RED + "Usage: /punish <player> ban <duration|killaura|hitbox|fly> [reason]");
                    return true;
                }
                String first = args[2];
                String lower = first.toLowerCase(Locale.ROOT);
                long durationMillis;
                String durationText;
                String reason;

                if (lower.equals("killaura") || lower.equals("hitbox")) {
                    durationMillis = 4L * 24L * 60L * 60L * 1000L;
                    durationText = "4d";
                    reason = args.length >= 4 ? first + " - " + joinArgs(args, 3) : first;
                } else if (lower.equals("fly")) {
                    durationMillis = 24L * 60L * 60L * 1000L;
                    durationText = "1d";
                    reason = args.length >= 4 ? first + " - " + joinArgs(args, 3) : first;
                } else {
                    Long parsed = parseDurationMillis(first);
                    if
                        
