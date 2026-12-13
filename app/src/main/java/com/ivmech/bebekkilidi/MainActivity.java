package com.ivmech.bebekkilidi;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.content.SharedPreferences;
import android.widget.TextView;

public class MainActivity extends Activity {

    private TextView status;
    private Button btnPermission;
    private Button btnStart;
    private Button btnStop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad * 2, pad, pad);
        root.setBackgroundColor(Color.WHITE);

        TextView title = new TextView(this);
        title.setText("Bebek Kilidi");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTextColor(0xFF2E7D32);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        status.setTextColor(Color.DKGRAY);
        status.setPadding(0, dp(12), 0, dp(12));
        root.addView(status);

        btnPermission = makeButton("1) İzin ver: Diğer uygulamaların üzerinde göster");
        btnPermission.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()))));
        root.addView(btnPermission);

        btnStart = makeButton("2) Kilit balonunu başlat");
        btnStart.setOnClickListener(v -> {
            Intent i = new Intent(this, LockService.class).setAction(LockService.ACTION_SHOW_BUBBLE);
            startForegroundService(i);
            moveTaskToBack(true);
        });
        root.addView(btnStart);

        btnStop = makeButton("Balonu kapat");
        btnStop.setOnClickListener(v -> {
            startService(new Intent(this, LockService.class).setAction(LockService.ACTION_STOP));
            refresh();
        });
        root.addView(btnStop);

        final SharedPreferences prefs = getSharedPreferences(LockService.PREFS, MODE_PRIVATE);
        int savedSec = prefs.getInt(LockService.KEY_HOLD_SEC, LockService.DEFAULT_HOLD_SEC);
        savedSec = Math.max(LockService.MIN_HOLD_SEC, Math.min(LockService.MAX_HOLD_SEC, savedSec));

        final TextView holdLabel = new TextView(this);
        holdLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        holdLabel.setTextColor(Color.BLACK);
        holdLabel.setPadding(0, dp(24), 0, dp(4));
        holdLabel.setText(holdText(savedSec));
        root.addView(holdLabel);

        SeekBar holdBar = new SeekBar(this);
        holdBar.setMax(LockService.MAX_HOLD_SEC - LockService.MIN_HOLD_SEC);
        holdBar.setProgress(savedSec - LockService.MIN_HOLD_SEC);
        holdBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        holdBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int sec = progress + LockService.MIN_HOLD_SEC;
                holdLabel.setText(holdText(sec));
                prefs.edit().putInt(LockService.KEY_HOLD_SEC, sec).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        root.addView(holdBar);

        TextView help = new TextView(this);
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        help.setTextColor(Color.DKGRAY);
        help.setPadding(0, dp(20), 0, 0);
        help.setText(
                "Kullanım:\n"
                + "• Balonu başlat. Ekranda yeşil kilit balonu çıkar (sürükleyip kenara koyabilirsin).\n"
                + "• WhatsApp görüntülü görüşme açıkken balona dokun → ekran dokunmaya kapanır, görüntü ve ses devam eder.\n"
                + "• Kilidi açmak: sağ üstteki 🔒 simgesine TEK parmakla ayarladığın süre kadar basılı tut (halka dolunca açılır). "
                + "Parmak kayarsa veya ikinci parmak/avuç değerse sayaç sıfırlanır.\n\n"
                + "Kaydırma hareketlerini (alttan yukarı = ana ekran, kenardan = geri) hiçbir uygulama tam engelleyemez. "
                + "Bunun için HyperOS 'Screen pinning' özelliğini de aç:\n"
                + "Settings → Additional settings → Screen pinning. "
                + "Görüşmede Recents ekranında WhatsApp kartına uzun bas → Pin. "
                + "İkisi birlikte kullanılınca bebek hiçbir yere gidemez.");
        root.addView(help);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean canOverlay = Settings.canDrawOverlays(this);
        btnPermission.setEnabled(!canOverlay);
        btnStart.setEnabled(canOverlay);
        btnStop.setEnabled(LockService.isRunning);
        if (!canOverlay) {
            status.setText("Önce 'Diğer uygulamaların üzerinde göster' iznini aç.");
        } else if (LockService.isRunning) {
            status.setText("Balon açık. WhatsApp'a dön ve balona dokun.");
        } else {
            status.setText("Hazır. Balonu başlat.");
        }
    }

    private static String holdText(int sec) {
        return "Kilit açma süresi (🔒 basılı tutma): " + sec + " sn";
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
