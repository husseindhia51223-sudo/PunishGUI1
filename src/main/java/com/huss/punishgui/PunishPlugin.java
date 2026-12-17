package com.huss.punishgui;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class PunishPlugin extends JavaPlugin implements Listener {

    private static final String MAIN_GUI = ChatColor.DARK_RED + "Punish: ";
    private static final String MUTE_GUI = ChatColor.GOLD + "Mute Menu: ";
    private static final String REASON_GUI = ChatColor.YELLOW + "Mute Reason: ";

    private static class PendingMute {
        final String target;
        final long millis;
        final String duration;
        final boolean fromWarn;

        PendingMute(String target, long millis, String duration, boolean fromWarn) {
            this.target = target;
            this.millis = millis;
            this.duration = duration;
            this.fromWarn = fromWarn;
        }
    }

    private static class MuteData {
        final long until;
        final String duration;
        final String reason;

        MuteData(long until, String duration, String reason) {
            this.until = until;
            this.duration = duration;
            this.reason = reason;
        }
    }

    private final Map<UUID, String> openTargets = new HashMap<>();
    private final Map<UUID, PendingMute> pendingMutes = new HashMap<>();
    private final Map<UUID, MuteData> muted = new HashMap<>();
    private final Map<UUID, Integer> warns = new HashMap<>();
    private final Set<UUID> frozen = new HashSet<>();
    private Location jailLoc;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadJailLoc();
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void loadJailLoc() {
        if (!getConfig().contains("freeze-location.world")) return;
        String w = getConfig().getString("freeze-location.world");
        if (w == null || Bukkit.getWorld(w) == null) return;
        jailLoc = new Location(
                Bukkit.getWorld(w),
                getConfig().getDouble("freeze-location.x"),
                getConfig().getDouble("freeze-location.y"),
                getConfig().getDouble("freeze-location.z"),
                (float) getConfig().getDouble("freeze-location.yaw", 0.0),
                (float) getConfig().getDouble("freeze-location.pitch", 0.0)
        );
    }

    private void saveJailLoc(Location loc) {
        jailLoc = loc.clone();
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
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "In-game only.");
            return true;
        }
        Player admin = (Player) sender;
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("tp")) {
            if (!hasPerm(admin, "punishgui.tp")) return noPerm(admin);
            if (args.length < 1) return msg(admin, ChatColor.YELLOW + "Usage: /tp <player>");
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) return msg(admin, ChatColor.RED + "Player not online.");
            admin.teleport(t.getLocation());
            return msg(admin, ChatColor.GREEN + "تم نقلك إلى " + t.getName());
        }

        if (cmd.equals("tphere")) {
            if (!hasPerm(admin, "punishgui.tp")) return noPerm(admin);
            if (args.length < 1) return msg(admin, ChatColor.YELLOW + "Usage: /tphere <player>");
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) return msg(admin, ChatColor.RED + "Player not online.");
            t.teleport(admin.getLocation());
            t.sendMessage(ChatColor.YELLOW + "تم نقلك إلى الإداري " + admin.getName());
            return msg(admin, ChatColor.GREEN + "تم سحب " + t.getName());
        }

        if (cmd.equals("freeze")) {
            if (!hasPerm(admin, "punishgui.freeze")) return noPerm(admin);
            if (args.length < 1) return msg(admin, ChatColor.YELLOW + "Usage: /freeze <player|setloc>");
            if (args[0].equalsIgnoreCase("setloc")) {
                saveJailLoc(admin.getLocation());
                return msg(admin, ChatColor.GREEN + "تم حفظ مكان الحبس.");
            }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) return msg(admin, ChatColor.RED + "Player not online.");
            toggleFreeze(admin, t);
            return true;
        }

        if (!cmd.equals("punish")) return false;
        if (!hasPerm(admin, "punishgui.use")) return noPerm(admin);
        if (args.length < 1) return msg(admin, ChatColor.YELLOW + "Usage: /punish <player> [warn|ban|mute|unmute|kick]");

        String target = args[0];
        openTargets.put(admin.getUniqueId(), target);
        if (args.length == 1) {
            admin.openInventory(mainGui(target));
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        Player online = Bukkit.getPlayerExact(target);

        switch (action) {
            case "warn":
                doWarn(admin, target, online, args.length >= 3 ? join(args, 2) : "مخالفة قوانين السيرفر");
                return true;
            case "kick":
                if (online == null) return msg(admin, ChatColor.RED + "Player not online.");
                String kReason = args.length >= 3 ? join(args, 2) : "Kicked by admin";
                online.kickPlayer(ChatColor.RED + "Kicked\n" + ChatColor.YELLOW + kReason);
                return msg(admin, ChatColor.GREEN + "Kicked " + target);
            case "ban":
                if (args.length < 3) return msg(admin, ChatColor.RED + "Usage: /punish <player> ban <duration|killaura|hitbox|fly> [reason]");
                handleBan(admin, target, online, args);
                return true;
            case "mute":
                if (args.length < 3) {
                    admin.openInventory(durationsGui(target));
                    return true;
                }
                Long ms = parseDuration(args[2]);
                if (ms == null) return msg(admin, ChatColor.RED + "Invalid duration. Example: 5m, 1h, 1d");
                if (online == null) return msg(admin, ChatColor.RED + "Player must be online.");
                applyMute(admin, online, ms, args[2], args.length >= 4 ? join(args, 3) : "Muted", false);
                return true;
            case "unmute":
                if (muted.remove(uuidOf(target, online)) != null) {
                    if (online != null) online.sendMessage(ChatColor.GREEN + "تم فك الكتم عنك.");
                    return msg(admin, ChatColor.GREEN + "تم فك الكتم عن " + target);
                }
                return msg(admin, ChatColor.YELLOW + target + " غير مكتوم.");
            default:
                return msg(admin, ChatColor.RED + "Unknown action: " + action);
        }
    }

    private void handleBan(Player admin, String target, Player online, String[] args) {
        String first = args[2];
        String lower = first.toLowerCase(Locale.ROOT);
        long ms;
        String dur;
        String reason;

        if (lower.equals("killaura") || lower.equals("hitbox")) {
            ms = 4L * 86400000L;
            dur = "4d";
            reason = args.length >= 4 ? first + " - " + join(args, 3) : first;
        } else if (lower.equals("fly")) {
            ms = 86400000L;
            dur = "1d";
            reason = args.length >= 4 ? first + " - " + join(args, 3) : first;
        } else {
            Long parsed = parseDuration(first);
            if (parsed != null) {
                ms = parsed;
                dur = first;
                reason = args.length >= 4 ? join(args, 3) : "Banned by admin";
            } else {
                ms = 86400000L;
                dur = "1d";
                reason = join(args, 2);
            }
        }

        Bukkit.getBanList(BanList.Type.NAME).addBan(target, reason, new Date(System.currentTimeMillis() + ms), admin.getName());
        if (online != null) {
            online.kickPlayer(ChatColor.RED + "أنت محظور\n" + ChatColor.YELLOW + "المدة: " + dur + "\nالسبب: " + reason);
        }
        Bukkit.broadcastMessage(ChatColor.DARK_RED + "[حظر] " + ChatColor.RED + target + " | المدة: " + dur + " | السبب: " + reason);
    }

    private void toggleFreeze(Player admin, Player target) {
        UUID id = target.getUniqueId();
        if (frozen.remove(id)) {
            target.sendTitle(ChatColor.GREEN + "تم فك التجميد", ChatColor.YELLOW + "يمكنك التحرك", 10, 40, 10);
            target.sendMessage(ChatColor.GREEN + "تم فك التجميد عنك.");
            admin.sendMessage(ChatColor.GREEN + "تم فك التجميد عن " + target.getName());
            return;
        }
        frozen.add(id);
        target.teleport(jailLoc != null ? jailLoc : admin.getLocation());
        target.sendTitle(ChatColor.RED + "أنت مجمّد!", ChatColor.YELLOW + "الإدارة تتحقق منك؛ لا تخرج", 10, 70, 10);
        target.sendMessage(ChatColor.RED + "تم تجميدك ونقلك لمكان التحقيق.");
        playSoundSafe(target, Sound.BLOCK_ANVIL_LAND, 0.8f);
        admin.sendMessage(ChatColor.GREEN + "تم تجميد " + target.getName() + " ونقله لمكان الحبس.");
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId()) || e.getTo() == null) return;
        Location f = e.getFrom(), t = e.getTo();
        if (f.getX() != t.getX() || f.getY() != t.getY() || f.getZ() != t.getZ()) {
            Location lock = f.clone();
            lock.setYaw(t.getYaw());
            lock.setPitch(t.getPitch());
            e.setTo(lock);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player && frozen.contains(e.getDamager().getUniqueId())) e.setCancelled(true);
        if (e.getEntity() instanceof Player && frozen.contains(e.getEntity().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (frozen.remove(e.getPlayer().getUniqueId())) {
            String alert = ChatColor.DARK_RED + "[تنبيه] " + ChatColor.RED + e.getPlayer().getName() + " خرج وهو مجمّد!";
            for (Player p : Bukkit.getOnline
    private Inventory mainGui(String target) {
        Inventory inv = Bukkit.createInventory(null, 27, MAIN_GUI + target);
        inv.setItem(10, item(Material.PAPER, ChatColor.YELLOW + "Warn", Arrays.asList(ChatColor.GRAY + "Max 2 warns -> Mute")));
        inv.setItem(12, item(Material.BLAZE_POWDER, ChatColor.GOLD + "Kick", Arrays.asList(ChatColor.GRAY + "Kick player")));
        inv.setItem(14, item(Material.RED_WOOL, ChatColor.RED + "Ban (1d)", Arrays.asList(ChatColor.GRAY + "Ban 1 day")));
        inv.setItem(16, item(Material.YELLOW_WOOL, ChatColor.GREEN + "Mute", Arrays.asList(ChatColor.GRAY + "Select duration")));
        return inv;
    }

    private Inventory durationsGui(String target) {
        Inventory inv = Bukkit.createInventory(null, 27, MUTE_GUI + target);
        inv.setItem(10, item(Material.LIME_WOOL, ChatColor.GREEN + "5m", Arrays.asList(ChatColor.GRAY + target)));
        inv.setItem(11, item(Material.LIGHT_BLUE_WOOL, ChatColor.AQUA + "15m", Arrays.asList(ChatColor.GRAY + target)));
        inv.setItem(12, item(Material.YELLOW_WOOL, ChatColor.YELLOW + "30m", Arrays.asList(ChatColor.GRAY + target)));
        inv.setItem(13, item(Material.ORANGE
