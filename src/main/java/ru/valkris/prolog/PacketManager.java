package ru.valkris.prolog;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.wrappers.*;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.events.ListenerPriority;

/**
 * Все изменения мира — локально через ProtocolLib.
 * Реальный мир НЕ меняется, только клиент конкретного игрока.
 */
public class PacketManager {

    private final PrologPlugin plugin;
    private final ProtocolManager pm;

    // Локально скрытые блоки: UUID игрока → список локаций
    private final Map<UUID, List<Location>> hiddenBlocks = new HashMap<>();
    // Локально спавнутые фейк-сущности: UUID игрока → список entity ID
    private final Map<UUID, List<Integer>> fakeEntities = new HashMap<>();

    private int fakeEntityIdCounter = 100000; // уникальные ID для фейк-сущностей


    // Кастомные имена сущностей: UUID игрока -> (Entity ID -> Имя)
    private final Map<UUID, Map<Integer, String>> customNames = new HashMap<>();

    public PacketManager(PrologPlugin plugin) {
        this.plugin = plugin;
        this.pm = ProtocolLibrary.getProtocolManager();

        // Перехватываем пакеты метаданных, чтобы подменять имя при спавне/обновлении
        pm.addPacketListener(new PacketAdapter(plugin, ListenerPriority.NORMAL, PacketType.Play.Server.ENTITY_METADATA) {
            @Override
            public void onPacketSending(PacketEvent event) {
                Player player = event.getPlayer();
                Map<Integer, String> names = customNames.get(player.getUniqueId());
                if (names == null || names.isEmpty()) return;

                int entityId = event.getPacket().getIntegers().read(0);
                if (names.containsKey(entityId)) {
                    String customName = names.get(entityId);
                    
                    // Клонируем пакет, чтобы не изменить его для всех
                    PacketContainer cloned = event.getPacket().deepClone();
                    List<WrappedDataValue> originalDataValues = cloned.getDataValueCollectionModifier().read(0);
                    List<WrappedDataValue> dataValues = new ArrayList<>(originalDataValues);
                    
                    boolean foundName = false;
                    boolean foundVisible = false;
                    
                    for (int i = 0; i < dataValues.size(); i++) {
                        WrappedDataValue value = dataValues.get(i);
                        if (value.getIndex() == 2) {
                            WrappedChatComponent component = WrappedChatComponent.fromText(customName);
                            // Создаем новый WrappedDataValue, так как сеттер может быть недоступен
                            dataValues.set(i, new WrappedDataValue(2, WrappedDataWatcher.Registry.getChatComponentSerializer(true), Optional.of(component.getHandle())));
                            foundName = true;
                        } else if (value.getIndex() == 3) {
                            dataValues.set(i, new WrappedDataValue(3, WrappedDataWatcher.Registry.get(Boolean.class), true));
                            foundVisible = true;
                        }
                    }
                    
                    // Если их изначально не было в метадате (например, NPC без имени), добавляем
                    if (!foundName) {
                        WrappedChatComponent component = WrappedChatComponent.fromText(customName);
                        dataValues.add(new WrappedDataValue(2, WrappedDataWatcher.Registry.getChatComponentSerializer(true), Optional.of(component.getHandle())));
                    }
                    if (!foundVisible) {
                        dataValues.add(new WrappedDataValue(3, WrappedDataWatcher.Registry.get(Boolean.class), true));
                    }
                    
                    cloned.getDataValueCollectionModifier().write(0, dataValues);
                    event.setPacket(cloned);
                }
            }
        });
    }

