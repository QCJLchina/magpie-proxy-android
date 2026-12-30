package com.magpie.proxy.ui;

import android.view.View;
import android.widget.ScrollView;

final class DialogContent {
    private DialogContent() {}

    static ScrollView scroll(View content) {
        ScrollView scroll = new ScrollView(content.getContext());
        scroll.addView(content);
        return scroll;
    }
}
