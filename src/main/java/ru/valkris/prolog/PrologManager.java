package ru.valkris.prolog;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionData;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

public class PrologManager {

    private final PrologPlugin plugin;

    private final Set<UUID> inProlog        = new HashSet<>();
    private final Set<UUID> completedProlog = new HashSet<>();
    private final Set<UUID> canStand        = new HashSet<>();
    private final Set<UUID> freeMove        = new HashSet<>();
    private final Set<UUID> cameraLock      = new HashSet<>(); // камера крутится — движение заблокировано
    private final Set<UUID> inDialog        = new HashSet<>();
    private final Set<UUID> metStranger     = new HashSet<>();
    private final Set<UUID> hasNausea       = new HashSet<>();
    private final Set<UUID> waitingPotion   = new HashSet<>();

    private final Map<UUID, ArmorStand>  arrowStands  = new HashMap<>();
    private final Map<UUID, BukkitTask>  potionTimers = new HashMap<>();
    
    public final Map<UUID, Map<Integer, org.bukkit.entity.ArmorStand>> npcNameStands = new HashMap<>();
    private final Map<UUID, Map<Integer, org.bukkit.scheduler.BukkitTask>> npcNameTasks = new HashMap<>();

    public Set<UUID> getInProlog() { return inProlog; }
    public Set<UUID> getFreeMove() { return freeMove; }
    public Set<UUID> getMetStranger() { return metStranger; }
    public Set<UUID> getWaitingPotion() { return waitingPotion; }
    public Set<UUID> getCompletedProlog() { return completedProlog; }

