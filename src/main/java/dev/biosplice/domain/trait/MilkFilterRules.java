package dev.biosplice.domain.trait;

import java.util.Map;

public final class MilkFilterRules {
    private MilkFilterRules() {}

    public sealed interface EffectAction permits EffectAction.Remove, EffectAction.Keep, EffectAction.DowngradeTo {
        enum Remove implements EffectAction { INSTANCE }
        enum Keep implements EffectAction { INSTANCE }
        record DowngradeTo(int amplifier) implements EffectAction {}
    }

    public static EffectAction resolveForMilk(String effectId, int currentAmplifier, Map<String, Integer> protectedAmplifiers) {
        if (!(protectedAmplifiers.get(effectId) instanceof Integer protectedAmp)) {
            return EffectAction.Remove.INSTANCE;
        }
        if (currentAmplifier > protectedAmp) {
            return new EffectAction.DowngradeTo(protectedAmp);
        }
        return EffectAction.Keep.INSTANCE;
    }
}
