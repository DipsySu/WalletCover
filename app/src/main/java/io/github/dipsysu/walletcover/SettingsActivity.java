package io.github.dipsysu.walletcover;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** LSPosed settings entry: pick a picture for each card name. The sample on top shows the stack as the wallet draws it. */
public final class SettingsActivity extends Activity {
    private static final int FULL = -1, WRAP = -2, PICK = 1;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    /** Decoded covers by id and stamp, so a replaced picture is decoded again. */
    private final Map<String, Bitmap> pictures = new HashMap<>();
    private boolean dark;
    private int ink, muted, accent, panel, track, rule;
    private CardPreview preview;
    private LinearLayout list;
    private TextView status;
    private long selectedId = -1;
    /** The card name waiting for the picture picker to return. */
    private String pending;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            pending = state.getString("pending");
            selectedId = state.getLong("selected", -1);
        }
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        ink = dark ? 0xffedf3f1 : 0xff172421;
        muted = dark ? 0xffa8bab5 : 0xff586b65;
        accent = dark ? 0xff67dbb1 : 0xff007751;
        panel = dark ? 0xff202825 : Color.WHITE;
        track = dark ? 0xff36443f : 0xffe0e9e5;
        rule = dark ? 0xff303a36 : 0xffeef2f0;
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        FrameLayout base = new FrameLayout(this);
        base.setForceDarkAllowed(false);
        int bg = dark ? 0xff121816 : 0xfff1f5f3;
        base.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{dark ? 0xff142922 : 0xffe0f2e9, bg, bg}));
        base.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });
        setContentView(base);
        int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : bars, bars);
        LinearLayout content = column();
        int width = getResources().getConfiguration().screenWidthDp > 560 ? dp(536) : FULL;
        base.addView(content, new FrameLayout.LayoutParams(width, FULL, Gravity.CENTER_HORIZONTAL));
        content.setPadding(dp(17), 0, dp(17), 0);

        LinearLayout header = row();
        content.addView(header, full(62));
        TextView back = text("‹", 33, ink);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("返回");
        back.setBackground(ripple());
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(48)));
        TextView title = text("钱包卡面", 23, ink);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);
        String version = Contract.VERSION.replaceFirst("^(\\d+\\.\\d+).*", "$1");
        header.addView(text("  " + version, 13, muted), flex());
        TextView add = text("添加", 14, accent);
        add.setGravity(Gravity.CENTER);
        add.setMinWidth(dp(60));
        add.setBackground(ripple());
        add.setOnClickListener(v -> chooseCard());
        header.addView(add, new LinearLayout.LayoutParams(WRAP, dp(48)));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout controls = column();
        controls.setPadding(0, 0, 0, dp(14));
        scroll.addView(controls, new ScrollView.LayoutParams(FULL, WRAP));
        preview = new CardPreview(this);
        // Keep the sample in view unless vertical space is limited.
        boolean compact = getResources().getConfiguration().screenHeightDp < 640;
        (compact ? controls : content).addView(preview, full(WRAP));
        content.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));

        list = column();
        list.setBackground(shape(panel, 21));
        list.setPadding(dp(14), dp(4), dp(6), dp(4));
        controls.addView(list, spaced(WRAP, 14));
        status = text("", 12, muted);
        status.setGravity(Gravity.CENTER);
        status.setLineSpacing(dp(2), 1);
        controls.addView(status, spaced(WRAP, 13));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("pending", pending);
        state.putLong("selected", selectedId);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    @Override protected void onDestroy() {
        decoder.shutdownNow();
        super.onDestroy();
    }

    private void render() {
        List<CoverStore.Cover> covers = CoverStore.list(this);
        boolean granted = CoverProvider.grant(this);
        long read = CoverStore.lastRead(this);
        status.setText(!granted ? "已保存到本机，请确认已安装钱包后重新打开此页"
                : !CoverProvider.linked(this) ? "钱包尚未读取过设置\n请在 LSPosed 中为本模块勾选钱包，停止并重新打开钱包，再回到此页"
                : "自动保存 · 重新打开钱包即可查看效果" + (read == 0 ? "" : "\n钱包上次读取于"
                + DateUtils.getRelativeTimeSpanString(read, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));

        int selected = 0;
        for (int i = 0; i < covers.size(); i++) if (covers.get(i).id == selectedId) selected = i;
        selectedId = covers.isEmpty() ? -1 : covers.get(selected).id;
        pictures.keySet().removeIf(key -> {
            for (CoverStore.Cover c : covers) if (key(c).equals(key)) return false;
            return true;
        });

        list.removeAllViews();
        if (covers.isEmpty()) {
            TextView empty = text("卡名要和钱包里显示的完全一样", 14, muted);
            empty.setGravity(Gravity.CENTER);
            list.addView(empty, full(72));
        }
        List<String> names = new ArrayList<>();
        List<Bitmap> shown = new ArrayList<>();
        for (int i = 0; i < covers.size(); i++) {
            CoverStore.Cover cover = covers.get(i);
            Bitmap picture = pictures.get(key(cover));
            if (picture == null) decode(cover);
            names.add(cover.name);
            shown.add(picture);
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(rule);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FULL, dp(0.65f));
                lp.rightMargin = dp(8);
                list.addView(line, lp);
            }
            addRow(cover, picture, i == selected);
        }
        preview.show(names, shown, selected);
    }

    private void addRow(CoverStore.Cover cover, Bitmap picture, boolean active) {
        LinearLayout line = row();
        line.setBackground(ripple());
        line.setContentDescription(cover.name + (active ? "，正在预览" : "，点按预览"));
        line.setOnClickListener(v -> { selectedId = cover.id; render(); });
        list.addView(line, full(70));
        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(shape(track, 9));
        thumb.setClipToOutline(true);
        thumb.setImageBitmap(picture);
        line.addView(thumb, new LinearLayout.LayoutParams(dp(76), dp(48)));
        TextView name = text(cover.name, 15, active ? accent : ink);
        name.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(13), 0, dp(6), 0);
        line.addView(name, flex());
        line.addView(action("换图", accent, v -> pick(cover.name)));
        line.addView(action("移除", muted, v -> dialog().setTitle("移除这张卡面？")
                .setMessage("不再替换「" + cover.name + "」的封面。再打开一次钱包后，封面换回钱包自己的图。")
                .setNegativeButton("取消", null)
                .setPositiveButton("移除", (d, w) -> { CoverStore.remove(this, cover.id); render(); }).show()));
    }

    private TextView action(String label, int color, View.OnClickListener click) {
        TextView button = text(label, 14, color);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(dp(52));
        button.setBackground(ripple());
        button.setOnClickListener(click);
        button.setLayoutParams(new LinearLayout.LayoutParams(WRAP, dp(48)));
        return button;
    }

    private static String key(CoverStore.Cover cover) { return cover.id + "-" + cover.stamp; }

    /** Decodes one cover off the main thread, about as wide as the preview. */
    private void decode(CoverStore.Cover cover) {
        String key = key(cover);
        String path = CoverStore.file(this, cover.id).getPath();
        int want = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels / 2);
        decoder.execute(() -> {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);
            options.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, options.outWidth / want)));
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeFile(path, options);
            if (bitmap != null) runOnUiThread(() -> {
                if (isDestroyed() || pictures.containsKey(key)) return;
                pictures.put(key, bitmap);
                render();
            });
        });
    }

    /** Offers the names the wallet reported, minus the ones already set, and a free text entry. */
    private void chooseCard() {
        List<String> names = new ArrayList<>(CoverStore.cards(this));
        for (CoverStore.Cover c : CoverStore.list(this)) names.remove(c.name);
        if (names.isEmpty()) { typeName(); return; }
        names.add("手动输入卡名…");
        dialog().setTitle("选择卡片").setItems(names.toArray(new String[0]), (d, which) -> {
            if (which == names.size() - 1) typeName(); else pick(names.get(which));
        }).show();
    }

    private void typeName() {
        AlertDialog.Builder builder = dialog();
        EditText input = new EditText(builder.getContext());
        input.setSingleLine();
        input.setHint("例如 上海交通卡·交通联合版");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CoverStore.MAX_NAME)});
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input, new FrameLayout.LayoutParams(FULL, WRAP));
        builder.setTitle("卡名").setMessage("要和钱包里显示的完全一样。").setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("选图片", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) pick(name);
                }).show();
    }

    private void pick(String name) {
        pending = name;
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "没有可用的图片选择器", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        String name = pending;
        pending = null;
        Uri picture = data == null ? null : data.getData();
        if (request != PICK || result != RESULT_OK || picture == null || name == null) return;
        new Thread(() -> {
            long id = -1;
            try {
                CoverStore.put(getApplicationContext(), name, picture);
                for (CoverStore.Cover c : CoverStore.list(getApplicationContext())) if (c.name.equals(name)) id = c.id;
            } catch (Exception ignored) { /* reported below */ }
            long stored = id;
            runOnUiThread(() -> {
                if (stored < 0) Toast.makeText(this, "这张图片无法读取", Toast.LENGTH_SHORT).show();
                else selectedId = stored;
                if (!isDestroyed()) render();
            });
        }, "CoverImport").start();
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setText(value);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    private LinearLayout row() {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return line;
    }
    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    private LinearLayout.LayoutParams full(int h) { return new LinearLayout.LayoutParams(FULL, h < 0 ? h : dp(h)); }
    private LinearLayout.LayoutParams flex() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
    private LinearLayout.LayoutParams spaced(int h, int top) {
        LinearLayout.LayoutParams lp = full(h);
        lp.topMargin = dp(top);
        return lp;
    }
    private GradientDrawable shape(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
    private RippleDrawable ripple() {
        return new RippleDrawable(ColorStateList.valueOf(0x267cb79e), null, shape(Color.WHITE, 18));
    }
}
