package dev.biosplice.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.morph.BfsPixelDiscovery;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.util.BoundedResourceCache;
import dev.biosplice.util.CacheScope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

public final class BfsFeatureTextureCache {
    private static final int PROGRESS_STEPS = 48;
    private static final int ALPHA_OPAQUE_THRESHOLD = 16;
    private static final AtomicInteger TEXTURE_SEQ = new AtomicInteger(0);
    private static final BoundedResourceCache<String, CachedFeatureTexture> CACHE =
            new BoundedResourceCache<>(24, CacheScope.CLIENT_SESSION, BfsFeatureTextureCache::dispose);

    private BfsFeatureTextureCache() {}

    public record WingPolygonInput(
            ModelPart.Polygon polygon,
            MorphProportionMath.ClipDirection direction,
            float windowStart,
            float windowEnd
    ) {}

    private sealed interface DecodedTexture permits DecodedTexture.Unavailable, DecodedTexture.Ready {
        enum Unavailable implements DecodedTexture { INSTANCE }
        record Ready(int width, int height, int[] argb) implements DecodedTexture {}
    }

    private sealed interface PixelRegionLookup permits PixelRegionLookup.Empty, PixelRegionLookup.Found {
        enum Empty implements PixelRegionLookup { INSTANCE }
        record Found(BfsPixelDiscovery.PixelRegion region) implements PixelRegionLookup {}
    }

    private sealed interface CachedFeatureTexture permits CachedFeatureTexture.Unreadable, CachedFeatureTexture.Ready {
        enum Unreadable implements CachedFeatureTexture { INSTANCE }

        final class Ready implements CachedFeatureTexture {
            final Identifier id;
            final DynamicTexture texture;
            final NativeImage image;
            final int width;
            final int height;
            final int[] sourceArgb;
            final BfsPixelDiscovery.DiscoveryMap discoveryMap;
            int lastQuantizedStep = -1;

            Ready(
                    Identifier id,
                    DynamicTexture texture,
                    NativeImage image,
                    int width,
                    int height,
                    int[] sourceArgb,
                    BfsPixelDiscovery.DiscoveryMap discoveryMap
            ) {
                this.id = id;
                this.texture = texture;
                this.image = image;
                this.width = width;
                this.height = height;
                this.sourceArgb = sourceArgb;
                this.discoveryMap = discoveryMap;
            }
        }
    }

    public sealed interface MaskedTextureLookup permits
            MaskedTextureLookup.Unavailable,
            MaskedTextureLookup.Ready {
        enum Unavailable implements MaskedTextureLookup { INSTANCE }

        record Ready(Identifier textureId) implements MaskedTextureLookup {}
    }

