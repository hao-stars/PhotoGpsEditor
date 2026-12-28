package com.doubao.exifgps;

import android.app.Activity;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import androidx.exifinterface.media.ExifInterface;
import android.Manifest;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MetadataActivity extends Activity {

    private static final int REQ_MEDIA = 2001;
    private Uri curUri;
    private TextView body;
    private static final String PLACE_PENDING = "查询中…";
    private double lastLat = Double.NaN;
    private double lastLon = Double.NaN;

    private void showReport(Uri uri) {
        final String text = buildReport(uri);
        body.setText(text);
        if (text.contains("位置：" + PLACE_PENDING)) {
            final double la = lastLat, lo = lastLon;
            if (Double.isNaN(la)) return;
            new Thread(() -> {
                final String loc = Geo.reverse(la, lo);
                runOnUiThread(() -> {
                    String cur = body.getText().toString();
                    body.setText(cur.replace("位置：" + PLACE_PENDING,
                            "位置：" + (loc == null ? "查不到（离线或无匹配）" : loc)));
                });
            }).start();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!hasMediaLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_MEDIA_LOCATION}, REQ_MEDIA_LOC);
        }
        Uri uri = getIntent().getData();
        curUri = uri;
        String name = getIntent().getStringExtra("name");

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F6F6F8"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("元数据");
        title.setTextSize(20);
        title.setTextColor(Color.parseColor("#111111"));
        root.addView(title);

        TextView nameView = new TextView(this);
        nameView.setText(name == null ? "" : name);
        nameView.setTextSize(13);
        nameView.setTextColor(Color.parseColor("#777777"));
        nameView.setPadding(0, dp(4), 0, dp(14));
        root.addView(nameView);

        body = new TextView(this);
        body.setTextSize(13);
        body.setTextColor(Color.parseColor("#222222"));
        body.setTextIsSelectable(true);
        body.setLineSpacing(0, 1.25f);
        showReport(uri);
        root.addView(body);
        this.body = body;

        setContentView(scroll);

        if (!hasMediaPermission()) {
            requestMediaPermission();
        }
    }

    private boolean hasMediaPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission("android.permission.READ_MEDIA_IMAGES")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void requestMediaPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.READ_MEDIA_IMAGES"}, REQ_MEDIA);
        } else {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_MEDIA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA && body != null && curUri != null) {
            showReport(curUri);
        }
    }

    private static final int REQ_MEDIA_LOC = 4102;

    private boolean hasMediaLocation() {
        if (Build.VERSION.SDK_INT < 29) return true;
        return checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private Uri requireOriginal(Uri uri) {
        if (uri == null) return null;
        try {
            String s = uri.toString();
            if (s.startsWith("content://com.android.externalstorage.documents")) {
                String docId = DocumentsContract.getDocumentId(uri);
                if (docId != null && docId.startsWith("primary:")) {
                    File f = new File("/storage/emulated/0/" + docId.substring("primary:".length()));
                    if (f.exists() && f.canRead()) return Uri.fromFile(f);
                }
            }
            if (Build.VERSION.SDK_INT >= 29 && hasMediaLocation()) {
                Uri media = null;
                if (s.startsWith("content://media/")) {
                    media = uri;
                } else if (s.startsWith("content://com.android.providers.media.documents")) {
                    String last = uri.getLastPathSegment();
                    if (last != null && last.contains(":")) {
                        String num = last.substring(last.indexOf(':') + 1);
                        media = MediaStore.Images.Media.EXTERNAL_CONTENT_URI.buildUpon()
                                .appendPath(num).build();
                    }
                }
                if (media != null) return MediaStore.setRequireOriginal(media);
            }
        } catch (Exception ignore) {
        }
        return uri;
    }

    private void copyUriToFile(Uri uri, File target) throws java.io.IOException {
        uri = requireOriginal(uri);
        InputStream in = null;
        OutputStream out = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) throw new java.io.IOException("读不到原图");
            out = new java.io.FileOutputStream(target);
            byte[] buf = new byte[128 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignore) {}
            if (out != null) try { out.close(); } catch (Exception ignore) {}
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String buildReport(Uri uri) {
        StringBuilder sb = new StringBuilder();

        sb.append("【文件】\n");
        sb.append("名称：").append(safe(getIntent().getStringExtra("name"))).append("\n");
        sb.append("大小：").append(humanSize(fileSize(uri))).append("\n");
        sb.append("路径：").append(prettyPath(uri)).append("\n");
        long lm = lastModified(uri);
        sb.append("文件最后修改：").append(lm > 0 ? fmtMs(lm) : "读不到").append("\n\n");

        sb.append("【尺寸】\n");
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
            if (o.outWidth > 0) sb.append(o.outWidth).append(" × ").append(o.outHeight).append("\n");
        } catch (Exception ignore) {
        }
        sb.append("\n");

        sb.append("【EXIF】\n");
        File tmpExif = new File(getCacheDir(), "md_" + System.nanoTime() + ".img");
        try {
            copyUriToFile(uri, tmpExif);
            ExifInterface exif = new ExifInterface(tmpExif.getAbsolutePath());
            add(sb, "拍摄时间 Original", prettyTime(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)));
            add(sb, "拍摄时间 Digitized", prettyTime(exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)));
            add(sb, "文件内修改时间", prettyTime(exif.getAttribute(ExifInterface.TAG_DATETIME)));
            add(sb, "相机厂商", exif.getAttribute(ExifInterface.TAG_MAKE));
            add(sb, "机型", exif.getAttribute(ExifInterface.TAG_MODEL));
            add(sb, "镜头", exif.getAttribute("LensModel"));
            add(sb, "软件", exif.getAttribute(ExifInterface.TAG_SOFTWARE));
            add(sb, "光圈", fmtFNumber(exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0)));
            add(sb, "快门", fmtShutter(exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0)));
            add(sb, "ISO", trimValue(exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)));
            add(sb, "曝光补偿", fmtEv(exif.getAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)));
            add(sb, "焦距", fmtFocal(exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0)));
            add(sb, "等效焦距", trimValue(exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)));
            add(sb, "闪光灯", flashText(exif.getAttribute(ExifInterface.TAG_FLASH)));
            add(sb, "白平衡", wbText(exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE)));
            add(sb, "方向", orientText(exif.getAttribute(ExifInterface.TAG_ORIENTATION)));
            add(sb, "用户备注", exif.getAttribute(ExifInterface.TAG_USER_COMMENT));

            sb.append("\n【GPS】\n");
            float[] latlon = new float[2];
            if (exif.getLatLong(latlon)) {
                double la = latlon[0], lo = latlon[1];
                if (Math.abs(la) < 0.00005 && Math.abs(lo) < 0.00005) {
                    sb.append("纬度：0.000000（无效坐标）\n");
                    sb.append("经度：0.000000（无效坐标）\n");
                    sb.append("说明：原图写了个空 GPS 块，实际没有位置\n");
                    lastLat = Double.NaN; lastLon = Double.NaN;
                } else {
                    sb.append("纬度：").append(String.format(Locale.US, "%.6f", la)).append("\n");
                    sb.append("经度：").append(String.format(Locale.US, "%.6f", lo)).append("\n");
                    sb.append("位置：").append(PLACE_PENDING).append("\n");
                    sb.append("（WGS-84，可直接用）\n");
                    lastLat = la;
                    lastLon = lo;
                }
            } else {
                sb.append("纬度：无\n经度：无\n");
                sb.append("说明：这张图没写入过位置\n");
                lastLat = Double.NaN; lastLon = Double.NaN;
            }
            String alt = exif.getAttribute(ExifInterface.TAG_GPS_ALTITUDE);
            if (alt != null && !alt.startsWith("0/")) add(sb, "海拔", alt);
            String gpsDate = exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP);
            String gpsTime = exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP);
            if (gpsTime != null && !gpsTime.startsWith("00:00:00")) {
                add(sb, "GPS 时间", (gpsDate == null ? "" : gpsDate + " ") + gpsTime);
            }

            String rawLat = exif.getAttribute("GPSLatitude");
            String rawLon = exif.getAttribute("GPSLongitude");
            String rawLatRef = exif.getAttribute("GPSLatitudeRef");
            String rawLonRef = exif.getAttribute("GPSLongitudeRef");
            if (rawLat != null || rawLon != null) {
                sb.append("原始 GPS 字符串：")
                        .append(rawLat == null ? "无" : rawLat)
                        .append(" ").append(rawLatRef == null ? "" : rawLatRef)
                        .append(" / ")
                        .append(rawLon == null ? "无" : rawLon)
                        .append(" ").append(rawLonRef == null ? "" : rawLonRef)
                        .append("\n");
            }
        } catch (Exception e) {
            sb.append("读取失败：").append(e.getMessage()).append("\n");
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmpExif.delete();
        }

        sb.append("\n");
        appendMediaStore(sb, uri);

        return sb.toString();
    }

    /**
     * 相册显示的位置，很多时候不是从图片 EXIF 读的，而是系统媒体库里的记录。
     * 这里把媒体库那份数据也打出来，方便对照。
     */
    private void appendMediaStore(StringBuilder sb, Uri uri) {
        sb.append("【系统媒体库记录】\n");
        Uri item = toMediaUri(uri);
        if (item == null) {
            sb.append("拿不到媒体库条目\n");
            return;
        }
        Cursor c = null;
        try {
            String[] proj = {
                    android.provider.MediaStore.Images.Media._ID,
                    android.provider.MediaStore.Images.Media.DATA,
                    android.provider.MediaStore.Images.Media.DATE_TAKEN,
                    android.provider.MediaStore.Images.Media.DATE_MODIFIED,
                    android.provider.MediaStore.Images.Media.LATITUDE,
                    android.provider.MediaStore.Images.Media.LONGITUDE,
                    android.provider.MediaStore.Images.Media.BUCKET_DISPLAY_NAME
            };
            c = getContentResolver().query(item, proj, null, null, null);
            if (c == null || !c.moveToFirst()) {
                sb.append("媒体库里没有这条记录\n");
                return;
            }

            sb.append("条目 ID：").append(c.getLong(0)).append("\n");

            int ti = c.getColumnIndex(android.provider.MediaStore.Images.Media.DATE_TAKEN);
            if (ti >= 0 && !c.isNull(ti)) {
                long taken = c.getLong(ti);
                if (taken > 0) sb.append("计为拍摄时间：").append(fmtMs(taken)).append("\n");
            }
            int mi = c.getColumnIndex(android.provider.MediaStore.Images.Media.DATE_MODIFIED);
            if (mi >= 0 && !c.isNull(mi)) {
                sb.append("计为修改时间：").append(fmtMs(c.getLong(mi) * 1000)).append("\n");
            }

            int laI = c.getColumnIndex(android.provider.MediaStore.Images.Media.LATITUDE);
            int loI = c.getColumnIndex(android.provider.MediaStore.Images.Media.LONGITUDE);
            double la = laI >= 0 && !c.isNull(laI) ? c.getDouble(laI) : 0;
            double lo = loI >= 0 && !c.isNull(loI) ? c.getDouble(loI) : 0;
            if (Math.abs(la) > 0.00005 || Math.abs(lo) > 0.00005) {
                sb.append("媒体库坐标：").append(String.format(Locale.US, "%.6f, %.6f", la, lo)).append("\n");
                sb.append("（相册里显示的地点，很可能就是这一份）\n");
            } else {
                sb.append("媒体库坐标：空\n");
            }

            int bi = c.getColumnIndex(android.provider.MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
            if (bi >= 0 && !c.isNull(bi)) {
                sb.append("所在图集：").append(c.getString(bi)).append("\n");
            }
        } catch (Exception e) {
            sb.append("读媒体库出错：").append(e.getMessage()).append("\n");
        } finally {
            if (c != null) c.close();
        }
    }

    private Uri toMediaUri(Uri uri) {
        try {
            // MediaStore 自己的 uri（authority 就是 media），直接用
            if (android.provider.MediaStore.AUTHORITY.equals(uri.getAuthority())) return uri;
            String docId = DocumentsContract.getDocumentId(uri);
            if (docId.contains(":")) {
                String[] p = docId.split(":");
                if ("image".equals(p[0])) {
                    return android.content.ContentUris.withAppendedId(
                            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            Long.parseLong(p[1]));
                }
            }
        } catch (Exception ignore) {
        }
        return null;
    }

    private void add(StringBuilder sb, String label, String value) {
        if (value == null || value.trim().isEmpty()) return;
        sb.append(label).append("：").append(value.trim()).append("\n");
    }

    private String prettyTime(String t) {
        if (t == null || t.trim().isEmpty()) return null;
        return t.trim().replaceFirst("^(\\d{4}):(\\d{2}):(\\d{2}) ", "$1-$2-$3 ");
    }

    private String trimValue(String v) {
        if (v == null) return null;
        String s = v.trim();
        if (s.contains("/")) {
            try {
                String[] p = s.split("/");
                double d = Double.parseDouble(p[0]) / Double.parseDouble(p[1]);
                if (Math.abs(d - Math.round(d)) < 0.001) return String.valueOf(Math.round(d));
            } catch (Exception ignore) {
            }
        }
        return s;
    }

    private String fmtFNumber(double f) {
        if (f <= 0) return null;
        return String.format(Locale.US, "f/%.1f", f);
    }

    private String fmtShutter(double sec) {
        if (sec <= 0) return null;
        if (sec < 1) return "1/" + Math.round(1.0 / sec) + " 秒";
        return String.format(Locale.US, "%.1f 秒", sec);
    }

    private String fmtFocal(double mm) {
        if (mm <= 0) return null;
        return String.format(Locale.US, "%.2f mm", mm);
    }

    private String fmtEv(String raw) {
        if (raw == null) return null;
        try {
            String s = raw.trim();
            if (s.contains("/")) {
                String[] p = s.split("/");
                double d = Double.parseDouble(p[0]) / Double.parseDouble(p[1]);
                return String.format(Locale.US, "%+.1f EV", d);
            }
            return String.format(Locale.US, "%+.1f EV", Double.parseDouble(s));
        } catch (Exception e) {
            return raw;
        }
    }

    private String flashText(String raw) {
        if (raw == null) return null;
        int v;
        try {
            v = Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return raw;
        }
        String t;
        switch (v) {
            case 0: t = "未闪光"; break;
            case 1: t = "闪光"; break;
            case 5: t = "闪光（未检测到回光）"; break;
            case 7: t = "自动闪光"; break;
            case 8: t = "未闪光（自动）"; break;
            case 9: t = "强制闪光"; break;
            case 16: t = "未闪光（强制关闭）"; break;
            case 24: t = "未闪光（自动关闭）"; break;
            case 25: t = "闪光（自动）"; break;
            case 29: t = "闪光（自动，未检测回光）"; break;
            case 32: t = "没有闪光灯"; break;
            default: t = "其他状态";
        }
        return t + "（" + v + "）";
    }

    private String wbText(String raw) {
        if (raw == null) return null;
        if ("0".equals(raw.trim())) return "自动";
        if ("1".equals(raw.trim())) return "手动";
        return raw;
    }

    private String orientText(String raw) {
        if (raw == null) return null;
        int v;
        try {
            v = Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return raw;
        }
        String t;
        switch (v) {
            case 1: t = "正常"; break;
            case 3: t = "旋转 180°"; break;
            case 6: t = "顺时针旋转 90°"; break;
            case 8: t = "逆时针旋转 90°"; break;
            default: t = "其他";
        }
        return t + "（" + v + "）";
    }

    private String safe(String s) {
        return s == null ? "未知" : s;
    }

    private long fileSize(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (Exception ignore) {
        } finally {
            if (c != null) c.close();
        }
        return -1;
    }

    private long lastModified(Uri uri) {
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

    private String prettyPath(Uri uri) {
        try {
            String docId = DocumentsContract.getDocumentId(uri);
            if (docId.startsWith("primary:")) {
                return "手机存储/" + docId.substring("primary:".length());
            }
            if (docId.contains(":")) {
                String[] parts = docId.split(":");
                if ("image".equals(parts[0]) || "video".equals(parts[0])) {
                    long id = Long.parseLong(parts[1]);
                    Uri item = android.content.ContentUris.withAppendedId(
                            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                    Cursor c = null;
                    try {
                        c = getContentResolver().query(item,
                                new String[]{android.provider.MediaStore.Images.Media.DATA}, null, null, null);
                        if (c != null && c.moveToFirst() && !c.isNull(0)) {
                            String p = c.getString(0);
                            if (p != null && p.startsWith("/storage/emulated/0/")) {
                                return "手机存储/" + p.substring("/storage/emulated/0/".length());
                            }
                            return p;
                        }
                    } finally {
                        if (c != null) c.close();
                    }
                    return "（媒体库 ID " + id + "，取不到路径）";
                }
            }
            return docId;
        } catch (Exception e) {
            return uri.toString();
        }
    }

    private String humanSize(long n) {
        if (n < 0) return "读不到";
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.US, "%.1f KB", n / 1024.0);
        return String.format(Locale.US, "%.2f MB", n / 1024.0 / 1024.0);
    }

    private String fmtMs(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
        return f.format(new Date(ms));
    }
}
