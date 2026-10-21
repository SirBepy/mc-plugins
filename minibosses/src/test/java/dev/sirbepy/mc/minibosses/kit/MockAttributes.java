package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.mockbukkit.mockbukkit.attribute.AttributeInstanceMock;
import org.mockbukkit.mockbukkit.entity.LivingEntityMock;

import java.lang.reflect.Field;
import java.util.Map;

/** MockBukkit's mobs have no default for some attributes (scale, attack damage, max health of a Wither Skeleton). */
public final class MockAttributes {

    private MockAttributes() {
    }

    /** Puts {@code attribute} on the mock the way a live mob has it. */
    public static void give(LivingEntity mob, Attribute attribute, double value) throws ReflectiveOperationException {
        Field attributes = LivingEntityMock.class.getDeclaredField("attributes");
        attributes.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<Attribute, AttributeInstanceMock> byAttribute = (Map<Attribute, AttributeInstanceMock>) attributes.get(mob);
        byAttribute.put(attribute, new AttributeInstanceMock(attribute, value));
    }
}
