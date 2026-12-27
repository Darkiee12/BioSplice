package dev.biosplice.client;

import dev.biosplice.domain.eggchamber.MobMorphProfile;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NullMarked;

import java.util.Optional;

@NullMarked
public final class EggOverlayTextureCache {
    private EggOverlayTextureCache() {}

    public static Optional<Identifier> resolveOverlayTexture(MobMorphProfile profile) {
        String mobId = profile.targetMobId().value();
        ClientMobTextureCache.TextureLookup filled = ClientMobTextureCache.resolveFilledMobSkin(mobId, true, "");
        if (filled instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier tex)) {
            return Optional.of(tex);
        }
        Identifier fallback = Identifier.tryParse(profile.skinOverlayTexture());
        return Optional.ofNullable(fallback);
    }
}