    public PrologManager(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    // ==============================
    //   ЗАПУСК ПРОЛОГА
    // ==============================
    public void startProlog(Player player) {
        UUID uuid = player.getUniqueId();
        inProlog.add(uuid);
        plugin.getProgressManager().setPhase(uuid, "START");
        canStand.remove(uuid);
        freeMove.remove(uuid);
        
        // Локально даем NPC имя "Незнакомец" в самом начале
        renameNPCLocal(player, plugin.getConfig().getInt("npc.stranger_id", 1), "Незнакомец");

        World world = Bukkit.getWorld(plugin.getConfig().getString("spawn.world", "world"));
        double x  = plugin.getConfig().getDouble("spawn.x");
        double y  = plugin.getConfig().getDouble("spawn.y");
        double z  = plugin.getConfig().getDouble("spawn.z");
        float yaw = (float) plugin.getConfig().getDouble("spawn.yaw");

        player.teleport(new Location(world, x, y, z, yaw, 0f));
        player.setGameMode(GameMode.ADVENTURE);

        // Полная заморозка — всё заблокировано
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,  999999, 1,   false, false));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW,       999999, 255, false, false));
        player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP,       999999, 128, false, false));

        // Fake sleep — выглядит как настоящее лежание
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                fakeSleep(player);
            }
        }.runTaskLater(plugin, 2L);

        player.sendTitle(
                ChatColor.DARK_PURPLE + "Глава 1",
                ChatColor.GRAY        + "Пробуждение",
                40, 80, 40
        );
        player.playSound(player.getLocation(), Sound.AMBIENT_CAVE, 0.5f, 0.8f);

        startWakeUpSequence(player);
    }

    // ==============================
    //   FAKE SLEEP (выглядит как кровать)
    //   Через NMS — отправляем пакет EntityMetadata со sleeping позой
    // ==============================
    private void fakeSleep(Player player) {
        Location loc = player.getLocation().clone();
        loc.setPitch(-90f); // Смотрим вверх
        player.teleport(loc);
    }

    private void stopFakeSleep(Player player) {
        Location loc = player.getLocation().clone();
        loc.setPitch(0f);
        player.teleport(loc);
    }

    // ==============================
    //   МОНОЛОГ ПРОБУЖДЕНИЯ
    // ==============================
    private void startWakeUpSequence(Player player) {
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendThought(player, "У-у-у... что за...");
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.3f, 0.7f);
                        break;
                    case 1:
                        sendThought(player, "Аааа... голова...");
                        break;
                    case 2:
                        sendThought(player, "Где я? Что происходит...");
                        break;
                    case 3:
                        sendThought(player, "Почему так темно? Я вообще живой?");
                        break;
                    case 4:
                        player.removePotionEffect(PotionEffectType.BLINDNESS);
                        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.5f, 1.2f);
                        sendThought(player, "Глаза... начинают привыкать...");
                        break;
                    case 5:
                        sendThought(player, "Это что... лагерь какой-то?");
                        break;
                    case 6:
                        // Разрешаем ТОЛЬКО прыжок (встать) — движение ещё заблокировано
                        player.removePotionEffect(PotionEffectType.JUMP);
                        // Slow остаётся — движение заблокировано
                        canStand.add(player.getUniqueId());
                        sendThought(player, "Надо подняться...");
                        startStandBar(player);
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 60L, 70L);
    }

    // ==============================
    //   БАР "НАЖМИ ПРОБЕЛ"
    // ==============================
    private void startStandBar(Player player) {
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline())                        { cancel(); return; }
                if (!canStand.contains(player.getUniqueId()))  { cancel(); return; }
                if (!inProlog.contains(player.getUniqueId()))  { cancel(); return; }
                sendBar(player, ChatColor.YELLOW + "[ Нажмите ПРОБЕЛ чтобы встать ]");
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    // ==============================
    //   БЛОКИРОВКА ДВИЖЕНИЯ
    //   Блокируем пока не freeMove
    // ==============================
    public boolean shouldBlockMovement(Player player) {
        UUID uuid = player.getUniqueId();
        if (!inProlog.contains(uuid)) return false;
        // Блокируем в трёх случаях:
        // 1. Ещё не встал (нет freeMove)
        // 2. Камера крутится (cameraLock)
        // 3. В диалоге (inDialog) — SLOW эффект + Event блокировка
        if (!freeMove.contains(uuid)) return true;
        if (cameraLock.contains(uuid)) return true;
        if (inDialog.contains(uuid)) return true;
        return false;
    }

    // ==============================
    //   ИГРОК ВСТАЁТ (прыжок)
    // ==============================
    public void onPlayerJump(Player player) {
        UUID uuid = player.getUniqueId();
        if (!canStand.contains(uuid)) return;
        canStand.remove(uuid);

        // Останавливаем fake sleep
        stopFakeSleep(player);

        // НЕ убираем SLOW здесь! Движение блокируется через shouldBlockMovement
        // SLOW убирается только когда freeMove добавляется в showNpcHint

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.4f, 1.5f);
        sendBar(player, "");
        sendThought(player, "Встал... голова кружится...");

        // Сразу поворачиваем к незнакомцу
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                smoothLookAtNpc(player, "stranger");
            }
        }.runTaskLater(plugin, 5L);
    }

    // ==============================
    //   ПЛАВНЫЙ ПОВОРОТ К NPC через ProtocolLib
    //   Камера крутится только к Незнакомцу (stranger)
    //   К Старейшине камера НЕ крутится — сразу даём подсказку
    // ==============================
    private void smoothLookAtNpc(Player player, String role) {
        UUID uuid = player.getUniqueId();

        if (role.equals("elder")) {
            freeMove.add(uuid);
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOW);
            startNpcBar(player, role);
            return;
        }

        int npcId = plugin.getConfig().getInt("npc.stranger_id", 1);
        net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getById(npcId);
        if (npc == null || !npc.isSpawned()) {
            plugin.getLogger().warning("NPC stranger id=" + npcId + " не найден! Проверь config.yml");
            freeMove.add(uuid);
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOW);
            startNpcBar(player, role);
            return;
        }

        cameraLock.add(uuid);

        // Прячем СВОИ стенды с именами, чтобы не видеть их в Spectator режиме (чужие и так спрятаны)
        java.util.Map<Integer, org.bukkit.entity.ArmorStand> myStands = npcNameStands.get(uuid);
        if (myStands != null) {
            for (org.bukkit.entity.ArmorStand s : myStands.values()) {
                if (s != null) player.hideEntity(plugin, s);
            }
        }

        Location start = player.getLocation().clone();
        Location npcLoc = npc.getEntity().getLocation().clone();
        
        java.util.List<Location> points = new java.util.ArrayList<>();
        Location trueStart = start.clone();
        
        java.util.List<String> rawPoints = plugin.getConfig().getStringList("cinematic.points");
        if (rawPoints != null && !rawPoints.isEmpty()) {
            org.bukkit.World world = player.getWorld();
            for (String s : rawPoints) {
                String[] parts = s.split(",");
                if (parts.length >= 5) {
                    points.add(new Location(world, 
                        Double.parseDouble(parts[0]), 
                        Double.parseDouble(parts[1]), 
                        Double.parseDouble(parts[2]), 
                        Float.parseFloat(parts[3]), 
                        Float.parseFloat(parts[4])
                    ));
                }
            }
        } else {
            // Дефолтный полет (блокбастер)
            // Появляемся сразу в воздухе (без вылета из тела)
            Location up = trueStart.clone().add(0, 5, -3);
            up.setPitch(20f);
            float[] anglesUp = CameraUtil.calcAngles(up, npcLoc);
            up.setYaw(anglesUp[0]);
            points.add(up);
            
            Location over = npcLoc.clone().add(5, 4, 5);
            float[] anglesOver = CameraUtil.calcAngles(over, npcLoc);
            over.setYaw(anglesOver[0]);
            over.setPitch(anglesOver[1]);
            points.add(over);
            
            Location face = npcLoc.clone().add(npcLoc.getDirection().multiply(2));
            face.add(0, 1.5, 0);
            float[] anglesFace = CameraUtil.calcAngles(face, npcLoc.clone().add(0, 1.5, 0));
            face.setYaw(anglesFace[0]);
            face.setPitch(anglesFace[1]);
            points.add(face);
        }
        
        // Чем больше точек, тем дольше должен быть пролет
        int defaultDuration = points.size() * 50; 
        int duration = plugin.getConfig().getInt("cinematic.duration", defaultDuration);
        
        plugin.getCameraUtil().playCinematic(player, points, duration, () -> {
            cameraLock.remove(uuid);
            
            // Возвращаем СВОИ имена
            java.util.Map<Integer, org.bukkit.entity.ArmorStand> myStandsLater = npcNameStands.get(uuid);
            if (myStandsLater != null) {
                for (org.bukkit.entity.ArmorStand s : myStandsLater.values()) {
                    if (s != null) player.showEntity(plugin, s);
                }
            }
            
            spawnArrow(player, npc);
            showNpcHint(player, role);
            
            // На всякий случай еще раз жестко ставим Adventure и точную позицию
            player.setGameMode(org.bukkit.GameMode.ADVENTURE);
            Location finalLoc = start.clone();
            float[] finalAngles = CameraUtil.calcAngles(finalLoc, npcLoc.clone().add(0, 1.0, 0));
            finalLoc.setYaw(finalAngles[0]);
            finalLoc.setPitch(finalAngles[1]);
            player.teleport(finalLoc);
        });
    }

    // ==============================
    //   СТРЕЛКА + GLOW НАД NPC
    // ==============================
    private org.bukkit.entity.ArmorStand spawnLocalArmorStand(Player owner, Location loc) {
        org.bukkit.entity.ArmorStand stand = (org.bukkit.entity.ArmorStand) loc.getWorld().spawnEntity(loc, EntityType.ARMOR_STAND);
        stand.setPersistent(false);
        for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (!p.equals(owner)) {
                p.hideEntity(plugin, stand);
            }
        }
        return stand;
    }

    public void hideAllLocalArmorStandsFrom(Player newPlayer) {
        for (java.util.Map.Entry<java.util.UUID, org.bukkit.entity.ArmorStand> entry : arrowStands.entrySet()) {
            if (!entry.getKey().equals(newPlayer.getUniqueId())) {
                newPlayer.hideEntity(plugin, entry.getValue());
            }
        }
        for (java.util.Map.Entry<UUID, java.util.Map<Integer, org.bukkit.entity.ArmorStand>> entry : npcNameStands.entrySet()) {
            if (!entry.getKey().equals(newPlayer.getUniqueId())) {
                for (org.bukkit.entity.ArmorStand stand : entry.getValue().values()) {
                    newPlayer.hideEntity(plugin, stand);
                }
            }
        }
    }

    private void spawnArrow(Player player, NPC npc) {
        Location loc  = npc.getEntity().getLocation().add(0, 2.6, 0);
        plugin.getPacketManager().setGlowingLocal(player, npc.getEntity(), true);

        ArmorStand stand = spawnLocalArmorStand(player, loc);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setCustomName(ChatColor.YELLOW + "▼");
        stand.setCustomNameVisible(true);
        stand.setSmall(true);
        stand.setMarker(true);
        stand.setInvulnerable(true);

        arrowStands.put(player.getUniqueId(), stand);

        new BukkitRunnable() {
            double angle = 0;
            @Override public void run() {
                if (!player.isOnline() || inDialog.contains(player.getUniqueId())) {
                    plugin.getPacketManager().setGlowingLocal(player, npc.getEntity(), false);
                    stand.remove();
                    arrowStands.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                angle += 0.06;
                stand.teleport(npc.getEntity().getLocation().add(0, 2.6 + Math.sin(angle) * 0.12, 0));
            }
        }.runTaskTimer(plugin, 0L, 3L);
    }

    // ==============================
    //   ПОДСКАЗКА + РАЗБЛОКИРОВКА ДВИЖЕНИЯ
    //   freeMove добавляется ТОЛЬКО здесь!
    // ==============================
    private void showNpcHint(Player player, String role) {
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        if (role.equals("stranger"))
                            sendThought(player, "Там кто-то есть...");
                        else
                            sendThought(player, "Большая палатка... это и есть Старейшина?");
                        break;
                    case 1:
                        if (role.equals("stranger"))
                            player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC
                                    + "[ Кто это? Может стоит подойти? ]");
                        // Только сейчас разблокируем движение!
                        freeMove.add(player.getUniqueId());
                        // Снимаем SLOW только теперь
                        player.removePotionEffect(PotionEffectType.SLOW);
                        startNpcBar(player, role);
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 60L);
    }

    // ==============================
    //   БАР "ПОДОЙДИ К NPC"
    // ==============================
    public void startNpcBar(Player player, String role) {
        UUID uuid = player.getUniqueId();
        String initialPhase = plugin.getProgressManager().getPhase(uuid);
        
        new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline() || inDialog.contains(uuid) || !plugin.getProgressManager().getPhase(uuid).equals(initialPhase)) {
                    cancel();
                    return;
                }
                String name = role.equals("stranger") ? "Незнакомцу" : "Старейшине";
                sendBar(player, org.bukkit.ChatColor.GOLD + "[ Подойди к " + name + " и нажми ПКМ ]");
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    // ==============================
    //   НАЧАЛО ДИАЛОГА
    // ==============================
    public void startNPCDialog(Player player, String role) {
        UUID uuid = player.getUniqueId();
        if (inDialog.contains(uuid)) return;
        if (!inProlog.contains(uuid)) return;

        if (role.equals("elder") && !metStranger.contains(uuid)) {
            player.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC
                    + "* Сначала стоит поговорить с незнакомцем у костра... *");
            return;
        }

        inDialog.add(uuid);

        ArmorStand stand = arrowStands.remove(uuid);
        if (stand != null) stand.remove();

        // Замораживаем на время диалога
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 999999, 255, false, false));
        sendBar(player, "");

        int npcId = role.equals("stranger")
                ? plugin.getConfig().getInt("npc.stranger_id", 1)
                : plugin.getConfig().getInt("npc.elder_id", 2);
        net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getById(npcId);
        if (npc != null && npc.isSpawned()) {
            npc.faceLocation(player.getLocation());
            Location npcLoc = npc.getEntity().getLocation();
            Location loc    = player.getLocation().clone();
            double dx = npcLoc.getX() - loc.getX();
            double dz = npcLoc.getZ() - loc.getZ();
            loc.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
            loc.setPitch(-5f);
            player.teleport(loc);
        }

        // --- ЛОГИКА СКИПА ДИАЛОГОВ ---
        if (plugin.getMenuManager().isSkipDialogs(uuid)) {
            if (role.equals("stranger")) {
                metStranger.add(uuid);
                plugin.getProgressManager().setPhase(uuid, "GO_TO_ELDER");
                player.removePotionEffect(PotionEffectType.SLOW);
                inDialog.remove(uuid);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, 1.0f);
                freeMove.add(uuid);
                startNpcBar(player, "elder");
                sendBar(player, ChatColor.GOLD + "[ Подойди к Старейшине и нажми ПКМ ]");
                renameNPCLocal(player, plugin.getConfig().getInt("npc.stranger_id", 1), "Wynas");
            } else {
                giveHealingPotion(player);
                startPotionTimer(player);
                inDialog.remove(uuid);
                player.removePotionEffect(PotionEffectType.SLOW);
                sendBar(player, "");
            }
            return;
        }
        // -----------------------------

        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.5f, 1.1f);

        if (role.equals("stranger")) runStrangerDialog(player);
        else                         runElderDialog(player);
    }

    // ==============================
    //   ДИАЛОГ: НЕЗНАКОМЕЦ (имя не раскрыто — пишем "Незнакомец")
    // ==============================
    private void runStrangerDialog(Player player) {
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendNpc(player, "Незнакомец", "О, смотрю ты уже проснулся. Новенький.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 1.1f);
                        break;
                    case 1:
                        plugin.getDialogManager().sendChoices(player, "stranger_intro", "1", "Кто ты? Что это за место?", "2", "Как долго ты здесь?");
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 60L);
    }

    public void continueStrangerDialog(Player player, String choice) {
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        if (choice.equals("1"))
                            sendSelf(player, "Кто ты? Что это вообще за место?");
                        else
                            sendSelf(player, "Как долго ты уже здесь находишься?");
                        break;
                    case 1:
                        // Называем себя — теперь игрок знает имя
                        sendNpc(player, "Незнакомец", "Меня зовут Wynas. Я здесь... давно. Не помню сколько.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.9f);
                        break;
                    case 2:
                        sendNpc(player, "Wynas", "Это место — мы называем его Аматерасу. Старая мусорка на краю ничего.");
                        // Имя раскрыто — меняем ник NPC через Citizens
                        renameNPCLocal(player, plugin.getConfig().getInt("npc.stranger_id", 1), "Wynas");
                        break;
                    case 3:
                        sendSelf(player, "Ай! Голова... что со мной?!");
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.5f, 0.8f);
                        player.addPotionEffect(new PotionEffect(PotionEffectType.CONFUSION, 999999, 2, false, false));
                        hasNausea.add(player.getUniqueId());
                        player.sendTitle(ChatColor.BLACK + "⠀", ChatColor.BLACK + "⠀", 3, 25, 15);
                        new BukkitRunnable() {
                            @Override public void run() {
                                if (player.isOnline()) player.sendTitle("", "", 0, 0, 5);
                            }
                        }.runTaskLater(plugin, 30L);
                        break;
                    case 4:
                        sendNpc(player, "Wynas", "Это эффект этого места. Он лишает человека самообладания.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 1.0f);
                        break;
                    case 5:
                        sendNpc(player, "Wynas", "Старейшина предлагал мне зелье от этого... я отказался.");
                        break;
                    case 6:
                        sendNpc(player, "Wynas", "Теперь я не помню зачем вообще хотел покинуть это место.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.85f);
                        break;
                    case 7:
                        sendNpc(player, "Wynas", "Это мой дом теперь. Наверное.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.8f);
                        break;
                    case 8:
                        sendSelf(player, "...");
                        break;
                    case 9:
                        sendNpc(player, "Wynas", "Иди к Старейшине. Он в большой палатке. И выпей зелье — пока не стало хуже.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 1.1f);
                        break;
                    case 10:
                        metStranger.add(player.getUniqueId());
                        plugin.getProgressManager().setPhase(player.getUniqueId(), "GO_TO_ELDER");
                        player.removePotionEffect(PotionEffectType.SLOW);
                        inDialog.remove(player.getUniqueId());
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, 1.0f);
                        // Просто даём подсказку к старейшине без анимации камеры
                        freeMove.add(player.getUniqueId());
                        startNpcBar(player, "elder");
                        sendBar(player, ChatColor.GOLD + "[ Подойди к Старейшине и нажми ПКМ ]");
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 65L);
    }

    // ==============================
    //   ДИАЛОГ: СТАРЕЙШИНА
    // ==============================
    private void runElderDialog(Player player) {
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendNpc(player, "Старейшина", "А... ещё один пришелец. Присядь, дитя.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.7f);
                        break;
                    case 1:
                        sendNpc(player, "Старейшина", "Видел Wynas у костра? Он отказался от зелья. Теперь Аматерасу — его весь мир.");
                        break;
                    case 2:
                        sendNpc(player, "Старейшина", "Эффект этого места опасен. Он забирает волю. Самообладание. Память о цели.");
                        break;
                    case 3:
                        sendSelf(player, "Мне нужно это зелье.");
                        break;
                    case 4:
                        sendNpc(player, "Старейшина", "Держи. Выпей немедленно — у тебя есть минута.");
                        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.0f);
                        // Даём зелье и запускаем таймер
                        giveHealingPotion(player);
                        startPotionTimer(player);
                        cancel(); // Останавливаем диалог — ждём зелья
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 70L);
    }

    // ==============================
    //   ЗЕЛЬЕ + ТАЙМЕР 60 СЕКУНД
    // ==============================
    public void giveHealingPotion(Player player) {
        ItemStack potion = new ItemStack(Material.POTION);
        PotionMeta meta  = (PotionMeta) potion.getItemMeta();
        if (meta != null) {
            meta.setBasePotionData(new PotionData(PotionType.AWKWARD));
            meta.addCustomEffect(new PotionEffect(PotionEffectType.SATURATION, 1, 0, false, false), true);
            meta.setDisplayName(ChatColor.AQUA + "Зелье Старейшины");
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Восстанавливает самообладание.",
                    ChatColor.RED  + "Выпей пока не поздно."
            ));
            potion.setItemMeta(meta);
        }
        player.getInventory().setItemInMainHand(potion);
        waitingPotion.add(player.getUniqueId());
    }

    public void startPotionTimer(Player player) {
        UUID uuid = player.getUniqueId();

        BukkitTask task = new BukkitRunnable() {
            int seconds = 60;
            @Override public void run() {
                if (!player.isOnline() || !waitingPotion.contains(uuid)) {
                    cancel();
                    return;
                }
                if (seconds <= 0) {
                    // Время вышло — перезапускаем пролог
                    cancel();
                    potionTimers.remove(uuid);
                    player.sendTitle(
                            ChatColor.RED + "Самообладание утрачено...",
                            ChatColor.GRAY + "Начинаем сначала",
                            10, 60, 20
                    );
                    player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 0.8f);
                    new BukkitRunnable() {
                        @Override public void run() {
                            if (!player.isOnline()) return;
                            resetProlog(uuid);
                            startProlog(player);
                        }
                    }.runTaskLater(plugin, 80L);
                    return;
                }

                // Цвет меняется от зелёного к красному
                ChatColor color = seconds > 30 ? ChatColor.GREEN
                        : seconds > 10 ? ChatColor.YELLOW
                        : ChatColor.RED;

                sendBar(player, color + "⏱ Выпей зелье! " + ChatColor.WHITE + seconds + "с");

                // Пульсирующий звук при < 10 сек
                if (seconds <= 10) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.3f,
                            seconds <= 5 ? 2.0f : 1.5f);
                }
                seconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        potionTimers.put(uuid, task);
    }

    // ==============================
    //   ИГРОК ВЫПИЛ ЗЕЛЬЕ
    // ==============================
    public void onPotionDrank(Player player) {
        UUID uuid = player.getUniqueId();
        if (!waitingPotion.contains(uuid)) return;
        waitingPotion.remove(uuid);
        hasNausea.remove(uuid);

        // Останавливаем таймер
        BukkitTask timer = potionTimers.remove(uuid);
        if (timer != null) timer.cancel();

        // Убираем пустую банку из руки (Minecraft оставляет glass bottle)
        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                org.bukkit.inventory.ItemStack inHand = player.getInventory().getItemInMainHand();
                if (inHand.getType() == org.bukkit.Material.GLASS_BOTTLE) {
                    player.getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(org.bukkit.Material.AIR));
                }
            }
        }.runTaskLater(plugin, 2L);

        // Убираем тошноту
        player.removePotionEffect(PotionEffectType.CONFUSION);

        // Красивый эффект
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.2f);
        player.sendTitle("", ChatColor.GREEN + "Самообладание восстановлено.", 5, 50, 20);
        player.getWorld().spawnParticle(Particle.SPELL_WITCH,
                player.getLocation().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.1);
        sendBar(player, "");

        // --- ЛОГИКА СКИПА ДИАЛОГОВ ---
        if (plugin.getMenuManager().isSkipDialogs(uuid)) {
            player.removePotionEffect(PotionEffectType.SLOW);
            inDialog.remove(uuid);
            sendBar(player, "");
            plugin.getExploreManager().startExplore(player);
            return;
        }
        // -----------------------------

        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                runElderExploreDialog(player);
            }
        }.runTaskLater(plugin, 40L);
    }

    private void runElderExploreDialog(Player player) {
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendNpc(player, "Старейшина", "Хорошо. Ты сделал правильный выбор.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.8f);
                        break;
                    case 1:
                        sendNpc(player, "Старейшина", "Осмотрись. Познакомься с лагерем. Силы вернутся.");
                        break;
                    case 2:
                        sendNpc(player, "Старейшина", "И держись подальше от тёмных частей свалки. Там опасно.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.75f);
                        break;
                    case 3:
                        player.removePotionEffect(PotionEffectType.SLOW);
                        inDialog.remove(player.getUniqueId());
                        sendBar(player, "");
                        // Запускаем фазу осмотра лагеря
                        new BukkitRunnable() {
                            @Override public void run() {
                                if (!player.isOnline()) return;
                                plugin.getExploreManager().startExplore(player);
                            }
                        }.runTaskLater(plugin, 60L);
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 70L);
    }

    // ==============================
    //   ФИНАЛЬНЫЙ ДИАЛОГ СТАРЕЙШИНЫ (после осмотра)
    // ==============================
    public void startFinalElderDialog(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 999999, 255, false, false));

        int elderId = plugin.getConfig().getInt("npc.elder_id", 2);
        net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getById(elderId);
        if (npc != null && npc.isSpawned()) {
            npc.faceLocation(player.getLocation());
            Location npcLoc = npc.getEntity().getLocation();
            Location loc    = player.getLocation().clone();
            double dx = npcLoc.getX() - loc.getX();
            double dz = npcLoc.getZ() - loc.getZ();
            loc.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
            loc.setPitch(-5f);
            player.teleport(loc);
        }

        // --- ЛОГИКА СКИПА ДИАЛОГОВ ---
        if (plugin.getMenuManager().isSkipDialogs(player.getUniqueId())) {
            player.removePotionEffect(PotionEffectType.SLOW);
            inDialog.remove(player.getUniqueId());
            sendBar(player, "");
            plugin.getExploreManager().startDigQuest(player);
            return;
        }
        // -----------------------------

        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.5f, 0.7f);

        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendNpc(player, "Старейшина", "А, вернулся. Что-то нашёл?");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.7f);
                        break;
                    case 1:
                        sendSelf(player, "Фонарь с кристаллами. И... останки. Кто-то умер здесь.");
                        break;
                    case 2:
                        sendNpc(player, "Старейшина", "Кристаллы — это Corruption. Опасно, но в нужных руках — очень полезно.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.75f);
                        break;
                    case 3:
                        sendSelf(player, "А останки? Wynas сказал нас трое. Явно кто-то четвёртый был.");
                        break;
                    case 4:
                        sendNpc(player, "Старейшина", "...");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.3f, 0.6f);
                        break;
                    case 5:
                        sendNpc(player, "Старейшина", "Был четвёртый. Ушёл в тёмный угол свалки — я предупреждал.");
                        break;
                    case 6:
                        sendNpc(player, "Старейшина", "Прожил здесь долго... и погиб здесь же. Живым мы его больше не видели.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.65f);
                        break;
                    case 7:
                        sendSelf(player, "Понял. Но стоп — раз он там был долго...");
                        break;
                    case 8:
                        sendSelf(player, "...может у него осталось что-то полезное? Инструменты?");
                        break;
                    case 9:
                        sendNpc(player, "Старейшина", "Хм. Ты знаешь... всё равно нам терять нечего.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.8f);
                        break;
                    case 10:
                        sendNpc(player, "Старейшина", "Его останки закопаны у старого дерева. Там дёрн насыпан — раскопай.");
                        break;
                    case 11:
                        sendNpc(player, "Старейшина", "Принеси что найдёшь. Может наконец придумаем как отсюда выбраться.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.85f);
                        break;
                    case 12:
                        player.removePotionEffect(PotionEffectType.SLOW);
                        inDialog.remove(player.getUniqueId());
                        sendBar(player, "");
                        new BukkitRunnable() {
                            @Override public void run() {
                                if (!player.isOnline()) return;
                                plugin.getExploreManager().startDigQuest(player);
                            }
                        }.runTaskLater(plugin, 40L);
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 70L);
    }

    // ==============================
    //   ДИАЛОГ ПОСЛЕ КИРКИ
    // ==============================
    public void startPickaxeElderDialog(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 999999, 255, false, false));

        int elderId = plugin.getConfig().getInt("npc.elder_id", 2);
        net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getById(elderId);
        if (npc != null && npc.isSpawned()) {
            npc.faceLocation(player.getLocation());
            Location npcLoc = npc.getEntity().getLocation();
            Location loc    = player.getLocation().clone();
            double dx = npcLoc.getX() - loc.getX();
            double dz = npcLoc.getZ() - loc.getZ();
            loc.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
            loc.setPitch(-5f);
            player.teleport(loc);
        }

        // --- ЛОГИКА СКИПА ДИАЛОГОВ ---
        if (plugin.getMenuManager().isSkipDialogs(player.getUniqueId())) {
            player.removePotionEffect(PotionEffectType.SLOW);
            inDialog.remove(player.getUniqueId());
            sendBar(player, "");
            plugin.getCrystalManager().startCrystalQuest(player);
            return;
        }
        // -----------------------------

        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.5f, 0.7f);

        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendNpc(player, "Старейшина", "О! Ты вернулся... что это у тебя?");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.8f);
                        break;
                    case 1:
                        sendSelf(player, "Нашёл кирку. Ржавая, но целая.");
                        break;
                    case 2:
                        sendNpc(player, "Старейшина", "Кирка... кирка! Подожди-подожди...");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 1.0f);
                        break;
                    case 3:
                        sendNpc(player, "Старейшина", "Эти кристаллы Corruption — если их добыть правильно...");
                        break;
                    case 4:
                        sendNpc(player, "Старейшина", "...они взрываются электрическим импульсом при броске!");
                        player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.5f, 1.2f);
                        break;
                    case 5:
                        sendSelf(player, "И что с того?");
                        break;
                    case 6:
                        sendNpc(player, "Старейшина", "Вокруг Аматерасу — барьер. Вот почему мы не можем уйти.");
                        break;
                    case 7:
                        sendNpc(player, "Старейшина", "5 кристаллов. Бомба. Барьер разрушен. Мы — свободны.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.9f);
                        break;
                    case 8:
                        sendNpc(player, "Старейшина", "Звучит просто, да? Ну почти просто...");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.85f);
                        break;
                    case 9:
                        sendSelf(player, "Где кристаллы?");
                        break;
                    case 10:
                        sendNpc(player, "Старейшина", "Разбросаны по свалке. Используй кирку. Только не бросай их просто так — рванёт.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.8f);
                        break;
                    case 11:
                        sendSelf(player, "Найду кристаллы. Сколько надо — 5?");
                        break;
                    case 12:
                        sendNpc(player, "Старейшина", "Ровно 5. И не меньше. Удачи. Ты нам всем нужна.");
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.75f);
                        break;
                    case 13:
                        player.removePotionEffect(PotionEffectType.SLOW);
                        inDialog.remove(player.getUniqueId());
                        sendBar(player, "");
                        new BukkitRunnable() {
                            @Override public void run() { 
                                plugin.getCrystalManager().startCrystalQuest(player);
                            }
                        }.runTaskLater(plugin, 40L);
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 70L);
    }

    // ==============================
    //   ЗАВЕРШЕНИЕ ПРОЛОГА
    // ==============================
    public void completeProlog(Player player) {
        UUID uuid = player.getUniqueId();
        inProlog.remove(uuid);
        completedProlog.add(uuid);
        plugin.getProgressManager().setPhase(uuid, "COMPLETED");
        inDialog.remove(uuid);
        canStand.remove(uuid);
        freeMove.remove(uuid);
        cameraLock.remove(uuid);
        hasNausea.remove(uuid);
        waitingPotion.remove(uuid);

        ArmorStand arrow = arrowStands.remove(uuid);
        if (arrow != null) arrow.remove();

        BukkitTask timer = potionTimers.remove(uuid);
        if (timer != null) timer.cancel();

        player.removePotionEffect(PotionEffectType.BLINDNESS);
        player.removePotionEffect(PotionEffectType.SLOW);
        player.removePotionEffect(PotionEffectType.JUMP);
        player.removePotionEffect(PotionEffectType.CONFUSION);
        sendBar(player, "");

        player.sendTitle(ChatColor.GOLD + "Пролог завершён",
                ChatColor.GRAY + "Твоя история начинается...", 30, 80, 30);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.0f);
        player.setGameMode(GameMode.SURVIVAL);
        plugin.getLogger().info("[Prolog] " + player.getName() + " завершил пролог.");
    }

    // ==============================
    //   ПЕРЕИМЕНОВАНИЕ NPC ЧЕРЕЗ CITIZENS
    // ==============================
    public void cleanupPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        if (npcNameStands.containsKey(uuid)) {
            for (org.bukkit.entity.ArmorStand stand : npcNameStands.get(uuid).values()) {
                if (stand != null) stand.remove();
            }
            npcNameStands.remove(uuid);
        }
        if (npcNameTasks.containsKey(uuid)) {
            for (org.bukkit.scheduler.BukkitTask task : npcNameTasks.get(uuid).values()) {
                if (task != null) task.cancel();
            }
            npcNameTasks.remove(uuid);
        }
        if (arrowStands.containsKey(uuid)) {
            org.bukkit.entity.ArmorStand stand = arrowStands.remove(uuid);
            if (stand != null) stand.remove();
        }
    }

    public void renameNPCLocal(Player player, int npcId, String name) {
        try {
            net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getById(npcId);
            if (npc != null && npc.isSpawned()) {
                org.bukkit.entity.Entity entity = npc.getEntity();
                UUID uuid = player.getUniqueId();
                
                java.util.Map<Integer, org.bukkit.entity.ArmorStand> stands = npcNameStands.computeIfAbsent(uuid, k -> new HashMap<>());
                java.util.Map<Integer, org.bukkit.scheduler.BukkitTask> tasks = npcNameTasks.computeIfAbsent(uuid, k -> new HashMap<>());
                
                if (stands.containsKey(npcId)) stands.remove(npcId).remove();
                if (tasks.containsKey(npcId)) tasks.remove(npcId).cancel();
                
                if (name == null || name.isEmpty()) return;

                org.bukkit.Location loc = entity.getLocation().add(0, 2.05, 0);
                org.bukkit.entity.ArmorStand stand = spawnLocalArmorStand(player, loc);
                stand.setVisible(false);
                stand.setGravity(false);
                stand.setMarker(true);
                stand.setCustomName(name);
                stand.setCustomNameVisible(true);
                
                stands.put(npcId, stand);
                
                org.bukkit.scheduler.BukkitTask task = new org.bukkit.scheduler.BukkitRunnable() {
                    @Override
                    public void run() {
                        if (!player.isOnline() || !stand.isValid() || npc.getEntity() == null || !npc.isSpawned()) {
                            stand.remove();
                            stands.remove(npcId);
                            cancel();
                            return;
                        }
                        stand.teleport(npc.getEntity().getLocation().add(0, 2.05, 0));
                    }
                }.runTaskTimer(plugin, 0L, 2L);
                
                tasks.put(npcId, task);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("renameNPCLocal error: " + e.getMessage());
        }
    }

    public org.bukkit.inventory.ItemStack getDynamite() {
        org.bukkit.inventory.ItemStack tnt = new org.bukkit.inventory.ItemStack(org.bukkit.Material.TNT);
        org.bukkit.inventory.meta.ItemMeta meta = tnt.getItemMeta();
        meta.setDisplayName(org.bukkit.ChatColor.RED + "Заряженный динамит");
        meta.setLore(java.util.Arrays.asList(org.bukkit.ChatColor.GRAY + "Используйте для подрыва барьера."));
        tnt.setItemMeta(meta);
        return tnt;
    }

    public void removeCrystals(Player player, int amount) {
        int removed = 0;
        for (org.bukkit.inventory.ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == org.bukkit.Material.AMETHYST_SHARD) {
                int amt = item.getAmount();
                if (removed + amt <= amount) {
                    player.getInventory().remove(item);
                    removed += amt;
                } else {
                    item.setAmount(amt - (amount - removed));
                    removed = amount;
                }
                if (removed >= amount) break;
            }
        }
    }

    public void giveCrystalsHonestly(Player player) {
        removeCrystals(player, 5);
        player.getInventory().addItem(getDynamite());
        plugin.getProgressManager().setPhase(player.getUniqueId(), "HAS_DYNAMITE");
        sendNpc(player, "Старейшина", "Спасибо. Теперь у нас есть шанс.");
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        sendBar(player, org.bukkit.ChatColor.GOLD + "✦ Получен динамит!");
        inDialog.remove(player.getUniqueId());
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOW);
    }

    public void winDeception(Player player) {
        removeCrystals(player, 4); // Оставляем 1
        player.getInventory().addItem(getDynamite());
        plugin.getProgressManager().setPhase(player.getUniqueId(), "HAS_DYNAMITE");
        sendNpc(player, "Старейшина", "Хм... мне казалось, их было пять. Наверное, показалось. Держи динамит.");
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        sendBar(player, org.bukkit.ChatColor.GOLD + "✦ Получен динамит! И один кристалл остался...");
        inDialog.remove(player.getUniqueId());
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOW);
    }

    public void loseDeception(Player player) {
        removeCrystals(player, 5); // Забираем все
        sendNpc(player, "Старейшина", "КАК ТЫ ПОСМЕЛ МЕНЯ ОБМАНУТЬ?! В ТЮРЬМУ!");
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1f);
        inDialog.remove(player.getUniqueId());
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOW);
        plugin.getProgressManager().jailPlayer(player, "HAS_DYNAMITE", 3);
    }

    public void startVictoryElderDialog(Player player) {
        UUID uuid = player.getUniqueId();
        if (inDialog.contains(uuid)) return;
        inDialog.add(uuid);
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOW, 999999, 255, false, false));
        
        int elderId = plugin.getConfig().getInt("npc.elder_id", 2);
        net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getById(elderId);
        if (npc != null && npc.isSpawned()) {
            npc.faceLocation(player.getLocation());
        }
        
        // --- ЛОГИКА СКИПА ДИАЛОГОВ ---
        if (plugin.getMenuManager().isSkipDialogs(uuid)) {
            plugin.getDialogManager().sendChoices(player, "give_crystals", "honest", "Отдать честно (5 электро руд)", "lie", "Обмануть (Спрятать 1 руду, шанс: 50%)");
            return;
        }
        // -----------------------------
        
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                switch (step) {
                    case 0:
                        sendNpc(player, "Старейшина", "Отлично! Ты принес все 5 кристаллов.");
                        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_AMBIENT, 0.4f, 0.8f);
                        break;
                    case 1:
                        sendNpc(player, "Старейшина", "Осталось запихнуть эти кристаллы в динамит и дела с концом. Мы сможем выбраться отсюда!");
                        break;
                    case 2:
                        sendNpc(player, "Старейшина", "Передай мне, пожалуйста, кристаллы.");
                        break;
                    case 3:
                        plugin.getDialogManager().sendChoices(player, "give_crystals", "honest", "Отдать честно (5 электро руд)", "lie", "Обмануть (Спрятать 1 руду, шанс: 50%)");
                        cancel();
                        break;
                }
                step++;
            }
        }.runTaskTimer(plugin, 20L, 60L);
    }

    // ==============================
    //   ВСПОМОГАТЕЛЬНЫЕ
    // ==============================
    private final Map<UUID, InteractiveChoice> activeChoices = new HashMap<>();

    private static class InteractiveChoice {
        String stage;
        String[] options;
        int selectedIndex = 0;
        
        InteractiveChoice(String stage, String[] options) {
            this.stage = stage;
            this.options = options;
        }
    }

    public void startInteractiveChoice(Player player, String stage, String[] options) {
        if (options.length == 0) return;
        InteractiveChoice choice = new InteractiveChoice(stage, options);
        activeChoices.put(player.getUniqueId(), choice);
        renderInteractiveChoice(player);
    }

    private void renderInteractiveChoice(Player player) {
        InteractiveChoice choice = activeChoices.get(player.getUniqueId());
        if (choice == null) return;
        
        StringBuilder title = new StringBuilder();
        // В Minecraft 1.20 Title и Subtitle нельзя двигать, но можно использовать пустые строки, чтобы текст не прыгал.
        // Чтобы сделать "две кнопки друг под другом", мы рендерим их в Subtitle, используя переносы строки.
        for (int i = 0; i < choice.options.length; i += 2) {
            boolean isSelected = (i / 2) == choice.selectedIndex;
            String text = choice.options[i + 1];
            
            if (isSelected) {
                title.append(ChatColor.YELLOW).append("▶ ").append(ChatColor.WHITE).append(text).append(ChatColor.YELLOW).append(" ◀");
            } else {
                title.append(ChatColor.DARK_GRAY).append("  ").append(text).append("  ");
            }
            if (i < choice.options.length - 2) {
                title.append("\n"); // Перенос строки (в Title/Subtitle работает на Paper)
            }
        }
        
        // Показываем заголовок (пустой Title, и многострочный Subtitle)
        player.sendTitle(" ", title.toString(), 0, 100, 0);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 2.0f);
    }

    public void handleChoiceScroll(Player player, int direction) {
        InteractiveChoice choice = activeChoices.get(player.getUniqueId());
        if (choice == null) return;
        
        int maxIndex = (choice.options.length / 2) - 1;
        
        if (direction > 0) {
            choice.selectedIndex--;
            if (choice.selectedIndex < 0) choice.selectedIndex = maxIndex;
        } else {
            choice.selectedIndex++;
            if (choice.selectedIndex > maxIndex) choice.selectedIndex = 0;
        }
        renderInteractiveChoice(player);
    }

    public void handleChoiceSelect(Player player) {
        InteractiveChoice choice = activeChoices.remove(player.getUniqueId());
        if (choice == null) return;
        
        player.sendTitle(" ", " ", 0, 1, 0); // Очищаем экран
        
        String choiceId = choice.options[choice.selectedIndex * 2];
        plugin.getDialogManager().handleChoice(player, choice.stage, choiceId);
    }

    public boolean hasActiveChoice(UUID uuid) {
        return activeChoices.containsKey(uuid);
    }

    private void sendThought(Player p, String text) {
        p.sendMessage(ChatColor.GRAY.toString() + ChatColor.ITALIC + "* " + text + " *");
    }
    private void sendSelf(Player p, String text) {
        p.sendMessage(ChatColor.WHITE.toString() + ChatColor.BOLD + "Ты: "
                + ChatColor.RESET + ChatColor.WHITE + text);
        plugin.getDialogManager().playTypewriter(p, "Ты", text);
    }
    private void sendNpc(Player p, String name, String text) {
        p.sendMessage(ChatColor.AQUA.toString() + ChatColor.BOLD + name + ": "
                + ChatColor.RESET + ChatColor.WHITE + text);
        plugin.getDialogManager().playTypewriter(p, name, text);
    }
    private void sendBar(Player p, String text) {
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(text));
    }

    public void resetPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        inProlog.remove(uuid);
        completedProlog.remove(uuid);
        canStand.remove(uuid);
        freeMove.remove(uuid);
        cameraLock.remove(uuid);
        inDialog.remove(uuid);
        metStranger.remove(uuid);
        hasNausea.remove(uuid);
        waitingPotion.remove(uuid);
        
        org.bukkit.scheduler.BukkitTask timer = potionTimers.remove(uuid);
        if (timer != null) timer.cancel();
        
        cleanupPlayer(player);
        
        java.util.List<String> done = plugin.getConfig().getStringList("completed_prolog");
        done.remove(uuid.toString());
        plugin.getConfig().set("completed_prolog", done);
        plugin.saveConfig();
        
        plugin.getProgressManager().setPhase(uuid, "NONE");
    }

    public boolean isInProlog(UUID uuid)          { return inProlog.contains(uuid); }
    public boolean hasCompleted(UUID uuid)         { return completedProlog.contains(uuid); }
    public void    forceComplete(UUID uuid)        { completedProlog.add(uuid);
        plugin.getProgressManager().setPhase(uuid, "COMPLETED"); inProlog.remove(uuid); }
    public boolean canStand(UUID uuid)           { return canStand.contains(uuid); }
    public boolean isInDialog(UUID uuid)         { return inDialog.contains(uuid); }
    public boolean hasNausea(UUID uuid)          { return hasNausea.contains(uuid); }
    public boolean isWaitingPotion(UUID uuid)    { return waitingPotion.contains(uuid); }

    public void resetProlog(UUID uuid) {
        ArmorStand arrow = arrowStands.remove(uuid);
        if (arrow != null) arrow.remove();
        BukkitTask timer = potionTimers.remove(uuid);
        if (timer != null) timer.cancel();



        // Убираем банку/зелье из инвентаря если есть
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) {
            org.bukkit.inventory.ItemStack inHand = p.getInventory().getItemInMainHand();
            if (inHand.getType() == org.bukkit.Material.POTION
                    || inHand.getType() == org.bukkit.Material.GLASS_BOTTLE) {
                p.getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(org.bukkit.Material.AIR));
            }
        }

        inProlog.remove(uuid);
        completedProlog.remove(uuid);
        canStand.remove(uuid);
        freeMove.remove(uuid);
        cameraLock.remove(uuid);
        inDialog.remove(uuid);
        metStranger.remove(uuid);
        hasNausea.remove(uuid);
        waitingPotion.remove(uuid);
    }
}
