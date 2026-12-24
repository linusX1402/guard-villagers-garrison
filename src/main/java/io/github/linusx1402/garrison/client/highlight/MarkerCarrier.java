package io.github.linusx1402.garrison.client.highlight;

/** Added to the entity render state by a mixin: whether the follow icon is drawn for this entity this frame. */
public interface MarkerCarrier {
    boolean garrison$followMarker();

    void garrison$setFollowMarker(boolean on);
}
