package com.questroot.diagnostics;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

public class MainActivity extends Activity {
    private static final String USER_BUILD = "53145330037100520";
    private static final String LANTERN_PATCHED_FROM = "53145330034700520";

    private LinearLayout content;
    private TextView summary;
    private TextView details;
    private String lastReport = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(13, 17, 27));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(24), dp(22), dp(28));
        scroll.addView(content);

        TextView title = text("QUESTROOT", 30, Color.WHITE, true);
        content.addView(title);
        TextView subtitle = text("Quest 3 firmware & root diagnostics", 16,
                Color.rgb(165, 180, 205), false);
        content.addView(subtitle);

        summary = text("", 18, Color.WHITE, true);
        summary.setPadding(dp(16), dp(18), dp(16), dp(18));
        summary.setBackgroundColor(Color.rgb(34, 44, 65));
        LinearLayout.LayoutParams summaryParams =
                new LinearLayout.LayoutParams(-1, -2);
        summaryParams.topMargin = dp(20);
        content.addView(summary, summaryParams);

        Button scan = button("Scan this headset");
        scan.setOnClickListener(v -> scan());
        addButton(scan);

        Button copy = button("Copy diagnostic report");
        copy.setOnClickListener(v -> copyReport());
        addButton(copy);

        Button about = button("What this result means");
        about.setOnClickListener(v -> showExplanation());
        addButton(about);

        details = text("", 14, Color.rgb(215, 222, 235), false);
        details.setPadding(0, dp(18), 0, dp(10));
        content.addView(details);

        TextView warning = text(
                "SAFETY: QuestRoot is a diagnostic checker. It does not exploit the kernel, " +
                "unlock the bootloader, flash firmware, or install root. It will never report " +
                "a device as rooted just because a root-related file exists.",
                13, Color.rgb(255, 208, 120), false);
        warning.setPadding(dp(14), dp(14), dp(14), dp(14));
        warning.setBackgroundColor(Color.rgb(48, 39, 24));
        LinearLayout.LayoutParams warningParams =
                new LinearLayout.LayoutParams(-1, -2);
        warningParams.topMargin = dp(18);
        content.addView(warning, warningParams);

        setContentView(scroll);
        scan();
    }

    private void scan() {
        String incremental = safe(Build.VERSION.INCREMENTAL);
        String device = safe(Build.DEVICE);
        String model = safe(Build.MODEL);
        String product = safe(Build.PRODUCT);
        String release = safe(Build.VERSION.RELEASE);
        String display = safe(Build.DISPLAY);
        String kernel = readKernel();
        int uid = Process.myUid();
        boolean isRootUid = uid == 0;
        String suFiles = findSuFiles();

        String compatibility;
        int buildCompare = compareBuilds(incremental, LANTERN_PATCHED_FROM);
        if (!"eureka".equalsIgnoreCase(device)) {
            compatibility = "DEVICE NOT MATCHED — this checker is intended for Quest 3 (eureka).";
        } else if (buildCompare >= 0) {
            compatibility = "NO VERIFIED PUBLIC LANTERN ROOT — this build is at or newer than " +
                    LANTERN_PATCHED_FROM + ", which ROOTBEER-Lantern marks as patched for Quest 3.";
        } else if ("53145330026600520".equals(incremental)) {
            compatibility = "KNOWN HISTORICAL PROFILE — ROOTBEER-Lantern reports this exact Quest 3 build as verified.";
        } else if ("53145330033300520".equals(incremental)) {
            compatibility = "PARTIAL PROFILE ONLY — the project reports symbol verification, but says a full root run on this exact build is pending.";
        } else {
            compatibility = "UNKNOWN — no exact, verified public Lantern profile is recorded for this build.";
        }

        String rootState;
        if (isRootUid) {
            rootState = "ROOT CONFIRMED: this app process is running with UID 0.";
        } else if (!"None detected".equals(suFiles)) {
            rootState = "NOT ROOTED FOR THIS APP: process UID is " + uid +
                    ". A su-related path exists, but QuestRoot did not request root access or test a grant.";
        } else {
            rootState = "NOT ROOTED FOR THIS APP: process UID is " + uid +
                    " and no common su binary path was found.";
        }

        lastReport =
                "QuestRoot diagnostic report\n" +
                "Device: " + device + "\n" +
                "Model: " + model + "\n" +
                "Product: " + product + "\n" +
                "Android: " + release + " (SDK " + Build.VERSION.SDK_INT + ")\n" +
                "Incremental build: " + incremental + "\n" +
                "Display: " + display + "\n" +
                "Kernel: " + kernel + "\n" +
                "App UID: " + uid + "\n" +
                "Root state: " + rootState + "\n" +
                "su paths: " + suFiles + "\n" +
                "Known compatibility: " + compatibility + "\n\n" +
                "This app is diagnostic-only and does not attempt root.";

        summary.setText(isRootUid ? "ROOT ACCESS DETECTED" : "ROOT NOT DETECTED");
        summary.setTextColor(isRootUid ? Color.rgb(120, 230, 160) : Color.rgb(255, 196, 120));

        details.setText(
                "HEADSET\n" +
                "Device codename: " + device + "\n" +
                "Model: " + model + "\n" +
                "Product: " + product + "\n\n" +
                "FIRMWARE\n" +
                "Android: " + release + " (SDK " + Build.VERSION.SDK_INT + ")\n" +
                "Build number: " + incremental + "\n" +
                "Build display: " + display + "\n" +
                "Kernel: " + kernel + "\n\n" +
                "ROOT CHECK\n" + rootState + "\n" +
                "su paths: " + suFiles + "\n\n" +
                "PUBLIC EXPLOIT COMPATIBILITY\n" + compatibility + "\n\n" +
                "The root check is deliberately non-invasive. If root is installed but not " +
                "granted to this app, the app will not silently request or assume permission."
        );
        Toast.makeText(this, "Headset scan complete", Toast.LENGTH_SHORT).show();
    }

    private int compareBuilds(String value, String threshold) {
        try {
            return Long.compare(Long.parseLong(value), Long.parseLong(threshold));
        } catch (Exception ignored) {
            return -1;
        }
    }

    private String readKernel() {
        try {
            String value = System.getProperty("os.version");
            if (value != null && !value.trim().isEmpty()) return value.trim();
        } catch (Exception ignored) { }
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/version"))) {
            return reader.readLine();
        } catch (IOException ignored) {
            return "Unavailable";
        }
    }

    private String findSuFiles() {
        String[] paths = {
                "/system/bin/su",
                "/system/xbin/su",
                "/sbin/su",
                "/su/bin/su",
                "/debug_ramdisk/su",
                "/data/adb/magisk"
        };
        StringBuilder found = new StringBuilder();
        for (String path : paths) {
            if (new File(path).exists()) {
                if (found.length() > 0) found.append(", ");
                found.append(path);
            }
        }
        return found.length() == 0 ? "None detected" : found.toString();
    }

    private void copyReport() {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("QuestRoot report", lastReport));
        Toast.makeText(this, "Diagnostic report copied", Toast.LENGTH_SHORT).show();
    }

    private void showExplanation() {
        String message =
                "Your reported build is " + USER_BUILD + ". The public ROOTBEER-Lantern " +
                "README lists Quest 3 build " + LANTERN_PATCHED_FROM +
                " as patched. Your build is newer. Its public README only lists older, " +
                "specific kernel profiles and says other kernel releases are refused.\n\n" +
                "That means we should not run its payload on your headset. This app only " +
                "checks system information and whether this app itself has UID 0. It does " +
                "not attempt an exploit.";
        new android.app.AlertDialog.Builder(this)
                .setTitle("Compatibility & safety")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void addButton(Button button) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(10);
        content.addView(button, params);
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.rgb(51, 83, 145));
        return button;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private String safe(String value) {
        return value == null || value.trim().isEmpty() ? "Unavailable" : value;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
