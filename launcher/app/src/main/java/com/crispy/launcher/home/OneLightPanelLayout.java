package com.crispy.launcher.home;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Sizes a menu from its content and then fits the decorative glow to that panel. */
public final class OneLightPanelLayout extends FrameLayout {
    public OneLightPanelLayout(Context context) {
        this(context, null);
    }

    public OneLightPanelLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    static void styleAction(TextView label, boolean focused) {
        label.setTypeface(label.getResources().getFont(focused ? com.gathin.tvhome.R.font.asap_bold
                : com.gathin.tvhome.R.font.asap_regular));
        label.setTextSize(focused ? 17f * OneLightTokens.FOCUS_TEXT_SCALE : 17f);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof OneLightGlowLayerView) {
                child.measure(MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY));
            }
        }
    }
}
