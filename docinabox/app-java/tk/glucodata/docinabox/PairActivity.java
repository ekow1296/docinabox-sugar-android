/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see Sugar.java). */
package tk.glucodata.docinabox;

import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tk.glucodata.BuildConfig;
import tk.glucodata.R;

/**
 * "Pair with DocInABox": scan the QR code on the patient's DocInABox page (or type the code),
 * redeem it, and set Juggluco's Nightscout uploader to this phone's DocInABox address.
 */
public class PairActivity extends ComponentActivity {
    static final String DEBUG_SERVER = "http://localhost:8000";   // debug builds over USB (adb reverse)
    private static final int NAVY = 0xFF3C53A2, DARK = 0xFF051435, PALE = 0xFFDCE6F5;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status;
    private Button unpair;

    private final ActivityResultLauncher<ScanOptions> scan = registerForActivityResult(new ScanContract(), result -> {
        if (result.getContents() == null) return;
        try {
            PairingCode code = PairingCode.fromQr(result.getContents());
            SugarPairing.rememberServer(this, code.server);
            redeem(code.server, code);
        } catch (IllegalArgumentException e) {
            toast(e.getMessage());
        }
    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.docinabox_pair_title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(Color.WHITE);

        TextView title = text(getString(R.string.app_name), 24, DARK);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        col.addView(title);
        TextView subtitle = text(getString(R.string.docinabox_pair_title), 17, 0xFF575C63);
        col.addView(subtitle);
        status = text("", 17, DARK);
        status.setPadding(0, dp(12), 0, dp(20));
        col.addView(status);

        col.addView(button(getString(R.string.docinabox_scan), true, v -> {
            ScanOptions o = new ScanOptions();
            o.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
            o.setPrompt(getString(R.string.docinabox_scan_prompt));
            o.setBeepEnabled(false);
            o.setOrientationLocked(true);
            scan.launch(o);
        }));
        col.addView(button(getString(R.string.docinabox_type), false, v -> askCode()));
        unpair = button(getString(R.string.docinabox_unpair), false, v -> new AlertDialog.Builder(this)
                .setMessage(R.string.docinabox_unpair_question)
                .setPositiveButton(R.string.docinabox_unpair, (d, w) -> { SugarPairing.forget(this); refresh(); })
                .setNegativeButton(android.R.string.cancel, null).show());
        col.addView(unpair);

        TextView note = text(getString(R.string.docinabox_privacy), 15, 0xFF575C63);
        note.setPadding(0, dp(24), 0, 0);
        col.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.setFitsSystemWindows(true);   // Android 15 draws apps edge to edge: keep clear of the status bar
        scroll.addView(col);
        setContentView(scroll);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private void refresh() {
        status.setText(SugarPairing.status(this));
        unpair.setVisibility(SugarPairing.isPaired(this) ? View.VISIBLE : View.GONE);
    }

    private void askCode() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHint("ABCD-EFGH-JKMN");
        new AlertDialog.Builder(this)
                .setTitle(R.string.docinabox_type)
                .setMessage(R.string.docinabox_type_help)
                .setView(input)
                .setPositiveButton(R.string.docinabox_pair_button, (d, w) -> {
                    try {
                        PairingCode code = PairingCode.typed(input.getText().toString());
                        String server = SugarPairing.server(this);
                        if (server == null && BuildConfig.DEBUG) server = DEBUG_SERVER;
                        if (server == null) {
                            toast(getString(R.string.docinabox_scan_first));
                            return;
                        }
                        redeem(server, code);
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void redeem(String server, PairingCode code) {
        status.setText(R.string.docinabox_pairing);
        final String deviceId = SugarPairing.deviceId(this);
        final String model = "DocInABox Sugar";
        final String firmware = BuildConfig.VERSION_NAME + " (Android " + Build.VERSION.RELEASE + ")";
        worker.execute(() -> {
            Redeem.Result r = Redeem.redeem(server, code.code, deviceId, model, firmware);
            // Saving waits for Juggluco's uploader to stop (SugarPairing.save): here, off the main thread.
            if (r instanceof Redeem.Ok) SugarPairing.save(this, server, (Redeem.Ok) r);
            main.post(() -> {
                if (r instanceof Redeem.Refused) {
                    toast(((Redeem.Refused) r).message);
                } else if (r instanceof Redeem.TryLater) {
                    toast(getString(R.string.docinabox_try_later) + " (" + ((Redeem.TryLater) r).reason + ")");
                }
                refresh();
            });
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView text(String s, int sp, int colour) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        return t;
    }

    private Button button(String label, boolean primary, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setTextColor(primary ? Color.WHITE : DARK);
        b.getBackground().setTint(primary ? NAVY : PALE);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }
}
