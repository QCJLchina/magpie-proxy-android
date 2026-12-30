package com.magpie.proxy.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;

import java.util.IdentityHashMap;

/** Keep the original weighted layout only when every visible label fits. */
public final class ActionRow extends LinearLayout {
    private final IdentityHashMap<View, LayoutParams> original = new IdentityHashMap<>();

    public ActionRow(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int space = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        float weights = 0;
        float requiredPerWeight = 0;
        int visible = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            LayoutParams lp = original.computeIfAbsent(child,
                    v -> new LayoutParams((LayoutParams) v.getLayoutParams()));
            if (child.getVisibility() == GONE) continue;
            visible++;
            space -= lp.getMarginStart() + lp.getMarginEnd();
            weights += lp.weight;
            child.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
            requiredPerWeight = Math.max(requiredPerWeight, child.getMeasuredWidth() / lp.weight);
        }
        boolean stack = visible > 1 && weights * requiredPerWeight > space;
        int orientation = stack ? VERTICAL : HORIZONTAL;
        if (getOrientation() != orientation) {
            setOrientation(orientation);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                LayoutParams lp = new LayoutParams(original.get(child));
                if (stack) {
                    lp.width = LayoutParams.MATCH_PARENT;
                    lp.weight = 0;
                    lp.topMargin += lp.getMarginStart();
                    lp.bottomMargin += lp.getMarginEnd();
                    lp.setMarginStart(0);
                    lp.setMarginEnd(0);
                }
                child.setLayoutParams(lp);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
