package io.github.dipsysu.walletcover;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** Local previews only. The wallet always receives the full saved picture. */
final class CardPreview extends View {
    enum Mode {
        STACK("卡堆预览", "卡堆"), CARD("单卡预览", "单卡"), IMAGE("完整图片", "全图");
        final String label, shortLabel;
        Mode(String label, String shortLabel) { this.label = label; this.shortLabel = shortLabel; }
    }

    private static final float RATIO = 1.586f;   // ID-1 card
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Matrix matrix = new Matrix();
    private final Path wave = new Path();
    private final boolean dark;
    private Shader mist, fold, glass, rim, placeholder;
    private String name;
    private Bitmap[] pictures = {};
    private Mode mode = Mode.STACK;

    CardPreview(Context context, boolean dark) {
        super(context);
        this.dark = dark;
        ink.setTypeface(Typeface.DEFAULT_BOLD);
        ink.setTextSize(dp(15.5f));
        ink.setColor(Color.WHITE);
        ink.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{0xff355264, 0xff242d45, 0xff594258}
                        : new int[]{0xff91bada, 0xff8193bb, 0xffeab6a1});
        backdrop.setCornerRadius(dp(20));
        setBackground(backdrop);
        setClipToOutline(true);
    }

    /** Front card first, followed by up to two neighbours. Null bitmaps are still decoding. */
    void show(String name, Bitmap[] pictures, Mode mode) {
        this.name = name;
        this.pictures = pictures;
        this.mode = mode;
        setContentDescription(name == null ? null : mode.label + "，" + name);
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float height = (width - dp(36)) / RATIO + dp(58);
        setMeasuredDimension(width, resolveSize(Math.round(height), heightSpec));
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        if (w == 0 || h == 0) return;
        // The blue-green and dusk folds show through the frosted edges, never over the artwork.
        mist = new RadialGradient(0, h * .68f, w * .76f, dark ? 0xff19635f : 0xff75dac6,
                Color.TRANSPARENT, CLAMP);
        wave.rewind();
        wave.moveTo(0, h * .42f);
        wave.cubicTo(w * .33f, -h * .03f, w * .56f, h * .98f, w, h * .2f);
        wave.lineTo(w, h);
        wave.lineTo(0, h);
        wave.close();
        fold = new LinearGradient(0, h * .42f, w, h, dark ? 0x70203a50 : 0x50448497,
                dark ? 0xb0302753 : 0x997d78b4, CLAMP);
        glass = new LinearGradient(0, 0, w * .7f, h, dark ? 0x55ffffff : 0x8affffff,
                dark ? 0x20293552 : 0x32c5ddfa, CLAMP);
        placeholder = new LinearGradient(0, h * .3f, w, h, dark
                ? new int[]{0xff275451, 0xff263850, 0xff443856}
                : new int[]{0xff287c80, 0xff3f618a, 0xff75568b}, null, CLAMP);
        rim = new LinearGradient(0, 0, w, h, new int[]{0xddffffff, 0x40ffffff, 0x99ffffff},
                null, CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        paint.setShader(mist);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(fold);
        canvas.drawPath(wave, paint);
        paint.setShader(null);

        float height = Math.min((w - dp(36)) / RATIO, h - dp(58));
        if (height <= 0) return;
        float inset = (w - height * RATIO) / 2;
        int behind = name == null ? 2 : mode == Mode.STACK ? pictures.length - 1 : 0;
        float top = (h - height + behind * dp(12)) / 2;
        for (int i = behind; i > 0; i--) {
            float side = inset + i * dp(14), y = top - i * dp(12);
            box.set(side, y, w - side, y + (w - 2 * side) / RATIO);
            drawCard(canvas, name == null ? null : pictures[i], dp(14), true);
        }
        box.set(inset, top, w - inset, top + height);
        Bitmap front = name == null ? null : pictures[0];
        if (mode == Mode.IMAGE && front != null) {
            float scale = Math.min((w - dp(28)) / front.getWidth(), (h - dp(28)) / front.getHeight());
            float x = (w - front.getWidth() * scale) / 2, y = (h - front.getHeight() * scale) / 2;
            box.set(x, y, w - x, h - y);
            drawCard(canvas, front, 0, false);
            return;
        }
        drawCard(canvas, front, dp(16), false);
        if (name != null && mode != Mode.IMAGE) drawLabel(canvas);
    }

    private void drawCard(Canvas canvas, Bitmap picture, float radius, boolean rear) {
        paint.setColor(0x360e1930);
        paint.setShadowLayer(dp(7), 0, dp(3), 0x6009142c);
        canvas.drawRoundRect(box, radius, radius, paint);
        paint.clearShadowLayer();
        paint.setColor(Color.WHITE);
        if (picture == null) {
            paint.setShader(placeholder);
        } else {
            float scale = Math.max(box.width() / picture.getWidth(), box.height() / picture.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(box.left + (box.width() - picture.getWidth() * scale) / 2,
                    box.top + (box.height() - picture.getHeight() * scale) / 2);
            BitmapShader shader = new BitmapShader(picture, CLAMP, CLAMP);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
        }
        canvas.drawRoundRect(box, radius, radius, paint);
        if (rear) {
            paint.setShader(glass);
            canvas.drawRoundRect(box, radius, radius, paint);
        } else if (picture == null) {
            int save = canvas.save();
            canvas.clipPath(wave);
            paint.setShader(null);
            paint.setColor(0x16051c40);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.setColor(Color.WHITE);
            canvas.restoreToCount(save);
        }
        if (radius > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(.9f));
            paint.setShader(rim);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        paint.setShader(null);
    }

    /** The wallet overlays the card name and icon, even on light covers. */
    private void drawLabel(Canvas canvas) {
        paint.setShader(new LinearGradient(0, box.top, 0, box.top + box.height() * .56f,
                0xa0000000, Color.TRANSPARENT, CLAMP));
        canvas.drawRoundRect(box, dp(16), dp(16), paint);
        paint.setShader(null);
        float cx = box.left + dp(30), cy = box.top + dp(30);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, dp(15), paint);
        paint.setColor(0xff172421);
        canvas.drawRoundRect(cx - dp(7.5f), cy - dp(5), cx + dp(7.5f), cy + dp(5), dp(2), dp(2), paint);
        paint.setColor(Color.WHITE);
        canvas.drawRect(cx - dp(7.5f), cy - dp(2.2f), cx + dp(7.5f), cy - dp(.4f), paint);
        float start = cx + dp(25);
        String label = TextUtils.ellipsize(name, ink, box.right - dp(14) - start,
                TextUtils.TruncateAt.END).toString();
        canvas.drawText(label, start, cy - (ink.ascent() + ink.descent()) / 2, ink);
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
