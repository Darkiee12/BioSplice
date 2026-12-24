package dev.biosplice.domain.trait;

import org.jspecify.annotations.NullMarked;

import java.util.List;

@NullMarked
public final class TraitChamberUiLayout {
    public record Rect(int x, int y, int w, int h) {
        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }

        public boolean contains(double px, double py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }

        public boolean containsRect(Rect inner) {
            return inner.x >= x && inner.y >= y && inner.right() <= right() && inner.bottom() <= bottom();
        }
    }

    public static final int PANEL_W = 420;
    public static final int PANEL_H = 236;
    public static final int HEADER_H = 20;
    public static final int BODY_H = 134;

    public static final Rect SCREEN_BOUNDS = new Rect(0, 0, PANEL_W, PANEL_H);
    public static final Rect HEADER_BAR = new Rect(0, 0, PANEL_W, HEADER_H);

    public static final Rect LEFT_SUBJECT_BOX = new Rect(6, 24, 112, 96);
    public static final Rect TRANSFER_CONDUIT = new Rect(50, 120, 24, 34);
    public static final Rect LEFT_MOB_REAGENT_BOX = new Rect(6, 154, 112, 58);
    public static final Rect SLOT0_FRAME = new Rect(12, 174, 18, 18);
    public static final int SLOT0_MENU_X = 13;
    public static final int SLOT0_MENU_Y = 175;
    public static final Rect MOB_PREVIEW_BOX = new Rect(34, 168, 80, 40);
    public static final Rect EJECT_BUTTON = new Rect(6, 216, 112, 14);

    public static final Rect EXISTING_TRAITS_PANEL = new Rect(122, 24, 140, 128);
    public static final Rect REMOVE_BUTTON = new Rect(128, 135, 128, 13);

    public static final Rect MOB_TRAITS_PANEL = new Rect(268, 24, 146, 128);
    public static final Rect TRAIN_BUTTON = new Rect(274, 135, 134, 13);

    public static final Rect PLAYER_INVENTORY_BOX = new Rect(127, 156, 164, 78);
    public static final int INV_MENU_X = 129;
    public static final int INV_MENU_Y = 158;

    private TraitChamberUiLayout() {}

    public static boolean intersects(Rect a, Rect b) {
        return a.x < b.right() && a.right() > b.x && a.y < b.bottom() && a.bottom() > b.y;
    }

    public static List<Rect> primaryNonOverlappingRegions() {
        return List.of(
                HEADER_BAR,
                LEFT_SUBJECT_BOX,
                TRANSFER_CONDUIT,
                LEFT_MOB_REAGENT_BOX,
                EJECT_BUTTON,
                EXISTING_TRAITS_PANEL,
                MOB_TRAITS_PANEL,
                PLAYER_INVENTORY_BOX
        );
    }
}
