package com.v2ray.ang.update;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 软件自升级（sen 2026-12-24 定，v1.41 修安装逻辑）：服务器版本
 * 清单多地址都拉、取 versionCode 高的；启动每 6 小时最多自动查
 * 1 次、查不到静默。升级包只下载一次：缓存包 sha256 与清单一致
 * 就直接安装；无安装权限时弹窗保留，去设置开权限后一返回软件
 * 就自动打开安装页（只自动触发一次）；安装页取消后手动点升级
 * 用缓存包重开，不重新下载。安卓不许静默自装，最后点安装由
 * 用户点。
 * 清单格式（UniChat 同格式）：
 * {"apps":{"starlink":{"name":"..","version":"1.4","versionCode":4000005,
 *   "url":"https://..apk","sha256":"..","notes":["..",".."]}}}
 */
public final class SelfUpdate {
    private static final String APP_KEY = "starlink";
    private static final String[] MANIFEST_URLS = {
        "http://us-dal03.altare.global:27035/api/updates",
        "https://cdn.jsdelivr.net/gh/Senwhite857/star-dream-mirror@master/updates.json",
        "https://fastly.jsdelivr.net/gh/Senwhite857/star-dream-mirror@master/updates.json",
        "https://gcore.jsdelivr.net/gh/Senwhite857/star-dream-mirror@master/updates.json",
        "https://raw.githubusercontent.com/Senwhite857/star-dream-mirror/master/updates.json",
        "https://gh-proxy.com/https://raw.githubusercontent.com/Senwhite857/star-dream-mirror/master/updates.json"
    };
    private static boolean checking = false;
    // 待安装包状态：去开权限前落盘，返回 onResume 时消费一次。
    private static final String PREFS = "self_update";
    private static final String KEY_PENDING_APP = "pending_app_json";
    private static final String KEY_PENDING_FILE = "pending_apk_path";
    private static final String KEY_WAITING_PERMISSION = "waiting_install_permission";
    private static final String KEY_WAITING_SINCE = "waiting_install_permission_since";
    private static final long WAITING_PERMISSION_TTL_MS = 15L * 60 * 1000;
    private static java.lang.ref.WeakReference<AlertDialog> pendingDialog;
    private static java.lang.ref.WeakReference<Button> pendingNowButton;
    private static java.lang.ref.WeakReference<Button> pendingLaterButton;
    private static java.lang.ref.WeakReference<TextView> pendingProgressText;

    private SelfUpdate() {}

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static long curCode(Activity a) {
        try {
            return a.getPackageManager()
                .getPackageInfo(a.getPackageName(), 0).getLongVersionCode();
        } catch (Throwable e) { return 0; }
    }

    private static String curVer(Activity a) {
        try {
            return a.getPackageManager()
                .getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Throwable e) { return ""; }
    }