    public static MaskedTextureLookup getMaskedTexture(
            Identifier sourceTexture,
            String cacheKey,
            List<WingPolygonInput> polygons,
            float progress
    ) {
        if (polygons.isEmpty()) {
            return MaskedTextureLookup.Unavailable.INSTANCE;
        }
        CachedFeatureTexture entry;
        if (CACHE.lookup(cacheKey) instanceof BoundedResourceCache.Lookup.Hit<CachedFeatureTexture>(CachedFeatureTexture existing)) {
            entry = existing;
        } else {
            entry = buildEntry(sourceTexture, polygons);
            CACHE.put(cacheKey, entry);
        }
        if (!(entry instanceof CachedFeatureTexture.Ready ready)) {
            return MaskedTextureLookup.Unavailable.INSTANCE;
        }
        int qStep = Math.max(0, Math.min(PROGRESS_STEPS, Math.round(progress * PROGRESS_STEPS)));
        if (ready.lastQuantizedStep != qStep) {
            float effectiveProgress = qStep / (float) PROGRESS_STEPS;
            int w = ready.width;
            int h = ready.height;
            BfsPixelDiscovery.DiscoveryMap map = ready.discoveryMap;
            int[] src = ready.sourceArgb;
            DynamicTexture tex = ready.texture;
            NativeImage img = ready.image;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int idx = row + x;
                    int argb = src[idx];
                    img.setPixel(x, y, map.isVisible(x, y, effectiveProgress) ? argb : 0x00000000);
                }
            }
            tex.upload();
            ready.lastQuantizedStep = qStep;
        }
        return new MaskedTextureLookup.Ready(ready.id);
    }

    public static void reset() {
        CACHE.clear();
    }

    private static CachedFeatureTexture buildEntry(Identifier sourceTexture, List<WingPolygonInput> polygons) {
        if (!(decodeTexture(sourceTexture) instanceof DecodedTexture.Ready decoded)) {
            return CachedFeatureTexture.Unreadable.INSTANCE;
        }
        int w = decoded.width();
        int h = decoded.height();
        boolean[] opaqueMask = new boolean[w * h];
        for (int i = 0; i < decoded.argb().length; i++) {
            int alpha = (decoded.argb()[i] >>> 24) & 0xFF;
            opaqueMask[i] = alpha > ALPHA_OPAQUE_THRESHOLD;
        }
        List<BfsPixelDiscovery.PixelRegion> regions = new ArrayList<>(polygons.size());
        for (WingPolygonInput input : polygons) {
            if (polygonToRegion(input, w, h) instanceof PixelRegionLookup.Found(BfsPixelDiscovery.PixelRegion region)
                    && !region.isEmpty()) {
                regions.add(region);
            }
        }
        if (regions.isEmpty()) {
            return CachedFeatureTexture.Unreadable.INSTANCE;
        }
        BfsPixelDiscovery.DiscoveryMap discoveryMap = BfsPixelDiscovery.compute(w, h, opaqueMask, regions);
        NativeImage dynamicImage = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                dynamicImage.setPixel(x, y, 0x00000000);
            }
        }
        int seq = TEXTURE_SEQ.incrementAndGet();
        Identifier id = BioSpliceRegistries.id("dynamic/bfs_feature_" + seq);
        DynamicTexture dynamicTexture = new DynamicTexture(() -> "biosplice_bfs_feature_" + seq, dynamicImage);
        Minecraft.getInstance().getTextureManager().register(id, dynamicTexture);
        return new CachedFeatureTexture.Ready(id, dynamicTexture, dynamicImage, w, h, decoded.argb(), discoveryMap);
    }

    private static PixelRegionLookup polygonToRegion(WingPolygonInput input, int texW, int texH) {
        ModelPart.Vertex[] verts = input.polygon().vertices();
        if (verts.length < 4) {
            return PixelRegionLookup.Empty.INSTANCE;
        }
        float minU = Float.POSITIVE_INFINITY;
        float maxU = Float.NEGATIVE_INFINITY;
        float minV = Float.POSITIVE_INFINITY;
        float maxV = Float.NEGATIVE_INFINITY;
        for (ModelPart.Vertex v : verts) {
            minU = Math.min(minU, v.u());
            maxU = Math.max(maxU, v.u());
            minV = Math.min(minV, v.v());
            maxV = Math.max(maxV, v.v());
        }
        int x0 = Math.max(0, Math.min(texW, (int) Math.floor(minU * texW)));
        int x1 = Math.max(x0, Math.min(texW, (int) Math.ceil(maxU * texW)));
        int y0 = Math.max(0, Math.min(texH, (int) Math.floor(minV * texH)));
        int y1 = Math.max(y0, Math.min(texH, (int) Math.ceil(maxV * texH)));
        if (x1 <= x0 || y1 <= y0) {
            return PixelRegionLookup.Empty.INSTANCE;
        }
        BfsPixelDiscovery.SeedEdge seedEdge = resolveSeedEdge(verts, input.direction(), (minU + maxU) * 0.5f, (minV + maxV) * 0.5f);
        return new PixelRegionLookup.Found(new BfsPixelDiscovery.PixelRegion(x0, y0, x1, y1, seedEdge, input.windowStart(), input.windowEnd()));
    }

    private static BfsPixelDiscovery.SeedEdge resolveSeedEdge(
            ModelPart.Vertex[] verts,
            MorphProportionMath.ClipDirection dir,
            float centerU,
            float centerV
    ) {
        float minCoord = Float.POSITIVE_INFINITY;
        float maxCoord = Float.NEGATIVE_INFINITY;
        float[] coords = new float[verts.length];
        for (int i = 0; i < verts.length; i++) {
            float raw = switch (dir.axis()) {
                case X -> verts[i].x();
                case Y -> verts[i].y();
                case Z -> verts[i].z();
            };
            float c = dir.fromMax() ? -raw : raw;
            coords[i] = c;
            if (c < minCoord) minCoord = c;
            if (c > maxCoord) maxCoord = c;
        }
        float midCoord = (minCoord + maxCoord) * 0.5f;
        float sumU = 0.0f;
        float sumV = 0.0f;
        int rootCount = 0;
        for (int i = 0; i < verts.length; i++) {
            if (coords[i] <= midCoord + 1e-4f) {
                sumU += verts[i].u();
                sumV += verts[i].v();
                rootCount++;
            }
        }
        if (rootCount == 0) {
            return BfsPixelDiscovery.SeedEdge.MIN_X;
        }
        float rootU = sumU / rootCount;
        float rootV = sumV / rootCount;
        float du = rootU - centerU;
        float dv = rootV - centerV;
        if (Math.abs(du) >= Math.abs(dv)) {
            return du <= 0.0f ? BfsPixelDiscovery.SeedEdge.MIN_X : BfsPixelDiscovery.SeedEdge.MAX_X;
        }
        return dv <= 0.0f ? BfsPixelDiscovery.SeedEdge.MIN_Y : BfsPixelDiscovery.SeedEdge.MAX_Y;
    }

    private static DecodedTexture decodeTexture(Identifier tex) {
        Minecraft mc = Minecraft.getInstance();
        try {
            AbstractTexture existing = mc.getTextureManager().getTexture(tex);
            if (existing instanceof DynamicTexture dt) {
                NativeImage pixels = dt.getPixels();
                if (pixels instanceof NativeImage) {
                    return copyFromNativeImage(pixels);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Optional<Resource> resOpt = mc.getResourceManager().getResource(tex);
            if (resOpt.isEmpty()) {
                return DecodedTexture.Unavailable.INSTANCE;
            }
            try (InputStream in = resOpt.get().open(); NativeImage src = NativeImage.read(in)) {
                return copyFromNativeImage(src);
            }
        } catch (Throwable ignored) {
            return DecodedTexture.Unavailable.INSTANCE;
        }
    }

    private static DecodedTexture copyFromNativeImage(NativeImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 0 || h <= 0 || w > 1024 || h > 1024) {
            return DecodedTexture.Unavailable.INSTANCE;
        }
        int[] argb = new int[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                argb[row + x] = src.getPixel(x, y);
            }
        }
        return new DecodedTexture.Ready(w, h, argb);
    }

    private static void dispose(CachedFeatureTexture entry) {
        if (!(entry instanceof CachedFeatureTexture.Ready ready)) {
            return;
        }
        try {
            Minecraft.getInstance().getTextureManager().release(ready.id);
        } catch (Throwable ignored) {
        }
        try {
            ready.texture.close();
        } catch (Throwable ignored) {
        }
    }
}
