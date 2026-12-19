package com.radioni.radio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Chronometer;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int REQ_RECORD_AUDIO = 710;
    private static final int NAVY = Color.rgb(7, 20, 33);
    private static final int PANEL = Color.rgb(19, 39, 57);
    private static final int PANEL_LIGHT = Color.rgb(28, 53, 73);
    private static final int GOLD = Color.rgb(216, 182, 106);
    private static final int WHITE = Color.rgb(245, 247, 250);
    private static final int MUTED = Color.rgb(174, 190, 204);

    private TextView frequencyText, recordStatus, savedRecordingsText;
    private SeekBar frequencyBar;
    private Button recordButton;
    private Chronometer recordingClock;
    private double frequency = 98.0;
    private MediaRecorder recorder;
    private File currentRecording;
    private MediaPlayer previewPlayer;
    private boolean recording = false;
    private SharedPreferences preferences;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences("radioni_prefs", MODE_PRIVATE);
        getWindow().setStatusBarColor(NAVY);
        getWindow().setNavigationBarColor(NAVY);
        setContentView(createScreen());
        refreshRecordings();
    }

    private View createScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(NAVY);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(12), dp(16), dp(26));
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(page);

        LinearLayout top = row();
        TextView brand = text("راديوني", 25, WHITE, true);
        top.addView(brand, new LinearLayout.LayoutParams(0, dp(54), 1));
        Button settings = button("⚙ الإعدادات", true);
        settings.setOnClickListener(v -> showSettings());
        top.addView(settings, new LinearLayout.LayoutParams(dp(124), dp(44)));
        page.addView(top);

        ImageView hero = new ImageView(this);
        hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.setBackground(round(PANEL_LIGHT, 22));
        hero.setClipToOutline(true);
        try (InputStream in = getAssets().open("radioni_home.jpg")) {
            hero.setImageBitmap(BitmapFactory.decodeStream(in));
        } catch (Exception ignored) { hero.setBackground(round(PANEL_LIGHT, 22)); }
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(-1, dp(205));
        heroParams.topMargin = dp(8);
        page.addView(hero, heroParams);

        TextView intro = text("استمع إلى موجات الراديو واحفظ تسجيلاتك", 14, MUTED, false);
        intro.setGravity(Gravity.CENTER);
        intro.setPadding(0, dp(12), 0, dp(10));
        page.addView(intro);

        TextView notice = text("واجهة الراديو جاهزة — لم يتم توصيل مستقبل استقبال بعد", 13, GOLD, true);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(dp(10), dp(12), dp(10), dp(12));
        notice.setBackground(round(PANEL, 14));
        page.addView(notice, matchWrap());

        page.addView(sectionTitle("مصدر الاستقبال"));
        LinearLayout modes = row();
        Button fm = button("FM • موجات محلية", true);
        Button sw = button("SW • موجات قصيرة", false);
        fm.setOnClickListener(v -> receiverInfo("FM", "استقبال FM يحتاج إلى واجهة تحكم من الشركة المصنّعة أو مستقبل خارجي متوافق. وجود تطبيق راديو أصلي لا يعني أن التطبيقات الأخرى تستطيع التحكم بالمستقبل."));
        sw.setOnClickListener(v -> receiverInfo("SW", "استقبال الموجات القصيرة SW يحتاج إلى مستقبل خارجي متوافق مع أندرويد. الهاتف وحده لا يتحول إلى مستقبل SW بمجرد تثبيت التطبيق."));
        modes.addView(fm, new LinearLayout.LayoutParams(0, dp(48), 1));
        modes.addView(sw, new LinearLayout.LayoutParams(0, dp(48), 1));
        addWithGap(page, modes, 8);

        LinearLayout tuning = columnCard();
        TextView caption = text("التردد الحالي", 13, MUTED, false);
        caption.setGravity(Gravity.CENTER);
        tuning.addView(caption);
        frequencyText = text(formatFrequency(frequency) + " MHz", 38, GOLD, true);
        frequencyText.setGravity(Gravity.CENTER);
        tuning.addView(frequencyText);
        frequencyBar = new SeekBar(this);
        frequencyBar.setMax(205);
        frequencyBar.setProgress(105);
        frequencyBar.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLD));
        frequencyBar.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        frequencyBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                frequency = 87.5 + progress / 10.0;
                frequencyText.setText(formatFrequency(frequency) + " MHz");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        tuning.addView(frequencyBar);
        LinearLayout.LayoutParams tuningParams = matchWrap();
        tuningParams.topMargin = dp(12);
        page.addView(tuning, tuningParams);

        LinearLayout tuneButtons = row();
        Button down = button("− 0.1", false), up = button("+ 0.1", false), scan = button("بحث تلقائي", true);
        down.setOnClickListener(v -> changeFrequency(-0.1));
        up.setOnClickListener(v -> changeFrequency(0.1));
        scan.setOnClickListener(v -> receiverInfo("البحث التلقائي", "ميزة البحث ستعمل بعد ربط محرك استقبال FM متوافق. لا يمكن البحث عن محطات حقيقية من دون الوصول إلى مستقبل الراديو."));
        tuneButtons.addView(down, new LinearLayout.LayoutParams(0, dp(46), 1));
        tuneButtons.addView(up, new LinearLayout.LayoutParams(0, dp(46), 1));
        tuneButtons.addView(scan, new LinearLayout.LayoutParams(0, dp(46), 1));
        addWithGap(page, tuneButtons, 8);

        LinearLayout actions = row();
        Button play = button("▶ تشغيل", true), stop = button("■ إيقاف", false), favorite = button("☆ حفظ المفضلة", false);
        play.setOnClickListener(v -> receiverInfo("تشغيل الراديو", "لم يتم ربط محرك استقبال FM/SW في هذه النسخة، لذلك لن أُظهر تشغيلاً وهمياً. نحتاج إلى تحديد واجهة المستقبل المدعومة في الهاتف أو قطعة الاستقبال الخارجية."));
        stop.setOnClickListener(v -> Toast.makeText(this, "لا يوجد بث نشط داخل راديوني حالياً", Toast.LENGTH_SHORT).show());
        favorite.setOnClickListener(v -> saveFavorite());
        actions.addView(play, new LinearLayout.LayoutParams(0, dp(48), 1));
        actions.addView(stop, new LinearLayout.LayoutParams(0, dp(48), 1));
        actions.addView(favorite, new LinearLayout.LayoutParams(0, dp(48), 1));
        addWithGap(page, actions, 8);

        page.addView(sectionTitle("التسجيل الصوتي"));
        LinearLayout recordCard = columnCard();
        TextView note = text("التسجيل في هذه النسخة يلتقط الصوت بواسطة ميكروفون الهاتف. للحصول على صوت البث، شغّل الراديو من مكبر الهاتف. لا يلتقط الصوت الرقمي مباشرة من مستقبل FM أو من سماعة الأذن.", 13, MUTED, false);
        note.setGravity(Gravity.CENTER);
        recordCard.addView(note);
        recordStatus = text("جاهز للتسجيل", 14, WHITE, true);
        recordStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rs = matchWrap();
        rs.topMargin = dp(10);
        recordCard.addView(recordStatus, rs);
        recordingClock = new Chronometer(this);
        recordingClock.setTextColor(GOLD);
        recordingClock.setTextSize(18);
        recordingClock.setGravity(Gravity.CENTER);
        recordCard.addView(recordingClock, matchWrap());
        recordButton = button("● بدء التسجيل", true);
        recordButton.setOnClickListener(v -> toggleRecording());
        LinearLayout.LayoutParams rb = matchWrap();
        rb.topMargin = dp(10);
        recordCard.addView(recordButton, rb);
        LinearLayout.LayoutParams rc = matchWrap();
        rc.topMargin = dp(8);
        page.addView(recordCard, rc);

        page.addView(sectionTitle("مستوى الصوت"));
        LinearLayout volumeCard = columnCard();
        SeekBar volume = new SeekBar(this);
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        volume.setMax(Math.max(1, max));
        volume.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        volume.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLD));
        volume.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        volumeCard.addView(volume);
        page.addView(volumeCard, matchWrap());

        page.addView(sectionTitle("المفضلة والتسجيلات"));
        LinearLayout savedCard = columnCard();
        Button favList = button("☆ عرض المحطات المفضلة", false);
        favList.setOnClickListener(v -> showFavorites());
        savedCard.addView(favList, matchWrap());
        savedRecordingsText = text("لا توجد تسجيلات محفوظة بعد", 13, MUTED, false);
        savedRecordingsText.setPadding(0, dp(12), 0, dp(8));
        savedCard.addView(savedRecordingsText);
        Button playRecording = button("▶ تشغيل آخر تسجيل", false);
        playRecording.setOnClickListener(v -> playLatestRecording());
        savedCard.addView(playRecording, matchWrap());
        LinearLayout.LayoutParams sc = matchWrap();
        sc.topMargin = dp(8);
        page.addView(savedCard, sc);

        TextView footer = text("راديوني • لا يطلب اتصالاً بالإنترنت", 11, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(18), 0, 0);
        page.addView(footer);
        return scroll;
    }

    private void toggleRecording() {
        if (recording) { stopRecording(); return; }
        new AlertDialog.Builder(this).setTitle("ملاحظة قبل التسجيل")
            .setMessage("سيستخدم راديوني ميكروفون الهاتف لتسجيل الصوت المحيط. لكي يلتقط صوت محطة الراديو، شغّل صوت الراديو من مكبر الهاتف. هذه ليست عملية التقاط رقمي مباشر من مستقبل FM.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("متابعة", (d, w) -> ensureRecordPermission()).show();
    }

    private void ensureRecordPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
        else startRecording();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startRecording();
            else Toast.makeText(this, "يحتاج التسجيل إلى إذن الميكروفون", Toast.LENGTH_LONG).show();
        }
    }

    private void startRecording() {
        try {
            File parent = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
            if (parent == null) parent = getFilesDir();
            File folder = new File(parent, "Radioni");
            if (!folder.exists() && !folder.mkdirs()) throw new IOException("تعذر إنشاء مجلد التسجيلات");
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            currentRecording = new File(folder, "Radioni_" + stamp + ".m4a");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setAudioSamplingRate(44100);
            recorder.setOutputFile(currentRecording.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recording = true;
            recordButton.setText("■ إيقاف وحفظ التسجيل");
            recordStatus.setText("جاري التسجيل الآن");
            recordStatus.setTextColor(GOLD);
            recordingClock.setBase(SystemClock.elapsedRealtime());
            recordingClock.start();
            Toast.makeText(this, "بدأ التسجيل", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            releaseRecorder();
            if (currentRecording != null && currentRecording.exists()) currentRecording.delete();
            currentRecording = null;
            Toast.makeText(this, "تعذر بدء التسجيل: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopRecording() {
        boolean saved = false;
        try {
            if (recorder != null) {
                recorder.stop();
                saved = currentRecording != null && currentRecording.exists() && currentRecording.length() > 0;
            }
        } catch (RuntimeException e) {
            if (currentRecording != null && currentRecording.exists()) currentRecording.delete();
        } finally {
            releaseRecorder();
            recording = false;
            recordingClock.stop();
            recordButton.setText("● بدء التسجيل");
            recordStatus.setText(saved ? "تم حفظ التسجيل بنجاح" : "لم يتم حفظ تسجيل صالح");
            recordStatus.setTextColor(saved ? GOLD : MUTED);
            if (saved) Toast.makeText(this, "تم حفظ المقطع داخل مجلد راديوني", Toast.LENGTH_LONG).show();
            refreshRecordings();
        }
    }

    private void releaseRecorder() {
        if (recorder != null) {
            try { recorder.reset(); } catch (Exception ignored) {}
            try { recorder.release(); } catch (Exception ignored) {}
            recorder = null;
        }
    }

    private File[] recordingFiles() {
        File parent = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        File folder = parent == null ? new File(getFilesDir(), "Radioni") : new File(parent, "Radioni");
        File[] files = folder.listFiles((dir, name) -> name.toLowerCase(Locale.US).endsWith(".m4a"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private void refreshRecordings() {
        if (savedRecordingsText == null) return;
        File[] files = recordingFiles();
        savedRecordingsText.setText(files.length == 0 ? "لا توجد تسجيلات محفوظة بعد"
            : "عدد التسجيلات: " + files.length + "\nآخر تسجيل: " + files[0].getName());
    }

    private void playLatestRecording() {
        File[] files = recordingFiles();
        if (files.length == 0) {
            Toast.makeText(this, "لا توجد تسجيلات لتشغيلها", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            if (previewPlayer != null) { previewPlayer.release(); previewPlayer = null; }
            previewPlayer = new MediaPlayer();
            previewPlayer.setDataSource(files[0].getAbsolutePath());
            previewPlayer.setOnCompletionListener(mp -> { mp.release(); if (previewPlayer == mp) previewPlayer = null; });
            previewPlayer.prepare();
            previewPlayer.start();
        } catch (Exception e) {
            Toast.makeText(this, "تعذر تشغيل التسجيل", Toast.LENGTH_LONG).show();
        }
    }

    private void saveFavorite() {
        Set<String> set = new HashSet<>(preferences.getStringSet("favorites", new HashSet<>()));
        String value = String.format(Locale.US, "%.1f MHz", frequency);
        set.add(value);
        preferences.edit().putStringSet("favorites", set).apply();
        Toast.makeText(this, "تم حفظ " + value + " في المفضلة", Toast.LENGTH_SHORT).show();
    }

    private void showFavorites() {
        ArrayList<String> items = new ArrayList<>(preferences.getStringSet("favorites", new HashSet<>()));
        if (items.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("المحطات المفضلة")
                .setMessage("لم تحفظ أي تردد بعد. اختر التردد ثم اضغط حفظ المفضلة.")
                .setPositiveButton("حسناً", null).show();
            return;
        }
        String[] choices = items.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("المحطات المفضلة").setItems(choices, (d, which) -> {
            try {
                frequency = Double.parseDouble(choices[which].replace(" MHz", ""));
                frequencyBar.setProgress((int)Math.round((frequency - 87.5) * 10));
                frequencyText.setText(formatFrequency(frequency) + " MHz");
            } catch (Exception ignored) {}
        }).setNegativeButton("إغلاق", null).show();
    }

    private void showSettings() {
        new AlertDialog.Builder(this).setTitle("إعدادات راديوني")
            .setMessage("• التطبيق لا يطلب الإنترنت ولا يستهلك رصيداً.\n\n• نطاق FM المعروض: 87.5–108.0 MHz.\n\n• دعم SW يحتاج مستقبلاً خارجياً متوافقاً.\n\n• مستقبل FM المدمج لا يمكن التحكم به من كل التطبيقات؛ يعتمد ذلك على الشركة المصنّعة وصلاحيات النظام.\n\n• التسجيل الحالي عبر ميكروفون الهاتف، وليس التقاطاً رقمياً مباشراً من مستقبل الراديو.")
            .setPositiveButton("تم", null).show();
    }

    private void receiverInfo(String title, String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("حسناً", null).show();
    }

    private void changeFrequency(double step) {
        frequency = Math.max(87.5, Math.min(108.0, frequency + step));
        frequencyBar.setProgress((int)Math.round((frequency - 87.5) * 10));
        frequencyText.setText(formatFrequency(frequency) + " MHz");
    }

    private String formatFrequency(double value) { return String.format(Locale.US, "%.1f", value); }
    private TextView sectionTitle(String value) {
        TextView t = text(value, 16, WHITE, true);
        t.setPadding(2, dp(18), 2, dp(8));
        return t;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return t;
    }
    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(primary ? NAVY : WHITE);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setPadding(dp(5), 0, dp(5), 0);
        b.setBackground(round(primary ? GOLD : PANEL_LIGHT, 14));
        b.setMinHeight(dp(42));
        b.setMinimumHeight(dp(42));
        return b;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }
    private LinearLayout columnCard() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(14), dp(14), dp(14), dp(14));
        l.setBackground(round(PANEL, 18));
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }
    private void addWithGap(LinearLayout parent, View child, int gap) {
        LinearLayout.LayoutParams p = matchWrap();
        p.topMargin = dp(gap);
        parent.addView(child, p);
    }
    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    private int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        if (recording) stopRecording();
        if (previewPlayer != null) { try { previewPlayer.release(); } catch (Exception ignored) {} previewPlayer = null; }
        super.onDestroy();
    }
}
