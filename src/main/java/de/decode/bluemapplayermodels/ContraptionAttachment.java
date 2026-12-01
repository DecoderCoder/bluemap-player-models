package de.decode.bluemapplayermodels;

/**
 * An entity's pose relative to the thing that carries it - a BlueMap3D object or the
 * entity it rides - so the browser can place it on the carrier's rendered transform:
 * {@code world = position + rotation * offset} and {@code yaw = objectYaw(rotation) + yaw}.
 *
 * @param id BlueMap3D feed id of the object, or the UUID of the ridden entity
 * @param offset entity position minus object position, in the object's local frame
 * @param yaw entity yaw minus the object's yaw, in degrees within [-180, 180)
 */
record ContraptionAttachment(String id, double[] offset, float yaw) {
    private static final double PRECISION = 10_000;
    private static final double MIN_HORIZONTAL = 1.0E-3;

    /**
     * Expresses an entity pose in an object's frame. The axes are the images of the unit
     * x, y, and z vectors under the object's rotation, i.e. the columns of its matrix.
     */
    static ContraptionAttachment relative(
        String id,
        double[] origin,
        double[] xAxis,
        double[] yAxis,
        double[] zAxis,
        double x,
        double y,
        double z,
        float yaw
    ) {
        double dx = x - origin[0];
        double dy = y - origin[1];
        double dz = z - origin[2];
        double[] offset = {
            round(xAxis[0] * dx + xAxis[1] * dy + xAxis[2] * dz),
            round(yAxis[0] * dx + yAxis[1] * dy + yAxis[2] * dz),
            round(zAxis[0] * dx + zAxis[1] * dy + zAxis[2] * dz)
        };
        float relativeYaw = (float) wrapDegrees(yaw - objectYaw(xAxis, zAxis));
        return new ContraptionAttachment(id, offset, relativeYaw);
    }

    /** Expresses an entity pose in the frame of a carrier that is only turned by its Minecraft yaw. */
    static ContraptionAttachment relativeToYaw(
        String id,
        double[] origin,
        float carrierYaw,
        double x,
        double y,
        double z,
        float yaw
    ) {
        double radians = Math.toRadians(carrierYaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        return relative(
            id, origin, new double[] {cos, 0, sin}, new double[] {0, 1, 0}, new double[] {-sin, 0, cos},
            x, y, z, yaw
        );
    }

    /**
     * Minecraft yaw in degrees the rotated +Z axis faces, or the yaw implied by the rotated
     * +X axis when +Z points almost straight up or down. The browser uses the same rule.
     */
    static double objectYaw(double[] xAxis, double[] zAxis) {
        if (Math.hypot(zAxis[0], zAxis[2]) >= MIN_HORIZONTAL) {
            return Math.toDegrees(Math.atan2(-zAxis[0], zAxis[2]));
        }
        return Math.toDegrees(Math.atan2(xAxis[2], xAxis[0]));
    }

    static double wrapDegrees(double degrees) {
        double wrapped = degrees % 360;
        if (wrapped >= 180) {
            wrapped -= 360;
        } else if (wrapped < -180) {
            wrapped += 360;
        }
        return wrapped;
    }

    private static double round(double value) {
        return Math.round(value * PRECISION) / PRECISION;
    }
}
