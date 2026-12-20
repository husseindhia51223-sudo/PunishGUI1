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
        dataConfig.set(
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
            return;
        }
        event.setCancelled(true);
        long leftSec = Math.max(1L, (until - System.currentTimeMillis()) / 1000L);
        event.getPlayer().sendMessage(
                "§cأنت مكتوم. السبب: §f" + muteReasons.getOrDefault(uuid, "Mute") + " §7(" + leftSec + "s)"
        );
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
            warnings.put(uuid, 0);
            saveStorage();
            if (staff instanceof Player player) {
                player.sendMessage("§6وصل اللاعب إلى تحذيرين — اختر مدة الميوت.");
                openMuteDurationMenu(player, targetName);
            } else {
                applyMute(staff, target, targetName, 15 * 60 * 1000L, "15m", "2 Warnings");
            }
            return;
        }
        saveStorage();
    }

    private void applyKick(CommandSender staff, Player target, String targetName) {
        if (target != null) {
            target.kickPlayer("§cتم طردك من السيرفر.");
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

    private void applyMute(
            CommandSender staff,
            Player target,
            String targetName,
            long durationMs,
            String shortLabel,
            String reason
    ) {
        UUID uuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(targetName).getUniqueId();
        mutedUntil.put(uuid, System.currentTimeMillis() + durationMs);
        muteReasons.put(uuid, reason);
        saveStorage();
        staff.sendMessage("§aتم كتم §f" + targetName + " §7(" + shortLabel + " - " + reason + ")");
        if (target != null) {
            target.sendMessage("§cتم كتمك لمدة §f" + shortLabel + " §cالسبب: §f" + reason);
        }
    }

    private void applyUnmute(CommandSender staff, Player target, String targetName) {
        UUID uuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(targetName).getUniqueId();
        mutedUntil.remove(uuid);
        muteReasons.remove(uuid);
        saveStorage();
        staff.sendMessage("§aتم فك الكتم عن §f" + targetName);
        if (target != null) {
            target.sendMessage("§aتم فك الكتم عنك.");
        }
    }

    private ItemStack makeStyledItem(Material mat, String name, String configKey, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            if (configKey != null) {
                int cmd = getConfig().getInt("custom-model-data." + configKey, 0);
                if (cmd > 0) {
                    meta.setCustomModelData(cmd);
                }
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private String formatShort(long ms) {
        long mins = ms / 60000L;
        if (mins < 60) {
            return mins + "m";
        }
        long hours = mins / 60L;
        if (hours < 24) {
            return hours + "h";
        }
        return (hours / 24L) + "d";
    }

    private record MuteDurationOption(String label, String shortLabel, long durationMs, Material icon) {
    }
}
