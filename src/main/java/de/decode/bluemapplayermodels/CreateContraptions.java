package de.decode.bluemapplayermodels;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Ties entities to the Create contraptions BlueMap3D draws, read through reflection so
 * Create is optional. Any missing class, member, or failed call disables the lookup for
 * the rest of the session and reports no attachment.
 *
 * <p>Object ids and poses follow BlueMap3D's {@code ContraptionProvider}: provider
 * {@code create_contraptions}, then {@code <dim ns>/<dim path>/<entity uuid>} for an
 * entity-path contraption or {@code <dim ns>/<dim path>/<train uuid>/<carriage index>} for a
 * train carriage. The pose is {@code getAnchorVec() + (0.5, 0.5, 0.5)} with the rotation
 * sampled from {@code applyRotation(v, 1)} on the unit axes.
 */
final class CreateContraptions {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PROVIDER = "create_contraptions";
    private static final String CONTRAPTION_CLASS =
        "com.simibubi.create.content.contraptions.AbstractContraptionEntity";
    private static final String CARRIAGE_CLASS =
        "com.simibubi.create.content.trains.entity.CarriageContraptionEntity";
    private static final Vec3 UNIT_X = new Vec3(1, 0, 0);
    private static final Vec3 UNIT_Y = new Vec3(0, 1, 0);
    private static final Vec3 UNIT_Z = new Vec3(0, 0, 1);
    private static final ClassValue<Kind> KINDS = new ClassValue<>() {
        @Override
        protected Kind computeValue(Class<?> type) {
            Kind kind = Kind.NONE;
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                String name = current.getName();
                if (name.equals(CARRIAGE_CLASS)) {
                    return Kind.CARRIAGE;
                }
                if (name.equals(CONTRAPTION_CLASS)) {
                    kind = Kind.CONTRAPTION;
                }
            }
            return kind;
        }
    };

    private static volatile Boolean available;
    private static Method anchor;
    private static Method rotation;
    private static Field trainId;
    private static Field carriageIndex;

    private CreateContraptions() {
    }

    /**
     * The attachment of an entity seated on a contraption or carrying one as a passenger,
     * or {@code null}. Call on the server thread.
     */
    static ContraptionAttachment attachment(Entity entity, float yaw) {
        if (Boolean.FALSE.equals(available)) {
            return null;
        }
        Entity vehicle = entity.getVehicle();
        Entity object = vehicle != null && kind(vehicle) != Kind.NONE ? vehicle : null;
        if (object == null && kind(entity) == Kind.NONE) {
            for (Entity passenger : entity.getPassengers()) {
                if (kind(passenger) == Kind.CONTRAPTION) {
                    object = passenger;
                    break;
                }
            }
        }
        if (object == null || !resolve(object)) {
            return null;
        }

        try {
            String id = objectId(object);
            if (id == null) {
                return null;
            }
            Vec3 origin = ((Vec3) anchor.invoke(object)).add(0.5, 0.5, 0.5);
            return ContraptionAttachment.relative(
                id,
                array(origin),
                array((Vec3) rotation.invoke(object, UNIT_X, 1f)),
                array((Vec3) rotation.invoke(object, UNIT_Y, 1f)),
                array((Vec3) rotation.invoke(object, UNIT_Z, 1f)),
                entity.getX(),
                entity.getY(),
                entity.getZ(),
                yaw
            );
        } catch (ReflectiveOperationException | RuntimeException exception) {
            disable("Could not read a Create contraption pose; BlueMap3D attachments disabled", exception);
            return null;
        }
    }

    private static Kind kind(Entity entity) {
        return Boolean.FALSE.equals(available) ? Kind.NONE : KINDS.get(entity.getClass());
    }

    private static String objectId(Entity object) throws IllegalAccessException {
        ResourceLocation dimension = object.level().dimension().location();
        String prefix = PROVIDER + "/" + dimension.getNamespace() + "/" + dimension.getPath() + "/";
        if (KINDS.get(object.getClass()) != Kind.CARRIAGE) {
            return prefix + object.getUUID();
        }
        Object train = trainId.get(object);
        return train instanceof UUID uuid ? prefix + uuid + "/" + carriageIndex.getInt(object) : null;
    }

    /** Looks the Create members up from the entity's own class hierarchy on first use. */
    private static synchronized boolean resolve(Entity object) {
        if (available != null) {
            return available;
        }
        try {
            if (!ModList.get().isLoaded("create")) {
                disable("Create is not loaded; BlueMap3D attachments disabled", null);
                return false;
            }
            Class<?> contraption = superclass(object.getClass(), CONTRAPTION_CLASS);
            Class<?> carriage = Class.forName(CARRIAGE_CLASS, false, contraption.getClassLoader());
            anchor = contraption.getMethod("getAnchorVec");
            rotation = contraption.getMethod("applyRotation", Vec3.class, float.class);
            trainId = carriage.getField("trainId");
            carriageIndex = carriage.getField("carriageIndex");
            if (anchor.getReturnType() != Vec3.class
                || rotation.getReturnType() != Vec3.class
                || trainId.getType() != UUID.class
                || carriageIndex.getType() != int.class) {
                throw new NoSuchMethodException("unexpected Create member signatures");
            }
            available = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            disable("Create contraption members not found; BlueMap3D attachments disabled", exception);
            return false;
        }
    }

    private static Class<?> superclass(Class<?> type, String name) throws ClassNotFoundException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (current.getName().equals(name)) {
                return current;
            }
        }
        throw new ClassNotFoundException(name);
    }

    private static synchronized void disable(String message, Throwable cause) {
        if (Boolean.FALSE.equals(available)) {
            return;
        }
        available = false;
        if (cause == null) {
            LOGGER.debug(message);
        } else {
            LOGGER.debug(message, cause);
        }
    }

    private static double[] array(Vec3 vector) {
        return new double[] {vector.x, vector.y, vector.z};
    }

    private enum Kind {
        NONE,
        CONTRAPTION,
        CARRIAGE
    }
}
