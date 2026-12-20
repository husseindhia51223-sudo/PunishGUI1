package com.huss.sentinelwatch;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class SentinelWatchPlugin extends JavaPlugin implements Listener {

    private static final String MAIN_PREFIX = "§8§lPunish §c▸ §f";
    private static final String MUTE_MENU_PREFIX = "§8§lMute §6▸ §f";
    private static final String MUTE_REASON_PREFIX = "§8§lReason §e▸ §f";

    private final Map<UUID, Integer> warnings = new HashMap<>();
    private final Map<UUID, Long> mutedUntil = new HashMap<>();
    private final Map<UUID, String> muteReasons = new HashMap<>();
    private final Map<UUID, Long> pendingMuteDurationMs = new HashMap<>();

    private final Map<UUID, String> frozenBy = new HashMap<>();
    private final Map<UUID, Location> frozenLocations = new HashMap<>();
    private Location freezeSetLocation;

    private File dataFile;
    private FileConfiguration dataConfig;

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
        setupStorage();
        loadStorage();
        Bukkit.getPluginManager().registerEvents(this, this);

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long now = System.currentTimeMillis();
            boolean expiredAny = mutedUntil.entrySet().removeIf(entry -> {
                boolean expired = now >= entry.getValue();
                if (expired) {
                    muteReasons.remove(entry.getKey());
                }
                return expired;
            });
            if (expiredAny) {
                saveStorage();
            }

            for (Map.Entry<UUID, String> entry : frozenBy.entrySet()) {
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null && player.isOnline()) {
                    sendFrozenTitle(player, entry.getValue());
                }
            }
        }, 40L, 40L);
    }

    @Override
    public void onDisable() {
        saveStorage();
    }

    private void setupStorage() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        dataFile = new File(getDataFolder(), "punishments.yml");
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);
    }

    private void loadStorage() {
        warnings.clear();
        mutedUntil.clear();
        muteReasons.clear();
        frozenBy.clear();
        frozenLocations.clear();

        long now = System.currentTimeMillis();
        loadWarnings(dataConfig.getConfigurationSection("warnings"));
        loadMutes(dataConfig.getConfigurationSection("mutes"), now);
        loadFrozen(dataConfig.getConfigurationSection("frozen"));
        freezeSetLocation = readLocation(dataConfig.getConfigurationSection("freeze-setloc"));
    }

    private void loadWarnings(ConfigurationSection section) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            UUID uuid = parseUuid(key);
            if (uuid != null) {
                warnings.put(uuid, section.getInt(key, 0));
            }
        }
    }

    private void loadMutes(ConfigurationSection section, long now) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            UUID uuid = parseUuid(key);
            if (uuid == null) {
                continue;
            }
            long until = section.getLong(key + ".until", 0L);
            if (until > now) {
                mutedUntil.put(uuid, until);
                muteReasons.put(uuid, section.getString(key + ".reason", "Rule Violation"));
            }
        }
    }

    private void loadFrozen(ConfigurationSection section) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            UUID uuid = parseUuid(key);
            if (uuid == null) {
                continue;
            }
            frozenBy.put(uuid, section.getString(key + ".by", "Staff"));
            Location loc = readLocation(section.getConfigurationSection(key + ".loc"));
            if (loc != null) {
                frozenLocations.put(uuid, loc);
            }
        }
    }

    private UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void saveStorage() {
        if (dataConfig == null || dataFile == null) {
            return;
        }

        dataConfig.set("warnings", null);
        for (Map.Entry<UUID, Integer> entry : warnings.entrySet()) {
            dataConfig.set("warnings." + entry.getKey(), entry.getValue());
        }

        dataConfig.set("mutes", null);
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : mutedUntil.entrySet()) {
            if (entry.getValue() > now) {
                String path = "mutes." + entry.getKey();
                dataConfig.set(path + ".until", entry.getValue());
                dataConfig.set(path + ".reason", muteReasons.getOrDefault(entry.getKey(), "Rule Violation"));
            }
        }

        dataConfig.set("frozen", null);
        for (Map.Entry<UUID, String> entry : frozenBy.entrySet()) {
            String path = "frozen." + entry.getKey();
            dataConfig.set(path + ".by", entry.getValue());
            Location loc = frozenLocations.get(entry.getKey());
            if (loc != null) {
                writeLocation(path + ".loc", loc);
            }
        }

        dataConfig.set("freeze-setloc", null);
        if (freezeSetLocation != null) {
            writeLocation("freeze-setloc", freezeSetLocation);
        }

        try {
            dataConfig.save(dataFile);
        } catch (IOException ex) {
            getLogger().warning("Failed to save punishments.yml: " + ex.getMessage());
        }
    }

    private void writeLocation(String path, Location loc) {
        if (loc.getWorld() == null) {
            return;
        }
        dataConfig.set(path + ".world", loc.getWorld().getName());
        dataConfig.set(path + ".x", loc.getX());
        dataConfig.set(path + ".y", loc.getY());
        dataConfig.set(path + ".z", loc.getZ());
        dataConfig.set(path + ".yaw", loc.getYaw());
        dataConfig.set(path + ".pitch", loc.getPitch());
    }

    private Location readLocation(ConfigurationSection sec) {
        if (sec == null) {
            return null;
        }
        String worldName = sec.getString("world");
        if (worldName == null) {
            return null;
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return null;
        }
        return new Location(
                world,
                sec.getDouble("x"),
                sec.getDouble("y"),
                sec.getDouble("z"),
                (float) sec.getDouble("yaw"),
                (float) sec.getDouble("pitch")
        );
    }

    private void sendFrozenTitle(Player target, String byName) {
        target.sendTitle("§9§lYOU ARE FROZEN", "§bFrozen by §f" + byName, 0, 60, 10);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (frozenBy.containsKey(uuid)) {
            Location loc = frozenLocations.get(uuid);
            if (loc != null) {
                player.teleport(loc);
            }
            sendFrozenTitle(player, frozenBy.get(uuid));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);

        if (name.equals("freeze")) {
            return handleFreezeCommand(sender, args);
        }
        if (!name.equals("punish")) {
            return false;
        }
        if (!sender.hasPermission("sentinelwatch.use")) {
            sender.sendMessage("§cليس لديك صلاحية.");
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
                sender.sendMessage("§cفتح القائمة يتطلب أن تكون لاعباً.");
                return true;
            }
            openPunishMenu(staff, targetName);
            return true;
        }

        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "warn" -> applyWarn(sender, target, targetName);
            case "kick" -> applyKick(sender, target, targetName);
            case "ban" -> applyBan(sender, target, targetName, "مخالفة قوانين السيرفر");
            case "mute" -> applyMute(sender, target, targetName, 15 * 60 * 1000L, "15m", "Spam");
            case "unmute" -> applyUnmute(sender, target, targetName);
            default -> sender.sendMessage("§eالاستخدام: /punish <player> [warn|ban|mute|unmute|kick]");
        }
        return true;
    }

    private boolean handleFreezeCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sentinelwatch.freeze")) {
            sender.sendMessage("§cليس لديك صلاحية.");
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage("§eالاستخدام: /freeze <player|setloc>");
            return true;
        }
        if (args[0].equalsIgnoreCase("setloc")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cهذا الأمر للاعبين فقط.");
                return true;
            }
            freezeSetLocation = player.getLocation().clone();
            saveStorage();
            player.sendMessage("§aتم حفظ موقع الفريز.");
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
            saveStorage();
            target.resetTitle();
            target.sendMessage("§aتم فك الفريز عنك بواسطة §f" + staffName);
            sender.sendMessage("§aتم فك الفريز عن §f" + target.getName());
        } else {
            frozenBy.put(uuid, staffName);
            Location loc = (freezeSetLocation != null) ? freezeSetLocation.clone() : target.getLocation().clone();
            frozenLocations.put(uuid, loc);
            saveStorage();
            target.teleport(loc);
            sendFrozenTitle(target, staffName);
            sender.sendMessage("§aتم تجميد §f" + target.getName() + " (محفوظ حتى بعد إعادة التشغيل).");
        }
        return true;
    }

    private void openPunishMenu(Player staff, String targetName) {
        Inventory inv = Bukkit.createInventory(null, 27, MAIN_PREFIX + targetName);
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(10, makeStyledItem(Material.WRITABLE_BOOK, "§e§lWARN", "punish-warn-cmd",
                List.of("§7Player: §f" + targetName, "§e2 Warns §7→ Opens Mute Duration Menu")));
        inv.setItem(11, makeStyledItem(Material.BARRIER, "§c§lBAN", "punish-ban-cmd",
                List.of("§7Player: §f" + targetName, "§cPermanent/Console Ban")));
        inv.setItem(12, makeStyledItem(Material.BELL, "§6§lMUTE", "punish-mute-cmd",
                List.of("§7Player: §f" + targetName, "§6Choose Duration + Unmute")));
        inv.setItem(13, makeStyledItem(Material.IRON_DOOR, "§a§lKICK", "punish-kick-cmd",
                List.of("§7Player: §f" + targetName, "§aKick from Server")));
        inv.setItem(14, makeStyledItem(Material.PACKED_ICE, "§b§lFREEZE", "punish-freeze-cmd",
                List.of("§7Player: §f" + targetName, "§bToggle Persistent Freeze")));
        inv.setItem(16, makeStyledItem(Material.LIME_DYE, "§2§lUNMUTE", "punish-unmute-cmd",
                List.of("§7Player: §f" + targetName, "§2Remove Mute Immediately")));

        staff.openInventory(inv);
    }

    private void openMuteDurationMenu(Player staff, String targetName) {
        Inventory inv = Bukkit.createInventory(null, 27, MUTE_MENU_PREFIX + targetName);
        fillBorder(inv, Material.BLACK_STAINED_GLASS_PANE);

        int slot = 10;
        for (MuteDurationOption opt : durations) {
            inv.setItem(slot++, makeStyledItem(opt.icon(), "§a§l" + opt.label(), "mute-dur-" + opt.shortLabel(),
                    List.of("§7Player: §f" + targetName, "§7Duration: §f" + opt.shortLabel())));
        }

        inv.setItem(16, makeStyledItem(Material.LIME_DYE, "§2§lUNMUTE", "mute-unmute",
                List.of("§7Player: §f" + targetName, "§2Remove active mute")));

        staff.openInventory(inv);
    }

    private void openMuteReasonMenu(Player staff, String targetName, long durationMs) {
        Inventory inv = Bukkit.createInventory(null, 27, MUTE_REASON_PREFIX + targetName);
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        int slot = 10;
        for (String reason : reasons) {
            inv.setItem(slot++, makeStyledItem(Material.NAME_TAG, "§e§l" + reason, "mute-reason",
                    List.of(
                            "§7Player: §f" + targetName,
                            "§7Duration: §f" + formatShort(durationMs),
                            "§7Reason: §f" + reason
                    )));
        }
        pendingMuteDurationMs.put(staff.getUniqueId(), durationMs);
        staff.openInventory(inv);
    }

    private void fillBorder(Inventory inv, Material pane) {
        ItemStack glass = makeStyledItem(pane, " ", null, List.of());
        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= 18 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, glass);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player staff)) {
            return;
        }
        String title = event.getView().getTitle();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) {
            return;
        }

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
                case 14 -> {
                    staff.closeInventory();
                    Bukkit.dispatchCommand(staff, "freeze " + targetName);
                }
                case 16 -> {
                    staff.closeInventory();
                    applyUnmute(staff, target, targetName);
                }
                default -> {
                }
            }
        } else if (title.startsWith(MUTE_MENU_PREFIX)) {
            event.setCancelled(true);
            String targetName = title.substring(MUTE_MENU_PREFIX.length());
            if (event.getRawSlot() == 16) {
                staff.closeInventory();
                applyUnmute(staff, Bukkit.getPlayerExact(targetName), targetName);
                return;
            }
            int idx = event.getRawSlot() - 10;
            if (idx >= 0 && idx < durations.size()) {
                openMuteReasonMenu(staff, targetName, durations.get(idx).durationMs());
            }
        } else if (title.startsWith(MUTE_REASON_PREFIX)) {
            event.setCancelled(true);
            String targetName = title.substring(MUTE_REASON_PREFIX.length());
            int idx = event.getRawSlot() - 10;
            if (idx >= 0 && idx < reasons.size()) {
                String reason = reasons.get(idx);
                long durationMs = pendingMuteDurationMs.getOrDefault(staff.getUniqueId(), 15 * 60 * 1000L);
                Player target = Bukkit.getPlayerExact(targetName);
                staff.closeInventory();
                applyMute(staff, target, targetName, durationMs, formatShort(durationMs), reason);
            }
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (frozenBy.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            sendFrozenTitle(player, frozenBy.get(player.getUniqueId()));
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!frozenBy.containsKey(uuid)) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            Location locked = frozenLocations.getOrDefault(uuid, from).clone();
            locked.setYaw(to.getYaw());
            locked.setPitch(to.getPitch());
            event.setTo(locked);
        }
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (frozenBy.containsKey(uuid)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§9لا يمكنك الكتابة بالشات وأنت مجمّد بواسطة §f" + frozenBy.get(uuid));
            return;
        }
        Long until = mutedUntil.get(uuid);
        if (until == null) {
            return;
        }
        if (System.currentTimeMillis() >= until) {
            mutedUntil.remove(uuid);
            muteReasons.remove(uuid);
            saveStorage();
   
