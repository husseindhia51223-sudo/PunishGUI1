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
            if (uuid ==

