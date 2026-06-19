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

    public PacketManager(PrologPlugin plugin) {
        this.plugin = plugin;
        this.pm = ProtocolLibrary.getProtocolManager();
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
        try {
            PacketContainer packet = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            packet.getIntegers().write(0, entity.getEntityId());

            List<WrappedDataValue> dataValues = new ArrayList<>();
            // Index 2 = custom name (Optional<Component>)
            WrappedChatComponent component = WrappedChatComponent.fromText(name);
            dataValues.add(new WrappedDataValue(2,
                    WrappedDataWatcher.Registry.getChatComponentSerializer(true),
                    com.google.gson.JsonParser.parseString(component.getJson())));
            // Index 3 = custom name visible (boolean)
            dataValues.add(new WrappedDataValue(3,
                    WrappedDataWatcher.Registry.get(Boolean.class), true));

            packet.getDataValueCollectionModifier().write(0, dataValues);
            pm.sendServerPacket(player, packet);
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
        restoreAllBlocks(player);
        hiddenBlocks.remove(player.getUniqueId());
        fakeEntities.remove(player.getUniqueId());
    }
}
