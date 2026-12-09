package com.gokturk.katla;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class GokturkKatlaPlugin extends JavaPlugin implements Listener {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final long KATLA_COOLDOWN_MS = 15L * 60L * 1000L;

    private static final String MENU_TITLE = "§8§l§m---§r §6§lESYA KATLA CARKI §8§l§m---";
    private static final int ITEM_SLOT = 10;
    private static final int SPIN_BUTTON_SLOT = 16;

    private final Map<UUID, Long> katlaCooldowns = new HashMap<>();
    private final Set<UUID> spinningPlayers = new HashSet<>();
    private final Map<UUID, Long> wobbleUntil = new HashMap<>();

    @Override
    public void onEnable() {
        setupDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        saveConfig();
    }

    private void setupDefaultConfig() {
        FileConfiguration cfg = getConfig();
        cfg.addDefault("ayarlar.katla-bekleme-saniye", 900);
        cfg.options().copyDefaults(true);
        saveConfig();
    }

    private void kaydetKatla(String oyuncu, String esyaAdi, int miktar, boolean kazandi) {
        FileConfiguration cfg = getConfig();
        String id = UUID.randomUUID().toString().substring(0, 8);
        String path = "katla-gecmisi." + id;
        cfg.set(path + ".tarih", LocalDateTime.now().format(DATE_FORMAT));
        cfg.set(path + ".oyuncu", oyuncu);
        cfg.set(path + ".esya", esyaAdi);
        cfg.set(path + ".miktar", miktar);
        cfg.set(path + ".sonuc", kazandi ? "KAZANDI_2X" : "KAYBETTI");
        saveConfig();
    }

    private ItemStack createPane(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private void openKatlaMenu(Player player) {
        Inventory inv = Bukkit.createInventory(player, 27, MENU_TITLE);

        ItemStack border = createPane(Material.BLACK_STAINED_GLASS_PANE, " ", null);
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, border);
        }

        inv.setItem(ITEM_SLOT, null);

        inv.setItem(4, createPane(Material.YELLOW_STAINED_GLASS_PANE, "§e§l▼ CARK GOSTERGESI ▼",
                Arrays.asList("§7Ortadaki bolme §aYESIL §7gelirse §a2x§7!", "§cKIRMIZI §7gelirse esyan gider (%50 / %50)")));
        inv.setItem(22, createPane(Material.YELLOW_STAINED_GLASS_PANE, "§e§l▲ CARK GOSTERGESI ▲", null));

        inv.setItem(12, createPane(Material.LIME_STAINED_GLASS_PANE, "§a§lYESIL (2X)", null));
        inv.setItem(13, createPane(Material.RED_STAINED_GLASS_PANE, "§c§lKIRMIZI (KAYIP)", null));
        inv.setItem(14, createPane(Material.LIME_STAINED_GLASS_PANE, "§a§lYESIL (2X)", null));

        inv.setItem(SPIN_BUTTON_SLOT, createPane(Material.EMERALD_BLOCK, "§a§lCARKI CEVIR",
                Arrays.asList(
                        "§7Sol taraftaki bos yuvaya esyani koy",
                        "§7ve buradan carki cevirmeye basla!",
                        "§8Sans: §a%50 Yesil §7/ §c%50 Kirmizi"
                )));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 1.0f, 1.1f);
    }

    private boolean isWheelSlot(int slot) {
        return slot == 12 || slot == 13 || slot == 14;
    }

    private void startWheelAnimation(Player player, Inventory inv, ItemStack wagerItem) {
        UUID uuid = player.getUniqueId();
        spinningPlayers.add(uuid);

        if (!player.isOp()) {
            katlaCooldowns.put(uuid, System.currentTimeMillis());
        }

        inv.setItem(SPIN_BUTTON_SLOT, createPane(Material.CLOCK, "§e§lCARK DONUYOR...",
                Arrays.asList("§7Sansini bekle!")));

        final ItemStack greenPane = createPane(Material.LIME_STAINED_GLASS_PANE, "§a§lYESIL §7- §a2X KAZANC", null);
        final ItemStack redPane = createPane(Material.RED_STAINED_GLASS_PANE, "§c§lKIRMIZI §7- §cESYA GIDER", null);

        final boolean won = Math.random() < 0.5;
        final int totalTicks = 24;

        new BukkitRunnable() {
            int tick = 0;
            boolean currentGreen = Math.random() < 0.5;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    spinningPlayers.remove(uuid);
                    cancel();
                    return;
                }

                tick++;
                if (tick < totalTicks) {
                    currentGreen = !currentGreen;
                } else {
                    currentGreen = won;
                }

                ItemStack centerItem = currentGreen ? greenPane : redPane;
                ItemStack sideItem = currentGreen ? redPane : greenPane;

                inv.setItem(13, centerItem);
                inv.setItem(12, sideItem);
                inv.setItem(14, sideItem);

                float pitch = 0.9f + (tick * 0.03f);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, Math.min(2.0f, pitch));

                if (tick >= totalTicks) {
                    cancel();
                    finishWheel(player, inv, wagerItem, won);
                }
            }
        }.runTaskTimer(this, 0L, 2L);
    }

    private void finishWheel(Player player, Inventory inv, ItemStack wagerItem, boolean won) {
        UUID uuid = player.getUniqueId();
        inv.setItem(ITEM_SLOT, null);

        String itemName = wagerItem.getType().name();
        int originalAmount = wagerItem.getAmount();

        if (won) {
            int rewardAmount = originalAmount * 2;
            ItemStack reward = wagerItem.clone();
            reward.setAmount(rewardAmount);

            HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(reward);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }

            kaydetKatla(player.getName(), itemName, originalAmount, true);
            spinningPlayers.remove(uuid);
            player.closeInventory();

            player.sendTitle(
                    "§a§lKazandın artık eşyan 2x oldu!",
                    "§9Göktürk sunar.",
                    10,
                    60,
                    15
            );
            player.sendMessage("§a§lTEBRIKLER! §e" + originalAmount + "x " + itemName + " §akoydun ve §6§l2x (" + rewardAmount + "x) §akazandin! §9Göktürk sunar.");
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.1f);
            spawnCelebrateFirework(player);
            triggerWobbleAnimation(player);
        } else {
            kaydetKatla(player.getName(), itemName, originalAmount, false);
            spinningPlayers.remove(uuid);
            player.closeInventory();

            player.sendTitle(
                    "§c§lKırmızı Geldi!",
                    "§9Göktürk sunar.",
                    10,
                    45,
                    10
            );
            player.sendMessage("§cCarkta §c§lKIRMIZI §cgeldi! Koydugun §e" + originalAmount + "x " + itemName + " §ckayboldu.");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.8f);
            triggerWobbleAnimation(player);
        }
    }

    private void spawnCelebrateFirework(Player player) {
        Location loc = player.getLocation().add(0, 1.0, 0);
        Firework fw = (Firework) player.getWorld().spawnEntity(loc, EntityType.FIREWORK_ROCKET);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.setPower(1);
        meta.addEffect(FireworkEffect.builder()
                .with(FireworkEffect.Type.BALL_LARGE)
                .withColor(Color.LIME, Color.AQUA, Color.BLUE)
                .withFade(Color.WHITE, Color.YELLOW)
                .flicker(true)
                .trail(true)
                .build());
        fw.setFireworkMeta(meta);
    }

    private void triggerWobbleAnimation(Player player) {
        UUID uuid = player.getUniqueId();
        wobbleUntil.put(uuid, System.currentTimeMillis() + 900L);

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (!player.isOnline() || step >= 6) {
                    wobbleUntil.remove(uuid);
                    cancel();
                    return;
                }

                Location loc = player.getLocation();
                float yawOffset = (step % 2 == 0) ? 14.0f : -14.0f;
                float pitchOffset = (step % 2 == 0) ? -4.0f : 4.0f;

                Location nextLoc = loc.clone();
                nextLoc.setYaw(loc.getYaw() + yawOffset);
                nextLoc.setPitch(Math.max(-90f, Math.min(90f, loc.getPitch() + pitchOffset)));
                player.teleport(nextLoc);

                Vector sway = loc.getDirection().multiply((step % 2 == 0) ? 0.08 : -0.08);
                sway.setY(0.04);
                player.setVelocity(sway);

                step++;
            }
        }.runTaskTimer(this, 0L, 2L);
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Long until = wobbleUntil.get(event.getPlayer().getUniqueId());
        if (until != null && System.currentTimeMillis() > until) {
            wobbleUntil.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        if (!MENU_TITLE.equals(event.getView().getTitle())) return;

        UUID uuid = player.getUniqueId();
        if (spinningPlayers.contains(uuid)) {
            event.setCancelled(true);
            return;
        }

        Inventory top = event.getView().getTopInventory();
        int rawSlot = event.getRawSlot();

        if (rawSlot < top.getSize()) {
            if (rawSlot == ITEM_SLOT) {
                return;
            }
            if (rawSlot == SPIN_BUTTON_SLOT) {
                event.setCancelled(true);
                ItemStack wager = top.getItem(ITEM_SLOT);
                if (wager == null || wager.getType() == Material.AIR || wager.getAmount() <= 0) {
                    player.sendMessage("§cOnce sol taraftaki yuvaya katlamak istedigin esyayi koymalisin!");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                    return;
                }
                startWheelAnimation(player, top, wager.clone());
                return;
            }
            if (isWheelSlot(rawSlot) || rawSlot != ITEM_SLOT) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();

        if (!MENU_TITLE.equals(event.getView().getTitle())) return;

        UUID uuid = player.getUniqueId();
        if (spinningPlayers.contains(uuid)) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        ItemStack wager = top.getItem(ITEM_SLOT);
        if (wager != null && wager.getType() != Material.AIR && wager.getAmount() > 0) {
            top.setItem(ITEM_SLOT, null);
            HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(wager);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
            player.sendMessage("§eKatlama menusunu kapattigin icin esyan sana iade edildi.");
            triggerWobbleAnimation(player);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("katla")) {
            return false;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage("Bu komut sadece oyuncular icindir.");
            return true;
        }

        Player player = (Player) sender;
        UUID uuid = player.getUniqueId();

        if (spinningPlayers.contains(uuid)) {
            player.sendMessage("§cZaten su an cark ceviriyorsun!");
            return true;
        }

        if (!player.isOp()) {
            Long lastUse = katlaCooldowns.get(uuid);
            if (lastUse != null) {
                long elapsed = System.currentTimeMillis() - lastUse;
                if (elapsed < KATLA_COOLDOWN_MS) {
                    long remainingSec = (KATLA_COOLDOWN_MS - elapsed) / 1000L;
                    long dakika = remainingSec / 60L;
                    long saniye = remainingSec % 60L;
                    player.sendMessage("§c/katla komutunu tekrar kullanmak icin §e" + dakika + " dk " + saniye + " sn §cbeklemelisin.");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                    return true;
                }
            }
        }

        openKatlaMenu(player);
        return true;
    }
          }
                                     
