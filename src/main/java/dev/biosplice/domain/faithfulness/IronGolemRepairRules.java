package dev.biosplice.domain.faithfulness;

public final class IronGolemRepairRules {
    public static final float HEAL_PER_INGOT = 25.0f;

    private IronGolemRepairRules() {}

    public enum CrackStage {
        NONE,
        LOW,
        MEDIUM,
        HIGH
    }

    public sealed interface RepairOutcome permits RepairOutcome.Healed, RepairOutcome.AlreadyFull {
        record Healed(float newHealth, CrackStage previousCrack, CrackStage newCrack) implements RepairOutcome {}
        enum AlreadyFull implements RepairOutcome { INSTANCE }
    }

    public static CrackStage crackStageFor(float health, float maxHealth) {
        if (maxHealth <= 0.0f) {
            return CrackStage.NONE;
        }
        float ratio = health / maxHealth;
        if (ratio > 0.75f) {
            return CrackStage.NONE;
        }
        if (ratio > 0.50f) {
            return CrackStage.LOW;
        }
        if (ratio > 0.25f) {
            return CrackStage.MEDIUM;
        }
        return CrackStage.HIGH;
    }

    public static RepairOutcome applyIronIngot(float currentHealth, float maxHealth) {
        if (currentHealth >= maxHealth) {
            return RepairOutcome.AlreadyFull.INSTANCE;
        }
        float healed = Math.min(maxHealth, currentHealth + HEAL_PER_INGOT);
        return new RepairOutcome.Healed(healed, crackStageFor(currentHealth, maxHealth), crackStageFor(healed, maxHealth));
    }
}
