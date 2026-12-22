package dev.biosplice.client.screen;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;

import java.util.function.Consumer;

public sealed interface MountedEditBox permits MountedEditBox.Unmounted, MountedEditBox.Mounted {
    enum Unmounted implements MountedEditBox { INSTANCE }
    record Mounted(EditBox box) implements MountedEditBox {}

    default boolean isMounted() {
        return this instanceof Mounted;
    }

    default String valueOr(String fallback) {
        return switch (this) {
            case Unmounted _ -> fallback;
            case Mounted(EditBox b) -> b.getValue();
        };
    }

    default String valueOrEmpty() {
        return valueOr("");
    }

    default String trimmedOrEmpty() {
        return valueOrEmpty().trim();
    }

    default boolean isFocused() {
        return this instanceof Mounted(EditBox b) && b.isFocused();
    }

    default void setFocused(boolean focused) {
        if (this instanceof Mounted(EditBox b)) {
            b.setFocused(focused);
        }
    }

    default void setValue(String value) {
        if (this instanceof Mounted(EditBox b)) {
            b.setValue(value);
        }
    }

    default void clearAndBlur() {
        if (this instanceof Mounted(EditBox b)) {
            b.setValue("");
            b.setFocused(false);
        }
    }

    default boolean contains(double mx, double my) {
        return this instanceof Mounted(EditBox b)
                && mx >= b.getX()
                && mx <= b.getX() + b.getWidth()
                && my >= b.getY()
                && my <= b.getY() + b.getHeight();
    }

    default boolean keyPressed(KeyEvent event) {
        return this instanceof Mounted(EditBox b) && b.keyPressed(event);
    }

    default void ifMounted(Consumer<EditBox> action) {
        if (this instanceof Mounted(EditBox b)) {
            action.accept(b);
        }
    }
}
