package app.autodownload;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.widget.EditText;
import android.widget.Toast;

import androidx.compose.runtime.ComposerImpl;

import com.music.bitchord.data.model.Song;
import com.music.bitchord.data.settings.AppSettings;
import com.music.bitchord.download.Downloads;
import com.music.bitchord.ui.screens.SettingsSheetKt;

import java.lang.ref.WeakReference;

import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/** Downloads a song once it has been played a chosen number of times. */
public final class AutoDownload {
    private static final String PREFS = "auto_download_patch";
    private static final String KEY_TIMES = "times";
    private static final String COUNT = "count_";
    private static final int DEFAULT_TIMES = 3;

    private static Context app;
    private static WeakReference<Activity> current = new WeakReference<Activity>(null);

    private AutoDownload() {}

    public static void init(Application application) {
        app = application;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { current = new WeakReference<Activity>(a); }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    private static SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Called by the app's listening record; counted is true once per real play. */
    public static void onPlay(Song song, long playedMs, boolean counted) {
        if (!counted || app == null || song == null) return;
        try {
            SharedPreferences p = prefs();
            int times = p.getInt(KEY_TIMES, DEFAULT_TIMES);
            String id = song.getVideoId();
            // YouTube ids only: local files and add-on tracks are left alone.
            if (times <= 0 || id == null || !id.matches("[A-Za-z0-9_-]{11}")) return;
            int count = p.getInt(COUNT + id, 0) + 1;
            // If downloads are Wi-Fi only and this is mobile data, keep the
            // count so that a later play on Wi-Fi downloads it.
            if (count >= times && AppSettings.getDownloadsAllowedNow()) {
                Downloads.enqueue(app, song, null);
                count = 0;
            }
            p.edit().putInt(COUNT + id, count).apply();
        } catch (Throwable t) {
            // Never let this break playback.
            Log.e("AutoDownload", "play not counted", t);
        }
    }

    /** Draws the settings row under "Download liked songs". */
    public static void row(ComposerImpl composer) {
        Function0<Unit> open = new Function0<Unit>() {
            @Override public Unit invoke() {
                showDialog();
                return Unit.INSTANCE;
            }
        };
        // 1513 = use defaults for everything except title, subtitle, value and onClick.
        // Value is left empty on purpose, so bit 4 is set too (1529).
        SettingsSheetKt.SettingsRow(null, "Auto-download after plays",
                "Tap to choose how many plays. 0 turns it off.", null, null, null, false,
                null, null, open, null, composer, 0, 0, 1529);
    }

    private static void showDialog() {
        final Activity activity = current.get();
        if (activity == null) return;
        final EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
        input.setText(String.valueOf(prefs().getInt(KEY_TIMES, DEFAULT_TIMES)));
        input.setSelectAllOnFocus(true);
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Download after how many plays?")
                .setMessage("0 turns auto-download off.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String text = input.getText().toString().trim();
                        if (text.isEmpty()) return;
                        int times = Integer.parseInt(text);
                        prefs().edit().putInt(KEY_TIMES, times).apply();
                        Toast.makeText(activity, times == 0 ? "Auto-download off"
                                : "Downloads after " + times + (times == 1 ? " play" : " plays"),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }
}
