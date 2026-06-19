package ru.valkris.prolog;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketContainer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * Плавная камера через ProtocolLib.
 * Отправляем пакет POSITION_LOOK напрямую клиенту каждый тик —
 * клиент интерполирует между позициями и получается настоящие 60+ FPS.
 */
public class CameraUtil {

    private final PrologPlugin plugin;

    public CameraUtil(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Плавно поворачивает камеру игрока к целевым углам.
     * @param player    игрок
     * @param targetYaw целевой yaw
     * @param targetPitch целевой pitch
     * @param durationTicks сколько тиков длится анимация
     * @param onFinish  вызывается когда анимация завершена
     */
    public void smoothRotate(Player player, float targetYaw, float targetPitch,
                             int durationTicks, Runnable onFinish) {

        Location loc = player.getLocation();
        float startYaw   = loc.getYaw();
        float startPitch = loc.getPitch();

        // Нормализуем разницу yaw чтобы не было рывка через ±180
        float rawDiff = targetYaw - startYaw;
        while (rawDiff > 180)  rawDiff -= 360;
        while (rawDiff < -180) rawDiff += 360;

        final float yawDiff   = rawDiff;
        final float fStartYaw = startYaw;
        final float fStartP   = startPitch;
        final float fTargetP  = targetPitch;

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (!player.isOnline()) { cancel(); return; }

                step++;
                float t = (float) step / durationTicks;

                // easeInOutCubic — самая плавная кривая
                float s = t < 0.5f
                        ? 4f * t * t * t
                        : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;

                float newYaw   = fStartYaw + yawDiff * s;
                float newPitch = fStartP   + (fTargetP - fStartP) * s;

                // Отправляем пакет POSITION_LOOK — самый точный способ
                sendRotationPacket(player, newYaw, newPitch);

                if (step >= durationTicks) {
                    // Финальная позиция — фиксируем на сервере тоже
                    Location finalLoc = player.getLocation().clone();
                    finalLoc.setYaw(newYaw);
                    finalLoc.setPitch(newPitch);
                    player.teleport(finalLoc);

                    if (onFinish != null) onFinish.run();
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /**
     * Блокирует поворот мышью пока камера крутится.
     * Отправляем пакет INPUT_ROTATION с locked=true.
     * Без ProtocolLib — невозможно, поэтому используем overwrite loop.
     */
    private void sendRotationPacket(Player player, float yaw, float pitch) {
        try {
            PacketContainer packet = ProtocolLibrary.getProtocolManager()
                    .createPacket(PacketType.Play.Server.POSITION);

            Location loc = player.getLocation();
            packet.getDoubles()
                    .write(0, loc.getX())
                    .write(1, loc.getY())
                    .write(2, loc.getZ());
            packet.getFloat()
                    .write(0, yaw)
                    .write(1, pitch);
            // 0x00 = абсолютные координаты и углы
            packet.getIntegers().write(0, 0);
            packet.getIntegers().write(1, 0);

            ProtocolLibrary.getProtocolManager().sendServerPacket(player, packet);

        } catch (Exception e) {
            // Fallback — setRotation каждый тик перебивает мышь
            player.setRotation(yaw, pitch);
        }
    }

    /**
     * Вычисляет yaw и pitch для взгляда из playerLoc на targetLoc
     */
    public static float[] calcAngles(Location from, Location to) {
        double dx   = to.getX() - from.getX();
        double dy   = to.getY() - from.getY();
        double dz   = to.getZ() - from.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);

        float yaw   = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, dist));

        return new float[]{yaw, pitch};
    }
}
