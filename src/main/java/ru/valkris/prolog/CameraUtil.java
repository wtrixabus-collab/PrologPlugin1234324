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

    public void playCinematic(Player player, java.util.List<Location> points, int durationTicks, Runnable onFinish) {
        if (points.size() < 2) {
            if (onFinish != null) onFinish.run();
            return;
        }

        // Подготавливаем точки для Catmull-Rom
        java.util.List<Location> p = new java.util.ArrayList<>();
        p.add(points.get(0)); // P0 (виртуальная)
        p.addAll(points);
        p.add(points.get(points.size() - 1)); // Pn (виртуальная)

        // Подготавливаем углы, чтобы не было резких разворотов на 360 градусов
        float[] yaws = new float[p.size()];
        yaws[0] = p.get(0).getYaw();
        for(int i = 1; i < p.size(); i++) {
            float prev = yaws[i-1];
            float curr = p.get(i).getYaw();
            while(curr - prev > 180) curr -= 360;
            while(curr - prev < -180) curr += 360;
            yaws[i] = curr;
        }

        // Включаем полет, чтобы клиент не применял гравитацию (убирает дергание)
        boolean wasAllowFlight = player.getAllowFlight();
        boolean wasFlying = player.isFlying();
        player.setAllowFlight(true);
        player.setFlying(true);

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (!player.isOnline()) { cancel(); return; }

                step++;
                float t = (float) step / durationTicks;
                if (t > 1.0f) t = 1.0f;

                // Плавность (ease-in-out)
                float s = t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;

                float totalSegments = points.size() - 1;
                float segmentT = s * totalSegments;
                int index = (int) segmentT;
                if (index >= points.size() - 1) {
                    index = points.size() - 2;
                    segmentT = totalSegments;
                }
                float localT = segmentT - index;

                Location p0 = p.get(index);
                Location p1 = p.get(index + 1);
                Location p2 = p.get(index + 2);
                Location p3 = p.get(index + 3);

                double x = catmullRom(localT, p0.getX(), p1.getX(), p2.getX(), p3.getX());
                double y = catmullRom(localT, p0.getY(), p1.getY(), p2.getY(), p3.getY());
                double z = catmullRom(localT, p0.getZ(), p1.getZ(), p2.getZ(), p3.getZ());
                
                float yaw = (float) catmullRom(localT, yaws[index], yaws[index+1], yaws[index+2], yaws[index+3]);
                float pitch = (float) catmullRom(localT, p0.getPitch(), p1.getPitch(), p2.getPitch(), p3.getPitch());

                Location frame = new Location(p1.getWorld(), x, y, z, yaw, pitch);
                sendPositionPacket(player, frame);

                if (step >= durationTicks) {
                    player.setFlying(wasFlying);
                    player.setAllowFlight(wasAllowFlight);
                    if (onFinish != null) onFinish.run();
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    }

    private double catmullRom(float t, double p0, double p1, double p2, double p3) {
        return 0.5 * (
                (2 * p1) +
                (-p0 + p2) * t +
                (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t +
                (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t
        );
    }

    private void sendPositionPacket(Player player, Location loc) {
        try {
            PacketContainer packet = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.POSITION);
            packet.getDoubles().write(0, loc.getX()).write(1, loc.getY()).write(2, loc.getZ());
            packet.getFloat().write(0, loc.getYaw()).write(1, loc.getPitch());
            packet.getIntegers().write(0, 0); // Абсолютные координаты (flags = 0)
            // Teleport ID = 0 (уже не нужен для зрителей так строго, но можно поставить 0)
            
            ProtocolLibrary.getProtocolManager().sendServerPacket(player, packet);
        } catch (Exception e) {
            player.teleport(loc);
        }
    }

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
