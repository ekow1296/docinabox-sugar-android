/*  This file is part of DocInABox Sugar, a fork of Juggluco. GNU GPL v3 or later (see docinabox/java/tk/glucodata/docinabox/Sugar.java). */
package tk.glucodata;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static tk.glucodata.PhotoScan.deviceAdded;
import static tk.glucodata.settings.Settings.editoptions;
import static tk.glucodata.settings.Settings.removeContentView;
import static tk.glucodata.util.getbutton;
import static tk.glucodata.util.getlabel;

import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

/**
 * DocInABox Sugar: stands in for Juggluco's GetGS3ID (Common/src/mobileSi/java/tk/glucodata/GetGS3ID.java).
 * Juggluco offers "Retrieve from server", which sends the patient's Sibionics email and password to
 * cgm.sibionics.io (GS3ID.java) to look up the account ID a GS3 sensor is bound to. Sugar never signs in to
 * a sensor maker's cloud, so it leaves both classes out (docinabox/sugar.gradle) and only lets the patient
 * type the account ID, as Juggluco's "Manually" does. Called by PhotoScan and Sib3Scan for GS3 sensors.
 */
final class GetGS3ID {
    private static final String LOG_ID = "GetGS3ID";

    private GetGS3ID() {}

    static void gs3Number(String name, MainActivity act) {
        final long old = Natives.getGS3id();
        var title = getlabel(act, R.string.docinabox_gs3_title);
        var help = getlabel(act, R.string.docinabox_gs3_help);
        var edit = new EditText(act);
        edit.setImeOptions(editoptions);
        edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        edit.setMinEms(10);
        edit.setHint(R.string.docinabox_gs3_title);
        // TalkBack reads the title as the field's label; no contentDescription, which would hide typed text.
        edit.setId(View.generateViewId());
        title.setLabelFor(edit.getId());
        if (old != 0L) edit.setText(Long.toString(old));
        var ok = getbutton(act, R.string.ok);
        // Text at least 16sp and touch targets at least 48dp (design/README.md).
        final int minTouch = (int) (GlucoseCurve.metrics.density * 48);
        for (var v : new android.widget.TextView[]{title, help, edit, ok}) {
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        }
        edit.setMinHeight(minTouch);
        ok.setMinHeight(minTouch);
        ok.setMinWidth(minTouch);

        final int rand = (int) (GlucoseCurve.metrics.density * 10);
        final int siderand = (int) (GlucoseCurve.metrics.density * 20);
        var layout = new Layout(act, new View[]{title}, new View[]{help}, new View[]{edit}, new View[]{ok});
        layout.setBackgroundResource(R.drawable.dialogbackground);
        layout.setPadding(siderand, rand, siderand, rand);
        var params = new FrameLayout.LayoutParams((int) (GlucoseCurve.getwidth() * .65f), WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.CENTER);
        params.topMargin = MainActivity.systembarTop;
        act.addMyContentView(layout, params);

        Runnable done = () -> {
            removeContentView(layout);
            deviceAdded(act);
            act.requestRender();
        };
        Runnable[] back = {null};
        back[0] = () -> {
            String text = edit.getText().toString().trim();
            long id;
            try {
                id = text.isEmpty() ? 0L : Long.parseLong(text);
            } catch (NumberFormatException e) {
                Toast.makeText(act, act.getString(R.string.wrongformat) + text, Toast.LENGTH_SHORT).show();
                MainActivity.setonback(back[0]);
                return;
            }
            if (id == 0L) {
                // As Juggluco: an ID of 0 cannot bind the sensor; the patient may still leave.
                Confirm.ask2(act, act.getString(R.string.leave), act.getString(R.string.id0message),
                        done, () -> MainActivity.setonback(back[0]));
                return;
            }
            if (id != old) {
                Natives.saveGS3id(id);
                Log.i(LOG_ID, "account ID saved");
            }
            done.run();
        };
        MainActivity.setonback(back[0]);
        ok.setOnClickListener(v -> MainActivity.doonback());
    }
}
