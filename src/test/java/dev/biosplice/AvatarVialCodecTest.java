package dev.biosplice;

import com.mojang.serialization.DataResult;
import dev.biosplice.dna.AvatarTarget;
import dev.biosplice.dna.AvatarTargetCodec;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.network.CloneVatSynthesizePayload;
import dev.biosplice.network.SynthesizeMode;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AvatarVialCodecTest {
    private static AvatarTarget sampleTarget() {
        byte[] digest = new byte[AvatarContentHash.SHA256_BYTES];
        for (int i = 0; i < digest.length; i++) {
            digest[i] = (byte) (i + 1);
        }
        AvatarRef ref = new AvatarRef(
                "local:cyber_wolf",
                AvatarSourceKind.HOST_LOCAL_FOLDER,
                new AvatarContentHash(digest),
                "Cyber Wolf"
        );
        return new AvatarTarget(ref, new ScaleRatio(1.15f), MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH);
    }

    @Test
    void avatarTargetNbtAndStreamRoundTrip() {
        AvatarTarget original = sampleTarget();

        DataResult<Tag> encoded = AvatarTargetCodec.CODEC.encodeStart(NbtOps.INSTANCE, original);
        assertTrue(encoded.result().isPresent());
        DataResult<AvatarTarget> decoded = AvatarTargetCodec.CODEC.parse(NbtOps.INSTANCE, encoded.result().get());
        assertTrue(decoded.result().isPresent());
        assertEquals(original, decoded.result().get());

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        AvatarTargetCodec.STREAM_CODEC.encode(buf, original);
        AvatarTarget wireDecoded = AvatarTargetCodec.STREAM_CODEC.decode(buf);
        assertEquals(original, wireDecoded);
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void avatarTargetCodecRejectsInvalidScaleAndHash() {
        CompoundTag bad = new CompoundTag();
        CompoundTag refTag = new CompoundTag();
        refTag.putString("canonical_key", "local:bad");
        refTag.putString("source_kind", "HOST_LOCAL_FOLDER");
        refTag.putString("content_hash", "not_hex");
        refTag.putString("display_label", "Bad");
        bad.put("ref", refTag);
        bad.putFloat("requested_scale", 99.0f);

        DataResult<AvatarTarget> parsed = AvatarTargetCodec.CODEC.parse(NbtOps.INSTANCE, bad);
        assertTrue(parsed.error().isPresent());
    }

    @Test
    void dnaVialComponentCustomAvatarRoundTripsAndMatchesTarget() {
        AvatarTarget target = sampleTarget();
        DnaVialComponent vial = DnaVialComponent.customAvatar(target, "Cyber Wolf", DnaLifeStage.HUMAN);

        assertTrue(vial.isCustomAvatar());
        assertTrue(vial.isValid());
        assertEquals("Cyber Wolf", vial.displayLabel());
        MorphTarget morphTarget = vial.toMorphTarget();
        assertInstanceOf(MorphTarget.CustomAvatar.class, morphTarget);

        DataResult<Tag> encoded = DnaVialComponent.CODEC.encodeStart(NbtOps.INSTANCE, vial);
        assertTrue(encoded.result().isPresent());
        DataResult<DnaVialComponent> decoded = DnaVialComponent.CODEC.parse(NbtOps.INSTANCE, encoded.result().get());
        assertTrue(decoded.result().isPresent());
        assertEquals(vial, decoded.result().get());

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        DnaVialComponent.STREAM_CODEC.encode(buf, vial);
        DnaVialComponent wireDecoded = DnaVialComponent.STREAM_CODEC.decode(buf);
        assertEquals(vial, wireDecoded);
        assertEquals(0, buf.readableBytes());

        DnaVialComponent other = DnaVialComponent.customAvatar(target, "Cyber Wolf", DnaLifeStage.HUMAN);
        DnaVialComponent refined = vial.refineWith(other, 2000L);
        assertTrue(refined.isCustomAvatar());
        assertTrue(vial.isSameTargetAs(refined));
        assertEquals(target, refined.avatarTarget().orElseThrow());
    }

    @Test
    void legacyMobVialRemainsValidAndBackwardCompatible() {
        DnaVialComponent mobVial = new DnaVialComponent(
                Identifier.withDefaultNamespace("fox"),
                4.0,
                85,
                "snow",
                DnaLifeStage.ADULT,
                100L,
                ""
        );
        assertFalse(mobVial.isCustomAvatar());
        assertTrue(mobVial.avatarTarget().isEmpty());
        assertInstanceOf(MorphTarget.MobSpecies.class, mobVial.toMorphTarget());

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        DnaVialComponent.STREAM_CODEC.encode(buf, mobVial);
        assertEquals(mobVial, DnaVialComponent.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void cloneVatSynthesizePayloadAvatarRoundTrip() {
        AvatarTarget target = sampleTarget();
        CloneVatSynthesizePayload original = new CloneVatSynthesizePayload(
                new BlockPos(12, 64, -8),
                SynthesizeMode.AVATAR,
                "Cyber Wolf",
                "Wolfy",
                false,
                false,
                new byte[0],
                Optional.of(target)
        );
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        CloneVatSynthesizePayload.STREAM_CODEC.encode(buf, original);
        CloneVatSynthesizePayload decoded = CloneVatSynthesizePayload.STREAM_CODEC.decode(buf);
        assertEquals(original.pos(), decoded.pos());
        assertEquals(SynthesizeMode.AVATAR, decoded.mode());
        assertEquals(Optional.of(target), decoded.avatarTarget());
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void dnaVialComponentEnforcesAvatarInvariant() {
        AvatarTarget target = sampleTarget();
        assertThrows(IllegalArgumentException.class, () -> new DnaVialComponent(
                DnaVialComponent.AVATAR_DNA_ID,
                4.0,
                100,
                "",
                DnaLifeStage.HUMAN,
                0L,
                "Broken Avatar",
                new CompoundTag(),
                Optional.empty()
        ));
        assertThrows(IllegalArgumentException.class, () -> new DnaVialComponent(
                Identifier.withDefaultNamespace("fox"),
                4.0,
                100,
                "",
                DnaLifeStage.ADULT,
                0L,
                "Fox",
                new CompoundTag(),
                Optional.of(target)
        ));
    }
}
