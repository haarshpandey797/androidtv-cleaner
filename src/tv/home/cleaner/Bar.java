package tv.home.cleaner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A rounded progress bar: a faint track with a coloured filled portion. */
final class Bar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float frac;

    Bar(Context c, int color) {
        super(c);
        track.setColor(0x22FFFFFF);
        fill.setColor(color);
    }

    /** @param f 0..1 share of the bar that is filled. */
    void setFraction(float f) {
        frac = Math.max(0f, Math.min(1f, f));
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float h = getHeight(), rad = h / 2f;
        r.set(0, 0, getWidth(), h);
        c.drawRoundRect(r, rad, rad, track);
        if (frac > 0) {
            r.set(0, 0, Math.max(h, getWidth() * frac), h);
            c.drawRoundRect(r, rad, rad, fill);
        }
    }
}
