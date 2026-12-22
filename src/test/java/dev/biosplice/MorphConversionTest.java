package dev.biosplice;

import dev.biosplice.morph.MorphConversion;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

final class MorphConversionTest {
    @Test
    void piglinAndHoglinZombifyOutsideNether() {
        assertInstanceOf(
                MorphConversion.ConversionOutcome.None.class,
                MorphConversion.resolveDimensionZombification("piglin", true, MorphConversion.PIGLIN_ZOMBIFY_TICKS)
        );
        assertInstanceOf(
                MorphConversion.ConversionOutcome.None.class,
                MorphConversion.resolveDimensionZombification("piglin", false, MorphConversion.PIGLIN_ZOMBIFY_TICKS - 1)
        );
        MorphConversion.ConversionOutcome.MorphToSpecies piglinOut = assertInstanceOf(
                MorphConversion.ConversionOutcome.MorphToSpecies.class,
                MorphConversion.resolveDimensionZombification("piglin", false, MorphConversion.PIGLIN_ZOMBIFY_TICKS)
        );
        assertEquals(Identifier.withDefaultNamespace("zombified_piglin"), piglinOut.targetMobId());

        MorphConversion.ConversionOutcome.MorphToSpecies hoglinOut = assertInstanceOf(
                MorphConversion.ConversionOutcome.MorphToSpecies.class,
                MorphConversion.resolveDimensionZombification("hoglin", false, MorphConversion.PIGLIN_ZOMBIFY_TICKS)
        );
        assertEquals(Identifier.withDefaultNamespace("zoglin"), hoglinOut.targetMobId());
    }

    @Test
    void zombieAndHuskConvertUnderwater() {
        assertInstanceOf(
                MorphConversion.ConversionOutcome.None.class,
                MorphConversion.resolveUnderwaterConversion("zombie", MorphConversion.UNDERWATER_CONVERT_TICKS - 1)
        );
        MorphConversion.ConversionOutcome.MorphToSpecies zombieOut = assertInstanceOf(
                MorphConversion.ConversionOutcome.MorphToSpecies.class,
                MorphConversion.resolveUnderwaterConversion("zombie", MorphConversion.UNDERWATER_CONVERT_TICKS)
        );
        assertEquals(Identifier.withDefaultNamespace("drowned"), zombieOut.targetMobId());
        assertEquals(MorphConversion.ConversionCause.SUBMERGED_IN_WATER, zombieOut.cause());

        MorphConversion.ConversionOutcome.MorphToSpecies huskOut = assertInstanceOf(
                MorphConversion.ConversionOutcome.MorphToSpecies.class,
                MorphConversion.resolveUnderwaterConversion("husk", MorphConversion.UNDERWATER_CONVERT_TICKS)
        );
        assertEquals(Identifier.withDefaultNamespace("zombie"), huskOut.targetMobId());
    }
}
