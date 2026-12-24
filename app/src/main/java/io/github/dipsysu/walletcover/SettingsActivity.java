package io.github.dipsysu.walletcover;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** LSPosed settings entry: pick a picture for each card name. The sample on top shows the stack as the wallet draws it. */
public final class SettingsActivity extends Activity {
    private static final int FULL = -1, WRAP = -2, PICK = 1;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    /** Decoded covers by id and stamp, so a replaced picture is decoded again. */
    private final Map<String, Bitmap> pictures = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private final List<CoverRow> rows = new ArrayList<>();
    private final TextView[] tabs = new TextView[CardPreview.Mode.values().length];
    private CardPreview.Mode mode = CardPreview.Mode.STACK;
    private boolean dark, largeText;
    private int ink, muted, accent, panel, track, rule;
    private CardPreview preview;
    private LinearLayout modes, list, firstCover;
    private TextView status, restore;
    private int selected;
    private long selectedId = -1;
    /** The card name waiting for the picture picker to return. */
    private String pending;
    /** An import can finish after a rotation replaced the page that started it. */
    private final ContentObserver stored = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { if (!isDestroyed()) render(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            pending = state.getString("pending");
            selectedId = state.getLong("selected", -1);
            mode = CardPreview.Mode.valueOf(state.getString("mode", mode.name()));
        }
        Configuration config = getResources().getConfiguration();
        dark = (config.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean compact = config.screenHeightDp < 640;
        boolean split = compact && config.screenWidthDp >= 660;
        int maxWidth = split ? 940 : 536;
        int available = Math.min(config.screenWidthDp, maxWidth) - 34;
        // Allow four characters and a little space on either side of each tab.
        largeText = (split ? (available - 14) / 2 : available) < 3 * (56 * config.fontScale + 16);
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
        int width = config.screenWidthDp > maxWidth ? dp(maxWidth) : FULL;
        base.addView(content, new FrameLayout.LayoutParams(width, FULL, Gravity.CENTER_HORIZONTAL));
        content.setPadding(dp(17), 0, dp(17), 0);

        LinearLayout header = row();
        header.setMinimumHeight(dp(62));
        content.addView(header, full(WRAP));
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setColorFilter(ink);
        back.setContentDescription("返回");
        back.setBackground(ripple());
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams backSize = new LinearLayout.LayoutParams(dp(48), dp(48));
        backSize.leftMargin = -dp(8);
        header.addView(back, backSize);
        TextView title = text("钱包卡面", 23, ink);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);
        String version = Contract.VERSION.replaceFirst("^(\\d+\\.\\d+).*", "$1");
        header.addView(text(largeText ? "" : "  " + version, 13, muted), flex());
        restore = action("还原默认", muted, v -> confirmRestore());
        restore.setMinWidth(dp(76));
        boolean restoreInHeader = available >= 176 + 130 * config.fontScale;
        if (restoreInHeader) header.addView(restore);
        TextView add = action("添加", accent, v -> chooseCard());
        add.setMinWidth(dp(60));
        header.addView(add);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout controls = column();
        controls.setPadding(0, 0, 0, dp(14));
        scroll.addView(controls, new ScrollView.LayoutParams(FULL, WRAP));
        FrameLayout stage = new FrameLayout(this);
        preview = new CardPreview(this, dark);
        stage.addView(preview, new FrameLayout.LayoutParams(FULL, WRAP));
        firstCover = column();
        firstCover.setGravity(Gravity.CENTER);
        firstCover.setPadding(dp(24), dp(24), dp(24), 0);
        firstCover.setBackground(ripple());
        firstCover.setOnClickListener(v -> chooseCard());
        TextView prompt = text("添加第一张卡面", 16, Color.WHITE);
        prompt.setTypeface(Typeface.DEFAULT_BOLD);
        prompt.setGravity(Gravity.CENTER);
        prompt.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_add, 0, 0);
        prompt.setCompoundDrawablePadding(dp(10));
        firstCover.addView(prompt);
        stage.addView(firstCover, new FrameLayout.LayoutParams(FULL, FULL));
        // A short landscape window has room for the preview alongside the controls.
        LinearLayout settings = content;
        if (split) {
            LinearLayout panes = new LinearLayout(this);
            panes.setPadding(0, 0, 0, dp(10));
            content.addView(panes, new LinearLayout.LayoutParams(FULL, 0, 1));
            LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, WRAP, 1);
            left.rightMargin = dp(14);
            panes.addView(stage, left);
            settings = column();
            panes.addView(settings, new LinearLayout.LayoutParams(0, FULL, 1));
        } else {
            (compact ? controls : content).addView(stage, full(WRAP));
        }
        modes = row();
        modes.setBackground(shape(dark ? 0xff27342f : 0xffdde8e3, 16));
        modes.setPadding(dp(4), dp(4), dp(4), dp(4));
        modes.setMinimumHeight(dp(48));
        (compact && !split ? controls : settings).addView(modes, spaced(WRAP, split ? 0 : 12));
        for (CardPreview.Mode option : CardPreview.Mode.values()) {
            TextView tab = tabs[option.ordinal()] = text(largeText ? option.shortLabel : option.label, 14, ink);
            tab.setContentDescription(option.label);
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(v -> {
                mode = option;
                showPreview();
            });
            modes.addView(tab, new LinearLayout.LayoutParams(0, FULL, 1));
        }
        settings.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));

        list = column();
        list.setBackground(shape(panel, 21));
        list.setPadding(dp(12), dp(4), dp(6), dp(4));
        controls.addView(list, spaced(WRAP, 14));
        if (!restoreInHeader) {
            restore.setBackground(new RippleDrawable(ColorStateList.valueOf(0x267cb79e), shape(panel, 16), null));
            controls.addView(restore, spaced(48, 12));
        }
        status = text("", 12, muted);
        status.setGravity(Gravity.CENTER);
        status.setLineSpacing(dp(2), 1);
        controls.addView(status, spaced(WRAP, 13));
        try { getContentResolver().registerContentObserver(Contract.URI, true, stored); }
        catch (RuntimeException ignored) { /* the page still renders on resume */ }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("pending", pending);
        state.putLong("selected", selectedId);
        state.putString("mode", mode.name());
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    @Override protected void onDestroy() {
        decoder.shutdownNow();
        getContentResolver().unregisterContentObserver(stored);
        super.onDestroy();
    }

    private void render() {
        List<CoverStore.Cover> covers = CoverStore.list(this);
        boolean granted = CoverProvider.grant(this);
        long read = CoverStore.lastRead(this);
        status.setText(!granted ? (covers.isEmpty() ? "" : "已保存到本机，") + "请确认已安装钱包后重新打开此页"
                : !CoverProvider.linked(this) ? "钱包尚未读取过设置\n请在 LSPosed 中为本模块勾选钱包，停止并重新打开钱包，再回到此页"
                : "自动保存 · 重新打开钱包即可查看效果" + (read == 0 ? "" : "\n钱包上次读取于"
                + DateUtils.getRelativeTimeSpanString(read, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));

        selected = 0;
        for (int i = 0; i < covers.size(); i++) if (covers.get(i).id == selectedId) selected = i;
        selectedId = covers.isEmpty() ? -1 : covers.get(selected).id;
        pictures.keySet().removeIf(key -> {
            for (CoverStore.Cover c : covers) if (key(c).equals(key)) return false;
            return true;
        });

        rows.clear();
        list.removeAllViews();
        restore.setVisibility(covers.isEmpty() ? View.GONE : View.VISIBLE);
        firstCover.setVisibility(covers.isEmpty() ? View.VISIBLE : View.GONE);
        modes.setVisibility(covers.isEmpty() ? View.GONE : View.VISIBLE);
        tabs[CardPreview.Mode.STACK.ordinal()].setVisibility(covers.size() > 1 ? View.VISIBLE : View.GONE);
        if (covers.isEmpty()) {
            TextView empty = text("选好卡片后，为它选择一张图片。\n手动输入的卡名须与钱包一致。", 14, muted);
            empty.setPadding(dp(10), dp(14), dp(16), dp(14));
            empty.setLineSpacing(dp(4), 1);
            empty.setGravity(Gravity.CENTER);
            list.addView(empty, full(WRAP));
        }
        for (int i = 0; i < covers.size(); i++) {
            CoverStore.Cover cover = covers.get(i);
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(rule);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FULL, dp(0.65f));
                lp.setMargins(dp(4), 0, dp(10), 0);
                list.addView(line, lp);
            }
            CoverRow row = new CoverRow(cover, i);
            rows.add(row);
            list.addView(row, full(WRAP));
            Bitmap picture = pictures.get(key(cover));
            if (picture == null) decode(cover);
            else row.thumb.setImageBitmap(picture);
        }
        showPreview();
    }

    private void showPreview() {
        if (rows.isEmpty()) {
            preview.show(null, new Bitmap[0], mode);
            return;
        }
        CardPreview.Mode visible = rows.size() == 1 && mode == CardPreview.Mode.STACK
                ? CardPreview.Mode.CARD : mode;
        for (CardPreview.Mode option : CardPreview.Mode.values()) {
            TextView tab = tabs[option.ordinal()];
            boolean active = option == visible;
            if (tab.getBackground() != null && tab.isSelected() == active) continue;
            tab.setSelected(active);
            tab.setBackground(active ? shape(panel, 13) : ripple());
            tab.setTextColor(active ? accent : muted);
            tab.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        Bitmap[] stack = new Bitmap[Math.min(3, rows.size())];
        for (int i = 0; i < stack.length; i++) {
            CoverStore.Cover cover = rows.get((selected + i) % rows.size()).cover;
            stack[i] = pictures.get(key(cover));
        }
        preview.show(rows.get(selected).cover.name, stack, visible);
    }

    private final class CoverRow extends LinearLayout {
        final CoverStore.Cover cover;
        final ImageView thumb = new ImageView(SettingsActivity.this);
        final FrameLayout frame = new FrameLayout(SettingsActivity.this);
        final ImageView check = new ImageView(SettingsActivity.this);
        final TextView name;

        CoverRow(CoverStore.Cover cover, int index) {
            super(SettingsActivity.this);
            this.cover = cover;
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(66));
            setPadding(0, dp(4), 0, dp(4));
            setBackground(ripple());
            setOnClickListener(v -> {
                rows.get(selected).highlight(false);
                selected = index;
                selectedId = cover.id;
                highlight(true);
                showPreview();
                // On short displays the preview scrolls with the list.
                preview.requestRectangleOnScreen(new Rect(0, 0, preview.getWidth(), preview.getHeight()));
            });
            addView(frame, new LayoutParams(dp(76), dp(51)));
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(shape(track, 8));
            thumb.setClipToOutline(true);
            frame.addView(thumb, new FrameLayout.LayoutParams(dp(68), dp(43), Gravity.CENTER));
            check.setImageResource(R.drawable.ic_check);
            check.setColorFilter(panel);
            GradientDrawable badge = shape(accent, 10);
            badge.setStroke(dp(1.5f), panel);
            check.setBackground(badge);
            frame.addView(check, new FrameLayout.LayoutParams(dp(19), dp(19), Gravity.END | Gravity.BOTTOM));
            name = text(cover.name, 15, ink);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(10), 0, dp(4), 0);
            addView(name, flex());
            LinearLayout actions = largeText ? column() : this;
            if (largeText) addView(actions);
            actions.addView(action("换图", accent, v -> pick(cover.name)));
            actions.addView(action("移除", muted, v -> confirmRemove(cover)));
            highlight(index == selected);
        }

        void highlight(boolean active) {
            setContentDescription(cover.name + (active ? "，正在预览" : "，点按预览"));
            name.setTextColor(active ? accent : ink);
            name.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            check.setVisibility(active ? VISIBLE : GONE);
            if (active) {
                GradientDrawable ring = shape(Color.TRANSPARENT, 12);
                ring.setStroke(dp(1.8f), accent);
                frame.setBackground(ring);
            } else frame.setBackground(null);
        }
    }

    private void confirmRemove(CoverStore.Cover cover) {
        present(dialog().setTitle("移除这张卡面？")
                .setMessage("将停止替换「" + cover.name + "」的封面。重新打开钱包后生效。")
                .setNegativeButton("取消", null)
                .setPositiveButton("移除", (d, w) -> { CoverStore.remove(this, cover.id); render(); }));
    }

    private void confirmRestore() {
        List<CoverStore.Cover> confirmed = CoverStore.list(this);
        if (confirmed.isEmpty()) { render(); return; }
        present(dialog().setTitle("还原全部卡面？")
                .setMessage("将移除 " + confirmed.size() + " 张自定义卡面，保留钱包里的卡片和相册原图。"
                        + "\n\n重新打开钱包后生效。没有原封面记录的卡片，需要等钱包刷新。")
                .setNegativeButton("取消", null)
                .setPositiveButton("全部还原", (d, w) -> {
                    boolean restored = CoverStore.restoreDefaults(this, confirmed);
                    if (restored) mode = CardPreview.Mode.STACK;
                    render();
                    Toast.makeText(this, restored ? "已取消全部替换，请重新打开钱包" : "未能还原，请核对卡面后重试",
                            Toast.LENGTH_LONG).show();
                }));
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
        if (!loading.add(key)) return;
        String path = CoverStore.file(this, cover.id).getPath();
        int want = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels / 2);
        decoder.execute(() -> {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);
            options.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, options.outWidth / want)));
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeFile(path, options);
            runOnUiThread(() -> {
                loading.remove(key);
                if (isDestroyed() || bitmap == null) return;
                for (CoverRow row : rows) {
                    if (!key(row.cover).equals(key)) continue;
                    pictures.put(key, bitmap);
                    row.thumb.setImageBitmap(bitmap);
                    showPreview();
                    break;
                }
            });
        });
    }

    /** Offers the names the wallet reported, minus the ones already set, and a free text entry. */
    private void chooseCard() {
        List<String> names = CoverStore.cards(this);
        boolean reported = !names.isEmpty();
        for (CoverStore.Cover c : CoverStore.list(this)) names.remove(c.name);
        if (names.isEmpty()) {
            typeName(reported ? "钱包里已识别的卡片都已设置卡面。" : "暂未读取到卡名，可先打开钱包同步。");
            return;
        }
        names.add("手动输入卡名…");
        present(dialog().setTitle("选择卡片").setItems(names.toArray(new String[0]), (d, which) -> {
            if (which == names.size() - 1) typeName(""); else pick(names.get(which));
        }));
    }

    private void typeName(String hint) {
        AlertDialog.Builder builder = dialog();
        EditText input = new EditText(builder.getContext());
        input.setSingleLine();
        input.setTextSize(16);
        input.setTextColor(ink);
        input.setHintTextColor(muted);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setBackground(shape(rule, 12));
        input.setHint("例如 上海交通卡·交通联合版");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CoverStore.MAX_NAME)});
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(24), 0, dp(24), dp(6));
        box.addView(input, new FrameLayout.LayoutParams(FULL, WRAP));
        present(builder.setTitle("输入卡名").setMessage(hint + "手动添加请填写钱包里显示的完整名称。").setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("选图片", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) pick(name);
                }));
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

    private void present(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(shape(panel, 21), dp(16)));
        dialog.show();
        TextView cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        TextView confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (cancel != null) cancel.setTextColor(muted);
        if (confirm != null) confirm.setTextColor(accent);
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
