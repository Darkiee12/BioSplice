package dev.biosplice.domain.trait;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitRegistrySyncTest {
    @Test
    void streamCodecPreservesAllBuiltInTraitBehaviors() {
        TraitRegistry registry = TraitRegistry.instance();
        List<TraitDefinition> original = new ArrayList<>(registry.allTraits());
        assertFalse(original.isEmpty());

        List<TraitDefinition> decoded = new ArrayList<>();
        for (TraitDefinition def : original) {
            ByteBuf buf = Unpooled.buffer();
            try {
                TraitDefinition.STREAM_CODEC.encode(buf, def);
                TraitDefinition roundTripped = TraitDefinition.STREAM_CODEC.decode(buf);
                assertEquals(def.behaviors(), roundTripped.behaviors(), "Behaviors lost for " + def.id());
                decoded.add(roundTripped);
            } finally {
                buf.release();
            }
        }

        registry.applySyncedSnapshot(decoded, new ArrayList<>(registry.allMobProfiles()));

        TraitDefinition undead = registry.getTrait(BuiltInTraits.UNDEAD_HEALING_INVERSION).orElseThrow();
        assertTrue(undead.behaviors().stream().anyMatch(
                b -> b instanceof TraitBehavior.DamageModifierBehavior d && d.kind().equals("undead_healing_inversion")
        ));

        TraitDefinition sunburn = registry.getTrait(BuiltInTraits.SUNBURN).orElseThrow();
        assertTrue(sunburn.behaviors().stream().anyMatch(
                b -> b instanceof TraitBehavior.DamageModifierBehavior d && d.kind().equals("sunburn")
        ));

        TraitDefinition noFall = registry.getTrait(BuiltInTraits.NO_FALL_DAMAGE).orElseThrow();
        assertTrue(noFall.behaviors().stream().anyMatch(
                b -> b instanceof TraitBehavior.DamageModifierBehavior d && d.kind().equals("no_fall_damage")
        ));
    }
}
