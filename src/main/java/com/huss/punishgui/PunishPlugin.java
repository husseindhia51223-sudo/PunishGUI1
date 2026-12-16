package com.huss.punishgui;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PunishPlugin extends JavaPlugin implements Listener {

    private static final String MAIN_GUI_PREFIX = ChatColor.DARK_RED + "Punish: ";
    private static final String MUTE_GUI_PREFIX = ChatColor.GOLD + "Mute Menu: ";
    private static final String REASON_GUI_PREFIX = ChatColor.YELLOW + "Mute Reason: ";

    private record PendingMute(String targetName, long durationMillis, String durationText) {}

    private final Map<UUID, String> openTargets = new HashMap<>();
    private final Map<UUID, PendingMute> pendingMutes = new HashMap<>();
    private final Map<UUID, Long> mutedUntil = new HashMap<>();

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("punish")) {
            return false;
        }

        if (!(sender instanceof Player admin)) {
            sender.sendMessage(ChatColor.RED + "This command can only be used in-game.");
            return true;
        }

        if (!admin.hasPermission("punishgui.use") && !admin.isOp()) {
            admin.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }

        if (args.length < 1) {
            admin.sendMessage(ChatColor.YELLOW + "Usage: /punish <player>");
            return true;
        }

        String targetName = args[0];
        openTargets.put(admin.getUniqueId(), targetName);
        admin.openInventory(createMainPunishGui(targetName));
        return true;
    }

    private Inventory createMainPunishGui(String targetName) {
        Inventory gui = Bukkit.createInventory(null, 27, MAIN_GUI_PREFIX + targetName);

        gui.setItem(11, createItem(Material.BLAZE_POWDER, ChatColor.GOLD + "Kick",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.YELLOW + "Kick player from server")));

        gui.setItem(13, createItem(Material.RED_WOOL, ChatColor.RED + "Ban",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.RED + "Ban player from server")));

        gui.setItem(15, createItem(Material.YELLOW_WOOL, ChatColor.GREEN + "Mute",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GREEN + "Open mute durations menu")));

        return gui;
    }

    private Inventory createMuteDurationsGui(String targetName) {
        Inventory gui = Bukkit.createInventory(null, 27, MUTE_GUI_PREFIX + targetName);

        gui.setItem(10, createItem(Material.LIME_WOOL, ChatColor.GREEN + "5 Minutes",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GREEN + "Duration: 5m")));

        gui.setItem(11, createItem(Material.LIGHT_BLUE_WOOL, ChatColor.AQUA + "15 Minutes",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.AQUA + "Duration: 15m")));

        gui.setItem(12, createItem(Material.YELLOW_WOOL, ChatColor.YELLOW + "30 Minutes",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.YELLOW + "Duration: 30m")));

        gui.setItem(13, createItem(Material.ORANGE_WOOL, ChatColor.GOLD + "1 Hour",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GOLD + "Duration: 1h")));

        gui.setItem(14, createItem(Material.MAGENTA_WOOL, ChatColor.LIGHT_PURPLE + "6 Hours",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.LIGHT_PURPLE + "Duration: 6h")));

        gui.setItem(15, createItem(Material.RED_WOOL, ChatColor.RED + "24 Hours",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.RED + "Duration: 24h")));

        gui.setItem(22, createItem(Material.ARROW, ChatColor.WHITE + "Back",
                List.of(ChatColor.GRAY + "Return to Kick / Ban / Mute")));

        return gui;
    }

    private Inventory createReasonGui(String targetName, String durationText) {
        Inventory gui = Bukkit.createInventory(null, 27, REASON_GUI_PREFIX + targetName);

        gui.setItem(11, createItem(Material.PAPER, ChatColor.GREEN + "Spam",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GRAY + "Duration: " + ChatColor.WHITE + durationText,
                        ChatColor.GREEN + "Reason: Spam")));

        gui.setItem(13, createItem(Material.BOOK, ChatColor.YELLOW + "Bad Words",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GRAY + "Duration: " + ChatColor.WHITE + durationText,
                        ChatColor.YELLOW + "Reason: Bad Words")));

        gui.setItem(15, createItem(Material.NAME_TAG, ChatColor.AQUA + "Advertising",
                List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GRAY + "Duration: " + ChatColor.WHITE + durationText,
                        ChatColor.AQUA + "Reason: Advertising")));

        gui.setItem(22, createItem(Material.ARROW, ChatColor.WHITE + "Back to Durations",
                List.of(ChatColor.GRAY + "Choose another mute duration")));

        return gui;
    }

    private Item
    
