package com.huss.sentinelwatch;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class SentinelWatchPlugin extends JavaPlugin implements Listener {

    private static final String MAIN_PREFIX = "§cPunish: ";
    private static final String MUTE_MENU_PREFIX = "§6Mute Menu: ";
    private static final String MUTE_REASON_PREFIX = "§eMute Reason: ";

    private final Map<UUID, Integer> warnings = new HashMap<>();
    private final Map<UUID, Long> mutedUntil = new HashMap<>();
    private final Map<UUID, String> muteReasons = new HashMap<>();
    private final Map<UUID, Long> pendingMuteDurationMs = new HashMap<>();

    // تخزين اللاعبين المجمّدين واسم الشخص اللي جمّدهم
    private final Map<UUID, String> frozenBy = new HashMap<>();
    private final Map<UUID, Location> frozenLocations = new HashMap<>();
    private Location freezeSetLocation;

    private final List<MuteDurationOption> durations = List.of(
            new MuteDurationOption("15 Minutes", "15m", 15 * 60 * 1000L, Material.LIME_CONCRETE),
            new MuteDurationOption("1 Hour", "1h", 60 * 60 * 1000L, Material.CYAN_CONCRETE),
            new MuteDurationOption("6 Hours", "6h", 6 * 60 * 1000L, Material.BLUE_CONCRETE),
            new MuteDurationOption("1 Day", "1d", 24 * 60 * 1000L, Material.RED_CONCRETE)
    );

    private final List<String> reasons = List.of("Spam", "Toxicity", "Advertising", "Rule Violation");

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);

        // إبقاء العنوان الأزرق ظاهر على الشاشة للاعبين المجمّدين
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Map.Entry<UUID, String> entry : frozenBy.entrySet()) {
                Player p = Bukkit.getPlayer(entry.getKey());
                if (p != null && p.isOnline()) {
                    sendFrozenTitle(p, entry.getValue());
                }
            }
        }, 40L, 40L);
    }

    private void sendFrozenTitle(Player target, String byName) {
        target.sendTitle(
                "§9§lYOU ARE FROZEN",
                "§bFrozen by §f" + byName,
                0,
                60,
                10
        );
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);

        if (name.equals("freeze")) {
            if (!sender.hasPermission("sentinelwatch.freeze")) {
                sender.sendMessage("§cليس لديك صلاحية لاستخدام هذا الأمر.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage("§eالاستخدام: /freeze <player|setloc>");
                return true;
            }
            if (args[0].equalsIgnoreCase("setloc")) {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("§cهذا الأمر للاعبين فقط.");
                    return true;
                }
                freezeSetLocation = p.getLocation().clone();
                p.sendMessage("§aتم تحديد موقع الفريز.");
                return true;
            }

            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cاللاعب غير متصل.");
                return true;
            }

            UUID uuid = target.getUniqueId();
            String staffName = sender.getName();

            if (frozenBy.containsKey(uuid)) {
                frozenBy.remove(uuid);
                frozenLocations.remove(uuid);
                target.resetTitle();
                target.sendMessage("§aتم فك الفريز عنك بواسطة §f" + staffName);
                sender.sendMessage("§aتم فك الفريز عن §f" + target.getName());
            } else {
                frozenBy.put(uuid, staffName);
                Location loc = (freezeSetLocation != null) ? freezeSetLocation.clone() : target.getLocation().clone();
                frozenLocations.put(uuid, loc);
                target.teleport(loc);
                sendFrozenTitle(target, staffName);
                target.sendMessage("§9تم تجميدك بواسطة §f" + staffName + "§9. لا يمكنك الحركة أو التكسير أو الكتابة.");
                sender.sendMessage("§aتم تجميد §f" + target.getName());
            }
            return true;
        }

        if (!name.equals("punish")) {
            return false;
        }
        if (!sender.hasPermission("sentinelwatch.use")) {
            sender.sendMessage("§cليس لديك صلاحية لاستخدام هذا الأمر.");
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage("§eالاستخدام: /punish <player> [warn|ban|mute|unmute|kick]");
            return true;
        }

        String targetName = args[0];
        Player target = Bukkit.getPlayerExact(targetName);

        if (args.length == 1) {
            if (!(sender instanceof Player staff)) {
                sender.sendMessage("§cفتح القائمة يتطلب أن تكون لاعباً داخل السيرفر.");
                return true;
            }
            openPunishMenu(staff, targetName);
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "warn" -> applyWarn(sender, target, targetName);
            case "kick" -> applyKick(sender, target, targetName);
            case "ban" -> applyBan(sender, target, targetName, "مخالفة قوانين السيرفر");
            case "mute" -> applyMute(sender, target, targetName, 15 * 60 * 1000L, "15m", "Spam");
            case "unmute" -> applyUnmute(sender, target, targetName);
            default -> sender.sendMessage("§eالاستخدام: /punish <player> [warn|ban|mute|unmute|kick]");
        }
        return true;
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (frozenBy.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            sendFrozenTitle(p, frozenBy.get(p.getUniqueId()));
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!frozenBy.containsKey(uuid)) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;

        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            Location locked = frozenLocations.getOrDefault(uuid, from).clone();
            locked.setYaw(to.getYaw());
            locked.setPitch(to.getPitch());
            event.setTo(locked);
        }
    }

    private void openPunishMenu(Player staff, String targetName) {
        Inventory inv = Bukkit.createInventory(null, 27, MAIN_PREFIX + targetName);

        inv.setItem(10, makeItem(Material.PAPER, "§eWarn",
                List.of("§7Target: §f" + targetName, "§7Warn Player (Max 2 warns)")));
        inv.setItem(11, makeItem(Material.BLAZE_POWDER, "§cBan",
                List.of("§7Target: §f" + targetName, "§7Ban Player")));
        inv.setItem(12, makeItem(Material.REDSTONE_BLOCK, "§6Mute",
                List.of("§7Target: §f" + targetName, "§7Open Mute Duration Menu")));
        inv.setItem(13, makeItem(Material.GOLD_BLOCK, "§aKick",
                List.of("§7Target: §f" + targetName, "§7Kick Player")));
        inv.setItem(15, makeItem(Material.EMERALD_BLOCK, "§bUnmute",
                List.of("§7Target: §f" + targetName, "§7Remove active mute")));

        staff.openInventory(inv);
    }

    private void openMuteDurationMenu(Player staff, String targetName) {
        Inventory inv = Bukkit.createInventory(null, 27, MUTE_MENU_PREFIX + targetName);
        int slot = 10;
        for (MuteDurationOption opt : durations) {
            inv.setItem(slot++, makeItem(opt.icon(), "§a" + opt.label(),
                    List.of("§7Target: §f" + targetName, "§7Duration: §f" + opt.shortLabel())));
        }
        staff.openInventory(inv);
    }

    private void openMuteReasonMenu(Player staff, String targetName, long durationMs) {
        Inventory inv = Bukkit.createInventory(null, 27, MUTE_REASON_PREFIX + targetName);
        int slot = 10;
        for (String reason : reasons) {
            inv.setItem(slot++, makeItem(Material.NAME_TAG, "§e" + reason,
                    List.of("§7Target: §f" + targetName, "§7Reason: §f" + reason)));
        }
        pendingMuteDurationMs.put(staff.getUniqueId(), durationMs);
        staff.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player staff)) return;
        String title = event.getView().getTitle();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;

        if (title.startsWith(MAIN_PREFIX)) {
            event.setCancelled(true);
            String targetName = title.substring(MAIN_PREFIX.length());
            Player target = Bukkit.getPlayerExact(targetName);

            switch (event.getRawSlot()) {
                case 10 -> {
                    staff.closeInventory();
                    applyWarn(staff, target, targetName);
                }
                case 11 -> {
                    staff.closeInventory();
                    applyBan(staff, target, targetName, "مخالفة قوانين السيرفر");
                }
                case 12 -> openMuteDurationMenu(staff, targetName);
                case 13 -> {
                    staff.closeInventory();
                    applyKick(staff, target, targetName);
                }
                case 15 -> {
                    staff.closeInventory();
                    applyUnmute(staff, target, targetName);
                }
                default -> { }
            }
        } else if (title.startsWith(MUTE_MENU_PREFIX)) {
            event.setCancelled(true);
            String targetName = title.substring(MUTE_MENU_PREFIX.length());
            int slot = event.getRawSlot() - 10;
            if (slot >= 0 && slot < durations.size()) {
                openMuteReasonMenu(staff, targetName, durations.get(slot).durationMs());
            }
        } else if (title.startsWith(MUTE_REASON_PREFIX)) {
            event.setCancelled(true);
            String targetName = title.substring(MUTE_REASON_PREFIX.length());
            int slot = event.getRawSlot() - 10;
            if (slot >= 0 && slot < reasons.size()) {
                String reason = reasons.get(slot);
                long durationMs = pendingMuteDurationMs.getOrDefault(staff.getUniqueId(), 15 * 60 * 1000L);
                Player target = Bukkit.getPlayerExact(targetName);
                staff.closeInventory();
                applyMute(staff, target, targetName, durationMs, formatShort(durationMs), reason);
            }
        }
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();

        // منع الكتابة بالشات أثناء الفريز
        if (frozenBy.containsKey(uuid)) {
            event.setCancelled(true);
            String byName = frozenBy.get(uuid);
            event.getPlayer().sendMessage("§9لا يمكنك الكتابة بالشات وأنت مجمّد بواسطة §f" + byName);
            return;
        }

        Long until = mutedUntil.get(uuid);
        if (until == null) return;

        if (System.currentTimeMillis() >= until) {
            mutedUntil.remove(uuid);
            muteReasons.remove(uuid);
            return;
        }
        event.setCancelled(true);
        String reason = muteReasons.getOrDefault(uuid, "Mute");
        long leftSec = Math.max(1L, (until - System.currentTimeMillis()) / 1000L);
        event.getPlayer().sendMessage("§cأنت مكتوم حالياً. السبب: §f" + reason + " §7(" + leftSec + "s)");
    }

    private void applyWarn(CommandSender staff, Player target, String targetName) {
        UUID uuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(targetName).getUniqueId();
        int count = warnings.getOrDefault(uuid, 0) + 1;
        warnings.put(uuid, count);

        if (target != null) {
            target.sendTitle("§cتحذير!", "§eالسبب: مخالفة قوانين السيرفر (" + count + "/2)", 10, 60, 10);
        }
        Bukkit.broadcastMessage("§c[تحذير] §fتم تحذير §e" + targetName + " §7(" + count + "/2)");
        if (count >= 2) {
            applyKick(staff, target, targetName);
            warnings.put(uuid, 0);
        }
    }

    private void applyKick(CommandSender staff, Player target, String targetName) {
        if (target != null) {
            target.kickPlayer("§cتم طردك من السيرفر بسبب مخالفة القوانين.");
        }
        staff.sendMessage("§aتم طرد §f" + targetName);
    }

    private void applyBan(CommandSender staff, Player target, String targetName, String reason) {
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ban " + targetName + " " + reason);
        if (target != null) {
            target.kickPlayer("§cتم حظرك: " + reason);
        }
        staff.sendMessage("§aتم حظر §f" + targetName);
    }

    private void applyMute(CommandSender staff, Player target, String targetName, long durationMs, String shortLabel, String reason) {
        UUID uuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(targetName).getUniqueId();
        mutedUntil.put(uuid, System.currentTimeMillis() + durationMs);
        muteReasons.put(uuid, reason);
        staff.sendMessage("§aتم كتم §f" + targetName + " §7(" + shortLabel + " - " + reason + ")");
        if (target != null) {
            target.sendMessage("§cتم كتمك لمدة §f" + shortLabel + " §cالسبب: §f" + reason);
        }
    }

    private void applyUnmute(CommandSender staff, Player target, String targetName) {
        UUID uuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(targetName).getUniqueId();
        mutedUntil.remove(uuid);
        muteReasons.remove(uuid);
        staff.sendMessage("§aتم فك الكتم عن §f" + targetName);
        if (target != null) {
            target.sendMessage("§aتم فك الكتم عنك.");
        }
    }

    private ItemStack makeItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String formatShort(long ms) {
        long mins = ms / 60000L;
        if (mins < 60) return mins + "m";
        long hours = mins / 60L;
        if (hours < 24) return hours + "h";
        return (hours / 24L) + "d";
    }

    private record MuteDurationOption(String label, String shortLabel, long durationMs, Material icon) { }
}
