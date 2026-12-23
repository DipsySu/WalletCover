package io.github.dipsysu.walletcover;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** A hand-drawn sample of the wallet's card stack: the selected cover in front, two others peeking out behind. */
final class CardPreview extends View {
    private static final float RATIO = 1.586f;   // ID-1 card
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Matrix matrix = new Matrix();
    private final List<String> names = new ArrayList<>();
    private final List<Bitmap> pictures = new ArrayList<>();
    private int selected;

    CardPreview(Context context) {
        super(context);
        ink.setTypeface(Typeface.DEFAULT_BOLD);
        ink.setTextAlign(Paint.Align.LEFT);
    }

    /** A picture may be null while it is still being decoded. */
    void show(List<String> cardNames, List<Bitmap> cardPictures, int index) {
        names.clear();
        names.addAll(cardNames);
        pictures.clear();
        pictures.addAll(cardPictures);
        selected = names.isEmpty() ? 0 : Math.max(0, Math.min(index, names.size() - 1));
        setContentDescription(names.isEmpty() ? "卡面预览，还没有卡面" : "卡面预览，" + names.get(selected));
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float card = (width - 2 * dp(18)) / RATIO;
        setMeasuredDimension(width, Math.round(dp(16) + 2 * dp(13) + card + dp(18)));
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        paint.setShader(new LinearGradient(0, 0, w, h, 0xff1d2c28, 0xff0d1312, Shader.TileMode.CLAMP));
        box.set(0, 0, w, h);
        canvas.drawRoundRect(box, dp(24), dp(24), paint);
        paint.setShader(null);

        float inset = dp(18), cardHeight = (w - 2 * inset) / RATIO, top = dp(16) + 2 * dp(13);
        int count = names.size();
        for (int behind = Math.min(2, count - 1); behind >= 1; behind--) {
            float side = inset + behind * dp(13);
            box.set(side, top - behind * dp(13), w - side, top - behind * dp(13) + cardHeight);
            cover(canvas, pictures.get((selected + behind) % count), dp(15));
            paint.setColor(behind == 2 ? 0x99000000 : 0x55000000);
            canvas.drawRoundRect(box, dp(15), dp(15), paint);
        }
        box.set(inset, top, w - inset, top + cardHeight);
        if (count == 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.3f));
            paint.setColor(0x55ffffff);
            paint.setPathEffect(new DashPathEffect(new float[]{dp(7), dp(6)}, 0));
            canvas.drawRoundRect(box, dp(17), dp(17), paint);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setColor(0xccffffff);
            ink.setTextSize(dp(16));
            canvas.drawText("还没有卡面", w / 2, box.centerY() - dp(2), ink);
            ink.setTypeface(Typeface.DEFAULT);
            ink.setColor(0x88ffffff);
            ink.setTextSize(dp(12.5f));
            canvas.drawText("点右上角「添加」，为一张卡选择图片", w / 2, box.centerY() + dp(22), ink);
            ink.setTypeface(Typeface.DEFAULT_BOLD);
            ink.setTextAlign(Paint.Align.LEFT);
            return;
        }
        cover(canvas, pictures.get(selected), dp(17));
        // The wallet draws an icon and the card name here. Darken the corner as it does.
        paint.setShader(new LinearGradient(box.left, box.top, box.left, box.top + cardHeight * .5f,
                0x8c000000, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(box, dp(17), dp(17), paint);
        paint.setShader(null);
        float cx = box.left + dp(31), cy = box.top + dp(31);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, dp(15), paint);
        paint.setColor(0xff14201c);
        box.set(cx - dp(7.5f), cy - dp(5), cx + dp(7.5f), cy + dp(5));
        canvas.drawRoundRect(box, dp(2), dp(2), paint);
        paint.setColor(Color.WHITE);
        canvas.drawRect(cx - dp(7.5f), cy - dp(2.2f), cx + dp(7.5f), cy - dp(.4f), paint);
        ink.setColor(Color.WHITE);
        ink.setTextSize(dp(15.5f));
        ink.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        float room = w - inset - dp(14) - (cx + dp(25));
        String label = TextUtils.ellipsize(names.get(selected), new android.text.TextPaint(ink), room,
                TextUtils.TruncateAt.END).toString();
        canvas.drawText(label, cx + dp(25), cy + dp(5.5f), ink);
        ink.clearShadowLayer();
    }

    /** Fills {@link #box} with the picture, centre-cropped, or with a flat tone until it is ready. */
    private void cover(Canvas canvas, Bitmap picture, float radius) {
        paint.setColor(0xff2a3a35);   // also resets the alpha left by an overlay
        if (picture != null) {
            float scale = Math.max(box.width() / picture.getWidth(), box.height() / picture.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(box.left + (box.width() - picture.getWidth() * scale) / 2,
                    box.top + (box.height() - picture.getHeight() * scale) / 2);
            BitmapShader shader = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
        }
        canvas.drawRoundRect(box, radius, radius, paint);
        paint.setShader(null);
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
