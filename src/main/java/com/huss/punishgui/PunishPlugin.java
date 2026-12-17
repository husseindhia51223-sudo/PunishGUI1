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
        target.sendMessage(ChatColor.YELLOW + "السبب: فحص أو تحقيق إداري. الخروج أثناء التجميد يعرضك للعقوبة.");
        try {
            target.playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.8f);
        } catch (IllegalArgumentException ignored) {
        }
        admin.sendMessage(ChatColor.GREEN + "تم تجميد اللاعب " + ChatColor.WHITE + target.getName()
                + ChatColor.GREEN + " ونقله إلى مكان الحبس.");
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            Location lock = from.clone();
            lock.setYaw(to.getYaw());
            lock.setPitch(to.getPitch());
            event.setTo(lock);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "لا يمكنك كسر البلوكات وأنت مجمّد.");
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "لا يمكنك وضع البلوكات وأنت مجمّد.");
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player) {
            Player damager = (Player) event.getDamager();
            if (frozenPlayers.contains(damager.getUniqueId())) {
                event.setCancelled(true);
                damager.sendMessage(ChatColor.RED + "لا يمكنك الضرب وأنت مجمّد.");
                return;
            }
        }
        if (event.getEntity() instanceof Player) {
            Player victim = (Player) event.getEntity();
            if (frozenPlayers.contains(victim.getUniqueId())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (frozenPlayers.remove(player.getUniqueId())) {
            
