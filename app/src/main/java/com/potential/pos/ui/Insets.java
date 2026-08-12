package com.potential.pos.ui;

import android.app.Activity;
import android.view.View;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

/**
 * Central home for edge-to-edge inset handling (DESIGN.md §9b). Backgrounds
 * are meant to draw edge-to-edge; only content — text, buttons, list rows —
 * gets padded clear of the status bar, the gesture-navigation bar, and
 * display cutouts. Cutouts are handled separately from system bars because a
 * punch-hole or pill camera can sit outside the status bar region in
 * landscape.
 */
public final class Insets {

    private static final int BARS_AND_CUTOUT =
            WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout();

    private Insets() {
    }

    /** Call before setContentView so the window draws behind the system bars. */
    public static void enableEdgeToEdge(Activity activity) {
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
    }

    /**
     * Overrides the default icon appearance for screens whose background differs from it.
     * statusBarLight/navigationBarLight follow the platform's own meaning: true means the bar
     * sits over a light background, so the system draws dark icons for contrast.
     */
    public static void setBarAppearance(Activity activity, View root,
                                         boolean statusBarLight, boolean navigationBarLight) {
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(activity.getWindow(), root);
        controller.setAppearanceLightStatusBars(statusBarLight);
        controller.setAppearanceLightNavigationBars(navigationBarLight);
    }

