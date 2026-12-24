package dev.biosplice.domain.containment;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class ContainmentLedger {
    public sealed interface BindResult permits BindResult.Bound, BindResult.Occupied {
        record Bound(ContainmentState.WorldBound state) implements BindResult {}
        record Occupied(BlockPosKey pos, UUID occupantPlayerId) implements BindResult {}
    }

    public sealed interface ReleaseResult permits ReleaseResult.Released, ReleaseResult.Rejected {
        record Released(UUID playerId, ContainmentState previousState, ContainmentExitReason reason) implements ReleaseResult {}
        record Rejected(String reason) implements ReleaseResult {}
    }

    private final Map<UUID, ContainmentState> states = new HashMap<>();
    private final Map<BlockPosKey, UUID> blockIndex = new HashMap<>();
    private final Map<UUID, ContainmentToken> latestTokens = new HashMap<>();

    public ContainmentState stateOf(UUID playerId) { return states.getOrDefault(playerId, ContainmentState.Active.INSTANCE); }
    public Optional<UUID> playerAt(BlockPosKey pos) { return Optional.ofNullable(blockIndex.get(pos)); }

    public BindResult tryBindToBlock(UUID playerId, BlockPosKey pos, BoundForm form, long tick) {
        if (blockIndex.get(pos) instanceof UUID occupant && !occupant.equals(playerId)) {
            return new BindResult.Occupied(pos, occupant);
        }
        clearBlockIndexFor(playerId);
        ContainmentToken token = issueNextToken(playerId, tick);
        ContainmentState.WorldBound bound = new ContainmentState.WorldBound(token, pos, form);
        states.put(playerId, bound);
        blockIndex.put(pos, playerId);
        return new BindResult.Bound(bound);
    }

    public ContainmentState.WorldBound bindToBlock(UUID playerId, BlockPosKey pos, BoundForm form, long tick) {
        return switch (tryBindToBlock(playerId, pos, form, tick)) {
            case BindResult.Bound(var state) -> state;
            case BindResult.Occupied(var occupiedPos, var occupant) ->
                    throw new IllegalStateException("Block " + occupiedPos + " is already occupied by " + occupant);
        };
    }

    public ContainmentState.Itemized itemize(UUID playerId, ItemizedCarrier carrier, long tick) {
        clearBlockIndexFor(playerId);
        ContainmentToken token = issueNextToken(playerId, tick);
        ContainmentState.Itemized itemized = new ContainmentState.Itemized(token, carrier);
        states.put(playerId, itemized);
        return itemized;
    }

    public ReleaseResult releaseWithToken(ContainmentToken token, ContainmentExitReason reason) {
        ContainmentState current = stateOf(token.playerId());
        ContainmentToken activeToken = switch (current) {
            case ContainmentState.Active _ -> null;
            case ContainmentState.WorldBound bound -> bound.token();
            case ContainmentState.Itemized itemized -> itemized.token();
        };
        if (!(activeToken instanceof ContainmentToken expected)) return new ReleaseResult.Rejected("Player is not contained");
        if (!expected.matches(token)) return new ReleaseResult.Rejected("Stale or duplicated containment token");
        clearBlockIndexFor(token.playerId());
        states.remove(token.playerId());
        latestTokens.remove(token.playerId());
        return new ReleaseResult.Released(token.playerId(), current, reason);
    }

    public Optional<ReleaseResult.Released> onBlockBroken(BlockPosKey pos, ContainmentExitReason reason) {
        UUID playerId = blockIndex.remove(pos);
        if (!(playerId instanceof UUID id)) return Optional.empty();
        if (!(states.get(id) instanceof ContainmentState.WorldBound bound) || !pos.equals(bound.pos())) {
            return Optional.empty();
        }
        states.remove(id);
        latestTokens.remove(id);
        return Optional.of(new ReleaseResult.Released(id, bound, reason));
    }

    public Optional<ReleaseResult.Released> onPlayerDisconnect(UUID playerId) {
        ContainmentState current = stateOf(playerId);
        if (current instanceof ContainmentState.WorldBound bound && bound.form().disconnectPolicy() == DisconnectPolicy.EJECT_SAFE) {
            blockIndex.remove(bound.pos(), playerId);
            states.remove(playerId);
            latestTokens.remove(playerId);
            return Optional.of(new ReleaseResult.Released(playerId, bound, ContainmentExitReason.DISCONNECT_EJECT));
        }
        return Optional.empty();
    }

    public void clear() {
        states.clear();
        blockIndex.clear();
        latestTokens.clear();
    }

    private ContainmentToken issueNextToken(UUID playerId, long tick) {
        ContainmentToken next = latestTokens.get(playerId) instanceof ContainmentToken prev
                ? prev.nextGeneration(tick)
                : ContainmentToken.initial(playerId, tick);
        latestTokens.put(playerId, next);
        return next;
    }

    private void clearBlockIndexFor(UUID playerId) {
        if (states.get(playerId) instanceof ContainmentState.WorldBound prev) {
            blockIndex.remove(prev.pos(), playerId);
        }
    }
}
