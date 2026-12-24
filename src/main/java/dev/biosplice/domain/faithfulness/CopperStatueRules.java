package dev.biosplice.domain.faithfulness;

import dev.biosplice.domain.containment.BoundForm;

public final class CopperStatueRules {
    private CopperStatueRules() {}

    public sealed interface InteractionOutcome permits
            InteractionOutcome.Updated,
            InteractionOutcome.RevivedToLivingGolem,
            InteractionOutcome.NoOp {
        record Updated(BoundForm.CopperStatue updated) implements InteractionOutcome {}
        enum RevivedToLivingGolem implements InteractionOutcome { INSTANCE }
        enum NoOp implements InteractionOutcome { INSTANCE }
    }

    public static InteractionOutcome cyclePose(BoundForm.CopperStatue statue) {
        return new InteractionOutcome.Updated(new BoundForm.CopperStatue(
                statue.pose().next(),
                statue.oxidationStage(),
                statue.waxed()
        ));
    }

    public static InteractionOutcome applyHoneycomb(BoundForm.CopperStatue statue) {
        if (statue.waxed()) {
            return InteractionOutcome.NoOp.INSTANCE;
        }
        return new InteractionOutcome.Updated(new BoundForm.CopperStatue(
                statue.pose(),
                statue.oxidationStage(),
                true
        ));
    }

    public static InteractionOutcome applyAxe(BoundForm.CopperStatue statue) {
        if (statue.waxed()) {
            return new InteractionOutcome.Updated(new BoundForm.CopperStatue(
                    statue.pose(),
                    statue.oxidationStage(),
                    false
            ));
        }
        if (statue.oxidationStage() > 0) {
            return new InteractionOutcome.Updated(new BoundForm.CopperStatue(
                    statue.pose(),
                    statue.oxidationStage() - 1,
                    false
            ));
        }
        return InteractionOutcome.RevivedToLivingGolem.INSTANCE;
    }
}
