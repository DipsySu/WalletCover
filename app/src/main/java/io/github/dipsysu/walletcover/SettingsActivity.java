package io.github.dipsysu.walletcover;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** LSPosed settings entry: pick a picture for each card name. */
public final class SettingsActivity extends Activity {
    private static final int FULL = -1, WRAP = -2, PICK = 1;
    private LinearLayout list;
    private TextView status;
    /** The card name waiting for the picture picker to return. */
    private String pending;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) pending = state.getString("pending");
        setTitle("钱包卡面");
        ScrollView scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(page, new FrameLayout.LayoutParams(FULL, WRAP));

        page.addView(text("给钱包里的卡换封面。卡名要和钱包里显示的完全一样。"
                + "选好后重新打开钱包生效。删除后再打开一次钱包，封面恢复原样。", 14));
        status = text("", 13);
        status.setPadding(0, dp(10), 0, dp(6));
        status.setAlpha(0.7f);
        page.addView(status);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        page.addView(list, new LinearLayout.LayoutParams(FULL, WRAP));
        Button add = new Button(this);
        add.setText("添加卡面");
        add.setOnClickListener(v -> chooseCard());
        LinearLayout.LayoutParams addBox = new LinearLayout.LayoutParams(FULL, WRAP);
        addBox.topMargin = dp(12);
        page.addView(add, addBox);
        setContentView(scroll);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("pending", pending);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        boolean granted = CoverProvider.grant(this);
        long read = CoverStore.lastRead(this);
        if (!granted) status.setText("没有找到钱包（com.finshell.wallet）。");
        else if (!CoverProvider.linked(this)) status.setText("钱包还没有读取过这里的设置。"
                + "请在 LSPosed 里为本模块勾选钱包，然后停止并重新打开钱包，再回到这里。");
        else status.setText(read == 0 ? "钱包已连接。" : "钱包上次读取："
                + DateUtils.getRelativeTimeSpanString(read, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));

        list.removeAllViews();
        List<CoverStore.Cover> covers = CoverStore.list(this);
        if (covers.isEmpty()) {
            TextView empty = text("还没有选择卡面。", 14);
            empty.setPadding(0, dp(18), 0, dp(18));
            list.addView(empty);
        }
        for (CoverStore.Cover cover : covers) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setImageBitmap(thumbnail(cover));
            row.addView(thumb, new LinearLayout.LayoutParams(dp(96), dp(60)));
            TextView name = text(cover.name, 16);
            name.setPadding(dp(12), 0, dp(8), 0);
            row.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1));
            row.addView(action("换图", v -> pick(cover.name)));
            row.addView(action("删除", v -> new AlertDialog.Builder(this)
                    .setMessage("不再替换「" + cover.name + "」的封面？")
                    .setPositiveButton("删除", (d, w) -> { CoverStore.remove(this, cover.id); render(); })
                    .setNegativeButton("取消", null).show()));
            list.addView(row, new LinearLayout.LayoutParams(FULL, WRAP));
        }
    }

    private Bitmap thumbnail(CoverStore.Cover cover) {
        String path = CoverStore.file(this, cover.id).getPath();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        options.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, options.outWidth / dp(96))));
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(path, options);
    }

    /** Offers the names the wallet reported, minus the ones already set, and a free text entry. */
    private void chooseCard() {
        List<String> names = new ArrayList<>(CoverStore.cards(this));
        for (CoverStore.Cover c : CoverStore.list(this)) names.remove(c.name);
        if (names.isEmpty()) { typeName(); return; }
        names.add("手动输入卡名…");
        new AlertDialog.Builder(this).setTitle("选择卡片")
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    if (which == names.size() - 1) typeName(); else pick(names.get(which));
                }).show();
    }

    private void typeName() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint("例如 上海交通卡·交通联合版");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CoverStore.MAX_NAME)});
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input, new FrameLayout.LayoutParams(FULL, WRAP));
        new AlertDialog.Builder(this).setTitle("卡名").setView(box)
                .setPositiveButton("选图片", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) pick(name);
                }).setNegativeButton("取消", null).show();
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
            boolean ok;
            try { CoverStore.put(getApplicationContext(), name, picture); ok = true; }
            catch (Exception e) { ok = false; }
            boolean stored = ok;
            runOnUiThread(() -> {
                if (!stored) Toast.makeText(this, "这张图片无法读取", Toast.LENGTH_SHORT).show();
                if (!isDestroyed()) render();
            });
        }, "CoverImport").start();
    }

    private Button action(String label, View.OnClickListener click) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setOnClickListener(click);
        return button;
    }

    private TextView text(String value, int sp) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setLineSpacing(dp(3), 1);
        return view;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
