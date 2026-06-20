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

        private final Map<UUID, Map<Location, Integer>> miningProgress = new HashMap<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();

    public boolean removeNearestCrystal(Location loc) {
        Location nearest = null;
        double minDist = 4.0;
        for (Location c : crystals) {
            if (c.getWorld().equals(loc.getWorld())) {
                double d = c.distance(loc);
                if (d < minDist) {
                    minDist = d;
                    nearest = c;
                }
            }
        }
        if (nearest != null) {
            return removeCrystal(nearest);
        }
        return false;
    }

    public void showDisplaysFor(Player player) {
        UUID uuid = player.getUniqueId();
        Map<Location, List<Entity>> myDisplays = activeDisplays.computeIfAbsent(uuid, k -> new HashMap<>());
        Set<Location> myMined = minedCrystals.computeIfAbsent(uuid, k -> new HashSet<>());

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || !plugin.getProgressManager().getPhase(player.getUniqueId()).equals("MINE_CRYSTALS")) {
                    cancel();
                    return;
                }
                int mined = minedCrystals.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>()).size();
                player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(org.bukkit.ChatColor.LIGHT_PURPLE + "Добудь " + mined + "/5 электро руд"));
                
                // Спавн частиц вокруг невыкопанных
                for (Location loc : crystals) {
                    if (!myMined.contains(loc)) {
                        player.spawnParticle(Particle.WITCH_MAGIC, loc.clone().add(0.5, 0.5, 0.5), 1, 0.4, 0.4, 0.4, 0);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);

        for (Location loc : crystals) {
            if (myMined.contains(loc)) {
                plugin.getPacketManager().setBlockLocal(player, loc, Material.STONE);
                continue;
            }
            if (myDisplays.containsKey(loc)) continue;
            
            plugin.getPacketManager().setBlockLocal(player, loc, Material.AMETHYST_CLUSTER);

            List<Entity> ents = new ArrayList<>();
            World w = loc.getWorld();

            ArmorStand text = (ArmorStand) w.spawnEntity(loc.clone().add(0.5, 1.3, 0.5), EntityType.ARMOR_STAND);
            text.setVisible(false);
            text.setGravity(false);
            text.setMarker(true);
            text.setCustomName(ChatColor.LIGHT_PURPLE + "Выкопай меня");
            text.setCustomNameVisible(true);
            text.setPersistent(false);
            ents.add(text);

            // Надежная кирка через ArmorStand на голове
            ArmorStand pickaxeHolo = (ArmorStand) w.spawnEntity(loc.clone().add(0.5, -0.4, 0.5), EntityType.ARMOR_STAND);
            pickaxeHolo.setVisible(false);
            pickaxeHolo.setGravity(false);
            pickaxeHolo.setMarker(true);
            pickaxeHolo.setPersistent(false);
            pickaxeHolo.getEquipment().setHelmet(new ItemStack(Material.IRON_PICKAXE));
            ents.add(pickaxeHolo);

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

    public boolean tryMineCrystal(Player player, Location clickedLoc) {
        if (!plugin.getProgressManager().getPhase(player.getUniqueId()).equals("MINE_CRYSTALS")) return false;
        
        Location target = null;
        for (Location c : crystals) {
            if (c.getWorld().equals(clickedLoc.getWorld()) && c.distance(clickedLoc) <= 1.5) {
                target = c;
                break;
            }
        }
        if (target == null) return false;
        
        UUID uuid = player.getUniqueId();
        
        // Кулдаун ударов
        long now = System.currentTimeMillis();
        if (now - lastHit.getOrDefault(uuid, 0L) < 300) return true;
        lastHit.put(uuid, now);

        Set<Location> myMined = minedCrystals.computeIfAbsent(uuid, k -> new HashSet<>());
        if (myMined.contains(target)) return true; 
        
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() != Material.IRON_PICKAXE) {
            player.sendMessage(ChatColor.RED + "Тебе нужна кирка, чтобы выкопать это!");
            return true;
        }
        
        Map<Location, Integer> prog = miningProgress.computeIfAbsent(uuid, k -> new HashMap<>());
        int hits = prog.getOrDefault(target, 0) + 1;
        
        if (hits < 4) {
            prog.put(target, hits);
            player.playSound(target, Sound.BLOCK_AMETHYST_CLUSTER_HIT, 1.0f, 1.0f + (hits * 0.1f));
            player.spawnParticle(Particle.BLOCK_CRACK, target.clone().add(0.5, 0.5, 0.5), 15, 0.3, 0.3, 0.3, 0, Bukkit.createBlockData(Material.AMETHYST_CLUSTER));
            return true;
        }
        
        // Добыли!
        prog.remove(target);
        myMined.add(target);
        plugin.getPacketManager().setBlockLocal(player, target, Material.STONE);
        
        player.playSound(target, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1.0f, 1.0f);
        player.spawnParticle(Particle.BLOCK_CRACK, target.clone().add(0.5, 0.5, 0.5), 40, 0.3, 0.3, 0.3, 0, Bukkit.createBlockData(Material.AMETHYST_CLUSTER));
        
        
        // Выдаем руду
        player.getInventory().addItem(getElectroOre(target));

        
        Map<Location, List<Entity>> myDisplays = activeDisplays.get(uuid);
        if (myDisplays != null && myDisplays.containsKey(target)) {
            for (Entity e : myDisplays.remove(target)) e.remove();
        }
        
        if (myMined.size() >= 5) {
            player.sendMessage(ChatColor.GREEN + "Отлично! Ты собрал 5 электро руд.");
            plugin.getProgressManager().setPhase(uuid, "CRYSTALS_COLLECTED");
            player.sendMessage(ChatColor.GOLD + "✦ Вернись к Старейшине.");
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
            
            if (myDisplays != null) {
                for (List<Entity> list : myDisplays.values()) {
                    for (Entity e : list) e.remove();
                }
                myDisplays.clear();
            }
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
