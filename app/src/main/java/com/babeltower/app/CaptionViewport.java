package com.babeltower.app;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * Fixed-height weighted content within a scrolling fallback for very short displays.
 * Ordinary ScrollView measures children with UNSPECIFIED height; a weighted column
 * would then expand to the full transcript and push the stop button off screen.
 */
final class CaptionViewport extends ScrollView {
    final BoundedColumn content;
    CaptionViewport(Context context) {
        super(context);
        setFillViewport(true);
        content=new BoundedColumn(context);
        content.setOrientation(LinearLayout.VERTICAL);
        addView(content);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec) {
        int available=MeasureSpec.getSize(heightSpec)-getPaddingTop()-getPaddingBottom();
        // Only subtitle panels scroll in the fallback; header and stop button stay fixed.
        int minimum=Ui.dp(getContext(),300+Math.max(0,getResources().getConfiguration().fontScale-1)*50);
        content.fixedHeight=Math.max(minimum,available);
        super.onMeasure(widthSpec,heightSpec);
    }
    static final class BoundedColumn extends LinearLayout {
        int fixedHeight;
        BoundedColumn(Context context) { super(context); }
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(fixedHeight,MeasureSpec.EXACTLY));
        }
    }
}
