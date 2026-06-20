package ru.valkris.prolog;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import org.bukkit.event.player.PlayerDropItemEvent;

public class CrystalManager {
    private final PrologPlugin plugin;
    private final List<Location> crystals = new ArrayList<>();
    
    // Player -> Crystal Loc -> List of Entities (ESP + Holo)
    private final Map<UUID, Map<Location, List<Entity>>> activeDisplays = new HashMap<>();
    
    // Mined crystals per player
    private final Map<UUID, Set<Location>> minedCrystals = new HashMap<>();

    public CrystalManager(PrologPlugin plugin) {
        this.plugin = plugin;
        loadCrystals();
    }

    public void loadCrystals() {
        crystals.clear();
        if (plugin.getConfig().contains("crystals")) {
            for (String key : plugin.getConfig().getConfigurationSection("crystals").getKeys(false)) {
                String worldName = plugin.getConfig().getString("crystals." + key + ".world", "world");
                World world = Bukkit.getWorld(worldName);
                if (world != null) {
                    double x = plugin.getConfig().getDouble("crystals." + key + ".x");
                    double y = plugin.getConfig().getDouble("crystals." + key + ".y");
                    double z = plugin.getConfig().getDouble("crystals." + key + ".z");
                    crystals.add(new Location(world, x, y, z));
                }
            }
        }
    }

    public void addCrystal(Location loc) {
        Location bLoc = new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        String key = bLoc.getWorld().getName() + "_" + bLoc.getBlockX() + "_" + bLoc.getBlockY() + "_" + bLoc.getBlockZ();
        plugin.getConfig().set("crystals." + key + ".world", bLoc.getWorld().getName());
        plugin.getConfig().set("crystals." + key + ".x", bLoc.getBlockX());
        plugin.getConfig().set("crystals." + key + ".y", bLoc.getBlockY());
        plugin.getConfig().set("crystals." + key + ".z", bLoc.getBlockZ());
        plugin.saveConfig();
        if (!crystals.contains(bLoc)) crystals.add(bLoc);
    }
    
    public boolean removeCrystal(Location loc) {
        Location bLoc = new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        String key = bLoc.getWorld().getName() + "_" + bLoc.getBlockX() + "_" + bLoc.getBlockY() + "_" + bLoc.getBlockZ();
        if (plugin.getConfig().contains("crystals." + key)) {
            plugin.getConfig().set("crystals." + key, null);
            plugin.saveConfig();
            crystals.remove(bLoc);
            // Hide for everyone if active
            for (Map<Location, List<Entity>> map : activeDisplays.values()) {
                if (map.containsKey(bLoc)) {
                    for (Entity e : map.get(bLoc)) e.remove();
                    map.remove(bLoc);
                }
            }
            return true;
        }
        return false;
    }

