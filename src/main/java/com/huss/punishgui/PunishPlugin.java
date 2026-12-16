package com.huss.punishgui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PunishPlugin extends JavaPlugin implements Listener {

    private static final String GUI_PREFIX = "Punish: ";

    private final Map<UUID, Long> mutedUntil = new HashMap<>();
    private final Map<UUID, String> selectedTarget = new HashMap<>();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("PunishGUI enabled successfully!");
    }

    @Override
    public void onDisable() {
        mutedUntil.clear();
        selectedTarget.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("punish")) {
            return false;
        }

        if (!(sender instanceof Player admin)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }

        if (!admin.isOp() && !admin.hasPermission("punishgui.use")) {
            admin.sendMessage(Component.text("ليس لديك صلاحية استخدام هذا الأمر.", NamedTextColor.RED));
            return true;
        }

        if (args.length < 1) {
            admin.sendMessage(Component.text("الاستخدام الصحيح: /punish <اسم_اللاعب>", NamedTextColor.YELLOW));
            return true;
        }

        String targetName = args[0];
        selectedTarget.put(admin.getUniqueId(), targetName);
        openPunishGui(admin, targetName);
        return true;
    }

    private void openPunishGui(Player admin, String targetName) {
        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_PREFIX + targetName, NamedTextColor.DARK_GRAY));

        inv.setItem(10, createButton(
                Material.YELLOW_WOOL,
                Component.text("ميوت 10 دقائق (10m)", NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, true),
                List.of(Component.text("اضغط لكتم " + targetName + " لمدة 10 دقائق", NamedTextColor.GRAY))
        ));

        inv.setItem(11, createButton(
                Material.ORANGE_WOOL,
                Component.text("ميوت 30 دقيقة (30m)", NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true),
                List.of(Component.text("اضغط لكتم " + targetName + " لمدة 30 دقيقة", NamedTextColor.GRAY))
        ));

        inv.setItem(12, createButton(
                Material.LIME_WOOL,
                Component.text("ميوت ساعة واحدة (1h)", NamedTextColor.GREEN).decoration(TextDecoration.BOLD, true),
                List.of(Component.text("اضغط لكتم " + targetName + " لمدة 1 ساعة", NamedTextColor.GRAY))
        ));

        inv.setItem(13, createButton(
                Material.LIGHT_BLUE_WOOL,
                Component.text("ميوت 6 ساعات (6h)", NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true),
                List.of(Component.text("اضغط لكتم " + targetName + " لمدة 6 ساعات", NamedTextColor.GRAY))
        ));

        inv.setItem(14, createButton(
                Material.RED_WOOL,
                Component.text("ميوت يوم كامل (1d)", NamedTextColor.RED).decoration(TextDecoration.BOLD, true),
                List.of(Component.text("اضغط لكتم " + targetName + " لمدة 24 ساعة", NamedTextColor.GRAY))
        ));

        inv.setItem(16, createButton(
                Material.WHITE_WOOL,
                Component.text("فك الميوت (Unmute)", NamedTextColor.WHITE).decoration(TextDecoration.BOLD, true),
                List.of(Component.text("اضغط لإزالة الكتم عن " + targetName, NamedTextColor.GRAY))
        ));

        admin.openInventory(inv);
    }

    private ItemStack createButton(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player admin)) {
            return;
        }

        String titlePlain = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!titlePlain.startsWith(GUI_PREFIX)) {
            return;
        }

        event.setCancelled(true);

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) {
            return;
        }

        String targetName = selectedTarget.get(admin.getUniqueId());
        if (targetName == null) {
            admin.closeInventory();
            return;
        }

        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            admin.sendMessage(Component.text("اللاعب غير متصل بالسيرفر حالياً: " + targetName, NamedTextColor.RED));
            admin.closeInventory();
            return;
        }

        int slot = event.getRawSlot();
        switch (slot) {
            case 10 -> applyMute(admin, target, 10, "10 دقائق", NamedTextColor.YELLOW);
            case 11 -> applyMute(admin, target, 30, "30 دقيقة", NamedTextColor.GOLD);
            case 12 -> applyMute(admin, target, 60, "ساعة واحدة (1h)", NamedTextColor.GREEN);
            case 13 -> applyMute(admin, target, 360, "6 ساعات (6h)", NamedTextColor.AQUA);
            case 14 -> applyMute(admin, target, 1440, "يوم كامل (1d)", NamedTextColor.RED);
            case 16 -> {
                mutedUntil.remove(target.getUniqueId());
                target.sendMessage(Component.text("تم فك الميوت عنك من قبل الإدارة.", NamedTextColor.GREEN));
                admin.sendMessage(Component.text("تم فك الميوت عن " + target.getName() + ".", NamedTextColor.GREEN));
            }
            default -> {
                return;
            }
        }

        admin.closeInventory();
    }

    private void applyMute(Player admin, Player target, int minutes, String label, NamedTextColor color) {
        long expireAt = System.currentTimeMillis() + (minutes * 60L * 1000L);
        mutedUntil.put(target.getUniqueId(), expireAt);

        target.sendMessage(Component.text("تم كتمك من الشات لمدة " + label + ".", color));
        admin.sendMessage(Component.text("تم كتم " + target.getName() + " لمدة " + label + ".", color));
    }

    @EventHandler
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        Long expireAt = mutedUntil.get(uuid);
        if (expireAt == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now >= expireAt) {
            mutedUntil.remove(uuid);
            return;
        }

        event.setCancelled(true);
        long totalSeconds = Math.max(1L, (expireAt - now) / 1000L);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        String timeFormatted;
        if (hours > 0) {
            timeFormatted = hours + " ساعة و " + minutes + " دقيقة و " + seconds + " ثانية";
        } else if (minutes > 0) {
            timeFormatted = minutes + " دقيقة و " + seconds + " ثانية";
        } else {
            timeFormatted = seconds + " ثانية";
        }

        player.sendMessage(Component.text("أنت مكتوم حالياً! الوقت المتبقي: " + timeFormatted, NamedTextColor.RED));
    }
          }
