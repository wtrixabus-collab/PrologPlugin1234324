package ru.valkris.prolog;

import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.*;

import java.util.UUID;

public class PrologListener implements Listener {
    
    @EventHandler
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent event) {
        // Очистка старых персистентных голограмм в чанке
        for (org.bukkit.entity.Entity e : event.getChunk().getEntities()) {
            if (e instanceof org.bukkit.entity.ArmorStand) {
                org.bukkit.entity.ArmorStand stand = (org.bukkit.entity.ArmorStand) e;
                if (stand.getCustomName() != null) {
                    String name = org.bukkit.ChatColor.stripColor(stand.getCustomName());
                    if (name.contains("Wynas") || name.contains("Незнакомец") ||
                    name.contains("▼") || name.contains("Копай здесь") || name.contains("Ржавая кирка")) {
                        // Удаляем только если это не активная локальная голограмма текущего онлайна
                        // Но так как активные голограммы setPersistent(false),
                        // а багнутые старые сохранены в мире, мы можем проверить это:
                        if (stand.isPersistent()) {
                            // Чтобы случайно не удалить нужные, лучше просто удалять все невидимые квестовые
                            // Активные стенды тоже невидимые, но они хранятся в мапах.
                            // Проще всего: если он есть, пусть удаляется. Активные переспавнятся.
                            boolean isActive = false;
                            for (java.util.Map<Integer, org.bukkit.entity.ArmorStand> map : plugin.getPrologManager().npcNameStands.values()) {
                                if (map.containsValue(stand)) isActive = true;
                            }
                            if (!isActive) stand.remove();
                        }
                    }
                    } else if (stand.isInvisible() && stand.isSmall() && stand.isMarker() && !stand.hasGravity()) {
                    if (stand.isPersistent()) stand.remove();
                }
                } else if (e instanceof org.bukkit.entity.BlockDisplay) {
                if ("PrologSecretGlow".equals(e.getCustomName()) && e.isPersistent()) {
                    e.remove();
                }
            }
        }
    }
    
    
    @EventHandler
    public void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.PAPER &&
        event.getCurrentItem().hasItemMeta() && event.getCurrentItem().getItemMeta().getDisplayName().contains("Меню")) {
            event.setCancelled(true);
        }
    }
    
    
    private final PrologPlugin plugin;
    
    public PrologListener(PrologPlugin plugin) {
        this.plugin = plugin;
    }
    
    // ==============================
    //   ВХОД НА СЕРВЕР
    // ==============================
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        
        // Задержка скрытия локальных стендов, чтобы клиент успел их прогрузить
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.getExploreManager().hideAllLocalArmorStandsFrom(player);
                plugin.getPrologManager().hideAllLocalArmorStandsFrom(player);
            }
        }, 15L);
        
        plugin.getProgressManager().restoreProgress(player);
    }
    
    // ==============================
    //   ЕДИНЫЙ ОБРАБОТЧИК ДВИЖЕНИЯ
    //   Один метод — нет конфликтов между двумя EventHandler
    //   Приоритет HIGHEST — срабатывает первым
    // ==============================
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        PrologManager pm = plugin.getPrologManager();
        
        if (!pm.isInProlog(uuid)) return;
        
        Location from = event.getFrom();
        Location to   = event.getTo();
        if (to == null) return;
        
        boolean movedXZ = from.getBlockX() != to.getBlockX()
        || from.getBlockZ() != to.getBlockZ();
        boolean movedY  = to.getY() > from.getY() + 0.05;
        
        // 1. Проверяем прыжок (встать) — только если canStand
        if (movedY && pm.canStand(uuid)) {
            pm.onPlayerJump(player);
            // После прыжка — блокируем XZ движение (камера ещё не закончила)
            if (movedXZ) {
                Location blocked = from.clone();
                blocked.setYaw(to.getYaw());
                blocked.setPitch(to.getPitch());
                event.setTo(blocked);
            }
            return;
        }
        
        // 2. Блокируем XZ движение если нужно
        if (pm.shouldBlockMovement(player)) {
            if (movedXZ || (to.getY() < from.getY() - 0.1)) {
                Location blocked = from.clone();
                blocked.setYaw(to.getYaw());
                blocked.setPitch(to.getPitch());
                event.setTo(blocked);
            }
        }
    }
    
    // ==============================
    //   ПКМ ПО NPC
    // ==============================
    @EventHandler
    public void onNPCRightClick(net.citizensnpcs.api.event.NPCRightClickEvent event) {
        Player player = event.getClicker();
        UUID uuid = player.getUniqueId();
        PrologManager pm = plugin.getPrologManager();
        ExploreManager em = plugin.getExploreManager();
        net.citizensnpcs.api.npc.NPC npc = event.getNPC();

        int strangerId = plugin.getConfig().getInt("npc.stranger_id", 1);
        int elderId    = plugin.getConfig().getInt("npc.elder_id", 2);
        
        if (pm.isInDialog(uuid)) return;

        String phase = plugin.getProgressManager().getPhase(uuid);

        if (npc.getId() == strangerId) {
            if (phase.equals("START")) {
                pm.startNPCDialog(player, "stranger");
            } else if (phase.equals("NONE") || phase.equals("COMPLETED")) {
                // Игнорируем
            } else {
                player.sendMessage(org.bukkit.ChatColor.GRAY.toString() + org.bukkit.ChatColor.ITALIC + "* Он не хочет сейчас разговаривать. *");
            }
            return;
        }

        if (npc.getId() == elderId) {
            switch (phase) {
                case "GO_TO_ELDER":
                    pm.startNPCDialog(player, "elder");
                    break;
                case "WAIT_POTION":
                    player.sendMessage(org.bukkit.ChatColor.GRAY.toString() + org.bukkit.ChatColor.ITALIC + "* Выпей зелье, пока не стало хуже... *");
                    break;
                case "EXPLORE":
                    if (!em.isExploreComplete(uuid)) {
                        player.sendMessage(org.bukkit.ChatColor.GRAY.toString() + org.bukkit.ChatColor.ITALIC + "* Сначала осмотри лагерь... *");
                    } else {
                        em.cleanupPlayer(uuid);
                        pm.startFinalElderDialog(player);
                    }
                    break;
                case "DIG":
                    player.sendMessage(org.bukkit.ChatColor.GRAY.toString() + org.bukkit.ChatColor.ITALIC + "* Сначала принеси то, что нашёл под дёрном... *");
                    break;
                case "HAS_PICKAXE":
                    em.cleanupPlayer(uuid);
                    pm.startPickaxeElderDialog(player);
                    break;
                case "MINE_CRYSTALS":
                    player.sendMessage(org.bukkit.ChatColor.GRAY.toString() + org.bukkit.ChatColor.ITALIC + "* Собери 5 электро руд... *");
                    break;
                case "CRYSTALS_COLLECTED":
                    pm.startVictoryElderDialog(player);
                    break;
                case "HAS_DYNAMITE":
                    player.sendMessage(org.bukkit.ChatColor.GRAY.toString() + org.bukkit.ChatColor.ITALIC + "* Пора взорвать барьер... *");
                    break;
            }
        }
    }
    
    // ==============================
    //   ВЫХОД
    // ==============================
    @EventHandler
    public void onConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        PrologManager pm = plugin.getPrologManager();
        
        if (!pm.isInProlog(uuid) || !pm.isWaitingPotion(uuid)) return;
        if (event.getItem().getType() != Material.POTION) return;
        
        plugin.getServer().getScheduler().runTaskLater(plugin,
        () -> pm.onPotionDrank(player), 5L);
    }
    
    // ==============================
    //   ОСМОТР ОБЪЕКТОВ (ПКМ рядом с фонарём/черепом)
    // ==============================
    // ==============================
    //   ИНТЕРАКТИВНЫЙ ВЫБОР ДИАЛОГА (КОЛЕСИКО МЫШИ)
    // ==============================
    @EventHandler
    public void onItemChange(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (plugin.getPrologManager().hasActiveChoice(player.getUniqueId())) {
            event.setCancelled(true);
            
            int oldSlot = event.getPreviousSlot();
            int newSlot = event.getNewSlot();
            
            // Вычисляем направление прокрутки колесика
            int diff = newSlot - oldSlot;
            if (diff == 8) diff = -1; // Перескок с 8 на 0
            if (diff == -8) diff = 1; // Перескок с 0 на 8
            
            plugin.getPrologManager().handleChoiceScroll(player, diff);
        }
    }

    // ==============================
    //   ВЫБОР (ЛКМ ИЛИ ПКМ ПО ВОЗДУХУ)
    // ==============================
    @EventHandler
    public void onChoiceClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (plugin.getPrologManager().hasActiveChoice(player.getUniqueId())) {
            event.setCancelled(true);
            if (event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_AIR || 
                event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK ||
                event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_AIR ||
                event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
                
                plugin.getPrologManager().handleChoiceSelect(player);
            }
            return; // Чтобы не отрабатывала логика секреток во время диалога
        }
        
        // ... остальной код onInteract ...
        if (event.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND) return;
        
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        ExploreManager em = plugin.getExploreManager();
        
        // Обработка секреток (ЛКМ / ПКМ)
        if (event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK) {
            org.bukkit.block.Block clicked = event.getClickedBlock();
            if (clicked != null) {
                if (plugin.getSecretManager().onInteract(player, clicked)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        
        // Запрещаем взаимодействие в тюрьме
        if (plugin.getProgressManager().getPhase(uuid).equals("JAIL")) {
            event.setCancelled(true);
            return;
        }

        // Клик ЛКМ по блокам и воздуху (для фейк-блоков)
        if (event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK || event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_AIR) {
            org.bukkit.block.Block clicked = event.getClickedBlock();
            Location loc = clicked != null ? clicked.getLocation() : (player.getTargetBlockExact(4) != null ? player.getTargetBlockExact(4).getLocation() : null);
            
            if (loc != null) {
                if (em.isInDigQuest(uuid) && clicked != null && em.onDirtDamage(player, clicked)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        // Обработка клика по сундуку под дерном
        if (em.isDigComplete(uuid) && !em.hasPickaxe(uuid) && event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            org.bukkit.block.Block clicked = event.getClickedBlock();
            Location digLoc = em.getDigLocation();
            if (clicked != null && digLoc != null) {
                // Если кликнул по дерну (который локально воздух) или по самому сундуку
                if ((clicked.getX() == digLoc.getBlockX() && clicked.getY() == digLoc.getBlockY() && clicked.getZ() == digLoc.getBlockZ()) ||
                (clicked.getType() == Material.CHEST)) {
                    event.setCancelled(true);
                    
                    // Повторно отправляем локальный пакет воздуха, чтобы дерн не возвращался
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        plugin.getPacketManager().setBlockLocal(player, digLoc, Material.AIR);
                    }, 1L);
                    
                    // Открываем сундук принудительно
                    org.bukkit.block.Block chestBlock = em.getDigChestBlock();
                    if (chestBlock != null && chestBlock.getState() instanceof org.bukkit.block.Chest) {
                        org.bukkit.block.Chest chest = (org.bukkit.block.Chest) chestBlock.getState();
                        player.openInventory(chest.getInventory());
                    }
                    return;
                }
            }
        }

        if (!em.isInExplore(uuid)) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
        && event.getAction() != Action.RIGHT_CLICK_AIR) return;

        // Проверяем близость к объекту
        String obj = em.getNearbyObject(player.getLocation());
        if (obj == null) return;

        event.setCancelled(true);
        em.tryInteract(player, obj);
    }

// ==============================
//   НПС СТАРЕЙШИНА В ФАЗЕ ОСМОТРА
//   Если осмотр не завершён — нельзя говорить
// ==============================
// (обработка в onNPCRightClick ниже)

// ==============================
//   БЛОКИРОВКА ЛОМКИ В ПРОЛОГЕ
// ==============================
@EventHandler(priority = EventPriority.HIGHEST)
public void onBlockBreak(BlockBreakEvent event) {
    Player player = event.getPlayer();
    UUID uuid = player.getUniqueId();
    PrologManager pm = plugin.getPrologManager();
    ExploreManager em = plugin.getExploreManager();
    
    // Квест кристаллов (добыча)
    if (plugin.getProgressManager().getPhase(uuid).equals("MINE_CRYSTALS")) {
        if (plugin.getCrystalManager().isCrystal(event.getBlock().getLocation())) {
            plugin.getCrystalManager().tryMineCrystal(player, event.getBlock().getLocation());
            event.setCancelled(true);
            return;
        }
    }
    
    // Квест раскопки — блок уже убирается в onBlockDamage, здесь только отменяем
    if (em.isInDigQuest(uuid)) {
        event.setCancelled(true);
        return;
    }
    
    // В прологе — запрещаем всё остальное
    if (pm.isInProlog(uuid)) {
        event.setCancelled(true);
    }
}

// ==============================
//   КОПАНИЕ ДЁРНА И КРИСТАЛЛОВ
// ==============================
@EventHandler(priority = EventPriority.HIGHEST)
public void onBlockDamage(BlockDamageEvent event) {
    Player player = event.getPlayer();
    UUID uuid = player.getUniqueId();
    PrologManager pm = plugin.getPrologManager();
    ExploreManager em = plugin.getExploreManager();
    
    // Квест раскопки — не зависит от isInProlog!
    if (em.isInDigQuest(uuid)) {
        em.onDirtDamage(player, event.getBlock());
        event.setCancelled(true);
        return;
    }
    
    // В прологе — блокируем все анимации копания
    if (pm.isInProlog(uuid)) {
        // Если это кристалл и игрок на фазе кристаллов — разрешаем копать (не отменяем ивент)
        if (plugin.getProgressManager().getPhase(uuid).equals("MINE_CRYSTALS") && plugin.getCrystalManager().isCrystal(event.getBlock().getLocation())) {
            return;
        }
        
        event.setCancelled(true);
    }
}

// ==============================
//   ОТКРЫТИЕ СУНДУКА — ВЫДАЁМ КИРКУ
// ==============================
@EventHandler
public void onInventoryOpen(InventoryOpenEvent event) {
    if (!(event.getPlayer() instanceof Player)) return;
    Player player = (Player) event.getPlayer();
    if (event.getInventory().getType() != InventoryType.CHEST) return;
    plugin.getExploreManager().onChestOpen(player);
}



// ==============================
//   БЛОКИРОВКА УРОНА И ГОЛОДА
// ==============================
@EventHandler
public void onDamage(EntityDamageEvent event) {
    if (!(event.getEntity() instanceof Player)) return;
    if (plugin.getPrologManager().isInProlog(((Player) event.getEntity()).getUniqueId()))
    event.setCancelled(true);
}

@EventHandler
public void onHunger(FoodLevelChangeEvent event) {
    if (!(event.getEntity() instanceof Player)) return;
    if (plugin.getPrologManager().isInProlog(((Player) event.getEntity()).getUniqueId()))
    event.setCancelled(true);
}

// ==============================
@EventHandler
public void onDropQuestItem(org.bukkit.event.player.PlayerDropItemEvent event) {
    Player player = event.getPlayer();
    String phase = plugin.getProgressManager().getPhase(player.getUniqueId());
    
    if (plugin.getPrologManager().isInProlog(player.getUniqueId()) || phase.equals("MINE_CRYSTALS") || phase.equals("CRYSTALS_COLLECTED")) {
        org.bukkit.Material type = event.getItemDrop().getItemStack().getType();
        if (type == org.bukkit.Material.POTION || type == org.bukkit.Material.GLASS_BOTTLE || type == org.bukkit.Material.IRON_PICKAXE) {
            event.setCancelled(true);
        } else if (type == org.bukkit.Material.AMETHYST_SHARD) {
            event.setCancelled(true); // Всегда отменяем, чтобы реальный предмет не выпал
            
            if (phase.equals("CRYSTALS_COLLECTED")) {
                player.sendMessage(org.bukkit.ChatColor.RED + "Кирка сломана! Если выбросить кристаллы, тебе нечем будет их добыть заново.");
            } else if (phase.equals("MINE_CRYSTALS")) {
                plugin.getCrystalManager().throwCrystal(player);
            }
        }
    }
}

// ==============================
//   ВЫХОД
// ==============================
@EventHandler
public void onQuit(PlayerQuitEvent event) {
    Player player = event.getPlayer();
    plugin.getDialogManager().removePlayer(player.getUniqueId());
    plugin.getPacketManager().cleanupPlayer(player);
    plugin.getPrologManager().cleanupPlayer(player);
    plugin.getSecretManager().cleanupPlayer(player);
    plugin.getCrystalManager().cleanupPlayer(player);
}
}
