package pl.generatory;

import org.bukkit.Location;

/** Zaznaczenie admina (różdżka) + wybrany typ generatora. */
public class Selection {
    public Location p1, p2;
    public String type;

    public boolean complete() {
        return p1 != null && p2 != null && p1.getWorld() != null && p1.getWorld().equals(p2.getWorld());
    }

    public long volume() {
        if (!complete()) return 0;
        long dx = Math.abs(p1.getBlockX() - p2.getBlockX()) + 1;
        long dy = Math.abs(p1.getBlockY() - p2.getBlockY()) + 1;
        long dz = Math.abs(p1.getBlockZ() - p2.getBlockZ()) + 1;
        return dx * dy * dz;
    }
}
