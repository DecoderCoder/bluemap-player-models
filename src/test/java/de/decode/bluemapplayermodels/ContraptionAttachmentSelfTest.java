package de.decode.bluemapplayermodels;

public final class ContraptionAttachmentSelfTest {
    public static void main(String[] args) {
        double[] origin = {10.5, 64.5, -3.5};
        double[] identityX = {1, 0, 0};
        double[] identityY = {0, 1, 0};
        double[] identityZ = {0, 0, 1};

        ContraptionAttachment unrotated = ContraptionAttachment.relative(
            "create_contraptions/minecraft/overworld/a", origin, identityX, identityY, identityZ,
            11, 64, -4, 30
        );
        requireOffset(unrotated, 0.5, -0.5, -0.5, "unrotated offset is wrong");
        require(unrotated.yaw() == 30, "unrotated yaw is wrong");
        require(ContraptionAttachment.objectYaw(identityX, identityZ) == 0, "identity yaw is not 0");

        // Right-handed 90 degree turn about Y: x -> (0, 0, -1), z -> (1, 0, 0).
        double[] turnedX = {0, 0, -1};
        double[] turnedZ = {1, 0, 0};
        require(near(ContraptionAttachment.objectYaw(turnedX, turnedZ), -90), "turned yaw is wrong");
        ContraptionAttachment turned = ContraptionAttachment.relative(
            "id", origin, turnedX, identityY, turnedZ, 12.5, 65.5, -3.5, 0
        );
        requireOffset(turned, 0, 1, 2, "turned offset is not in the object's frame");
        require(near(turned.yaw(), 90), "turned relative yaw is wrong");
        require(near(rotate(turnedX, identityY, turnedZ, turned.offset())[0] + origin[0], 12.5),
            "turned offset does not rotate back to the entity");

        double[] pitchedX = {1, 0, 0};
        double[] pitchedY = {0, 0, 1};
        double[] pitchedZ = {0, -1, 0};
        require(near(ContraptionAttachment.objectYaw(pitchedX, pitchedZ), 0),
            "vertical +Z did not fall back to the +X axis");

        ContraptionAttachment mounted = ContraptionAttachment.relativeToYaw(
            "boat", origin, 90, 9.5, 64.25, -3.5, 120
        );
        requireOffset(mounted, 0, -0.25, 1, "rider ahead of a west-facing vehicle is not at +Z");
        require(near(mounted.yaw(), 30), "mounted relative yaw is wrong");

        require(ContraptionAttachment.wrapDegrees(190) == -170, "wrap above 180 is wrong");
        require(ContraptionAttachment.wrapDegrees(-180) == -180, "wrap of -180 is wrong");
        require(ContraptionAttachment.wrapDegrees(540) == -180, "wrap of 540 is wrong");
        System.out.println("ContraptionAttachment self-test passed");
    }

    private static double[] rotate(double[] x, double[] y, double[] z, double[] v) {
        return new double[] {
            x[0] * v[0] + y[0] * v[1] + z[0] * v[2],
            x[1] * v[0] + y[1] * v[1] + z[1] * v[2],
            x[2] * v[0] + y[2] * v[1] + z[2] * v[2]
        };
    }

    private static void requireOffset(ContraptionAttachment attachment, double x, double y, double z, String message) {
        double[] offset = attachment.offset();
        require(near(offset[0], x) && near(offset[1], y) && near(offset[2], z), message);
    }

    private static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-6;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