    /** manual=true 关于页手动查（无新版/失败都提示）；自动查节流+静默。 */
    public static void check(final Activity a, final boolean manual) {
        final boolean dark = (a.getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        final int accent = 0xFFB8860B;
        if (a == null || a.isFinishing()) return;
        SharedPreferences p = a.getSharedPreferences("self_update", 0);
        long now = System.currentTimeMillis();
        if (!manual) {
            if (now - p.getLong("last_auto_check", 0) < 6L * 3600 * 1000) return;
            p.edit().putLong("last_auto_check", now).apply();
        }
        synchronized (SelfUpdate.class) {
            if (checking) return;
            checking = true;
        }
        if (manual) Toast.makeText(a, "正在检查升级…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                JSONObject best = null;
                for (String u : MANIFEST_URLS) {
                    try {
                        JSONObject app = fetchApp(u);
                        if (app != null && (best == null
                                || app.optLong("versionCode", 0)
                                   > best.optLong("versionCode", 0))) {
                            best = app;
                        }
                    } catch (Throwable ignored) {}
                }
                final JSONObject found = best;
                synchronized (SelfUpdate.class) { checking = false; }
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing()) return;
                        if (found == null) {
                            if (manual) Toast.makeText(a,
                                "检查升级失败，网络恢复后再试",
                                Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (found.optLong("versionCode", 0) > curCode(a)) {
                            handleFound(a, found, manual, dark, accent);
                        } else if (manual) {
                            Toast.makeText(a, "已是最新版 v" + curVer(a),
                                Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }).start();
    }


    private static boolean canInstall(Activity a) {
        return Build.VERSION.SDK_INT < 26
            || a.getPackageManager().canRequestPackageInstalls();
    }

    private static File apkFile(Activity a, JSONObject app) {
        File dir = new File(a.getCacheDir(), "updates");
        return new File(dir,
            UpdateCacheLogic.fileNameFromUrl(app.optString("url", "")));
    }

    private static SharedPreferences prefs(Activity a) {
        return a.getSharedPreferences(PREFS, 0);
    }

    private static void savePending(Activity a, JSONObject app, File apk,
                                    boolean waitingPermission) {
        SharedPreferences.Editor e = prefs(a).edit()
            .putString(KEY_PENDING_APP, app.toString())
            .putString(KEY_PENDING_FILE, apk.getAbsolutePath())
            .putBoolean(KEY_WAITING_PERMISSION, waitingPermission);
        if (waitingPermission) {
            e.putLong(KEY_WAITING_SINCE, System.currentTimeMillis());
        } else {
            e.remove(KEY_WAITING_SINCE);
        }
        e.apply();
    }

    private static void setWaitingPermission(Activity a, boolean waiting) {
        SharedPreferences.Editor e = prefs(a).edit()
            .putBoolean(KEY_WAITING_PERMISSION, waiting);
        if (waiting) e.putLong(KEY_WAITING_SINCE, System.currentTimeMillis());
        else e.remove(KEY_WAITING_SINCE);
        e.apply();
    }

    /**
     * 手动点「升级」且缓存包已下载好：直接打开安装页（或先弹权限
     * 引导），不再弹下载框、不重新下载。自动检查仍先弹窗询问。
     */
    private static void handleFound(final Activity a, final JSONObject app,
                                    final boolean manual,
                                    final boolean dark, final int accent) {
        if (!manual) {
            showDialog(a, app, dark, accent);
            return;
        }
        final File apk = apkFile(a, app);
        final String sha = app.optString("sha256", "");
        new Thread(new Runnable() {
            @Override public void run() {
                final boolean cached =
                    UpdateCacheLogic.isValidCachedApk(apk, sha);
                post(a, new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing()) return;
                        if (cached && canInstall(a)) {
                            savePending(a, app, apk, false);
                            Toast.makeText(a, "升级包已下载好，正在打开安装页",
                                Toast.LENGTH_SHORT).show();
                            launchInstaller(a, apk);
                        } else {
                            // 无权限时弹窗会显示「去开权限，回来继续安装」；
                            // 无缓存时正常显示下载入口。
                            showDialog(a, app, dark, accent);
                        }
                    }
                });
            }
        }).start();
    }

