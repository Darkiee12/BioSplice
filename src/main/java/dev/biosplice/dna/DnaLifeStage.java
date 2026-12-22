package dev.biosplice.dna;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;
import org.jspecify.annotations.NullMarked;

@NullMarked
public enum DnaLifeStage implements StringRepresentable {
    HUMAN(0, "PLAYER"),
    BABY(1, "BABY"),
    ADULT(2, "ADULT"),
    BABY_LOCKED(3, "BABY_LOCKED");

    private final int wireId;
    private final String serializedName;

    public static final Codec<DnaLifeStage> CODEC =
            Codec.STRING.comapFlatMap(DnaLifeStage::fromLegacyString, DnaLifeStage::getSerializedName);

    public static final StreamCodec<ByteBuf, DnaLifeStage> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(DnaLifeStage::fromWireId, DnaLifeStage::wireId);

    DnaLifeStage(int wireId, String serializedName) {
        this.wireId = wireId;
        this.serializedName = serializedName;
    }

    public int wireId() {
        return wireId;
    }

    public boolean isBaby() {
        return this == BABY || this == BABY_LOCKED;
    }

    public boolean isBabyLocked() {
        return this == BABY_LOCKED;
    }

    public boolean isHuman() {
        return this == HUMAN;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    public static DnaLifeStage fromWireId(int id) {
        return switch (id) {
            case 0 -> HUMAN;
            case 1 -> BABY;
            case 2 -> ADULT;
            case 3 -> BABY_LOCKED;
            default -> ADULT;
        };
    }

    public static DataResult<DnaLifeStage> fromLegacyString(String raw) {
        if (raw.isBlank()) {
            return DataResult.success(ADULT);
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "PLAYER", "HUMAN" -> DataResult.success(HUMAN);
            case "BABY" -> DataResult.success(BABY);
            case "ADULT" -> DataResult.success(ADULT);
            case "BABY_LOCKED" -> DataResult.success(BABY_LOCKED);
            default -> DataResult.error(() -> "Unknown DNA life stage: " + raw);
        };
    }

    public static DnaLifeStage parseOrAdult(String raw) {
        return fromLegacyString(raw).result().orElse(ADULT);
    }
}
