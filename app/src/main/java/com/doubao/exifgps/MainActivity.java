package com.doubao.exifgps;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import androidx.exifinterface.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.database.Cursor;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_PICK_FILES = 1001;
    private static final int REQ_PICK_TREE = 1002;
    private static final int REQ_MAP = 1003;

    private final List<Uri> targets = new ArrayList<>();
    private final List<String> targetNames = new ArrayList<>();

    private TextView tvPicked;
    private TextView tvCurrentGps;
    private TextView tvLog;
    private volatile long placeToken;
    private EditText etLat;
    private EditText etLon;
    private EditText etTime;
    private EditText etPlace;
    private Switch swGcj;
    private Button btnWrite;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StringBuilder logBuf = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        ensureMediaLocationPermission();
        loadPrefs();
    }

    // ---------------- UI ----------------

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.parseColor("#F6F6F8"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("EXIF 位置写入");
        title.setTextSize(22);
        title.setTextColor(Color.parseColor("#111111"));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("给图片写入经度/纬度与拍摄时间，直接走系统 ExifInterface，不改图像数据");
        sub.setTextSize(13);
        sub.setTextColor(Color.parseColor("#777777"));
        sub.setPadding(0, dp(4), 0, dp(14));
        root.addView(sub);

        btnWrite = null;

        Button btnFiles = mkButton("选择图片（可多选）");
        btnFiles.setOnClickListener(v -> pickFiles());
        root.addView(btnFiles);

        Button btnTree = mkButton("选整个文件夹（批量）");
        btnTree.setOnClickListener(v -> pickTree());
        root.addView(btnTree);

        Button btnClear = mkButton("清空已选");
        btnClear.setOnClickListener(v -> {
            targets.clear();
            targetNames.clear();
            updatePickedText();
            log("已清空选择");
        });
        root.addView(btnClear);

        tvPicked = new TextView(this);
        tvPicked.setTextSize(13);
        tvPicked.setTextColor(Color.parseColor("#333333"));
        tvPicked.setPadding(0, dp(10), 0, dp(4));
        tvPicked.setText("未选择图片");
        root.addView(tvPicked);

        tvCurrentGps = new TextView(this);
        tvCurrentGps.setTextSize(12);
        tvCurrentGps.setTextColor(Color.parseColor("#666666"));
        tvCurrentGps.setPadding(0, dp(2), 0, dp(12));
        tvCurrentGps.setText("当前第一张的位置：—");
        root.addView(tvCurrentGps);

        Button btnMeta = mkButton("查看这张图的全部元数据");
        btnMeta.setTextSize(14);
        btnMeta.setOnClickListener(v -> openMetadata());
        root.addView(btnMeta);

        root.addView(mkLabel("纬度（十进制，北纬为正）"));
        etLat = mkInput("例如 30.1400");
        root.addView(etLat);

        root.addView(mkLabel("经度（十进制，东经为正）"));
        etLon = mkInput("例如 118.1700");
        root.addView(etLon);

        Button btnPaste = mkButton("从剪贴板粘贴坐标");
        btnPaste.setOnClickListener(v -> pasteCoord());
        root.addView(btnPaste);

        Button btnMap = mkButton("在地图上选位置");
        btnMap.setBackgroundColor(Color.parseColor("#1F9E6B"));
        btnMap.setTextColor(Color.WHITE);
        btnMap.setOnClickListener(v -> openMap(null));
        root.addView(btnMap);

        root.addView(mkLabel("也可以直接搜地名（如 黄山风景区、西湖、故宫）"));
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        etPlace = new EditText(this);
        etPlace.setHint("输入地名");
        etPlace.setTextSize(15);
        etPlace.setSingleLine(true);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etPlace.setLayoutParams(elp);
        searchRow.addView(etPlace);

        Button btnGo = new Button(this);
        btnGo.setText("搜索");
        btnGo.setAllCaps(false);
        btnGo.setTextSize(14);
        btnGo.setOnClickListener(v -> openMap(etPlace.getText().toString().trim()));
        searchRow.addView(btnGo);

        root.addView(searchRow);

        swGcj = new Switch(this);
        swGcj.setText("输入的是高德/腾讯坐标（GCJ-02），自动转 WGS-84");
        swGcj.setTextSize(13);
        swGcj.setChecked(true);
        swGcj.setPadding(0, dp(10), 0, dp(6));
        root.addView(swGcj);

        root.addView(mkLabel("拍摄时间（留空 = 保住照片原始时间，不会写成现在）"));
        etTime = mkInput("2026:12:22 20:41:00");
        etTime.setInputType(InputType.TYPE_CLASS_TEXT);
        root.addView(etTime);

        btnWrite = mkButton("写入到已选图片");
        btnWrite.setBackgroundColor(Color.parseColor("#2E6BE6"));
        btnWrite.setTextColor(Color.WHITE);
        btnWrite.setOnClickListener(v -> doWrite());
        root.addView(btnWrite);

        TextView tips = new TextView(this);
        tips.setTextSize(12);
        tips.setTextColor(Color.parseColor("#999999"));
        tips.setPadding(0, dp(14), 0, dp(8));
        tips.setText("建议：先在 1 张图上试。写入后打开相册确认能显示，再批量。\n"
                + "如果相册里原来就看不到某张图，先重启手机让媒体库重扫，再来写。");
        root.addView(tips);

        tvLog = new TextView(this);
        tvLog.setTextSize(12);
        tvLog.setTextColor(Color.parseColor("#444444"));
        tvLog.setTextIsSelectable(true);
        tvLog.setPadding(0, dp(8), 0, 0);
        root.addView(tvLog);

        return scroll;
    }

    private Button mkButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView mkLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(Color.parseColor("#555555"));
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private EditText mkInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(15);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        return e;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------------- 选择 ----------------

    private void pickFiles() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(i, REQ_PICK_FILES);
    }

    private void pickTree() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(i, REQ_PICK_TREE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;

        if (requestCode == REQ_PICK_FILES) {
            targets.clear();
            targetNames.clear();
            if (data.getClipData() != null) {
                ClipData cd = data.getClipData();
                for (int k = 0; k < cd.getItemCount(); k++) {
                    addTarget(cd.getItemAt(k).getUri());
                }
            } else if (data.getData() != null) {
                addTarget(data.getData());
            }
            updatePickedText();
            showFirstGps();
        } else if (requestCode == REQ_PICK_TREE) {
            collectFromTree(data.getData());
            updatePickedText();
            showFirstGps();
        } else if (requestCode == REQ_MAP) {
            double lat = data.getDoubleExtra("lat", 0);
            double lon = data.getDoubleExtra("lon", 0);
            etLat.setText(String.format(Locale.US, "%.6f", lat));
            etLon.setText(String.format(Locale.US, "%.6f", lon));
            swGcj.setChecked(true);
            log(String.format(Locale.US, "地图选点：%.6f, %.6f（高德坐标，写入时会转 WGS-84）", lat, lon));
        }
    }

    private void addTarget(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignore) {
        }
        targets.add(uri);
        targetNames.add(queryName(uri));
    }

    private void collectFromTree(Uri treeUri) {
        try {
            getContentResolver().takePersistableUriPermission(treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignore) {
        }
        targets.clear();
        targetNames.clear();
        String treeDocId = DocumentsContract.getTreeDocumentId(treeUri);
        walk(treeUri, treeDocId, 0);
    }

    private void walk(Uri treeUri, String parentDocId, int depth) {
        if (depth > 3) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        Cursor c = null;
        try {
            ContentResolver cr = getContentResolver();
            c = cr.query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
            while (c != null && c.moveToNext()) {
                String docId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    walk(treeUri, docId, depth + 1);
                } else if (mime != null && mime.startsWith("image/")) {
                    Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    targets.add(fileUri);
                    targetNames.add(name);
                }
            }
        } catch (Exception e) {
            log("遍历文件夹出错：" + e.getMessage());
        } finally {
            if (c != null) c.close();
        }
    }

    private String queryName(Uri uri) {
        String name = uri.getLastPathSegment();
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignore) {
        } finally {
            if (c != null) c.close();
        }
        return name == null ? "未知" : name;
    }

    private void updatePickedText() {
        if (targets.isEmpty()) {
            tvPicked.setText("未选择图片");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("已选 ").append(targets.size()).append(" 张：\n");
        int show = Math.min(targets.size(), 6);
        for (int k = 0; k < show; k++) {
            sb.append("· ").append(targetNames.get(k)).append("\n");
        }
        if (targets.size() > show) sb.append("· …等 ").append(targets.size()).append(" 张\n");
        tvPicked.setText(sb.toString());
    }

    private void showFirstGps() {
        if (targets.isEmpty()) return;
        Uri first = targets.get(0);
        String name = targetNames.get(0);
        ui.post(() -> {
            ExifInterface exif = openExif(first);
            String info = gpsTextOf(exif);
            String t = exif == null ? null : exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (t == null || t.isEmpty()) {
                long lm = lastModifiedMs(first);
                t = lm > 0 ? mtimeToExif(lm) + "（取自文件时间）" : "没有拍摄时间";
            }
            final String base = name + "\n拍摄时间：" + t + "\n当前位置：" + info;
            tvCurrentGps.setText(base);
            if (!info.startsWith("无 GPS")) {
                String[] parts = info.split("\\|");
                try {
                    if (parts.length >= 2) {
                        etLat.setText(parts[0].trim());
                        etLon.setText(parts[1].trim());
                        final double la = Double.parseDouble(parts[0].trim());
                        final double lo = Double.parseDouble(parts[1].trim());
                        final long token = ++placeToken;
                        tvCurrentGps.setText(base + "\n地名：查询中…");
                        new Thread(() -> {
                            final String loc = Geo.reverse(la, lo);
                            runOnUiThread(() -> {
                                if (token != placeToken) return;
                                tvCurrentGps.setText(base + "\n地名：" +
                                        (loc == null ? "查不到（离线或无匹配）" : loc));
                            });
                        }).start();
                    }
                } catch (Exception ignore) {
                }
            }
        });
    }

    private void openMetadata() {
        if (targets.isEmpty()) {
            log("先选图片");
            return;
        }
        Intent i = new Intent(this, MetadataActivity.class);
        i.setData(targets.get(0));
        i.putExtra("name", targetNames.get(0));
        startActivity(i);
    }

    // ---------------- 读取 ----------------

    private ExifInterface openExif(Uri uri) {
        // 整份文件先落地到缓存，再用文件构造器解析：HEIC / JPEG 都能稳定读出 GPS
        File f = new File(getCacheDir(), "read_" + System.nanoTime() + ".img");
        try {
            copyUriToFile(uri, f);
            return new ExifInterface(f.getAbsolutePath());
        } catch (Exception e) {
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private String gpsTextOf(ExifInterface exif) {
        if (exif == null) return "读取失败";
        float[] latlon = new float[2];
        if (exif.getLatLong(latlon)) {
            if (Math.abs(latlon[0]) < 0.00005 && Math.abs(latlon[1]) < 0.00005) {
                return "原图是空的 0,0 坐标（无效）";
            }
            return String.format(Locale.US, "%.6f | %.6f ", latlon[0], latlon[1]);
        }
        return "无 GPS 信息";
    }

    private String readGpsText(Uri uri) {
        return gpsTextOf(openExif(uri));
    }

    private String readExifTime(Uri uri) {
        ExifInterface exif = openExif(uri);
        if (exif == null) return null;
        String t = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
        if (t == null || t.trim().isEmpty()) {
            t = exif.getAttribute(ExifInterface.TAG_DATETIME);
        }
        return t == null ? null : t.trim();
    }

    private long lastModifiedMs(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri,
                    new String[]{DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (Exception ignore) {
        } finally {
            if (c != null) c.close();
        }
        return 0;
    }

    private String mtimeToExif(long ms) {
        if (ms <= 0) return null;
        return new java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.CHINA)
                .format(new java.util.Date(ms));
    }

    private long exifTimeToMs(String exifTime) {
        if (exifTime == null || exifTime.trim().isEmpty()) return 0;
        try {
            String t = exifTime.trim();
            if (t.length() > 19) t = t.substring(0, 19);
            return new java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.CHINA)
                    .parse(t).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------- 写入 ----------------

    private void pasteCoord() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || cm.getPrimaryClip() == null) {
                log("剪贴板为空");
                return;
            }
            CharSequence text = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            String raw = text == null ? "" : text.toString();
            double[] ll = parseCoord(raw);
            if (ll == null) {
                log("剪贴板内容认不出坐标：" + raw);
                return;
            }
            etLat.setText(String.format(Locale.US, "%.6f", ll[0]));
            etLon.setText(String.format(Locale.US, "%.6f", ll[1]));
            log("已从剪贴板填入：" + ll[0] + ", " + ll[1]);
        } catch (Exception e) {
            log("粘贴失败：" + e.getMessage());
        }
    }

    private double[] parseCoord(String raw) {
        try {
            String s = raw.replaceAll("[^0-9.,\\-]", " ").trim();
            String[] arr = s.split("[,\\s]+");
            List<Double> nums = new ArrayList<>();
            for (String p : arr) {
                if (p.isEmpty()) continue;
                String cleaned = p.replace(",", ".");
                if (cleaned.equals(".") || cleaned.equals("-")) continue;
                try {
                    nums.add(Double.parseDouble(cleaned));
                } catch (Exception ignore) {
                }
            }
            if (nums.size() >= 2) {
                return new double[]{nums.get(0), nums.get(1)};
            }
        } catch (Exception ignore) {
        }
        return null;
    }

    private void openMap(String keyword) {
        Intent i = new Intent(this, MapPickActivity.class);
        double initLat = 39.0842, initLon = 117.2009;
        float zoom = 12f;
        Double la = parseDoubleSafe(etLat.getText().toString());
        Double lo = parseDoubleSafe(etLon.getText().toString());
        if (la != null && lo != null && Math.abs(la) <= 90 && Math.abs(lo) <= 180) {
            if (swGcj.isChecked()) {
                initLat = la;
                initLon = lo;
            } else {
                double[] g = CoordConv.wgs84ToGcj02(la, lo);
                initLat = g[0];
                initLon = g[1];
            }
            zoom = 15f;
        }
        i.putExtra("lat", initLat);
        i.putExtra("lon", initLon);
        i.putExtra("zoom", keyword != null && !keyword.isEmpty() ? 12f : zoom);
        if (keyword != null && !keyword.isEmpty()) i.putExtra("q", keyword);
        startActivityForResult(i, REQ_MAP);
    }

    private void doWrite() {
        if (targets.isEmpty()) {
            log("先选图片");
            return;
        }
        Double lat = parseDoubleSafe(etLat.getText().toString());
        Double lon = parseDoubleSafe(etLon.getText().toString());
        if (lat == null || lon == null) {
            log("经度纬度没填对");
            return;
        }
        if (Math.abs(lat) > 90 || Math.abs(lon) > 180) {
            log("经纬度超出范围");
            return;
        }
        boolean gcj = swGcj.isChecked();
        final double[] wgs = gcj ? CoordConv.gcj02ToWgs84(lat, lon) : new double[]{lat, lon};
        if (gcj) {
            log(String.format(Locale.US, "GCJ-02 %.6f,%.6f → WGS-84 %.6f,%.6f", lat, lon, wgs[0], wgs[1]));
        }
        String timeStr = etTime.getText().toString().trim();
        if (!timeStr.isEmpty() && !timeStr.matches("\\d{4}:\\d{2}:\\d{2} \\d{2}:\\d{2}:\\d{2}")) {
            log("时间格式要像 2026:12:22 20:41:00");
            return;
        }
        savePrefs(etLat.getText().toString(), etLon.getText().toString(), gcj, timeStr);

        btnWrite.setEnabled(false);
        btnWrite.setText("写入中…");
        final String userTime = timeStr.isEmpty() ? null : timeStr;
        final List<Uri> list = new ArrayList<>(targets);
        final List<String> names = new ArrayList<>(targetNames);

        new Thread(() -> {
            int ok = 0, fail = 0;
            for (int k = 0; k < list.size(); k++) {
                Uri uri = list.get(k);
                String nm = k < names.size() ? names.get(k) : ("#" + (k + 1));
                try {
                    // 先抓住这张图原本的时间，再动手改
                    String origExif = readExifTime(uri);
                    long origMtime = lastModifiedMs(uri);
                    String effectiveTime;
                    String timeNote;
                    if (userTime != null) {
                        effectiveTime = userTime;
                        timeNote = "时间：改成 " + userTime;
                    } else if (origExif != null && !origExif.isEmpty()) {
                        effectiveTime = origExif;
                        timeNote = "时间：沿用原拍摄时间 " + origExif;
                    } else {
                        effectiveTime = mtimeToExif(origMtime);
                        timeNote = effectiveTime == null
                                ? "时间：原图没有时间可用，不动"
                                : "时间：原图无拍摄时间，用文件时间 " + effectiveTime + " 补上";
                    }

                    writeOne(uri, wgs[0], wgs[1], effectiveTime);
                    refreshMedia(uri, effectiveTime, origMtime);
                    ok++;
                    appendLogUi("✓ " + nm + "  " + timeNote);
                } catch (Exception e) {
                    fail++;
                    appendLogUi("✗ " + nm + "  " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
                if (list.size() > 1) {
                    try {
                        Thread.sleep(220);
                    } catch (InterruptedException ignore) {
                    }
                }
            }
            final int fok = ok, ffail = fail;
            ui.post(() -> {
                btnWrite.setEnabled(true);
                btnWrite.setText("写入到已选图片");
                appendLogUi("完成：成功 " + fok + " 张，失败 " + ffail + " 张");
                appendLogUi("现在打开相册看能否显示；若仍不显示，锁屏等 1 分钟或重启相册。");
            });
        }).start();
    }

    private Double parseDoubleSafe(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private void writeOne(Uri uri, double lat, double lon, String dt) throws IOException {
        // 硬保护：没有「读取照片位置」权限时，读到的可能是系统脱敏副本，
        // 此时整份写回会把真实 GPS 抹掉，宁可不写。
        if (Build.VERSION.SDK_INT >= 29 && !hasMediaLocation()
                && !"file".equals(uri.getScheme())) {
            ensureMediaLocationPermission();
            throw new IOException("缺「读取照片位置」权限，已弹申请，允许后再点一次");
        }
        ContentResolver cr = getContentResolver();

        // 1. 原图完整副本，作为回滚源
        File origin = new File(getCacheDir(), "origin_" + System.nanoTime() + ".img");
        copyUriToFile(uri, origin);

        // 2. 工作副本，所有修改都在它上面做，原副本保持干净
        File work = new File(getCacheDir(), "work_" + System.nanoTime() + ".img");
        copyFileToFile(origin, work);

        try {
            ExifInterface exif = new ExifInterface(work.getAbsolutePath());
            apply(exif, lat, lon, dt);
            exif.saveAttributes();

            // 3. 先在本地副本上自检，坐标真的读得回来才往下走
            ExifInterface check = new ExifInterface(work.getAbsolutePath());
            float[] ll = new float[2];
            boolean ok = check.getLatLong(ll)
                    && (Math.abs(ll[0]) > 0.000001 || Math.abs(ll[1]) > 0.000001);
            if (!ok) {
                throw new IOException("改完读不回坐标，放弃写入");
            }

            // 4. 整份写回原文件
            InputStream in = new FileInputStream(work);
            OutputStream out = cr.openOutputStream(uri, "wt");
            if (out == null) throw new IOException("没有写权限");
            copy(in, out);
            in.close();
            out.close();

            // 5. 回读确认
            String back = readGpsText(uri);
            if (back.startsWith("无 GPS") || back.startsWith("读取失败") || back.contains("无效")) {
                throw new IOException("写回去了但读不回坐标（" + back + "）");
            }
        } catch (Exception e) {
            // 任何一步不对，用干净副本把原图写回去
            try {
                InputStream in2 = new FileInputStream(origin);
                OutputStream out2 = cr.openOutputStream(uri, "wt");
                if (out2 != null) {
                    copy(in2, out2);
                    out2.close();
                }
                in2.close();
            } catch (Exception rollbackErr) {
                //noinspection ResultOfMethodCallIgnored
                work.delete();
                //noinspection ResultOfMethodCallIgnored
                origin.delete();
                throw new IOException("写入失败且回滚失败：" + e.getMessage());
            }
            throw new IOException("已恢复原图：" + e.getMessage());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            work.delete();
            //noinspection ResultOfMethodCallIgnored
            origin.delete();
        }
    }

    private void copyUriToFile(Uri uri, File target) throws IOException {
        uri = requireOriginal(uri);
        InputStream in = null;
        OutputStream out = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException("读不到原图");
            out = new FileOutputStream(target);
            copy(in, out);
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignore) {}
            if (out != null) try { out.close(); } catch (Exception ignore) {}
        }
    }

    // ===== 关键：绕过 MediaStore 对第三方 App 的 GPS 脱敏 =====
    // Android 10 起，App 通过 content:// 拿到的是「去过位置」的副本，
    // 声明并授权 ACCESS_MEDIA_LOCATION 后再 setRequireOriginal 才拿得到原图。
    private static final int REQ_MEDIA_LOC = 4101;

    private boolean hasMediaLocation() {
        if (Build.VERSION.SDK_INT < 29) return true;
        return checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureMediaLocationPermission() {
        if (!hasMediaLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_MEDIA_LOCATION}, REQ_MEDIA_LOC);
        }
    }

    /** 把选图拿到的 Uri 换成能读到原始（未脱敏）字节的 Uri */
    private Uri requireOriginal(Uri uri) {
        if (uri == null) return null;
        try {
            String s = uri.toString();
            // 文件管理器选的：documentId 形如 "primary:DCIM/xxx.jpg"，直接拼真实路径读，最干净
            if (s.startsWith("content://com.android.externalstorage.documents")) {
                String docId = DocumentsContract.getDocumentId(uri);
                if (docId != null && docId.startsWith("primary:")) {
                    File f = new File("/storage/emulated/0/" + docId.substring("primary:".length()));
                    if (f.exists() && f.canRead()) return Uri.fromFile(f);
                }
            }
            if (Build.VERSION.SDK_INT >= 29 && hasMediaLocation()) {
                Uri media = toMediaStoreUri(uri);
                if (media != null) return MediaStore.setRequireOriginal(media);
            }
        } catch (Exception ignore) {
        }
        return uri;
    }

    private Uri toMediaStoreUri(Uri uri) {
        if (uri == null) return null;
        String s = uri.toString();
        if (s.startsWith("content://media/")) return uri;
        if (s.startsWith("content://com.android.providers.media.documents")) {
            String last = uri.getLastPathSegment();       // image:2010
            if (last != null && last.contains(":")) {
                String num = last.substring(last.indexOf(':') + 1);
                return MediaStore.Images.Media.EXTERNAL_CONTENT_URI.buildUpon()
                        .appendPath(num).build();
            }
            return null;
        }
        return null;
    }

    private void copyFileToFile(File src, File target) throws IOException {
        InputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(target);
            copy(in, out);
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignore) {}
            if (out != null) try { out.close(); } catch (Exception ignore) {}
        }
    }

    private long sizeOf(Uri uri) {
        ParcelFileDescriptor p = null;
        try {
            p = getContentResolver().openFileDescriptor(uri, "r");
            return p == null ? -1 : p.getStatSize();
        } catch (Exception e) {
            return -1;
        } finally {
            if (p != null) try { p.close(); } catch (Exception ignore) {}
        }
    }

    private void apply(ExifInterface exif, double lat, double lon, String dt) {
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, rational(lat));
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, lat >= 0 ? "N" : "S");
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, rational(lon));
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, lon >= 0 ? "E" : "W");
        if (dt != null) {
            // 只动拍摄时间这一项，文件内"修改时间"字段保持原样，避免相册按新时间排序
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, dt);
        }
    }

    private String rational(double v) {
        double abs = Math.abs(v);
        int deg = (int) abs;
        double rest = (abs - deg) * 60.0;
        int min = (int) rest;
        long sec = Math.round((rest - min) * 60.0 * 10000.0);
        return String.format(Locale.US, "%d/1,%d/1,%d/10000", deg, min, sec);
    }

    private void refreshMedia(Uri uri, String exifTime, long origMtimeMs) {
        long takenMs = exifTimeToMs(exifTime);
        if (takenMs <= 0) takenMs = origMtimeMs;
        if (takenMs <= 0) takenMs = System.currentTimeMillis();
        long sec = takenMs / 1000;

        String path = pathOf(uri);
        ContentResolver cr = getContentResolver();
        boolean updated = false;

        // 优先：找到 MediaStore 里那条记录，把时间写回原值，只触发刷新不改时间
        if (path != null) {
            Cursor c = null;
            try {
                c = cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Images.Media._ID},
                        MediaStore.Images.Media.DATA + "=?",
                        new String[]{path}, null);
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    Uri item = android.content.ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Images.Media.DATE_MODIFIED, sec);
                    cv.put(MediaStore.Images.Media.DATE_TAKEN, takenMs);
                    updated = cr.update(item, cv, null, null) > 0;
                }
            } catch (Exception ignore) {
            } finally {
                if (c != null) c.close();
            }
        }

        // 媒体库里还没有这条记录：让系统扫一遍（EXIF 里已经有时间，扫进去就是原时间）
        if (!updated && path != null) {
            try {
                android.media.MediaScannerConnection.scanFile(this, new String[]{path}, null, null);
                updated = true;
            } catch (Exception ignore) {
            }
        }

        // 最后兜底：对 document uri 直接 update，部分版本能生效
        if (!updated) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DATE_MODIFIED, sec);
                cr.update(uri, cv, null, null);
            } catch (Exception ignore) {
            }
        }
    }

    private String pathOf(Uri uri) {
        try {
            String docId = DocumentsContract.getDocumentId(uri);
            if (docId.startsWith("primary:")) {
                return "/storage/emulated/0/" + docId.substring("primary:".length());
            }
            if (docId.contains(":")) {
                String[] parts = docId.split(":");
                if ("image".equals(parts[0])) {
                    long id = Long.parseLong(parts[1]);
                    Uri item = android.content.ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                    Cursor c = null;
                    try {
                        c = getContentResolver().query(item,
                                new String[]{MediaStore.Images.Media.DATA}, null, null, null);
                        if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
                    } finally {
                        if (c != null) c.close();
                    }
                }
            }
        } catch (Exception ignore) {
        }
        return null;
    }

    private long copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[128 * 1024];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            total += n;
        }
        out.flush();
        return total;
    }

    // ---------------- 日志 ----------------

    private void appendLogUi(String line) {
        ui.post(() -> log(line));
    }

    private void log(String line) {
        logBuf.append(line).append("\n");
        tvLog.setText(logBuf.toString());
    }

    // ---------------- 偏好 ----------------

    private void loadPrefs() {
        SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);
        etLat.setText(sp.getString("lat", ""));
        etLon.setText(sp.getString("lon", ""));
        etTime.setText(sp.getString("time", ""));
        swGcj.setChecked(sp.getBoolean("gcj", true));
    }

    private void savePrefs(String lat, String lon, boolean gcj, String time) {
        getSharedPreferences("cfg", MODE_PRIVATE).edit()
                .putString("lat", lat).putString("lon", lon)
                .putBoolean("gcj", gcj).putString("time", time).apply();
    }

    // ---------------- 坐标转换 ----------------

    static class CoordConv {
        private static final double PI = 3.1415926535897932384626;
        private static final double A = 6378245.0;
        private static final double EE = 0.00669342162296594323;

        static double[] gcj02ToWgs84(double lat, double lon) {
            if (outOfChina(lat, lon)) return new double[]{lat, lon};
            double[] d = delta(lat, lon);
            return new double[]{lat - d[0], lon - d[1]};
        }

        static double[] wgs84ToGcj02(double lat, double lon) {
            if (outOfChina(lat, lon)) return new double[]{lat, lon};
            double[] d = delta(lat, lon);
            return new double[]{lat + d[0], lon + d[1]};
        }

        private static boolean outOfChina(double lat, double lon) {
            return lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271;
        }

        private static double[] delta(double lat, double lon) {
            double dLat = transformLat(lon - 105.0, lat - 35.0);
            double dLon = transformLon(lon - 105.0, lat - 35.0);
            double radLat = lat / 180.0 * PI;
            double magic = Math.sin(radLat);
            magic = 1 - EE * magic * magic;
            double sqrtMagic = Math.sqrt(magic);
            dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI);
            dLon = (dLon * 180.0) / (A / sqrtMagic * Math.cos(radLat) * PI);
            return new double[]{dLat, dLon};
        }

        private static double transformLat(double x, double y) {
            double ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
            ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
            ret += (20.0 * Math.sin(y * PI) + 40.0 * Math.sin(y / 3.0 * PI)) * 2.0 / 3.0;
            ret += (160.0 * Math.sin(y / 12.0 * PI) + 320 * Math.sin(y * PI / 30.0)) * 2.0 / 3.0;
            return ret;
        }

        private static double transformLon(double x, double y) {
            double ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
            ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
            ret += (20.0 * Math.sin(x * PI) + 40.0 * Math.sin(x / 3.0 * PI)) * 2.0 / 3.0;
            ret += (150.0 * Math.sin(x / 12.0 * PI) + 300.0 * Math.sin(x / 30.0 * PI)) * 2.0 / 3.0;
            return ret;
        }
    }
}