    /** Toolbar pinned to the top, a fixed non-scrolling bar pinned to the bottom. */
    public static void applyToolbarAndBottomBar(View root, View toolbar, View bottomBar) {
        int[] toolbarBase = capturePadding(toolbar);
        int[] barBase = capturePadding(bottomBar);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            toolbar.setPadding(toolbarBase[0] + bars.left, toolbarBase[1] + bars.top,
                    toolbarBase[2] + bars.right, toolbarBase[3]);
            bottomBar.setPadding(barBase[0] + bars.left, barBase[1],
                    barBase[2] + bars.right, barBase[3] + bars.bottom);
            return insets;
        });
    }

    /** Toolbar pinned to the top; a floating button above the bottom edge gets a margin, not padding. */
    public static void applyToolbarAndFloatingButton(View root, View toolbar, View floatingButton) {
        int[] toolbarBase = capturePadding(toolbar);
        int[] buttonMarginBase = captureMargin(floatingButton);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            toolbar.setPadding(toolbarBase[0] + bars.left, toolbarBase[1] + bars.top,
                    toolbarBase[2] + bars.right, toolbarBase[3]);
            setMargin(floatingButton, buttonMarginBase[0] + bars.left, buttonMarginBase[1],
                    buttonMarginBase[2] + bars.right, buttonMarginBase[3] + bars.bottom);
            return insets;
        });
    }

    /**
     * Toolbar pinned to the top; a persistent draggable bottom sheet whose collapsed peek height
     * must grow by the navigation-bar inset, or its drag handle ends up under the gesture pill.
     * contentBehindSheet is the sibling content whose bottom padding reserves space for the
     * collapsed sheet — it must grow by the same amount so it isn't covered by the taller sheet.
     */
    public static void applyToolbarAndBottomSheet(View root, View toolbar, View sheet,
                                                    View contentBehindSheet, int basePeekHeightPx) {
        int[] toolbarBase = capturePadding(toolbar);
        int[] sheetBase = capturePadding(sheet);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            toolbar.setPadding(toolbarBase[0] + bars.left, toolbarBase[1] + bars.top,
                    toolbarBase[2] + bars.right, toolbarBase[3]);
            sheet.setPadding(sheetBase[0] + bars.left, sheetBase[1],
                    sheetBase[2] + bars.right, sheetBase[3] + bars.bottom);

            int peekHeight = basePeekHeightPx + bars.bottom;
            BottomSheetBehavior.from(sheet).setPeekHeight(peekHeight, false);
            contentBehindSheet.setPadding(contentBehindSheet.getPaddingLeft(),
                    contentBehindSheet.getPaddingTop(), contentBehindSheet.getPaddingRight(),
                    peekHeight);
            return insets;
        });
    }

    /**
     * A single view that reaches the bottom edge on its own, independent of insets already
     * applied to sibling views under the same root (e.g. an alternate empty state).
     */
    public static void applyBottomInset(View view) {
        int[] base = capturePadding(view);
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            view.setPadding(base[0] + bars.left, base[1], base[2] + bars.right, base[3] + bars.bottom);
            return insets;
        });
    }

    /** Scrollable content (list/ScrollView) that runs to the bottom edge with no fixed bar below it. */
    public static void applyScrollable(View root, View scrollable) {
        int[] base = capturePadding(scrollable);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            scrollable.setPadding(base[0] + bars.left, base[1],
                    base[2] + bars.right, base[3] + bars.bottom);
            return insets;
        });
    }

    /** Toolbar pinned to the top; scrollable content below it runs to the bottom edge with no fixed bar. */
    public static void applyToolbarAndScrollable(View root, View toolbar, View scrollable) {
        int[] toolbarBase = capturePadding(toolbar);
        int[] scrollBase = capturePadding(scrollable);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            toolbar.setPadding(toolbarBase[0] + bars.left, toolbarBase[1] + bars.top,
                    toolbarBase[2] + bars.right, toolbarBase[3]);
            scrollable.setPadding(scrollBase[0] + bars.left, scrollBase[1],
                    scrollBase[2] + bars.right, scrollBase[3] + bars.bottom);
            return insets;
        });
    }

    /**
     * Toolbar pinned to the top; a scrollable list running to the bottom edge; a floating button
     * anchored above the bottom edge (e.g. a FAB over that same list).
     */
    public static void applyToolbarListAndFloatingButton(View root, View toolbar, View list,
                                                           View floatingButton) {
        int[] toolbarBase = capturePadding(toolbar);
        int[] listBase = capturePadding(list);
        int[] buttonMarginBase = captureMargin(floatingButton);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            toolbar.setPadding(toolbarBase[0] + bars.left, toolbarBase[1] + bars.top,
                    toolbarBase[2] + bars.right, toolbarBase[3]);
            list.setPadding(listBase[0] + bars.left, listBase[1],
                    listBase[2] + bars.right, listBase[3] + bars.bottom);
            setMargin(floatingButton, buttonMarginBase[0] + bars.left, buttonMarginBase[1],
                    buttonMarginBase[2] + bars.right, buttonMarginBase[3] + bars.bottom);
            return insets;
        });
    }

    /**
     * A hero banner that bleeds to the top edge, with scrolling content below it: the hero's own
     * text/logo content insets from the top and the cutout, and the bottom of the scrolling
     * content insets from the navigation bar so its lowest button clears the gesture pill.
     */
    public static void applyHeroAndScrollable(View root, View heroContent, View scrollBottomContent) {
        int[] heroBase = capturePadding(heroContent);
        int[] scrollBase = capturePadding(scrollBottomContent);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            heroContent.setPadding(heroBase[0] + bars.left, heroBase[1] + bars.top,
                    heroBase[2] + bars.right, heroBase[3]);
            scrollBottomContent.setPadding(scrollBase[0] + bars.left, scrollBase[1],
                    scrollBase[2] + bars.right, scrollBase[3] + bars.bottom);
            return insets;
        });
    }

    /** A single full-bleed screen with no toolbar and no fixed bar: content insets on every side. */
    public static void applyContentInset(View view) {
        int[] base = capturePadding(view);
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(BARS_AND_CUTOUT);
            view.setPadding(base[0] + bars.left, base[1] + bars.top,
                    base[2] + bars.right, base[3] + bars.bottom);
            return insets;
        });
    }

    private static int[] capturePadding(View v) {
        return new int[]{v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom()};
    }

    private static int[] captureMargin(View v) {
        android.view.ViewGroup.MarginLayoutParams lp =
                (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
        return new int[]{lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin};
    }

    private static void setMargin(View v, int left, int top, int right, int bottom) {
        android.view.ViewGroup.MarginLayoutParams lp =
                (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
        lp.setMargins(left, top, right, bottom);
        v.setLayoutParams(lp);
    }
}
