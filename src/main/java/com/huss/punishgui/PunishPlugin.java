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
            admin.sendMessage(ChatColor.YELLOW + "Usage: /punish <player> [warn|ban|mute|unmute|kick] [duration/reason] [reason]");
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
                    if (parsed != null) {
                        durationMillis = parsed;
                        durationText = first;
                        reason = args.length >= 4 ? joinArgs(args, 3) : "Banned by administrator";
                    } else {
                        durationMillis = 24L * 60L * 60L * 1000L;
                        durationText = "1d";
                        reason = joinArgs(args, 2);
                    }
                }

                applyBan(admin, targetName, onlineTarget, durationMillis, durationText, reason);
                return true;
            }
            case "mute": {
                if (args.length < 3) {
                    admin.openInventory(createMuteDurationsGui(targetName));
                    return true;
                }
                Long parsed = parseDurationMillis(args[2]);
                if (parsed == null) {
                    admin.sendMessage(ChatColor.RED + "Invalid duration. Example: 5m, 15m, 1h, 1d");
                    return true;
                }
                String reason = args.length >= 4 ? joinArgs(args, 3) : "Muted by administrator";
                if (onlineTarget == null) {
                    admin.sendMessage(ChatColor.RED + "Player " + targetName + " must be online to apply mute.");
                    return true;
                }
                applyMuteDirect(admin, onlineTarget, parsed, args[2], reason, false);
                return true;
            }
            case "unmute": {
                UUID targetUuid = getTargetUuid(targetName, onlineTarget);
                if (mutedPlayers.remove(targetUuid) != null) {
                    admin.sendMessage(ChatColor.GREEN + "تم فك الكتم عن اللاعب " + ChatColor.WHITE + targetName + ChatColor.GREEN + ".");
                    if (onlineTarget != null) {
                        onlineTarget.sendMessage(ChatColor.GREEN + "تم فك الكتم عنك من قبل الإدارة.");
                    }
                } else {
                    admin.sendMessage(ChatColor.YELLOW + "اللاعب " + targetName + " غير مكتوم حالياً.");
                }
                return true;
            }
            default:
                admin.sendMessage(ChatColor.RED + "Unknown action: " + action + " (use warn, mute, unmute, ban, kick)");
                return true;
        }
    }

    private void applyWarn(Player admin, String targetName, Player onlineTarget, String reason) {
        UUID uuid = getTargetUuid(targetName, onlineTarget);
        int current = warnCounts.getOrDefault(uuid, 0);

        if (current >= 2) {
            admin.sendMessage(ChatColor.GOLD + "اللاعب وصل الحد الأقصى (2 تحذيرات)؛ اختر مدة وسبب الكتم الآن.");
            PendingMute pending = new PendingMute(targetName, 10L * 60L * 1000L, "10m", true);
            pendingMutes.put(admin.getUniqueId(), pending);
            admin.openInventory(createMuteDurationsGui(targetName));
            return;
        }

        int nextCount = current + 1;
        warnCounts.put(uuid, nextCount);

        if (onlineTarget != null) {
            onlineTarget.sendMessage(ChatColor.YELLOW + "[تحذير] " + ChatColor.RED + "تم تحذيرك من قبل "
                    + ChatColor.WHITE + admin.getName() + ChatColor.RED + " | السبب: " + ChatColor.GRAY + reason
                    + ChatColor.YELLOW + " (تحذير " + nextCount + " من 2)");
            onlineTarget.sendTitle(ChatColor.RED + "" + ChatColor.BOLD + "تحذير!",
                    ChatColor.YELLOW + "السبب: " + reason + " (" + nextCount + "/2)", 10, 50, 10);
            try {
                onlineTarget.playSound(onlineTarget.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            } catch (IllegalArgumentException ignored) {
            }
        }

        admin.sendMessage(ChatColor.GREEN + "تم إعطاء التحذير رقم " + ChatColor.YELLOW + nextCount
                + ChatColor.GREEN + " (الحد الأقصى 2) للاعب " + ChatColor.WHITE + targetName + ChatColor.GREEN + ".");

        if (nextCount == 2) {
            admin.sendMessage(ChatColor.GOLD + "هذا التحذير الثاني؛ اختر مدة وسبب الكتم حتى يظهر للاعب على الشاشة.");
            PendingMute pending = new PendingMute(targetName, 10L * 60L * 1000L, "10m", true);
            pendingMutes.put(admin.getUniqueId(), pending);
            admin.openInventory(createMuteDurationsGui(targetName));
        }
    }

    private void applyBan(Player admin, String targetName, Player onlineTarget, long durationMillis, String durationText, String reason) {
        Date until = new Date(System.currentTimeMillis() + durationMillis);
        Bukkit.getBanList(BanList.Type.NAME).addBan(targetName, reason, until, admin.getName());

        String banScreen = ChatColor.RED + "" + ChatColor.BOLD + "أنت محظور من السيرفر\n"
                + ChatColor.YELLOW + "المدة: " + ChatColor.WHITE + durationText + "\n"
                + ChatColor.YELLOW + "السبب: " + ChatColor.WHITE + reason;

        if (onlineTarget != null) {
            onlineTarget.kickPlayer(banScreen);
        }

        Bukkit.broadcastMessage(ChatColor.DARK_RED + "[حظر] " + ChatColor.RED + "تم حظر "
                + ChatColor.WHITE + targetName + ChatColor.RED + " | المدة: " + ChatColor.YELLOW + durationText
                + ChatColor.RED + " | السبب: " + ChatColor.GRAY + reason);
    }

    private Inventory createMainPunishGui(String targetName) {
        Inventory gui = Bukkit.createInventory(null, 27, MAIN_GUI_PREFIX + targetName);

        gui.setItem(10, createItem(Material.PAPER, ChatColor.YELLOW + "Warn",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.YELLOW + "Warn player (Max 2 warns -> mute menu)")));

        gui.setItem(12, createItem(Material.BLAZE_POWDER, ChatColor.GOLD + "Kick",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.YELLOW + "Kick player from server")));

        gui.setItem(14, createItem(Material.RED_WOOL, ChatColor.RED + "Ban (1d)",
                Arrays.asList(ChatColor.GRAY + "Target: " + ChatColor.WHITE + targetName,
                        ChatColor.RED + "Ban player for 1 day")));

        gui.setItem(16, createItem(Material.YELLOW_WOOL, ChatColor.GREEN + "Mute",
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
                Arrays.asList(ChatColor.GRAY + "Return to Punish menu")));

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
            if (slot == 10) {
                admin.closeInventory();
                applyWarn(admin, targetName, onlineTarget, "مخالفة قوانين السيرفر");
            } else if (slot == 12) {
                if (onlineTarget != null) {
                    onlineTarget.kickPlayer(ChatColor.RED + "You have been kicked by an administrator.");
                    admin.sendMessage(ChatColor.GREEN + "Kicked " + targetName + ".");
                } else {
                    admin.sendMessage(ChatColor.RED + "Player " + targetName + " is not online.");
                }
                admin.closeInventory();
            } else if (slot == 14) {
                applyBan(admin, targetName, onlineTarget, 24L * 60L * 60L * 1000L, "1d", "Banned by administrator");
                admin.closeInventory();
            } else if (slot == 16) {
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
        PendingMute existing = pendingMutes.get(admin.getUniqueId());
        boolean fromWarn = existing != null && existing.fromWarn && existing.targetName.equalsIgnoreCase(targetName);
        pendingMutes.put(admin.getUniqueId(), new PendingMute(targetName, durationMillis, durationText, fromWarn));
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

        applyMuteDirect(admin, onlineTarget, pending.durationMillis, pending.durationText, reason, pending.fromWarn);
        admin.closeInventory();
    }

    private void applyMuteDirect(Player admin, Player onlineTarget, long durationMillis, String durationText, String reason, boolean fromWarn) {
        long until = System.currentTimeMillis() + durationMillis;
        UUID uuid = onlineTarget.getUniqueId();
        mutedPlayers.put(uuid, new MuteInfo(until, durationText, reason));

        if (fromWarn) {
            warnCounts.remove(uuid);
            onlineTarget.sendTitle(ChatColor.RED + "" + ChatColor.BOLD + "تم كتمك!",
                    ChatColor.YELLOW + "المدة: " + durationText + " | السبب: " + reason, 10, 60, 10);
            try {
                onlineTarget.playSound(onlineTarget.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 1.0f);
            } catch (IllegalArgumentException ignored) {
            }
            onlineTarget.sendMessage(ChatColor.RED + "تم كتمك بعد التحذير الثاني | المدة: "
                    + ChatColor.YELLOW + durationText + ChatColor.RED + " | السبب: " + ChatColor.WHITE + reason);
        }

        String broadcastMessage = ChatColor.GREEN + "لقد تم كتم اللاعب " + onlineTarget.getName()
                + " | المدة: " + durationText
                + " | السبب: " + reason;
        Bukkit.broadcastMessage(broadcastMessage);
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        MuteInfo info = mutedPlayers.get(uuid);
        if (info == null) {
            return;
        }

        long remainingMillis = info.untilMillis - System.currentTimeMillis();
        if (remainingMillis <= 0) {
            mutedPlayers.remove(uuid);
            return;
        }

        event.setCancelled(true);
        long secondsLeft = Math.max(1L, (remainingMillis + 999L) / 1000L);
        event.getPlayer().sendMessage(ChatColor.RED + "You are muted. Time remaining: " + secondsLeft + "s"
                + ChatColor.YELLOW + " | السبب: " + ChatColor.WHITE + info.reason);
    }

    @EventHandler
    public void onPlayerLogin(PlayerLoginEvent event) {
        String name = event.getPlayer().getName();
        if (Bukkit.getBanList(BanList.Type.NAME).isBanned(name)) {
            event.disallow(PlayerLoginEvent.Result.KICK_BANNED,
                    ChatColor.RED + "" + ChatColor.BOLD + "أنت محظور من السيرفر\n"
                            + ChatColor.YELLOW + "راجع الإدارة لمعرفة المدة والسبب");
        }
    }

    private UUID getTargetUuid(String targetName, Player onlineTarget) {
        if (onlineTarget != null) {
            return onlineTarget.getUniqueId();
        }
        return Bukkit.getOfflinePlayer(targetName).getUniqueId();
    }

    private String joinArgs(String[] args, int startIndex) {
        StringBuilder sb = new StringBuilder();
        for (int i = startIndex; i < args.length; i++) {
            if (i > startIndex) {
                sb.append(' ');
            }
            sb.append(args[i]);
        }
        return sb.toString();
    }

    private Long parseDurationMillis(String input) {
        if (input == null || input.length() < 2) {
            return null;
        }
        String lower = input.toLowerCase(Locale.ROOT);
        char unit = lower.charAt(lower.length() - 1);
        long value;
        try {
            value = Long.parseLong(lower.substring(0, lower.length() - 1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (value <= 0) {
            return null;
        }
        switch (unit) {
            case 's':
                return value * 1000L;
            case 'm':
                return value * 60L * 1000L;
            case 'h':
                return value * 60L * 60L * 1000L;
            case 'd':
                return value * 24L * 60L * 60L * 1000L;
            default:
                return null;
        }
    }
            }
                           
package com.huss.punishgui;

import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
    private final Set<UUID> frozenPlayers = new HashSet<>();
    private Location freezeJailLocation;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadFreezeLocation();
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void loadFreezeLocation() {
        if (!getConfig().contains("freeze-location.world")) {
            return;
        }
        String worldName = getConfig().getString("freeze-location.world");
        if (worldName == null || Bukkit.getWorld(worldName) == null) {
            return;
        }
        double x = getConfig().getDouble("freeze-location.x");
        double y = getConfig().getDouble("freeze-location.y");
        double z = getConfig().getDouble("freeze-location.z");
        float yaw = (float) getConfig().getDouble("freeze-location.yaw", 0.0);
        float pitch = (float) getConfig().getDouble("freeze-location.pitch", 0.0);
        freezeJailLocation = new Location(Bukkit.getWorld(worldName), x, y, z, yaw, pitch);
    }

    private void saveFreezeLocation(Location loc) {
        freezeJailLocation = loc.clone();
        getConfig().set("freeze-location.world", loc.getWorld().getName());
        getConfig().set("freeze-location.x", loc.getX());
        getConfig().set("freeze-location.y", loc.getY());
        getConfig().set("freeze-location.z", loc.getZ());
        getConfig().set("freeze-location.yaw", loc.getYaw());
        getConfig().set("freeze-location.pitch", loc.getPitch());
        saveConfig();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("tp")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used in-game.");
                return true;
            }
            Player admin = (Player) sender;
            if (!admin.hasPermission("punishgui.tp") && !admin.hasPermission("punishgui.use") && !admin.isOp()) {
                admin.sendMessage(ChatColor.RED + "You do not have permission to use /tp.");
                return true;
            }
            if (args.length < 1) {
                admin.sendMessage(ChatColor.YELLOW + "Usage: /tp <player>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                admin.sendMessage(ChatColor.RED + "Player " + args[0] + " is not online.");
                return true;
            }
            admin.teleport(target.getLocation());
            admin.sendMessage(ChatColor.GREEN + "تم نقلك إلى اللاعب " + ChatColor.WHITE + target.getName() + ChatColor.GREEN + ".");
            return true;
        }

        if (cmd.equals("tphere")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used in-game.");
                return true;
            }
            Player admin = (Player) sender;
            if (!admin.hasPermission("punishgui.tp") && !admin.hasPermission("punishgui.use") && !admin.isOp()) {
                admin.sendMessage(ChatColor.RED + "You do not have permission to use /tphere.");
                return true;
            }
            if (args.length < 1) {
                admin.sendMessage(ChatColor.YELLOW + "Usage: /tphere <player>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                admin.sendMessage(ChatColor.RED + "Player " + args[0] + " is not online.");
                return true;
            }
            target.teleport(admin.getLocation());
            admin.sendMessage(ChatColor.GREEN + "تم سحب اللاعب " + ChatColor.WHITE + target.getName() + ChatColor.GREEN + " إلى موقعك.");
            target.sendMessage(ChatColor.YELLOW + "تم نقلك إلى موقع الإداري " + ChatColor.WHITE + admin.getName() + ChatColor.YELLOW + ".");
            return true;
        }

        if (cmd.equals("freeze")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "This command can only be used in-game.");
                return true;
            }
            Player admin = (Player) sender;
            if (!admin.hasPermission("punishgui.freeze") && !admin.hasPermission("punishgui.use") && !admin.isOp()) {
                admin.sendMessage(ChatColor.RED + "You do not have permission to use /freeze.");
                return true;
            }
            if (args.length < 1) {
                admin.sendMessage(ChatColor.YELLOW + "Usage: /freeze <player|setloc>");
                return true;
            }
            if (args[0].equalsIgnoreCase("setloc")) {
                saveFreezeLocation(admin.getLocation());
                admin.sendMessage(ChatColor.GREEN + "تم حفظ مكان الحبس (Freeze) بموقعك الحالي.");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                admin.sendMessage(ChatColor.RED + "Player " + args[0] + " is not online.");
                return true;
            }
            toggleFreeze(admin, target);
            return true;
        }

        if (!cmd.equals("punish")) {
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
            admin.sendMessage(ChatColor.YELLOW + "Usage: /punish <player> [warn|ban|mute|unmute|kick] [duration/reason] [reason]");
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
                    if (parsed != null) {
                        durationMillis = parsed;
                        durationText = first;
                        reason = args.length >= 4 ? joinArgs(args, 3) : "Banned by administrator";
                    } else {
                        durationMillis = 24L * 60L * 60L * 1000L;
                        durationText = "1d";
                        reason = joinArgs(args, 2);
                    }
                }

                applyBan(admin, targetName, onlineTarget, durationMillis, durationText, reason);
                return true;
            }
            case "mute": {
                if (args.length < 3) {
                    admin.openInventory(createMuteDurationsGui(targetName));
                    return true;
                }
                Long parsed = parseDurationMillis(args[2]);
                if (parsed == null) {
                    admin.sendMessage(ChatColor.RED + "Invalid duration. Example: 5m, 15m, 1h, 1d");
                    return true;
                }
                String reason = args.length >= 4 ? joinArgs(args, 3) : "Muted by administrator";
                if (onlineTarget == null) {
                    admin.sendMessage(ChatColor.RED + "Player " + targetName + " must be online to apply mute.");
                    return true;
                }
                applyMuteDirect(admin, onlineTarget, parsed, args[2], reason, false);
                return true;
            }
            case "unmute": {
                UUID targetUuid = getTargetUuid(targetName, onlineTarget);
                if (mutedPlayers.remove(targetUuid) != null) {
                    admin.sendMessage(ChatColor.GREEN + "تم فك الكتم عن اللاعب " + ChatColor.WHITE + targetName + ChatColor.GREEN + ".");
                    if (onlineTarget != null) {
                        onlineTarget.sendMessage(ChatColor.GREEN + "تم فك الكتم عنك من قبل الإدارة.");
                    }
                } else {
                    admin.sendMessage(ChatColor.YELLOW + "اللاعب " + targetName + " غير مكتوم حالياً.");
                }
                return true;
            }
            default:
                admin.sendMessage(ChatColor.RED + "Unknown action: " + action + " (use warn, mute, unmute, ban, kick)");
                return true;
        }
    }

    private void toggleFreeze(Player admin, Player target) {
        UUID uuid = target.getUniqueId();
        if (frozenPlayers.contains(uuid)) {
            frozenPlayers.remove(uuid);
            target.sendTitle(ChatColor.GREEN + "" + ChatColor.BOLD + "تم فك التجميد",
                    ChatColor.YELLOW + "يمكنك التحرك الآن", 10, 40, 10);
            target.sendMessage(ChatColor.GREEN + "تم فك التجميد عنك من قبل الإداري " + ChatColor.WHITE + admin.getName() + ChatColor.GREEN + ".");
            admin.sendMessage(ChatColor.GREEN + "تم فك التجميد عن اللاعب " + ChatColor.WHITE + target.getName() + ChatColor.GREEN + ".");
            return;
        }

        frozenPlayers.add(uuid);
        Location jail = freezeJailLocation != null ? freezeJailLocation : admin.getLocation();
        target.teleport(jail);
        target.sendTitle(ChatColor.RED + "" + ChatColor.BOLD + "أنت مجمّد!",
                ChatColor.YELLOW + "الإدارة تتحقق منك؛ لا تخرج من السيرفر", 10, 70, 10);
        target.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "تم تجميدك ونقلك إلى مكان التحقيق!");
        target.sendMessage(ChatColor.YELLOW + "ال
