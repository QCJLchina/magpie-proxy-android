package com.magpie.proxy.ui;

/** All inputs are pixels except density and font scale. */
final class WindowLayout {
    final int left, right, top, bottom;
    final boolean compact, labels, subtitle, shortWindow;

    WindowLayout(int width, int height, float density, float fontScale,
                 int safeLeft, int safeTop, int safeRight, int safeBottom) {
        int available = Math.max(0, width - safeLeft - safeRight);
        int extra = Math.max(0, available - Math.round(720 * density));
        left = safeLeft + extra / 2;
        right = safeRight + extra - extra / 2;
        top = safeTop;
        bottom = safeBottom;
        float w = (available - extra) / density;
        float h = (height - top - bottom) / density;
        shortWindow = h < 420;
        compact = shortWindow || w < 350 || w < 300 * fontScale;
        labels = !shortWindow && w >= 300 * fontScale;
        subtitle = h >= 500 && w >= 380 * fontScale && !compact;
    }
}
