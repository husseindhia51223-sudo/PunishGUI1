package com.huss.sentinelwatch;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class SentinelWatchPlugin extends JavaPlugin implements Listener {

    private final Set<UUID> mutedAlerts = new HashSet<>();
    private final Set<UUID> frozenPlayers = new HashSet<>();
    private final Map<UUID, Long> lastAlert = new HashMap<>();
    private final Map<UUID, Integer> violationLevel = new HashMap<>();
    private final Map<UUID, Integer> moveFlags = new HashMap<>();
    private final Map<UUID, Deque<Long>> hitTimes = new HashMap<>();
    private Location freezeLocation;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("SentinelWatch enabled.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        moveFlags.remove(uuid);
        hitTimes.remove(uuid);
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) {
            return;
        }
        if (attacker.getGameMode() == GameMode.CREATIVE || attacker.getGameMode() == GameMode.SPECTATOR) {
            return;
        }

        long now = System.currentTimeMillis();
        Deque<Long> hits = hitTimes.computeIfAbsent(attacker.getUniqueId(), k -> new ArrayDeque<>());
        hits.addLast(now);
        while (!hits.isEmpty() && (now - hits.peekFirst()) > 1000L) {
            hits.pollFirst();
        }

        int maxCps = getConfig().getInt("max-cps-alert", 18);
        if (hits.size() >= maxCps) {
            flag(attacker, "CPS مرتفع (" + hits.size() + "/s)", 2);
        }

        double maxReach = getConfig().getDouble("max-reach-alert", 4.6);
        if (event.getEntity() instanceof LivingEntity) {
            double dist = attacker.getLocation().distance(event.getEntity().getLocation());
            if (dist > maxReach) {
                flag(attacker, String.format(Locale.ROOT, "مدى ضرب بعيد (%.2f)", dist), 2);
            }
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (frozenPlayers.contains(player.getUniqueId())) {
            if (event.getTo() != null && !event.getFrom().toVector().equals(event.getTo().toVector())) {
                event.setTo(event.getFrom());
            }
            return;
        }
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (player.isGliding() || player.isFlying() || player.isInsideVehicle()) {
            return;
        }
        if (event.getTo() == null) {
            return;
        }

        double deltaY = event.getTo().getY() - event.getFrom().getY();
        if (deltaY > 1.35 && !player.isOnGround()) {
            int flags = moveFlags.merge(player.getUniqueId(), 1, Integer::sum);
            if (flags >= 6) {
                moveFlags.put(player.getUniqueId(), 0);
                flag(player, "حركة/ارتفاع غير طبيعي", 3);
            }
        }
    }

    private void flag(Player player, String reason, int points) {
        UUID uuid = player.getUniqueId();
        int vl = violationLevel.merge(uuid, points, Integer::sum);

        long cooldown = getConfig().getLong("alert-cooldown-ms", 4000L);
        long now = System.currentTimeMillis();
        Long prev = lastAlert.get(uuid);
        if (prev != null && (now - prev) < cooldown) {
            return;
        }
        lastAlert.put(uuid, now);

        boolean defaultEnabled = getConfig().getBoolean("alerts-enabled-default", true);
        String msg = "§6[SentinelWatch] §e" + player.getName()
                + " §7| §c" + reason
                + " §7| §fVL: §4" + vl;

        getLogger().warning(msg.replaceAll("§.", ""));
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (!staff.hasPermission("sentinelwatch.staff")) {
                continue;
            }
            boolean muted = mutedAlerts.contains(staff.getUniqueId());
            if ((defaultEnabled && !muted) || (!defaultEnabled && muted)) {
                staff.sendMessage(msg);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmdName = command.getName().toLowerCase(Locale.ROOT);

        if (cmdName.equals("swalerts")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("هذا الأمر للاعبين فقط.");
                return true;
            }
            UUID uuid = player.getUniqueId();
            if (mutedAlerts.contains(uuid)) {
                mutedAlerts.remove(uuid);
                player.sendMessage("§aتم تفعيل إشعارات SentinelWatch.");
            } else {
                mutedAlerts.add(uuid);
                player.sendMessage("§eتم كتم إشعارات SentinelWatch.");
            }
            return true;
        }

        if (cmdName.equals("swban")) {
            if (!sender.hasPermission("sentinelwatch.admin")) {
                sender.sendMessage("§cما عندك صلاحية.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage("الاستخدام: /swban <player> <reason>");
                return true;
            }

            String targetName = args[0];
            String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            Player target = Bukkit.getPlayerExact(targetName);
            String ip = (target != null && target.getAddress() != null)
                    ? target.getAddress().getAddress().getHostAddress()
                    : "";

            for (String rawCmd : getConfig().getStringList("console-ban-commands")) {
                if (rawCmd.contains("{ip}") && ip.isEmpty()) {
                    continue;
                }
                String cmd = rawCmd
                        .replace("{player}", targetName)
                        .replace("{ip}", ip)
                        .replace("{reason}", reason);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            }

            sender.sendMessage("§aتم تنفيذ أوامر الحظر من الكونسول لـ " + targetName + ".");
            return true;
        }

        if (cmdName.equals("freeze")) {
            if (!sender.hasPermission("sentinelwatch.freeze")) {
                sender.sendMessage("§cما عندك صلاحية.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage("الاستخدام: /freeze <player|setloc>");
                return true;
            }
            if (args[0].equalsIgnoreCase("setloc")) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("هذا الأمر للاعبين فقط.");
                    return true;
                }
                freezeLocation = player.getLocation();
                sender.sendMessage("§aتم تحديد موقع التجميد.");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cاللاعب غير متصل.");
                return true;
            }
            UUID uuid = target.getUniqueId();
            if (frozenPlayers.contains(uuid)) {
                frozenPlayers.remove(uuid);
                target.sendMessage("§aتم فك التجميد عنك.");
                sender.sendMessage("§aتم فك التجميد عن " + target.getName());
            } else {
                frozenPlayers.add(uuid);
                if (freezeLocation != null) {
                    target.teleport(freezeLocation);
                }
                target.sendMessage("§cتم تجميدك من قبل الإدارة.");
                sender.sendMessage("§eتم تجميد " + target.getName());
            }
            return true;
        }

        if (cmdName.equals("tp") || cmdName.equals("tphere")) {
            if (!sender.hasPermission("sentinelwatch.tp")) {
                sender.sendMessage("§cما عندك صلاحية.");
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage("هذا الأمر للاعبين فقط.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage("الاستخدام: /" + cmdName + " <player>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cاللاعب غير متصل.");
                return true;
            }
            if (cmdName.equals("tp")) {
                player.teleport(target.getLocation());
                player.sendMessage("§aتم نقلك إلى " + target.getName());
            } else {
                target.teleport(player.getLocation());
                player.sendMessage("§aتم سحب " + target.getName() + " إلى موقعك.");
            }
            return true;
        }

        if (cmdName.equals("punish")) {
            if (!sender.hasPermission("sentinelwatch.use")) {
                sender.sendMessage("§cما عندك صلاحية.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage("الاستخدام: /punish <player> [warn|ban|mute|unmute|kick]");
                return true;
            }
            String targetName = args[0];
            String action = args[1].toLowerCase(Locale.ROOT);
            switch (action) {
                case "warn" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:msg " + targetName + " تحذير إداري.");
                case "kick" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "kick " + targetName + " مخالفة قوانين السيرفر");
                case "ban" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ban " + targetName + " مخالفة قوانين السيرفر");
                case "mute" -> sender.sendMessage("§eتم تسجيل كتم لـ " + targetName + " (أضف بلجن كتم إذا تحتاج كتم شات فعلي).");
                case "unmute" -> sender.sendMessage("§aتم إزالة الكتم عن " + targetName + ".");
                default -> sender.sendMessage("الاستخدام: /punish <player> [warn|ban|mute|unmute|kick]");
            }
            return true;
        }

        return false;
    }
}
