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

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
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

        PendingMute(String targetName, long durationMillis, String durationText) {
            this.targetName = targetName;
            this.durationMillis = durationMillis;
            this.durationText = durationText;
        }
    }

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
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.YELLOW + "Kick player from server")));

        gui.setItem(13, createItem(Material.RED_WOOL, ChatColor.RED + "Ban",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.RED + "Ban player from server")));

        gui.setItem(15, createItem(Material.YELLOW_WOOL, ChatColor.GREEN + "Mute",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GREEN + "Open mute durations menu")));

        return gui;
    }

    private Inventory createMuteDurationsGui(String targetName) {
        Inventory gui = Bukkit.createInventory(null, 27, MUTE_GUI_PREFIX + targetName);

        gui.setItem(10, createItem(Material.LIME_WOOL, ChatColor.GREEN + "5 Minutes",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GREEN + "Duration: 5m")));

        gui.setItem(11, createItem(Material.LIGHT_BLUE_WOOL, ChatColor.AQUA + "15 Minutes",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.AQUA + "Duration: 15m")));

        gui.setItem(12, createItem(Material.YELLOW_WOOL, ChatColor.YELLOW + "30 Minutes",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.YELLOW + "Duration: 30m")));

        gui.setItem(13, createItem(Material.ORANGE_WOOL, ChatColor.GOLD + "1 Hour",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GOLD + "Duration: 1h")));

        gui.setItem(14, createItem(Material.MAGENTA_WOOL, ChatColor.LIGHT_PURPLE + "6 Hours",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.LIGHT_PURPLE + "Duration: 6h")));

        gui.setItem(15, createItem(Material.RED_WOOL, ChatColor.RED + "24 Hours",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.RED + "Duration: 24h")));

        gui.setItem(22, createItem(Material.ARROW, ChatColor.WHITE + "Back",
                Arrays.asList(ChatColor.GRAY + "Return to Kick / Ban / Mute")));

        return gui;
    }

    private Inventory createReasonGui(String targetName, String durationText) {
        Inventory gui = Bukkit.createInventory(null, 27, REASON_GUI_PREFIX + targetName);

        gui.setItem(11, createItem(Material.PAPER, ChatColor.GREEN + "Spam",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GRAY + "Duration: " + ChatColor.WHITE + durationText,
                        ChatColor.GREEN + "Reason: Spam")));

        gui.setItem(13, createItem(Material.BOOK, ChatColor.YELLOW + "Bad Words",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GRAY + "Duration: " + ChatColor.WHITE + durationText,
                        ChatColor.YELLOW + "Reason: Bad Words")));

        gui.setItem(15, createItem(Material.NAME_TAG, ChatColor.AQUA + "Advertising",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.GRAY + "Duration: " + ChatColor.WHITE + durationText,
                        ChatColor.AQUA + "Reason: Advertising")));

        gui.setItem(22, createItem(Material.ARROW, ChatColor.WHITE + "Back to Durations",
                Arrays.asList(ChatColor.GRAY + "Choose another mute duration")));

        return gui;
    }

    private ItemStack createItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }

        Player admin = (Player) event.getWhoClicked();
        String title = event.getView().getTitle();
        boolean isMain = title.startsWith(MAIN_GUI_PREFIX);
        boolean isMuteMenu = title.startsWith(MUTE_GUI_PREFIX);
        boolean isReasonMenu = title.startsWith(REASON_GUI_PREFIX);

        if (!isMain && !isMuteMenu && !isReasonMenu) {
            return;
        }

        event.setCancelled(true);
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) {
            return;
        }

        String targetName = openTargets.get(admin.getUniqueId());
        if (targetName == null || targetName.trim().isEmpty()) {
            admin.closeInventory();
            return;
        }

        Player onlineTarget = Bukkit.getPlayerExact(targetName);
        int slot = event.getRawSlot();

        if (isMain) {
            if (slot == 11) {
                if (onlineTarget != null) {
                    onlineTarget.kickPlayer(ChatColor.RED + "You have been kicked by an administrator.");
                    admin.sendMessage(ChatColor.GREEN + "Kicked " + targetName + ".");
                } else {
                    admin.sendMessage(ChatColor.RED + "Player " + targetName + " is not online.");
                }
                admin.closeInventory();
            } else if (slot == 13) {
                Date until = new Date(System.currentTimeMillis() + (24L * 60L * 60L * 1000L));
                Bukkit.getBanList(BanList.Type.NAME).addBan(targetName, "Banned by administrator", until, admin.getName());
                if (onlineTarget != null) {
                    onlineTarget.kickPlayer(ChatColor.RED + "You have been banned from the server.");
                }
                admin.sendMessage(ChatColor.GREEN + "Banned " + targetName + ".");
                admin.closeInventory();
            } else if (slot == 15) {
                admin.openInventory(createMuteDurationsGui(targetName));
            }
            return;
        }

        if (isMuteMenu) {
            if (slot == 10) {
                selectDuration(admin, targetName, 5L * 60L * 1000L, "5m");
            } else if (slot == 11) {
                selectDuration(admin, targetName, 15L * 60L * 1000L, "15m");
            } else if (slot == 12) {
                selectDuration(admin, targetName, 30L * 60L * 1000L, "30m");
            } else if (slot == 13) {
                selectDuration(admin, targetName, 60L * 60L * 1000L, "1h");
            } else if (slot == 14) {
                selectDuration(admin, targetName, 6L * 60L * 60L * 1000L, "6h");
            } else if (slot == 15) {
                selectDuration(admin, targetName, 24L * 60L * 60L * 1000L, "24h");
            } else if (slot == 22) {
                admin.openInventory(createMainPunishGui(targetName));
            }
            return;
        }

        if (isReasonMenu) {
            if (slot == 11) {
                confirmMute(admin, onlineTarget, "Spam");
            } else if (slot == 13) {
                confirmMute(admin, onlineTarget, "Bad Words");
            } else if (slot == 15) {
                confirmMute(admin, onlineTarget, "Advertising");
            } else if (slot == 22) {
                admin.openInventory(createMuteDurationsGui(targetName));
            }
        }
    }

    private void selectDuration(Player admin, String targetName, long durationMillis, String durationText) {
        pendingMutes.put(admin.getUniqueId(), new PendingMute(targetName, durationMillis, durationText));
        admin.openInventory(createReasonGui(targetName, durationText));
    }

    private void confirmMute(Player admin, Player onlineTarget, String reason) {
        PendingMute pending = pendingMutes.remove(admin.getUniqueId());
        if (pending == null) {
            admin.closeInventory();
            return;
        }

        if (onlineTarget == null) {
            admin.sendMessage(ChatColor.RED + "Player " + pending.targetName + " must be online to apply mute.");
            admin.closeInventory();
            return;
        }

        mutedUntil.put(onlineTarget.getUniqueId(), System.currentTimeMillis() + pending.durationMillis);

        String broadcastMessage = ChatColor.GREEN + "لقد تم كتم اللاعب " + pending.targetName
                + " | المدة: " + pending.durationText
                + " | السبب: " + reason;
        Bukkit.broadcastMessage(broadcastMessage);

        admin.closeInventory();
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Long endTime = mutedUntil.get(uuid);
        if (endTime == null) {
            return;
        }

        long remainingMillis = endTime - System.currentTimeMillis();
        if (remainingMillis <= 0) {
            mutedUntil.remove(uuid);
            return;
        }

        event.setCancelled(true);
        long secondsLeft = Math.max(1L, (remainingMillis + 999L) / 1000L);
        event.getPlayer().sendMessage(ChatColor.RED + "You are muted. Time remaining: " + secondsLeft + "s.");
    }
}

