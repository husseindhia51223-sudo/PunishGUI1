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
        initDataFile();
        loadPersistentData();
        Bukkit.getPluginManager().registerEvents(this, this);

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long now = System.currentTimeMillis();
            boolean changed = mutedUntil.entrySet().removeIf(e -> {
                boolean expired = now >= e.getValue();
                if (expired) {
                    muteReasons.remove(e.getKey());
                }
                return expired;
            });
            if (changed) {
                savePersistentData();
            }

            for (Map.Entry<UUID, String> entry : frozenBy.entrySet()) {
                Player p = Bukkit.getPlayer(entry.getKey());
                if (p != null && p.isOnline()) {
                    sendFrozenTitle(p, entry.getValue());
                }
            }
        }, 40L, 40L);
    }

    @Override
    public void onDisable() {
        savePersistentData();
    }

    private void initDataFile() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        dataFile = new File(getDataFolder(), "punishments.yml");
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);
    }

    private void loadPersistentData() {
        warnings.clear();
        mutedUntil.clear();
        muteReasons.clear();
        frozenBy.clear();
        frozenLocations.clear();

        long now = System.currentTimeMillis();

        ConfigurationSection warnsSec = dataConfig.getConfigurationSection("warnings");
        if (warnsSec != null) {
            for (String key : warnsSec.getKeys(false)) {
                try {
                    warnings.put(UUID.fromString(key), warnsSec.getInt(key, 0));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        ConfigurationSection mutesSec = dataConfig.getConfigurationSection("mutes");
        if (mutesSec != null) {
            for (String key : mutesSec.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    long until = m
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
            savePersistentData();
            if (staff instanceof Player p) {
                p.sendMessage("§6وصل اللاعب إلى تحذيرين — اختر مدة الميوت.");
                openMuteDurationMenu(p, targetName);
            } else {
                applyMute(staff, target, targetName, 15 * 60 * 1000L, "15m", "2 Warnings");
            }
            return;
        }
        savePersistentData();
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
        savePersistentData();
        staff.sendMessage("§aتم كتم §f" + targetName + " §7(" + shortLabel + " - " + reason + ")");
        if (target != null) {
            target.sendMessage("§cتم كتمك لمدة §f" + shortLabel + " §cالسبب: §f" + reason);
        }
    }

    private void applyUnmute(CommandSender staff, Player target, String targetName) {
        UUID uuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(targetName).getUniqueId();
        mutedUntil.remove(uuid);
        muteReasons.remove(uuid);
        savePersistentData();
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
