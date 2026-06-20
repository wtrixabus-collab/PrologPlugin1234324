package ru.valkris.prolog;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class ExploreManager {

    private final PrologPlugin plugin;

    private final Map<UUID, Set<String>>  explored        = new HashMap<>();
    private final Set<UUID>               inExplore       = new HashSet<>();
    private final Set<UUID>               exploreComplete = new HashSet<>();
    private final Set<UUID>               thinkingLock    = new HashSet<>();
    private final Set<UUID>               inDigQuest      = new HashSet<>();
    private final Set<UUID>               digComplete     = new HashSet<>();
    private final Set<UUID>               hasPickaxe      = new HashSet<>();

    private final Map<String, ArmorStand> objectArrows       = new HashMap<>();
    // UUID → локация сундука, ждём открытия
    private final Map<UUID, Location>     pendingChestPlayers = new HashMap<>();

    // Восстановление дёрна
    private Material savedDirtType = Material.DIRT;
    private boolean  dirtRemoved   = false;

    private static final List<String> EXPLORE_OBJECTS = Arrays.asList("lantern", "skull");


    private ArmorStand spawnLocalArmorStand(Player owner, Location loc) {
        ArmorStand stand = (ArmorStand) loc.getWorld().spawnEntity(loc, EntityType.ARMOR_STAND);
        stand.setPersistent(false);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.equals(owner)) {
                p.hideEntity(plugin, stand);
            }
        }
        return stand;
    }

    public void hideAllLocalArmorStandsFrom(Player newPlayer) {
        for (Map.Entry<String, ArmorStand> entry : objectArrows.entrySet()) {
            if (!entry.getKey().startsWith(newPlayer.getUniqueId().toString())) {
                newPlayer.hideEntity(plugin, entry.getValue());
            }
        }
    }

    public ExploreManager(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    // ==============================
    //   ЗАПУСК ФАЗЫ ОСМОТРА
    // ==============================
    public void startExplore(Player player) {
        UUID uuid = player.getUniqueId();
        inExplore.add(uuid);
        plugin.getProgressManager().setPhase(uuid, "EXPLORE");
        explored.put(uuid, new HashSet<>());
        spawnObjectEffects(player);
        startProgressBar(player);
    }

    // ==============================
    //   ЭФФЕКТЫ НА ОБЪЕКТАХ
    // ==============================
    private void spawnObjectEffects(Player player) {
        for (String obj : EXPLORE_OBJECTS) spawnEffectForObject(player, obj);
    }

    private void spawnEffectForObject(Player player, String obj) {
        Location objLoc = getObjectLocation(obj);
        if (objLoc == null) return;

        UUID uuid = player.getUniqueId();
        String arrowKey = uuid + "_" + obj;
        String glowKey  = uuid + "_" + obj + "_glow";
        World world = objLoc.getWorld();
        double x = Math.floor(objLoc.getX());
        double y = Math.floor(objLoc.getY());
        double z = Math.floor(objLoc.getZ());

        // Glowing ArmorStand на блоке
        ArmorStand glowStand = spawnLocalArmorStand(player, new Location(world, x + 0.5, y - 0.3, z + 0.5));
        glowStand.setVisible(false);
        glowStand.setGravity(false);
        glowStand.setInvulnerable(true);
        glowStand.setMarker(true);
        glowStand.setSmall(true);
        glowStand.setCustomNameVisible(false);
        glowStand.setGlowing(true); // локально через PacketManager ниже

        // Стрелка ▼
        ArmorStand arrowStand = spawnLocalArmorStand(player, new Location(world, x + 0.5, y + 0.7, z + 0.5));
        arrowStand.setVisible(false);
        arrowStand.setGravity(false);
        arrowStand.setInvulnerable(true);
        arrowStand.setMarker(true);
        arrowStand.setSmall(true);
        arrowStand.setCustomName(ChatColor.YELLOW + "▼");
        arrowStand.setCustomNameVisible(true);

        objectArrows.put(arrowKey, arrowStand);
        objectArrows.put(glowKey, glowStand);

        Particle particleType = obj.equals("lantern") ? Particle.END_ROD : Particle.SOUL;

        new BukkitRunnable() {
            double angle = 0;
            int tick = 0;
            @Override public void run() {
                Set<String> done = explored.getOrDefault(uuid, new HashSet<>());
                if (!player.isOnline() || !inExplore.contains(uuid) || done.contains(obj)) {
                    arrowStand.remove(); glowStand.remove();
                    objectArrows.remove(arrowKey); objectArrows.remove(glowKey);
                    cancel(); return;
                }
                angle += 0.08;
                arrowStand.teleport(new Location(world, x + 0.5, y + 0.7 + Math.sin(angle) * 0.08, z + 0.5));
                if (tick % 3 == 0) {
                    double r = 0.6;
                    for (int i = 0; i < 6; i++) {
                        double a = angle * 2 + Math.PI * 2 / 6 * i;
                        player.spawnParticle(particleType, x + 0.5 + r * Math.cos(a), y + 0.3, z + 0.5 + r * Math.sin(a), 1, 0, 0, 0, 0);
                    }
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ==============================
    //   ПРОГРЕСС БАР
    // ==============================
    private void startProgressBar(Player player) {
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline() || !inExplore.contains(player.getUniqueId())) { cancel(); return; }
                if (!thinkingLock.contains(player.getUniqueId())) {
                    int done  = explored.getOrDefault(player.getUniqueId(), new HashSet<>()).size();
                    int total = EXPLORE_OBJECTS.size();
                    sendBar(player, ChatColor.GOLD + "Осмотрите лагерь "
                            + ChatColor.WHITE + done + ChatColor.GRAY + "/" + ChatColor.WHITE + total);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    // ==============================
    //   ВЗАИМОДЕЙСТВИЕ С ОБЪЕКТОМ
    // ==============================
    public boolean tryInteract(Player player, String obj) {
        UUID uuid = player.getUniqueId();
        if (!inExplore.contains(uuid)) return false;
        if (thinkingLock.contains(uuid)) return false;
        Set<String> done = explored.getOrDefault(uuid, new HashSet<>());
        if (done.contains(obj)) {
            player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC + "* Ты уже осмотрел это... *");
            return true;
        }
        thinkingLock.add(uuid);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 999999, 255, false, false));
        showThoughts(player, obj, () -> {
            done.add(obj);
            explored.put(uuid, done);
            thinkingLock.remove(uuid);
            player.removePotionEffect(PotionEffectType.SLOW);
            if (done.size() >= EXPLORE_OBJECTS.size()) onExploreComplete(player);
        });
        return true;
    }

    // ==============================
    //   МЫСЛИ ИГРОКА
    // ==============================
    private void showThoughts(Player player, String obj, Runnable onDone) {
        List<String> thoughts = obj.equals("lantern")
                ? Arrays.asList(
                    "Фонарь. Горит. На мусорке. Ладно.",
                    "Откуда здесь столько кристаллов?",
                    "Красиво... хотя кто вообще украшает помойку?",
                    "Надо спросить у Старейшины — он похоже всё знает."
                )
                : Arrays.asList(
                    "Это... останки. Кто-то умер здесь.",
                    "Wynas сказал что нас трое. Но эти кости говорят иначе.",
                    "Кто-то был до нас. И судя по всему — не пережил.",
                    "Любопытно и жутковато одновременно. Спрошу у Старейшины."
                );
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                if (step >= thoughts.size()) { onDone.run(); cancel(); return; }
                player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC + "* " + thoughts.get(step) + " *");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.3f, 1.2f);
                step++;
            }
        }.runTaskTimer(plugin, 10L, 55L);
    }

    // ==============================
    //   ОСМОТР ЗАВЕРШЁН
    // ==============================
    private void onExploreComplete(Player player) {
        UUID uuid = player.getUniqueId();
        inExplore.remove(uuid);
        exploreComplete.add(uuid);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        player.sendMessage(ChatColor.GREEN + "✦ " + ChatColor.WHITE + "Лагерь осмотрен. Поговори со Старейшиной.");

        int elderId = plugin.getConfig().getInt("npc.elder_id", 2);
        NPC elder   = CitizensAPI.getNPCRegistry().getById(elderId);
        if (elder == null || !elder.isSpawned()) return;

        // Glow только для этого игрока
        plugin.getPacketManager().setGlowingLocal(player, elder.getEntity(), true);
        Location elderLoc = elder.getEntity().getLocation();
        World world = elderLoc.getWorld();

        ArmorStand stand = spawnLocalArmorStand(player, elderLoc.clone().add(0, 2.5, 0));
        stand.setVisible(false); stand.setGravity(false); stand.setInvulnerable(true);
        stand.setMarker(true); stand.setSmall(true);
        stand.setCustomName(ChatColor.GOLD + "▼"); stand.setCustomNameVisible(true);

        new BukkitRunnable() {
            double angle = 0;
            @Override public void run() {
                if (!player.isOnline() || !exploreComplete.contains(uuid)) {
                    plugin.getPacketManager().setGlowingLocal(player, elder.getEntity(), false);
                    stand.remove(); cancel(); return;
                }
                angle += 0.08;
                stand.teleport(elder.getEntity().getLocation().add(0, 2.5 + Math.sin(angle) * 0.08, 0));
                sendBar(player, ChatColor.GOLD + "[ Подойди к Старейшине и нажми ПКМ ]");
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ==============================
    //   КВЕСТ РАСКОПКИ
    // ==============================
    public void startDigQuest(Player player) {
        UUID uuid = player.getUniqueId();
        if (inDigQuest.contains(uuid)) return; // Защита от двойного вызова (например через команду)
        
        inDigQuest.add(uuid);
        plugin.getProgressManager().setPhase(uuid, "DIG");
        player.setGameMode(GameMode.SURVIVAL); // Переводим в выживание, чтобы клиент мог ломать блок (эвенты ломания других блоков уже заблокированы в PrologListener)
        
        spawnDigEffects(player);
        sendBar(player, ChatColor.YELLOW + "[ Раскопай останки — ударь по дёрну рукой ]");
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline() || !inDigQuest.contains(uuid)) { cancel(); return; }
                sendBar(player, ChatColor.YELLOW + "[ Раскопай останки — ударь по дёрну рукой ]");
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void spawnDigEffects(Player player) {
        Location digLoc = getObjectLocation("dig");
        if (digLoc == null) return;
        UUID uuid = player.getUniqueId();
        World world = digLoc.getWorld();
        double x = Math.floor(digLoc.getX()) + 0.5;
        double y = Math.floor(digLoc.getY());
        double z = Math.floor(digLoc.getZ()) + 0.5;
        String key = uuid + "_dig_arrow";

        ArmorStand stand = spawnLocalArmorStand(player, new Location(world, x, y + 1.2, z));
        stand.setVisible(false); stand.setGravity(false); stand.setInvulnerable(true);
        stand.setMarker(true); stand.setSmall(true); stand.setGlowing(true);
        stand.setCustomName(ChatColor.YELLOW + "▼ " + ChatColor.GRAY + "Копай здесь");
        stand.setCustomNameVisible(true);
        objectArrows.put(key, stand);

        new BukkitRunnable() {
            double angle = 0;
            @Override public void run() {
                if (!player.isOnline() || !inDigQuest.contains(uuid)) {
                    stand.remove(); objectArrows.remove(key); cancel(); return;
                }
                angle += 0.08;
                stand.teleport(new Location(world, x, y + 1.2 + Math.sin(angle) * 0.08, z));
                player.spawnParticle(Particle.BLOCK_DUST, x, y + 0.5, z, 2, 0.3, 0.1, 0.3, 0,
                        Material.DIRT.createBlockData());
            }
        }.runTaskTimer(plugin, 0L, 3L);
    }

    // ==============================
    //   КОПАНИЕ ДЁРНА (вызов из Listener при BlockDamageEvent)
    // ==============================
    public boolean onDirtDamage(Player player, Block block) {
        UUID uuid = player.getUniqueId();
        if (!inDigQuest.contains(uuid) || digComplete.contains(uuid)) return false;

        Material type = block.getType();
        if (type != Material.DIRT && type != Material.GRASS_BLOCK
                && type != Material.COARSE_DIRT && type != Material.ROOTED_DIRT) return false;

        Location digLoc = getObjectLocation("dig");
        if (digLoc == null) return false;

        // Точное совпадение блока
        if (block.getX() != (int) Math.floor(digLoc.getX())
                || block.getY() != (int) Math.floor(digLoc.getY())
                || block.getZ() != (int) Math.floor(digLoc.getZ())) return false;

        // Сохраняем тип для восстановления
        savedDirtType = type;
        dirtRemoved   = true;

        // Убираем дёрн ЛОКАЛЬНО — реальный блок остаётся!
        // Делаем это через 1 тик, чтобы серверное обновление отмены BlockDamageEvent не перекрыло наш пакет
        new BukkitRunnable() {
            @Override public void run() {
                plugin.getPacketManager().setBlockLocal(player, block.getLocation(), Material.AIR);
            }
        }.runTaskLater(plugin, 1L);
        player.playSound(block.getLocation(), Sound.BLOCK_GRAVEL_BREAK, 1.0f, 0.8f);
        // Частицы — локально
        player.spawnParticle(Particle.BLOCK_DUST,
                block.getLocation().add(0.5, 0.5, 0.5), 20, 0.3, 0.3, 0.3, 0, type.createBlockData());

        // Заполняем сундук с задержкой
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                Block chest = findChest(block);
                if (chest == null) {
                    plugin.getLogger().warning("[Dig] Сундук не найден! Проверь /setobject chest");
                    player.sendMessage(ChatColor.RED + "[Debug] Сундук не найден — используй /setobject chest снова.");
                    return;
                }
                putPickaxeInChest(chest);
                showChestEffects(player, uuid, chest);
                digComplete.add(uuid);
                inDigQuest.remove(uuid);
                String key = uuid + "_dig_arrow";
                ArmorStand arrow = objectArrows.remove(key);
                if (arrow != null) arrow.remove();

                // Мысли
                new BukkitRunnable() {
                    int step = 0;
                    @Override public void run() {
                        if (!player.isOnline()) { cancel(); return; }
                        switch (step) {
                            case 0:
                                player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC + "* Под дёрном что-то есть... *");
                                player.playSound(player.getLocation(), Sound.BLOCK_GRAVEL_BREAK, 0.7f, 0.8f);
                                break;
                            case 1:
                                player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC + "* Сундук! Старый, но целый. Что внутри? *");
                                sendBar(player, ChatColor.AQUA + "[ Открой сундук ]");
                                cancel(); break;
                        }
                        step++;
                    }
                }.runTaskTimer(plugin, 5L, 40L);

                startPickaxeWatcher(player, uuid, chest);
            }
        }.runTaskLater(plugin, 2L);

        return true;
    }

    // Ищет сундук: из конфига, потом вниз от блока
    private Block findChest(Block near) {
        Location chestLoc = getObjectLocation("chest");
        if (chestLoc != null) {
            Block b = chestLoc.getWorld().getBlockAt(
                    (int) Math.floor(chestLoc.getX()),
                    (int) Math.floor(chestLoc.getY()),
                    (int) Math.floor(chestLoc.getZ()));
            plugin.getLogger().info("[Dig] Конфиг сундука: " + b.getX() + "," + b.getY() + "," + b.getZ() + " тип=" + b.getType());
            if (b.getType() == Material.CHEST) return b;
        }
        // Ищем вниз
        for (int dy = 0; dy >= -5; dy--) {
            Block b = near.getWorld().getBlockAt(near.getX(), near.getY() + dy, near.getZ());
            if (b.getType() == Material.CHEST) {
                plugin.getLogger().info("[Dig] Сундук найден на dy=" + dy);
                return b;
            }
        }
        return null;
    }

    private void putPickaxeInChest(Block chestBlock) {
        // Используем несколько попыток с задержкой — Paper иногда не сохраняет с первого раза
        ItemStack pickaxe = makePickaxe();

        // Попытка 1 — сразу
        trySetChestItem(chestBlock, pickaxe);

        // Попытка 2 — через 5 тиков
        new BukkitRunnable() {
            @Override public void run() { trySetChestItem(chestBlock, pickaxe); }
        }.runTaskLater(plugin, 5L);

        // Попытка 3 — через 20 тиков
        new BukkitRunnable() {
            @Override public void run() { trySetChestItem(chestBlock, pickaxe); }
        }.runTaskLater(plugin, 20L);

        plugin.getLogger().info("[Dig] Кирка кладётся в сундук " + chestBlock.getX() + "," + chestBlock.getY() + "," + chestBlock.getZ());
    }

    private void trySetChestItem(Block chestBlock, ItemStack item) {
        BlockState state = chestBlock.getState();
        if (!(state instanceof Chest)) return;
        Chest chest = (Chest) state;
        chest.getInventory().clear();
        chest.getInventory().setItem(13, item.clone());
        state.update(true, false);
    }

    public ItemStack makePickaxe() {
        ItemStack pickaxe = new ItemStack(Material.IRON_PICKAXE);
        ItemMeta meta = pickaxe.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.AQUA + "Ржавая кирка");
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Принадлежала кому-то до тебя.",
                    ChatColor.GRAY + "Кажется, ещё годится в дело.",
                    ChatColor.DARK_GRAY + "Добывает кристаллы Corruption."
            ));
            pickaxe.setItemMeta(meta);
        }
        return pickaxe;
    }

    private void showChestEffects(Player player, UUID uuid, Block chestBlock) {
        Location cLoc = chestBlock.getLocation().clone().add(0.5, 0, 0.5);
        World world = cLoc.getWorld();

        // Стрелка над ямой (сверху)
        Location digLoc2 = getObjectLocation("dig");
        double arrowY = (digLoc2 != null) ? Math.floor(digLoc2.getY()) + 1.5 : cLoc.getY() + 3;

        ArmorStand chestGlow = spawnLocalArmorStand(player, new Location(world, cLoc.getX(), arrowY, cLoc.getZ()));
        chestGlow.setVisible(false); chestGlow.setGravity(false); chestGlow.setInvulnerable(true);
        chestGlow.setMarker(true); chestGlow.setSmall(true); chestGlow.setGlowing(true);
        chestGlow.setCustomName(ChatColor.AQUA + "▼ Ржавая кирка"); chestGlow.setCustomNameVisible(true);

        String chestKey = uuid + "_chest";
        objectArrows.put(chestKey, chestGlow);

        new BukkitRunnable() {
            double angle = 0;
            @Override public void run() {
                if (!player.isOnline() || hasPickaxe.contains(uuid)) {
                    chestGlow.remove(); objectArrows.remove(chestKey); cancel(); return;
                }
                angle += 0.1;
                player.spawnParticle(Particle.END_ROD,
                        cLoc.getX() + Math.cos(angle) * 0.5, cLoc.getY() + 0.5,
                        cLoc.getZ() + Math.sin(angle) * 0.5, 1, 0, 0, 0, 0);
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void startPickaxeWatcher(Player player, UUID uuid, Block chestBlock) {
        // Сохраняем местоположение сундука для проверки в InventoryOpenEvent
        pendingChestPlayers.put(uuid, chestBlock.getLocation());
    }

    // Вызывается из Listener когда игрок открывает любой сундук
    public boolean onChestOpen(Player player) {
        UUID uuid = player.getUniqueId();
        if (!pendingChestPlayers.containsKey(uuid)) return false;

        Location chestLoc = pendingChestPlayers.remove(uuid);
        Block chestBlock = chestLoc.getWorld().getBlockAt(
                chestLoc.getBlockX(), chestLoc.getBlockY(), chestLoc.getBlockZ());

        ItemStack pickaxe = makePickaxe();

        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;

                // 1. Закрываем сундук
                player.closeInventory();

                // 2. Эффект исчезновения — взрыв частиц на месте сундука
                Location loc = chestBlock.getLocation().add(0.5, 0.5, 0.5);
                World world  = loc.getWorld();

                // Частицы — только для этого игрока
                player.spawnParticle(Particle.EXPLOSION_LARGE, loc, 1, 0, 0, 0, 0);
                player.spawnParticle(Particle.LAVA,            loc, 15, 0.3, 0.3, 0.3, 0.1);
                player.spawnParticle(Particle.SMOKE_LARGE,     loc, 20, 0.2, 0.2, 0.2, 0.05);
                player.spawnParticle(Particle.FLASH,           loc, 1,  0,   0,   0,   0);

                // Звук взрыва — локально
                player.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.5f);
                player.playSound(loc, Sound.BLOCK_CHEST_CLOSE,      0.8f, 0.5f);

                // 3. Сундук исчезает — ЛОКАЛЬНО только для этого игрока
                plugin.getPacketManager().disappearBlock(player, chestBlock.getLocation());

                // 4. Через 0.5 сек — выдаём кирку с эффектом
                new BukkitRunnable() {
                    @Override public void run() {
                        if (!player.isOnline()) return;

                        player.getInventory().addItem(pickaxe);
                        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.8f);
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 2.0f);

                        // Частицы вокруг игрока — получил предмет!
                        player.spawnParticle(Particle.END_ROD,
                                player.getLocation().add(0, 1, 0), 30, 0.5, 0.5, 0.5, 0.1);

                        hasPickaxe.add(uuid);
                        plugin.getProgressManager().setPhase(uuid, "HAS_PICKAXE");

                        // Убираем стрелку сундука
                        String chestKey = uuid + "_chest";
                        ArmorStand g = objectArrows.remove(chestKey);
                        if (g != null) g.remove();

                        // Мысли
                        player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC
                                + "* Кирка! Старая, ржавая... но это лучше чем ничего. *");
                        player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC
                                + "* Интересно что ещё он оставил после себя... *");

                        sendBar(player, ChatColor.GOLD + "[ Вернись к Старейшине ]");
                        spawnElderArrowForPickaxe(player);
                    }
                }.runTaskLater(plugin, 10L);
            }
        }.runTaskLater(plugin, 1L);

        return true;
    }

    public void spawnElderArrowForPickaxe(Player player) {
        UUID uuid = player.getUniqueId();
        int elderId = plugin.getConfig().getInt("npc.elder_id", 2);
        NPC elder   = CitizensAPI.getNPCRegistry().getById(elderId);
        if (elder == null || !elder.isSpawned()) return;
        // Glow только для этого игрока
        plugin.getPacketManager().setGlowingLocal(player, elder.getEntity(), true);
        Location elderLoc = elder.getEntity().getLocation();
        World world = elderLoc.getWorld();

        ArmorStand stand = spawnLocalArmorStand(player, elderLoc.clone().add(0, 2.5, 0));
        stand.setVisible(false); stand.setGravity(false); stand.setInvulnerable(true);
        stand.setMarker(true); stand.setSmall(true);
        stand.setCustomName(ChatColor.GOLD + "▼"); stand.setCustomNameVisible(true);
        String key = uuid + "_elder_pickaxe";
        objectArrows.put(key, stand);

        new BukkitRunnable() {
            double angle = 0;
            @Override public void run() {
                if (!player.isOnline() || !hasPickaxe.contains(uuid) || !plugin.getProgressManager().getPhase(uuid).equals("HAS_PICKAXE")) {
                    plugin.getPacketManager().setGlowingLocal(player, elder.getEntity(), false);
                    stand.remove(); objectArrows.remove(key); cancel(); return;
                }
                angle += 0.08;
                stand.teleport(elder.getEntity().getLocation().add(0, 2.5 + Math.sin(angle) * 0.08, 0));
                sendBar(player, ChatColor.GOLD + "[ Вернись к Старейшине ]");
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ==============================
    //   ВОССТАНОВЛЕНИЕ ДЁРНА
    // ==============================
    public void restoreDirt(Player player) {
        if (!dirtRemoved) return;
        Location digLoc = getObjectLocation("dig");
        if (digLoc == null) return;
        // Восстанавливаем дёрн локально — показываем игроку реальный блок
        plugin.getPacketManager().restoreBlock(player, digLoc);
        dirtRemoved = false;
    }

    // ==============================
    //   ВСПОМОГАТЕЛЬНЫЕ
    // ==============================
    private Location getObjectLocation(String obj) {
        String worldName = plugin.getConfig().getString("objects." + obj + ".world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        double x = Math.floor(plugin.getConfig().getDouble("objects." + obj + ".x"));
        double y = Math.floor(plugin.getConfig().getDouble("objects." + obj + ".y"));
        double z = Math.floor(plugin.getConfig().getDouble("objects." + obj + ".z"));
        return new Location(world, x, y, z);
    }

    public String getNearbyObject(Location loc) {
        double radius = plugin.getConfig().getDouble("interact_radius", 2.5);
        for (String obj : EXPLORE_OBJECTS) {
            Location objLoc = getObjectLocation(obj);
            if (objLoc == null || !objLoc.getWorld().equals(loc.getWorld())) continue;
            if (objLoc.clone().add(0.5, 0, 0.5).distance(loc) <= radius) return obj;
        }
        return null;
    }

    private void sendBar(Player p, String text) {
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(text));
    }

    public Block getDigChestBlock() {
        Location digLoc = getObjectLocation("dig");
        if (digLoc == null) return null;
        return findChest(digLoc.getBlock());
    }

    public Location getDigLocation() {
        return getObjectLocation("dig");
    }

        public Set<UUID> getExploreComplete() { return exploreComplete; }
    public Set<UUID> getDigComplete() { return digComplete; }
    public Set<UUID> getHasPickaxe() { return hasPickaxe; }
    public boolean isInExplore(UUID uuid)       { return inExplore.contains(uuid); }
    public boolean isExploreComplete(UUID uuid) { return exploreComplete.contains(uuid); }
    public boolean isThinking(UUID uuid)        { return thinkingLock.contains(uuid); }
    public boolean isInDigQuest(UUID uuid)      { return inDigQuest.contains(uuid); }
    public boolean isDigComplete(UUID uuid)     { return digComplete.contains(uuid); }
    public boolean hasPickaxe(UUID uuid)        { return hasPickaxe.contains(uuid); }

    public void cleanupPlayer(UUID uuid) {
        inExplore.remove(uuid);
        exploreComplete.remove(uuid);
        thinkingLock.remove(uuid);
        explored.remove(uuid);
        inDigQuest.remove(uuid);
        List<String> toRemove = new ArrayList<>();
        for (String key : objectArrows.keySet()) if (key.startsWith(uuid.toString())) toRemove.add(key);
        for (String key : toRemove) { ArmorStand s = objectArrows.remove(key); if (s != null) s.remove(); }
    }
}