    // ==============================
    //   БЛОК — ЛОКАЛЬНОЕ ИЗМЕНЕНИЕ
    //   Показываем игроку другой блок без изменения реального мира
    // ==============================
    public void setBlockLocal(Player player, Location loc, Material material) {
        try {
            WrappedBlockData blockData = WrappedBlockData.createData(material);
            PacketContainer packet = pm.createPacket(PacketType.Play.Server.BLOCK_CHANGE);

            packet.getBlockPositionModifier().write(0,
                    new BlockPosition(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
            packet.getBlockData().write(0, blockData);

            pm.sendServerPacket(player, packet);

            hiddenBlocks.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>()).add(loc.clone());

        } catch (Exception e) {
            plugin.getLogger().warning("[PacketManager] setBlockLocal error: " + e.getMessage());
        }
    }

    public void restoreBlock(Player player, Location loc) {
        try {
            WrappedBlockData realData = WrappedBlockData.createData(
                    loc.getWorld().getBlockAt(loc).getBlockData());
            PacketContainer packet = pm.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            packet.getBlockPositionModifier().write(0,
                    new BlockPosition(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
            packet.getBlockData().write(0, realData);
            pm.sendServerPacket(player, packet);
        } catch (Exception e) {
            plugin.getLogger().warning("[PacketManager] restoreBlock error: " + e.getMessage());
        }
    }

    // Восстановить все скрытые блоки для игрока
    public void restoreAllBlocks(Player player) {
        List<Location> blocks = hiddenBlocks.remove(player.getUniqueId());
        if (blocks == null) return;
        for (Location loc : blocks) restoreBlock(player, loc);
    }

    // ==============================
    //   GLOW — ЛОКАЛЬНАЯ ОБВОДКА НА ENTITY
    //   Только этот игрок видит обводку
    // ==============================
    public void setGlowingLocal(Player player, Entity entity, boolean glowing) {
        try {
            // Пакет ENTITY_METADATA — меняем флаги сущности
            PacketContainer packet = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            packet.getIntegers().write(0, entity.getEntityId());

            // Флаг 0x40 = glowing
            byte flags = glowing ? (byte) 0x40 : (byte) 0x00;
            List<WrappedDataValue> dataValues = new ArrayList<>();
            dataValues.add(new WrappedDataValue(0,
                    WrappedDataWatcher.Registry.get(Byte.class), flags));
            packet.getDataValueCollectionModifier().write(0, dataValues);

            pm.sendServerPacket(player, packet);
        } catch (Exception e) {
            // Fallback — если ProtocolLib API изменилось
            plugin.getLogger().warning("[PacketManager] setGlowingLocal error: " + e.getMessage());
        }
    }

    // ==============================
    //   ЛОКАЛЬНОЕ ИМЯ ENTITY (NPC)
    //   Только этот игрок видит новое имя
    // ==============================
    public void setEntityNameLocal(Player player, Entity entity, String name) {
        customNames.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>()).put(entity.getEntityId(), name);
        try {
            PacketContainer packet = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            packet.getIntegers().write(0, entity.getEntityId());

            List<WrappedDataValue> dataValues = new ArrayList<>();
            WrappedChatComponent component = WrappedChatComponent.fromText(name);
            dataValues.add(new WrappedDataValue(2, WrappedDataWatcher.Registry.getChatComponentSerializer(true), Optional.of(component.getHandle())));
            dataValues.add(new WrappedDataValue(3, WrappedDataWatcher.Registry.get(Boolean.class), true));

            packet.getDataValueCollectionModifier().write(0, dataValues);
            pm.sendServerPacket(player, packet);
            
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (player.isOnline() && entity.isValid()) {
                        try {
                            pm.sendServerPacket(player, packet);
                        } catch (Exception ignored) {}
                    }
                }
            }.runTaskLater(plugin, 10L);
            
        } catch (Exception e) {
            plugin.getLogger().warning("[PacketManager] setEntityNameLocal error: " + e.getMessage());
        }
    }

    // ==============================
    //   ЛОКАЛЬНЫЕ ЧАСТИЦЫ — только для одного игрока
    // ==============================
    public void spawnParticleLocal(Player player, Particle particle,
                                   Location loc, int count,
                                   double offsetX, double offsetY, double offsetZ, double speed) {
        player.spawnParticle(particle, loc, count,
                offsetX, offsetY, offsetZ, speed);
    }

    // ==============================
    //   ЛОКАЛЬНЫЙ ЭФФЕКТ ИСЧЕЗНОВЕНИЯ БЛОКА
    // ==============================
    public void disappearBlock(Player player, Location loc) {
        Location center = loc.clone().add(0.5, 0.5, 0.5);

        // Показываем игроку что блок стал AIR
        setBlockLocal(player, loc, Material.AIR);

        // Частицы исчезновения — локально
        player.spawnParticle(Particle.EXPLOSION_LARGE, center, 1, 0, 0, 0, 0);
        player.spawnParticle(Particle.SMOKE_LARGE,     center, 15, 0.2, 0.2, 0.2, 0.05);
        player.spawnParticle(Particle.FLASH,           center, 1,  0, 0, 0, 0);

        player.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 1.8f);
    }

    // ==============================
    //   ОЧИСТКА ПРИ ВЫХОДЕ / СТОПЕ
    // ==============================
    public void cleanupPlayer(Player player) {
        customNames.remove(player.getUniqueId());
        restoreAllBlocks(player);
        hiddenBlocks.remove(player.getUniqueId());
        fakeEntities.remove(player.getUniqueId());
    }
}
