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
    private final Map<UUID, org.bukkit.boss.BossBar> angerBars = new HashMap<>();
    private final Map<UUID, Integer> angerLevels = new HashMap<>();
    private final Map<UUID, Long> throwCooldown = new HashMap<>();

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
                        player.spawnParticle(Particle.SPELL_WITCH, loc.clone().add(0.5, 0.5, 0.5), 1, 0.4, 0.4, 0.4, 0);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);

        for (Location loc : crystals) {
            if (myMined.contains(loc)) {
                plugin.getPacketManager().setBlockLocal(player, loc, Material.AIR);
                continue;
            }
            
            // Восстанавливаем реальный блок из мира (так как они уже расставлены по карте физически)
            plugin.getPacketManager().restoreBlock(player, loc);
            
            if (myDisplays.containsKey(loc)) continue;

            List<Entity> ents = new ArrayList<>();
            World w = loc.getWorld();

            ArmorStand text = (ArmorStand) w.spawnEntity(loc.clone().add(0.5, 1.4, 0.5), EntityType.ARMOR_STAND);
            text.setVisible(false);
            text.setGravity(false);
            text.setMarker(true);
            text.setCustomName(ChatColor.LIGHT_PURPLE + "Выкопай меня");
            text.setCustomNameVisible(true);
            text.setPersistent(false);
            ents.add(text);

            // Парящий предмет кирки
            Item pickaxeHolo = w.dropItem(loc.clone().add(0.5, 2.0, 0.5), new ItemStack(Material.IRON_PICKAXE));
            pickaxeHolo.setGravity(false);
            pickaxeHolo.setVelocity(new org.bukkit.util.Vector(0,0,0));
            pickaxeHolo.setPickupDelay(32767);
            pickaxeHolo.setPersistent(false);
            pickaxeHolo.setInvulnerable(true);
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
        
        Set<Location> myMined = minedCrystals.computeIfAbsent(uuid, k -> new HashSet<>());
        if (myMined.contains(target)) return true; 
        
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() != Material.IRON_PICKAXE) {
            player.sendMessage(ChatColor.RED + "Тебе нужна кирка, чтобы выкопать это!");
            return true;
        }
        
        // Добыли! (Один реальный слом блока = 1 руда)
        myMined.add(target);
        final Location fTarget = target;
        new BukkitRunnable() {
            @Override
            public void run() {
                plugin.getPacketManager().setBlockLocal(player, fTarget, Material.AIR);
            }
        }.runTaskLater(plugin, 1L);
        
        org.bukkit.inventory.meta.ItemMeta rawMeta = hand.getItemMeta();
        if (rawMeta instanceof org.bukkit.inventory.meta.Damageable) {
            org.bukkit.inventory.meta.Damageable meta = (org.bukkit.inventory.meta.Damageable) rawMeta;
            meta.setDamage(meta.getDamage() + 50);
            hand.setItemMeta((org.bukkit.inventory.meta.ItemMeta) meta);
        }
        
        player.playSound(target, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1.0f, 1.0f);
        player.spawnParticle(Particle.BLOCK_CRACK, target.clone().add(0.5, 0.5, 0.5), 40, 0.3, 0.3, 0.3, 0, Bukkit.createBlockData(Material.AMETHYST_CLUSTER));
        
        player.getInventory().addItem(getElectroOre(target));
        
        Map<Location, List<Entity>> myDisplays = activeDisplays.get(uuid);
        if (myDisplays != null && myDisplays.containsKey(target)) {
            for (Entity e : myDisplays.remove(target)) e.remove();
        }
        
        if (myMined.size() >= 5) {
            // Кирка полностью ломается
            player.getInventory().setItemInMainHand(null);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
            player.spawnParticle(Particle.ITEM_CRACK, player.getLocation().add(0, 1, 0), 20, 0.2, 0.2, 0.2, 0.05, new ItemStack(Material.IRON_PICKAXE));
            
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
            meta.setLore(lore);
            ore.setItemMeta(meta);
        }
        return ore;
    }

    public void throwCrystal(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - throwCooldown.getOrDefault(uuid, 0L) < 3000) {
            player.sendMessage(ChatColor.RED + "Подожди немного перед следующим броском!");
            return;
        }
        throwCooldown.put(uuid, now);

        Item thrown = player.getWorld().dropItem(player.getEyeLocation(), getElectroOre(null));
        thrown.setVelocity(player.getLocation().getDirection().multiply(0.8));
        thrown.setPickupDelay(32767);
        thrown.setPersistent(false);

        new BukkitRunnable() {
            int ticks = 20;
            ArmorStand timerHolo = null;

            @Override
            public void run() {
                if (!thrown.isValid()) {
                    if (timerHolo != null) timerHolo.remove();
                    cancel();
                    return;
                }

                if (ticks == 20) {
                    timerHolo = (ArmorStand) thrown.getWorld().spawnEntity(thrown.getLocation().add(0, 0.5, 0), EntityType.ARMOR_STAND);
                    timerHolo.setVisible(false);
                    timerHolo.setGravity(false);
                    timerHolo.setMarker(true);
                    timerHolo.setCustomNameVisible(true);
                    timerHolo.setPersistent(false);
                    timerHolo.setCustomName(ChatColor.RED + "1.0s");
                }

                if (timerHolo != null) {
                    timerHolo.teleport(thrown.getLocation().add(0, 0.5, 0));
                    timerHolo.setCustomName(ChatColor.RED + String.format(java.util.Locale.US, "%.1fs", ticks / 20.0f));
                }

                if (ticks <= 0) {
                    if (timerHolo != null) timerHolo.remove();
                    Location loc = thrown.getLocation();
                    World w = loc.getWorld();
                    
                    w.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.2f);
                    w.spawnParticle(Particle.EXPLOSION_LARGE, loc, 2);
                    w.spawnParticle(Particle.ELECTRIC_SPARK, loc, 50, 0.5, 0.5, 0.5, 0.2);

                    int otherPlayersHit = 0;

                    for (Entity e : w.getNearbyEntities(loc, 4, 4, 4)) {
                        if (e instanceof Player && !e.hasMetadata("NPC")) {
                            if (!e.equals(player)) otherPlayersHit++;
                            org.bukkit.util.Vector dir = e.getLocation().toVector().subtract(loc.toVector()).normalize();
                            dir.setY(0.6); 
                            e.setVelocity(dir.multiply(1.1));
                        }
                    }

                    thrown.remove();
                    
                    // Увеличиваем гнев Старейшины
                    addAnger(player, otherPlayersHit > 0 ? 5 : 3);
                    cancel();
                }
                ticks--;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private final String[] elderCurses = {
        "Ты что творишь, дурак?! Хватит бросать эти кристаллы!",
        "Ещё один взрыв, и ты отправишься в карцер!",
        "Ты хочешь нас всех здесь похоронить?!",
        "Прекрати немедленно! Это тебе не игрушки!",
        "Твои выходки сведут нас всех в могилу!",
        "Какого чёрта ты делаешь?! Не смей подрывать лагерь!"
    };

    private final String[] elderCurses = {
        "Ты что творишь, дурак?! Хватит бросать эти кристаллы!",
        "Ещё один взрыв, и ты отправишься в карцер!",
        "Ты хочешь нас всех здесь похоронить?!",
        "Прекрати немедленно! Это тебе не игрушки!",
        "Твои выходки сведут нас всех в могилу!",
        "Какого чёрта ты делаешь?! Не смей подрывать лагерь!"
    };

    private void addAnger(Player player, int amount) {
        UUID uuid = player.getUniqueId();
        int current = angerLevels.getOrDefault(uuid, 0) + amount;
        if (current > 15) current = 15;
        angerLevels.put(uuid, current);
        
        org.bukkit.boss.BossBar bar = angerBars.computeIfAbsent(uuid, k -> {
            org.bukkit.boss.BossBar b = Bukkit.createBossBar(ChatColor.DARK_RED.toString() + ChatColor.BOLD + "☠ ГНЕВ СТАРЕЙШИНЫ ☠", org.bukkit.boss.BarColor.WHITE, org.bukkit.boss.BarStyle.SOLID);
            b.addPlayer(player);
            return b;
        });
        bar.setProgress(current / 15.0);
        
        // Меняем цвет шкалы в зависимости от уровня гнева
        if (current < 5) bar.setColor(org.bukkit.boss.BarColor.YELLOW);
        else if (current < 10) bar.setColor(org.bukkit.boss.BarColor.ORANGE);
        else bar.setColor(org.bukkit.boss.BarColor.RED);
        
        if (current >= 15) {
            angerLevels.put(uuid, 0);
            bar.removePlayer(player);
            angerBars.remove(uuid);
            plugin.getProgressManager().jailPlayer(player);
        } else {
            // Пишем ругательство в чат и воспроизводим рык
            String curse = elderCurses[new java.util.Random().nextInt(elderCurses.length)];
            player.sendMessage(ChatColor.DARK_RED + "[Старейшина] " + ChatColor.RED + curse);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
        }
    }

    public void cleanupPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        minedCrystals.remove(uuid);
        miningProgress.remove(uuid);
        lastHit.remove(uuid);
        
        org.bukkit.boss.BossBar bar = angerBars.remove(uuid);
        if (bar != null) bar.removePlayer(player);
        
        Map<Location, List<Entity>> myDisplays = activeDisplays.remove(uuid);
        if (myDisplays != null) {
            for (List<Entity> list : myDisplays.values()) {
                for (Entity e : list) e.remove();
            }
        }
    }
}
