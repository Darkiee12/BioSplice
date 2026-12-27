package dev.biosplice.domain.eggchamber;

public record BlockCoord(int x, int y, int z) {
    public BlockCoord above(int dy) {
        return new BlockCoord(x, y + dy, z);
    }

    public double distanceSquaredTo(BlockCoord other) {
        double dx = x - other.x;
        double dy = y - other.y;
        double dz = z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