    /**
     * sen 原话“允许安装回来直接就按”：从系统设置返回、权限已开，
     * 自动打开安装页，不用再点按钮。waiting 标记在触发前先清掉，
     * 只自动触发一次；安装页取消返回后 waiting 已为 false，
     * 不会 onResume 无限循环重弹，改走手动「升级」继续安装。
     */
    public static void onResume(final Activity a) {
        if (a == null || a.isFinishing()) return;
        SharedPreferences p = prefs(a);
        if (!p.getBoolean(KEY_WAITING_PERMISSION, false)) return;
        long since = p.getLong(KEY_WAITING_SINCE, 0);
        if (since <= 0
                || System.currentTimeMillis() - since
                    > WAITING_PERMISSION_TTL_MS) {
            setWaitingPermission(a, false);
            return;
        }
        if (!canInstall(a)) {
            // 还没开权限：弹窗留着，按钮仍是去开权限，不自动跳。
            TextView prog = pendingProgressText == null
                ? null : pendingProgressText.get();
            if (prog != null) {
                prog.setVisibility(View.VISIBLE);
                prog.setText("还没开「允许安装」权限，点下面按钮去开，"
                    + "开完返回就自动安装");
            }
            return;
        }
        // 先消费标记再触发，保证只自动打开一次。
        setWaitingPermission(a, false);
        final String appJson = p.getString(KEY_PENDING_APP, "");
        final String path = p.getString(KEY_PENDING_FILE, "");
        if (path == null || path.isEmpty()) return;
        final File apk = new File(path);
        new Thread(new Runnable() {
            @Override public void run() {
                String sha = "";
                try {
                    sha = new JSONObject(appJson).optString("sha256", "");
                } catch (Throwable ignored) {}
                final boolean valid =
                    UpdateCacheLogic.isValidCachedApk(apk, sha);
                post(a, new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing()) return;
                        if (valid) {
                            AlertDialog dlg = pendingDialog == null
                                ? null : pendingDialog.get();
                            if (dlg != null && dlg.isShowing()) dlg.dismiss();
                            Toast.makeText(a, "权限已开，正在打开安装页",
                                Toast.LENGTH_SHORT).show();
                            launchInstaller(a, apk);
                        } else {
                            if (apk.exists()) apk.delete();
                            Toast.makeText(a,
                                "缓存升级包校验不通过，已删除，点升级重新下载",
                                Toast.LENGTH_LONG).show();
                            Button nowBtn = pendingNowButton == null
                                ? null : pendingNowButton.get();
                            if (nowBtn != null) {
                                nowBtn.setEnabled(true);
                                nowBtn.setText("重新下载升级");
                                nowBtn.setTag(null);
                            }
                        }
                    }
                });
            }
        }).start();
    }

    private static void openInstallPermissionSettings(Activity a) {
        try {
            Intent s = new Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + a.getPackageName()));
            a.startActivity(s);
        } catch (Throwable e) {
            Toast.makeText(a, "打开权限设置失败：" + e.getMessage(),
                Toast.LENGTH_LONG).show();
        }
    }

    private static boolean launchInstaller(Activity a, File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(a,
                a.getPackageName() + ".cache", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
            return true;
        } catch (Throwable e) {
            Toast.makeText(a,
                "打开安装页失败：" + e.getMessage()
                    + "，点关于页「检查升级」可继续安装，不用重新下载",
                Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static JSONObject fetchApp(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "StarDream-SelfUpdate");
        try {
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bos =
                new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 512 * 1024) return null;
            }
            JSONObject root = new JSONObject(
                new String(bos.toByteArray(), "UTF-8"));
            JSONObject apps = root.optJSONObject("apps");
            return apps == null ? null : apps.optJSONObject(APP_KEY);
        } finally { c.disconnect(); }
    }

    private static GradientDrawable round(int color, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    private static void showDialog(final Activity a, final JSONObject app,
                                   boolean dark, final int accent) {
        final int card = dark ? 0xFF1E2E52 : 0xFFFFFFFF;
        final int ink = dark ? 0xFFF2F5FA : 0xFF171A1F;
        final int sub = dark ? 0xFFB8C2D4 : 0xFF667085;
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(a, 24), dp(a, 24), dp(a, 24), dp(a, 20));
        col.setBackground(round(card, dp(a, 24)));

        TextView icon = new TextView(a);
        icon.setText("↑");
        icon.setTextSize(34);
        icon.setTextColor(Color.WHITE);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(round(accent, dp(a, 30)));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(a, 60), dp(a, 60));
        il.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(icon, il);

        TextView title = new TextView(a);
        title.setText("发现新版 v" + app.optString("version", ""));
        title.setTextSize(21);
        title.setTextColor(ink);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(a, 14), 0, dp(a, 4));
        col.addView(title);

        TextView cur = new TextView(a);
        cur.setText("当前 v" + curVer(a) + "，升级包只下载一次，"
            + "下完打开系统安装页点一次安装");
        cur.setTextSize(13);
        cur.setTextColor(sub);
        cur.setGravity(Gravity.CENTER);
        col.addView(cur);

        StringBuilder notes = new StringBuilder();
        JSONArray arr = app.optJSONArray("notes");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                notes.append("· ").append(arr.optString(i)).append("\n");
            }
        }
        if (notes.length() > 0) {
            TextView nt = new TextView(a);
            nt.setText(notes.toString().trim());
            nt.setTextSize(15);
            nt.setTextColor(ink);
            nt.setLineSpacing(dp(a, 4), 1f);
            nt.setPadding(dp(a, 4), dp(a, 14), dp(a, 4), 0);
            ScrollView sv = new ScrollView(a);
            sv.addView(nt);
            col.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        }

        final ProgressBar bar = new ProgressBar(a, null,
            android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(a, 8));
        bl.topMargin = dp(a, 16);
        col.addView(bar, bl);
        final TextView prog = new TextView(a);
        prog.setTextSize(13);
        prog.setTextColor(sub);
        prog.setGravity(Gravity.CENTER);
        prog.setVisibility(View.GONE);
        col.addView(prog);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(a, 52));
        rl.topMargin = dp(a, 18);
        final Button later = new Button(a);
        later.setText("以后再说");
        later.setTextSize(16);
        later.setTextColor(sub);
        later.setBackground(round(dark ? 0xFF2A3B63 : 0xFFEEF0F3, dp(a, 14)));
        final Button nowBtn = new Button(a);
        nowBtn.setText("立即升级");
        nowBtn.setTextSize(16);
        nowBtn.setTextColor(Color.WHITE);
        nowBtn.setBackground(round(accent, dp(a, 14)));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, -1, 1f);
        l1.rightMargin = dp(a, 6);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, -1, 1f);
        l2.leftMargin = dp(a, 6);
        row.addView(later, l1);
        row.addView(nowBtn, l2);
        col.addView(row, rl);

        final AlertDialog dlg = new AlertDialog.Builder(a).setView(col).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        pendingDialog = new java.lang.ref.WeakReference<AlertDialog>(dlg);
        pendingNowButton = new java.lang.ref.WeakReference<Button>(nowBtn);
        pendingLaterButton = new java.lang.ref.WeakReference<Button>(later);
        pendingProgressText = new java.lang.ref.WeakReference<TextView>(prog);
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // 用户明确以后再说：取消等待权限的自动安装。
                setWaitingPermission(a, false);
                dlg.dismiss();
            }
        });
        nowBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if ("permission".equals(nowBtn.getTag())) {
                    // 包已下好，只差权限：标记等待，返回自动安装。
                    savePending(a, app, apkFile(a, app), true);
                    prog.setVisibility(View.VISIBLE);
                    prog.setText("去打开「允许安装」开关，"
                        + "返回 Star Link 就自动打开安装页");
                    openInstallPermissionSettings(a);
                    return;
                }
                later.setEnabled(false);
                nowBtn.setEnabled(false);
                bar.setVisibility(View.VISIBLE);
                bar.setProgress(0);
                prog.setVisibility(View.VISIBLE);
                prog.setText("正在检查已下载的升级包…");
                prepareOrDownload(a, app, dlg, bar, prog, later, nowBtn);
            }
        });
        // 已有缓存包时按钮直接变继续安装/去开权限，不显示下载。
        final File cachedApk = apkFile(a, app);
        final String cachedSha = app.optString("sha256", "");
        new Thread(new Runnable() {
            @Override public void run() {
                final boolean cached = UpdateCacheLogic
                    .isValidCachedApk(cachedApk, cachedSha);
                if (!cached) return;
                post(a, new Runnable() {
                    @Override public void run() {
                        if (!dlg.isShowing() || !nowBtn.isEnabled()) return;
                        savePending(a, app, cachedApk, false);
                        bar.setVisibility(View.VISIBLE);
                        bar.setProgress(100);
                        prog.setVisibility(View.VISIBLE);
                        if (canInstall(a)) {
                            prog.setText("升级包已下载好，点继续安装，"
                                + "不用重新下载");
                            nowBtn.setText("继续安装");
                            nowBtn.setTag("ready");
                        } else {
                            prog.setText("升级包已下载好，只差安装权限");
                            nowBtn.setTextSize(14);
                            nowBtn.setText("去开权限，回来继续安装");
                            nowBtn.setTag("permission");
                        }
                    }
                });
            }
        }).start();
        dlg.show();
        if (dlg.getWindow() != null) {
            int w = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.88f);
            dlg.getWindow().setLayout(w, -2);
        }
    }

    /**
     * 先查缓存：同名 APK 且 sha256 与清单一致就跳过下载直接进入
     * 安装流程；缺失或校验不符（删掉坏包）才真正下载。
     */
    private static void prepareOrDownload(final Activity a,
                                          final JSONObject app,
                                          final AlertDialog dlg,
                                          final ProgressBar bar,
                                          final TextView prog,
                                          final Button later,
                                          final Button nowBtn) {
        new Thread(new Runnable() {
            @Override public void run() {
                File out = null;
                File part = null;
                try {
                    String url = app.optString("url", "");
                    String sha = app.optString("sha256", "").trim().toLowerCase();
                    if (!url.startsWith("https://") || sha.length() != 64) {
                        throw new Exception("清单地址或校验码不对");
                    }
                    File dir = new File(a.getCacheDir(), "updates");
                    if (!dir.exists()) dir.mkdirs();
                    out = apkFile(a, app);
                    if (UpdateCacheLogic.isValidCachedApk(out, sha)) {
                        final File apk = out;
                        post(a, new Runnable() {
                            @Override public void run() {
                                onPackageReady(a, app, dlg, bar, prog,
                                    later, nowBtn, apk);
                            }
                        });
                        return;
                    }
                    if (out.exists()) out.delete(); // 坏包/旧包，删了重下
                    part = new File(dir, out.getName() + ".part");
                    if (part.exists()) part.delete();
                    post(a, new Runnable() {
                        @Override public void run() {
                            prog.setText("正在下载 0%");
                        }
                    });
                    String[] mirrors = {url,
                        "https://gh-proxy.com/" + url,
                        "https://ghfast.top/" + url};
                    Exception lastErr = null;
                    boolean downloaded = false;
                    for (String mirror : mirrors) {
                        try {
                            if (part.exists()) part.delete();
                            HttpURLConnection c = (HttpURLConnection)
                                new URL(mirror).openConnection();
                            c.setConnectTimeout(15000);
                            c.setReadTimeout(30000);
                            c.setInstanceFollowRedirects(true);
                            c.setRequestProperty("User-Agent",
                                "StarDream-SelfUpdate");
                            if (c.getResponseCode() != 200) {
                                throw new Exception(
                                    "下载失败 HTTP " + c.getResponseCode());
                            }
                            long total = c.getContentLengthLong();
                            InputStream in = c.getInputStream();
                            FileOutputStream fos = new FileOutputStream(part);
                            MessageDigest md =
                                MessageDigest.getInstance("SHA-256");
                            byte[] buf = new byte[65536];
                            long done = 0;
                            int n, lastPct = -1;
                            try {
                                while ((n = in.read(buf)) > 0) {
                                    fos.write(buf, 0, n);
                                    md.update(buf, 0, n);
                                    done += n;
                                    if (total > 0) {
                                        final int pct =
                                            (int) (done * 100 / total);
                                        if (pct != lastPct) {
                                            lastPct = pct;
                                            post(a, new Runnable() {
                                                @Override public void run() {
                                                    bar.setProgress(pct);
                                                    prog.setText(
                                                        "正在下载 " + pct + "%");
                                                }
                                            });
                                        }
                                    }
                                }
                            } finally {
                                fos.close();
                                in.close();
                                c.disconnect();
                            }
                            StringBuilder hex = new StringBuilder();
                            for (byte b : md.digest()) {
                                hex.append(String.format("%02x", b));
                            }
                            if (!hex.toString().equals(sha)) {
                                part.delete();
                                throw new Exception("文件校验不通过");
                            }
                            downloaded = true;
                            break;
                        } catch (Exception e) {
                            lastErr = e;
                            if (part.exists()) part.delete();
                        }
                    }
                    if (!downloaded) {
                        throw lastErr != null ? lastErr
                            : new Exception("下载失败，网络恢复后再试");
                    }
                    if (!part.renameTo(out)) {
                        throw new Exception("升级包保存失败，请重试");
                    }
                    final File apk = out;
                        post(a, new Runnable() {
                            @Override public void run() {
                                onPackageReady(a, app, dlg, bar, prog,
                                    later, nowBtn, apk);
                            }
                        });
                        return;
                    }
                    if (out.exists()) out.delete(); // 坏包/旧包，删了重下
                    part = new File(dir, out.getName() + ".part");
                    if (part.exists()) part.delete();
                    post(a, new Runnable() {
                        @Override public void run() {
                            prog.setText("正在下载 0%");
                        }
                    });
                    HttpURLConnection c =
                        (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "StarDream-SelfUpdate");
                    if (c.getResponseCode() != 200) {
                        throw new Exception("下载失败 HTTP " + c.getResponseCode());
                    }
                    long total = c.getContentLengthLong();
                    InputStream in = c.getInputStream();
                    FileOutputStream fos = new FileOutputStream(part);
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    byte[] buf = new byte[65536];
                    long done = 0;
                    int n, lastPct = -1;
                    try {
                        while ((n = in.read(buf)) > 0) {
                            fos.write(buf, 0, n);
                            md.update(buf, 0, n);
                            done += n;
                            if (total > 0) {
                                final int pct = (int) (done * 100 / total);
                                if (pct != lastPct) {
                                    lastPct = pct;
                                    post(a, new Runnable() {
                                        @Override public void run() {
                                            bar.setProgress(pct);
                                            prog.setText("正在下载 " + pct + "%");
                                        }
                                    });
                                }
                            }
                        }
                    } finally {
                        fos.close();
                        in.close();
                        c.disconnect();
                    }
                    StringBuilder hex = new StringBuilder();
                    for (byte b : md.digest()) {
                        hex.append(String.format("%02x", b));
                    }
                    if (!hex.toString().equals(sha)) {
                        part.delete();
                        throw new Exception("文件校验不通过，已删除，不安装");
                    }
                    if (!part.renameTo(out)) {
                        throw new Exception("升级包保存失败，请重试");
                    }
                    final File apk = out;
                    post(a, new Runnable() {
                        @Override public void run() {
                            onPackageReady(a, app, dlg, bar, prog,
                                later, nowBtn, apk);
                        }
                    });
                } catch (final Throwable e) {
                    if (part != null && part.exists()) part.delete();
                    post(a, new Runnable() {
                        @Override public void run() {
                            prog.setText(String.valueOf(e.getMessage()));
                            later.setEnabled(true);
                            nowBtn.setEnabled(true);
                            nowBtn.setTextSize(16);
                            nowBtn.setText("重试升级");
                            nowBtn.setTag(null);
                        }
                    });
                }
            }
        }).start();
    }

    /**
     * 包已下载并校验通过。有权限：关弹窗打开安装页；无权限：
     * 弹窗不消失，按钮变「去开权限，回来继续安装」，开完权限
     * 返回 onResume 自动安装，不重新下载。
     */
    private static void onPackageReady(Activity a, JSONObject app,
                                       AlertDialog dlg, ProgressBar bar,
                                       TextView prog, Button later,
                                       Button nowBtn, File apk) {
        savePending(a, app, apk, false);
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(100);
        prog.setVisibility(View.VISIBLE);
        later.setEnabled(true);
        nowBtn.setEnabled(true);
        if (canInstall(a)) {
            prog.setText("升级包已准备好，正在打开安装页…");
            dlg.dismiss();
            launchInstaller(a, apk);
        } else {
            prog.setText("升级包已下载好，只差安装权限");
            nowBtn.setTextSize(14);
            nowBtn.setText("去开权限，回来继续安装");
            nowBtn.setTag("permission");
        }
    }

    private static void post(Activity a, Runnable r) {
        new Handler(Looper.getMainLooper()).post(r);
    }

}