    public void startCrystalQuest(Player player) {
        player.setGameMode(org.bukkit.GameMode.SURVIVAL);
        plugin.getProgressManager().setPhase(player.getUniqueId(), "MINE_CRYSTALS");
        player.sendMessage("");
        player.sendMessage(ChatColor.GOLD + " ✦ " + ChatColor.WHITE + "Собери 5 электро кристаллов.");
        player.sendMessage(ChatColor.GRAY + "   Используй кирку, чтобы выкопать их.");
        player.sendMessage("");
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 0.8f);
        showDisplaysFor(player);
    }

    public void showDisplaysFor(Player player) {
        UUID uuid = player.getUniqueId();
        Map<Location, List<Entity>> myDisplays = activeDisplays.computeIfAbsent(uuid, k -> new HashMap<>());
        Set<Location> myMined = minedCrystals.computeIfAbsent(uuid, k -> new HashSet<>());

        // Action bar timer
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || !plugin.getProgressManager().getPhase(player.getUniqueId()).equals("MINE_CRYSTALS")) {
                    cancel();
                    return;
                }
                int mined = minedCrystals.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>()).size();
                player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(org.bukkit.ChatColor.LIGHT_PURPLE + "Добудь " + mined + "/5 электро руд"));
            }
        }.runTaskTimer(plugin, 0L, 20L);

        for (Location loc : crystals) {
            if (myMined.contains(loc)) {
                // Уже выкопан - ставим обычный камень
                plugin.getPacketManager().setBlockLocal(player, loc, Material.STONE);
                continue;
            }
            
            // Если уже есть дисплеи - пропускаем
            if (myDisplays.containsKey(loc)) continue;
            
            // Заставляем локально быть Аметистовой друзой (кластер)
            plugin.getPacketManager().setBlockLocal(player, loc, Material.AMETHYST_CLUSTER);

            List<Entity> ents = new ArrayList<>();
            World w = loc.getWorld();

            // Текст "выкопай меня"
            ArmorStand text = (ArmorStand) w.spawnEntity(loc.clone().add(0.5, 1.2, 0.5), EntityType.ARMOR_STAND);
            text.setVisible(false);
            text.setGravity(false);
            text.setMarker(true);
            text.setCustomName(ChatColor.LIGHT_PURPLE + "Выкопай меня");
            text.setCustomNameVisible(true);
            text.setPersistent(false);
            ents.add(text);

            // Кирка (Парящий предмет)
            Item pickaxe = w.dropItem(loc.clone().add(0.5, 0.8, 0.5), new ItemStack(Material.IRON_PICKAXE));
            pickaxe.setGravity(false);
            pickaxe.setVelocity(new org.bukkit.util.Vector(0,0,0));
            pickaxe.setPickupDelay(32767);
            pickaxe.setPersistent(false);
            pickaxe.setInvulnerable(true);
            ents.add(pickaxe);

            // Обводка блока
            BlockDisplay glow = (BlockDisplay) w.spawnEntity(loc.clone(), EntityType.BLOCK_DISPLAY);
            glow.setBlock(Bukkit.createBlockData(Material.AMETHYST_CLUSTER));
            glow.setGlowing(true);
            glow.setPersistent(false);
            glow.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
            try {
                glow.setTransformation(new Transformation(
                    new Vector3f(-0.01f, -0.01f, -0.01f),
                    new Quaternionf(),
                    new Vector3f(1.02f, 1.02f, 1.02f),
                    new Quaternionf()
                ));
            } catch (Throwable ignored) {} 
            ents.add(glow);

            // Прячем от всех кроме владельца
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.equals(player)) {
                    for (Entity e : ents) p.hideEntity(plugin, e);
                }
            }
            myDisplays.put(loc, ents);
        }
    }
            
            // Если уже есть дисплеи - пропускаем
            if (myDisplays.containsKey(loc)) continue;
            
            // Убеждаемся, что локально это аметист
            plugin.getPacketManager().setBlockLocal(player, loc, Material.AMETHYST_BLOCK);

            List<Entity> ents = new ArrayList<>();
            World w = loc.getWorld();

            // Текст "выкопай меня"
            ArmorStand text = (ArmorStand) w.spawnEntity(loc.clone().add(0.5, 1.5, 0.5), EntityType.ARMOR_STAND);
            text.setVisible(false);
            text.setGravity(false);
            text.setMarker(true);
            text.setCustomName(ChatColor.LIGHT_PURPLE + "Выкопай меня");
            text.setCustomNameVisible(true);
            text.setPersistent(false);
            ents.add(text);

            // Кирка (ItemDisplay)
            ItemDisplay pickaxe = (ItemDisplay) w.spawnEntity(loc.clone().add(0.5, 0.8, 0.5), EntityType.ITEM_DISPLAY);
            pickaxe.setItemStack(new ItemStack(Material.IRON_PICKAXE));
            pickaxe.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            pickaxe.setPersistent(false);
            try {
                pickaxe.setTransformation(new Transformation(
                        new Vector3f(), new Quaternionf(), new Vector3f(0.5f, 0.5f, 0.5f), new Quaternionf()
                ));
            } catch (Throwable ignored) {}
            ents.add(pickaxe);

            // Обводка блока
            BlockDisplay glow = (BlockDisplay) w.spawnEntity(loc.clone(), EntityType.BLOCK_DISPLAY);
            glow.setBlock(Bukkit.createBlockData(Material.AMETHYST_BLOCK));
            glow.setGlowing(true);
            glow.setPersistent(false);
            glow.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
            try {
                glow.setTransformation(new Transformation(
                    new Vector3f(-0.01f, -0.01f, -0.01f),
                    new Quaternionf(),
                    new Vector3f(1.02f, 1.02f, 1.02f),
                    new Quaternionf()
                ));
            } catch (Throwable ignored) {} 
            ents.add(glow);

            // Прячем от всех кроме владельца
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.equals(player)) {
                    for (Entity e : ents) p.hideEntity(plugin, e);
                }
            }
            myDisplays.put(loc, ents);
        }
    }

    public boolean isCrystal(Location loc) {
        return crystals.contains(loc);
    }

    public boolean tryMineCrystal(Player player, org.bukkit.block.Block block) {
        if (!plugin.getProgressManager().getPhase(player.getUniqueId()).equals("MINE_CRYSTALS")) return false;
        
        Location bLoc = block.getLocation();
        if (!crystals.contains(bLoc)) return false;
        
        UUID uuid = player.getUniqueId();
        Set<Location> myMined = minedCrystals.computeIfAbsent(uuid, k -> new HashSet<>());
        
        if (myMined.contains(bLoc)) return true; // Уже выкопал, эвент отменяем
        
        // Проверяем инструмент
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() != Material.IRON_PICKAXE) {
            player.sendMessage(ChatColor.RED + "Тебе нужна кирка, чтобы выкопать это!");
            return true; // Отменяем ломание рукой
        }
        
        // Добываем
        myMined.add(bLoc);
        plugin.getPacketManager().setBlockLocal(player, bLoc, Material.STONE);
        
        // Звуки и частицы
        player.playSound(bLoc, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1.0f, 1.0f);
        player.spawnParticle(Particle.BLOCK_CRACK, bLoc.clone().add(0.5, 0.5, 0.5), 30, 0.3, 0.3, 0.3, 0, Bukkit.createBlockData(Material.AMETHYST_CLUSTER));
        
        // Выдаем руду
        player.getInventory().addItem(getElectroOre(bLoc));
        
        // Убираем голограммы
        Map<Location, List<Entity>> myDisplays = activeDisplays.get(uuid);
        if (myDisplays != null && myDisplays.containsKey(bLoc)) {
            for (Entity e : myDisplays.remove(bLoc)) {
                e.remove();
            }
        }
        
        // Проверяем победу
        if (myMined.size() == 5) {
            player.sendMessage(ChatColor.GREEN + "Отлично! Ты собрал 5 кристаллов.");
            plugin.getProgressManager().setPhase(uuid, "EXPLORE"); // Или другая фаза
            player.sendMessage(ChatColor.GOLD + "✦ Вернись к Старейшине.");
        }
        
        return true;
    }

    private ItemStack getElectroOre(Location origin) {
        ItemStack ore = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = ore.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.LIGHT_PURPLE + "Электро руда");
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Заряженный кристалл.");
            lore.add(ChatColor.GRAY + "Взрывоопасен при падении!");
            if (origin != null) {
                lore.add(ChatColor.BLACK + "loc:" + origin.getBlockX() + "," + origin.getBlockY() + "," + origin.getBlockZ());
            }
            meta.setLore(lore);
            ore.setItemMeta(meta);
        }
        return ore;
    }

    public void handleDrop(PlayerDropItemEvent event) {
        org.bukkit.entity.Item itemDrop = event.getItemDrop();
        ItemStack item = itemDrop.getItemStack();
        Player player = event.getPlayer();
        
        if (item.getType() == Material.AMETHYST_SHARD && item.hasItemMeta() && item.getItemMeta().getDisplayName().contains("Электро руда")) {
            // Читаем локацию из лора
            Location origin = null;
            if (item.getItemMeta().getLore() != null) {
                for (String line : item.getItemMeta().getLore()) {
                    String plain = ChatColor.stripColor(line);
                    if (plain.startsWith("loc:")) {
                        String[] parts = plain.substring(4).split(",");
                        try {
                            origin = new Location(player.getWorld(), Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
                        } catch (Exception ignored) {}
                    }
                }
            }
            
            final Location fOrigin = origin;
            
            // Запускаем таймер взрыва
            new BukkitRunnable() {
                int ticks = 20;
                ArmorStand timerHolo = null;

                @Override
                public void run() {
                    if (!itemDrop.isValid()) {
                        if (timerHolo != null) timerHolo.remove();
                        cancel();
                        return;
                    }

                    if (ticks == 20) {
                        timerHolo = (ArmorStand) itemDrop.getWorld().spawnEntity(itemDrop.getLocation().add(0, 0.5, 0), EntityType.ARMOR_STAND);
                        timerHolo.setVisible(false);
                        timerHolo.setGravity(false);
                        timerHolo.setMarker(true);
                        timerHolo.setCustomNameVisible(true);
                        timerHolo.setPersistent(false);
                        timerHolo.setCustomName(ChatColor.RED + "1.0s");
                    }

                    if (timerHolo != null) {
                        timerHolo.teleport(itemDrop.getLocation().add(0, 0.5, 0));
                        timerHolo.setCustomName(ChatColor.RED + String.format(java.util.Locale.US, "%.1fs", ticks / 20.0f));
                    }

                    if (ticks <= 0) {
                        if (timerHolo != null) timerHolo.remove();
                        Location loc = itemDrop.getLocation();
                        World w = loc.getWorld();
                        
                        w.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.2f);
                        w.spawnParticle(Particle.EXPLOSION_LARGE, loc, 2);
                        w.spawnParticle(Particle.ELECTRIC_SPARK, loc, 50, 0.5, 0.5, 0.5, 0.2);

                        // Откидываем игроков глобально
                        for (Entity e : w.getNearbyEntities(loc, 4, 4, 4)) {
                            if (e instanceof Player) {
                                org.bukkit.util.Vector dir = e.getLocation().toVector().subtract(loc.toVector()).normalize();
                                dir.setY(0.6); // подкидываем вверх
                                e.setVelocity(dir.multiply(1.1));
                            }
                        }

                        // Восстанавливаем кристалл
                        if (fOrigin != null) {
                            UUID uuid = player.getUniqueId();
                            if (minedCrystals.containsKey(uuid)) {
                                minedCrystals.get(uuid).remove(fOrigin);
                            }
                            // Перерисовываем ESP
                            showDisplaysFor(player);
                            player.sendMessage(ChatColor.RED + "Кристалл взорвался! Тебе придется добыть его заново.");
                        }

                        itemDrop.remove();
                        cancel();
                    }
                    ticks--;
                }
            }.runTaskTimer(plugin, 0L, 1L);
        }
    }

    public void cleanupPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        minedCrystals.remove(uuid);
        Map<Location, List<Entity>> myDisplays = activeDisplays.remove(uuid);
        if (myDisplays != null) {
            for (List<Entity> list : myDisplays.values()) {
                for (Entity e : list) e.remove();
            }
        }
    }
}
