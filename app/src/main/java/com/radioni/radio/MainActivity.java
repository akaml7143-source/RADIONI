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
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Chronometer;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_RECORD_AUDIO = 710;
    private static final int NAVY = Color.rgb(7, 20, 33);
    private static final int PANEL = Color.rgb(19, 39, 57);
    private static final int PANEL_LIGHT = Color.rgb(28, 53, 73);
    private static final int GOLD = Color.rgb(216, 182, 106);
    private static final int WHITE = Color.rgb(245, 247, 250);
    private static final int MUTED = Color.rgb(174, 190, 204);

    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final ArrayList<Station> stations = new ArrayList<>();
    private SharedPreferences preferences;

    private ExoPlayer player;
    private Station selectedStation;
    private boolean directoryLoading = false;

    private TextView currentStationText;
    private TextView playerStatusText;
    private TextView directoryStatusText;
    private TextView savedRecordingsText;
    private LinearLayout stationList;
    private EditText stationSearch;
    private Button playButton;
    private Button recordButton;
    private TextView recordStatus;
    private Chronometer recordingClock;

    private MediaRecorder recorder;
    private File currentRecording;
    private boolean recording = false;

    private double frequency = 98.0;
    private SeekBar frequencyBar;
    private TextView frequencyText;

    private static final class Station {
        final String id;
        final String name;
        final String url;
        final String country;
        final String codec;
        final int bitrate;

        Station(String id, String name, String url, String country, String codec, int bitrate) {
            this.id = id;
            this.name = name;
            this.url = url;
            this.country = country;
            this.codec = codec;
            this.bitrate = bitrate;
        }

        String label() {
            String countryPart = country == null || country.isEmpty() ? "" : country;
            String technical = codec == null || codec.isEmpty() ? "" : codec;
            if (bitrate > 0) technical += (technical.isEmpty() ? "" : " • ") + bitrate + " kbps";
            String result = countryPart;
            if (!technical.isEmpty()) result += (result.isEmpty() ? "" : " • ") + technical;
            return result;
        }

        String savedValue() {
            return id + "\n" + name + "\n" + url + "\n" + country + "\n" + codec + "\n" + bitrate;
        }

        static Station fromSaved(String value) {
            try {
                String[] p = value.split("\n", -1);
                return new Station(p[0], p[1], p[2], p.length > 3 ? p[3] : "",
                        p.length > 4 ? p[4] : "", p.length > 5 ? Integer.parseInt(p[5]) : 0);
            } catch (Exception e) {
                return null;
            }
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("radioni_prefs", MODE_PRIVATE);
        getWindow().setStatusBarColor(NAVY);
        getWindow().setNavigationBarColor(NAVY);

        player = new ExoPlayer.Builder(this).build();
        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();
        player.setAudioAttributes(audioAttributes, true);
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_BUFFERING) {
                    setPlayerStatus("جارٍ الاتصال بالمحطة...");
                } else if (playbackState == Player.STATE_READY && player.isPlaying()) {
                    setPlayerStatus("يعمل الآن • بث مباشر");
                } else if (playbackState == Player.STATE_ENDED) {
                    setPlayerStatus("انتهى البث");
                }
            }

            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    setPlayerStatus("يعمل الآن • بث مباشر");
                    if (playButton != null) playButton.setText("❚❚ إيقاف مؤقت");
                } else if (playButton != null) {
                    playButton.setText("▶ تشغيل");
                }
            }

            @Override public void onPlayerError(PlaybackException error) {
                setPlayerStatus("تعذر تشغيل هذه المحطة؛ جرّب محطة أخرى");
                Toast.makeText(MainActivity.this, "تعذر تشغيل البث. قد يكون رابط المحطة متوقفاً.", Toast.LENGTH_LONG).show();
                if (playButton != null) playButton.setText("▶ تشغيل");
            }
        });

        setContentView(createScreen());
        refreshRecordings();
        loadDirectory("Iraq", null);
    }

    private View createScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(NAVY);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(10), dp(16), dp(28));
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(page);

        LinearLayout top = row();
        TextView brand = text("راديوني", 26, WHITE, true);
        top.addView(brand, new LinearLayout.LayoutParams(0, dp(52), 1));
        Button settings = button("⚙ الإعدادات", true);
        settings.setOnClickListener(v -> showSettings());
        top.addView(settings, new LinearLayout.LayoutParams(dp(126), dp(44)));
        page.addView(top);

        ImageView hero = new ImageView(this);
        hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.setBackground(round(PANEL_LIGHT, 22));
        hero.setClipToOutline(true);
        try (InputStream in = getAssets().open("radioni_home.jpg")) {
            hero.setImageBitmap(BitmapFactory.decodeStream(in));
        } catch (Exception ignored) {
            hero.setBackground(round(PANEL_LIGHT, 22));
        }
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(-1, dp(190));
        heroParams.topMargin = dp(6);
        page.addView(hero, heroParams);

        page.addView(sectionTitle("إذاعات مباشرة من أنحاء العالم"));
        TextView intro = text("اختر محطة واضغط عليها للاستماع. يلزم اتصال بالإنترنت لهذا النوع من الإذاعات.", 13, MUTED, false);
        intro.setPadding(0, 0, 0, dp(10));
        page.addView(intro);

        LinearLayout nowCard = columnCard();
        TextView nowCaption = text("المحطة الحالية", 12, MUTED, false);
        nowCaption.setGravity(Gravity.CENTER);
        nowCard.addView(nowCaption);
        currentStationText = text("لم يتم اختيار محطة بعد", 18, GOLD, true);
        currentStationText.setGravity(Gravity.CENTER);
        currentStationText.setPadding(0, dp(7), 0, dp(5));
        nowCard.addView(currentStationText);
        playerStatusText = text("اختر إذاعة من القائمة أدناه", 12, MUTED, false);
        playerStatusText.setGravity(Gravity.CENTER);
        nowCard.addView(playerStatusText);

        LinearLayout playControls = row();
        playButton = button("▶ تشغيل", true);
        Button stop = button("■ إيقاف", false);
        Button favoriteCurrent = button("☆ حفظ", false);
        playButton.setOnClickListener(v -> togglePlayback());
        stop.setOnClickListener(v -> stopPlayback());
        favoriteCurrent.setOnClickListener(v -> saveFavorite());
        playControls.addView(playButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        playControls.addView(stop, new LinearLayout.LayoutParams(0, dp(48), 1));
        playControls.addView(favoriteCurrent, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams controlsParams = matchWrap();
        controlsParams.topMargin = dp(12);
        nowCard.addView(playControls, controlsParams);
        LinearLayout.LayoutParams nowParams = matchWrap();
        nowParams.topMargin = dp(4);
        page.addView(nowCard, nowParams);

        page.addView(sectionTitle("اختر نوع الإذاعات"));
        LinearLayout categories = row();
        addCategory(categories, "العراق", () -> loadDirectory("Iraq", null));
        addCategory(categories, "إذاعات عربية", () -> loadDirectory("Arabic", null));
        addCategory(categories, "إذاعات العالم", () -> loadDirectory("World", null));
        addWithGap(page, categories, 7);

        LinearLayout topics = row();
        addCategory(topics, "القرآن", () -> loadDirectory("Tag", "quran"));
        addCategory(topics, "الأخبار", () -> loadDirectory("Tag", "news"));
        addCategory(topics, "الموسيقى", () -> loadDirectory("Tag", "music"));
        addWithGap(page, topics, 6);

        page.addView(sectionTitle("ابحث عن إذاعة"));
        LinearLayout searchRow = row();
        stationSearch = new EditText(this);
        stationSearch.setSingleLine(true);
        stationSearch.setTextSize(14);
        stationSearch.setTextColor(WHITE);
        stationSearch.setHintTextColor(MUTED);
        stationSearch.setHint("اسم الإذاعة أو نوعها");
        stationSearch.setInputType(InputType.TYPE_CLASS_TEXT);
        stationSearch.setPadding(dp(12), 0, dp(12), 0);
        stationSearch.setBackground(round(PANEL_LIGHT, 14));
        searchRow.addView(stationSearch, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button search = button("بحث", true);
        search.setOnClickListener(v -> {
            String query = stationSearch.getText().toString().trim();
            if (query.isEmpty()) {
                Toast.makeText(this, "اكتب اسم الإذاعة أولاً", Toast.LENGTH_SHORT).show();
            } else {
                loadDirectory("Search", query);
            }
        });
        LinearLayout.LayoutParams searchButtonParams = new LinearLayout.LayoutParams(dp(82), dp(48));
        searchButtonParams.rightMargin = dp(7);
        searchRow.addView(search, searchButtonParams);
        page.addView(searchRow);

        LinearLayout listHeader = row();
        directoryStatusText = text("جارٍ تحميل الإذاعات...", 13, GOLD, true);
        listHeader.addView(directoryStatusText, new LinearLayout.LayoutParams(0, dp(44), 1));
        Button favorites = button("☆ المفضلة", false);
        favorites.setOnClickListener(v -> showFavorites());
        Button refresh = button("↻ تحديث", false);
        refresh.setOnClickListener(v -> loadDirectory("Iraq", null));
        listHeader.addView(favorites, new LinearLayout.LayoutParams(dp(92), dp(40)));
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(dp(88), dp(40));
        refreshParams.rightMargin = dp(5);
        listHeader.addView(refresh, refreshParams);
        LinearLayout.LayoutParams listHeaderParams = matchWrap();
        listHeaderParams.topMargin = dp(8);
        page.addView(listHeader, listHeaderParams);

        stationList = new LinearLayout(this);
        stationList.setOrientation(LinearLayout.VERTICAL);
        page.addView(stationList, matchWrap());

        page.addView(sectionTitle("استقبال FM / SW"));
        LinearLayout hardwareCard = columnCard();
        TextView hardwareInfo = text("هذا الخيار يعمل فقط عند توفر مستقبل راديو متوافق يمكن للتطبيق الوصول إليه. إذا كان هاتفك لا يتيح واجهة استقبال خارجية، فلن يعمل FM من داخل التطبيق. الموجات القصيرة SW تحتاج جهاز استقبال خارجي متوافق.", 12, MUTED, false);
        hardwareInfo.setGravity(Gravity.CENTER);
        hardwareCard.addView(hardwareInfo);
        Button fmInfo = button("معلومات دعم FM و SW", false);
        fmInfo.setOnClickListener(v -> receiverInfo("استقبال FM / SW", "راديوني يدعم حالياً إذاعات الإنترنت المباشرة. ربط مستقبل FM داخلي أو مستقبل SW خارجي يحتاج تحديد موديل العتاد وواجهة التحكم التي يوفرها."));
        LinearLayout.LayoutParams fmInfoParams = matchWrap();
        fmInfoParams.topMargin = dp(9);
        hardwareCard.addView(fmInfo, fmInfoParams);
        LinearLayout.LayoutParams hardwareParams = matchWrap();
        hardwareParams.topMargin = dp(7);
        page.addView(hardwareCard, hardwareParams);

        page.addView(sectionTitle("التسجيل الصوتي"));
        LinearLayout recordCard = columnCard();
        TextView recordHint = text("يمكنك تسجيل الصوت الذي تسمعه عبر مكبر الهاتف باستخدام ميكروفون الجهاز. لا توصل الصوت إلى سماعة الأذن إذا أردت أن يلتقطه الميكروفون.", 12, MUTED, false);
        recordHint.setGravity(Gravity.CENTER);
        recordCard.addView(recordHint);
        recordStatus = text("جاهز للتسجيل", 14, WHITE, true);
        recordStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rs = matchWrap();
        rs.topMargin = dp(9);
        recordCard.addView(recordStatus, rs);
        recordingClock = new Chronometer(this);
        recordingClock.setTextColor(GOLD);
        recordingClock.setTextSize(18);
        recordingClock.setGravity(Gravity.CENTER);
        recordCard.addView(recordingClock, matchWrap());
        recordButton = button("● بدء التسجيل", true);
        recordButton.setOnClickListener(v -> toggleRecording());
        LinearLayout.LayoutParams rb = matchWrap();
        rb.topMargin = dp(9);
        recordCard.addView(recordButton, rb);
        LinearLayout.LayoutParams recordParams = matchWrap();
        recordParams.topMargin = dp(7);
        page.addView(recordCard, recordParams);

        page.addView(sectionTitle("التسجيلات المحفوظة"));
        LinearLayout savedCard = columnCard();
        savedRecordingsText = text("لا توجد تسجيلات محفوظة بعد", 13, MUTED, false);
        savedCard.addView(savedRecordingsText);
        Button playLast = button("▶ تشغيل آخر تسجيل", false);
        playLast.setOnClickListener(v -> playLatestRecording());
        LinearLayout.LayoutParams lastParams = matchWrap();
        lastParams.topMargin = dp(8);
        savedCard.addView(playLast, lastParams);
        LinearLayout.LayoutParams savedParams = matchWrap();
        savedParams.topMargin = dp(7);
        page.addView(savedCard, savedParams);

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

        TextView footer = text("راديوني • مشغل إذاعات الإنترنت • Android 6.0 فأحدث", 11, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(18), 0, 0);
        page.addView(footer);
        return scroll;
    }

    private void addCategory(LinearLayout row, String label, Runnable action) {
        Button b = button(label, true);
        b.setTextSize(11);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1);
        p.leftMargin = dp(3);
        p.rightMargin = dp(3);
        row.addView(b, p);
    }

    private void loadDirectory(String mode, String term) {
        if (directoryLoading) return;
        directoryLoading = true;
        if (directoryStatusText != null) directoryStatusText.setText("جارٍ تحميل الإذاعات...");
        if (stationList != null) {
            stationList.removeAllViews();
            TextView wait = text("يتم الاتصال بدليل الإذاعات المباشرة", 13, MUTED, false);
            wait.setPadding(dp(12), dp(14), dp(12), dp(14));
            stationList.addView(wait);
        }

        network.execute(() -> {
            ArrayList<Station> found = new ArrayList<>();
            Exception lastError = null;
            String path;
            try {
                if ("Iraq".equals(mode)) {
                    path = "/json/stations/search?countrycode=IQ&hidebroken=true&order=clickcount&reverse=true&limit=60";
                } else if ("Arabic".equals(mode)) {
                    path = "/json/stations/search?language=arabic&hidebroken=true&order=clickcount&reverse=true&limit=100";
                } else if ("Search".equals(mode)) {
                    path = "/json/stations/search?name=" + URLEncoder.encode(term, "UTF-8")
                            + "&hidebroken=true&order=clickcount&reverse=true&limit=80";
                } else if ("Tag".equals(mode)) {
                    path = "/json/stations/search?tag=" + URLEncoder.encode(term, "UTF-8")
                            + "&hidebroken=true&order=clickcount&reverse=true&limit=80";
                } else {
                    path = "/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=100";
                }

                String[] hosts = {"https://de1.api.radio-browser.info", "https://nl1.api.radio-browser.info"};
                for (String host : hosts) {
                    HttpURLConnection connection = null;
                    try {
                        URL url = new URL(host + path);
                        connection = (HttpURLConnection) url.openConnection();
                        connection.setRequestMethod("GET");
                        connection.setConnectTimeout(12000);
                        connection.setReadTimeout(15000);
                        connection.setRequestProperty("Accept", "application/json");
                        connection.setRequestProperty("User-Agent", "RADIONI/1.1 (Android radio app)");
                        int code = connection.getResponseCode();
                        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                        StringBuilder body = new StringBuilder();
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                            String line;
                            while ((line = reader.readLine()) != null) body.append(line);
                        }
                        JSONArray array = new JSONArray(body.toString());
                        for (int i = 0; i < array.length(); i++) {
                            JSONObject item = array.optJSONObject(i);
                            if (item == null) continue;
                            String id = item.optString("stationuuid", "");
                            String name = item.optString("name", "إذاعة بدون اسم").trim();
                            String stream = item.optString("url_resolved", "");
                            if (stream.isEmpty() || "null".equals(stream)) stream = item.optString("url", "");
                            if (stream.isEmpty() || (!stream.startsWith("http://") && !stream.startsWith("https://"))) continue;
                            int lastCheck = item.optInt("lastcheckok", 1);
                            if (lastCheck == 0) continue;
                            Station station = new Station(id, name, stream, item.optString("country", ""),
                                    item.optString("codec", ""), item.optInt("bitrate", 0));
                            found.add(station);
                        }
                        lastError = null;
                        break;
                    } catch (Exception e) {
                        lastError = e;
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                }
            } catch (Exception e) {
                lastError = e;
            }

            final ArrayList<Station> result = found;
            final Exception error = lastError;
            runOnUiThread(() -> {
                directoryLoading = false;
                stations.clear();
                stations.addAll(result);
                if (error != null && result.isEmpty()) {
                    directoryStatusText.setText("تعذر الاتصال بدليل الإذاعات");
                    renderDirectoryMessage("تحقق من اتصال الإنترنت ثم اضغط تحديث.");
                } else if (result.isEmpty()) {
                    directoryStatusText.setText("لم نعثر على محطات في هذا التصنيف");
                    renderDirectoryMessage("جرّب الإذاعات العربية أو العالمية أو استخدم البحث.");
                } else {
                    directoryStatusText.setText("عدد الإذاعات المتاحة: " + result.size());
                    renderStations();
                }
            });
        });
    }

    private void renderDirectoryMessage(String value) {
        stationList.removeAllViews();
        TextView message = text(value, 13, MUTED, false);
        message.setPadding(dp(12), dp(16), dp(12), dp(16));
        message.setBackground(round(PANEL, 14));
        stationList.addView(message, matchWrap());
    }

    private void renderStations() {
        stationList.removeAllViews();
        int count = Math.min(stations.size(), 60);
        for (int i = 0; i < count; i++) {
            Station station = stations.get(i);
            LinearLayout card = row();
            card.setPadding(dp(10), dp(8), dp(10), dp(8));
            card.setBackground(round(PANEL, 14));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(station.name, 14, WHITE, true);
            name.setMaxLines(2);
            TextView meta = text(station.label().isEmpty() ? "إذاعة مباشرة" : station.label(), 10, MUTED, false);
            meta.setMaxLines(1);
            details.addView(name);
            details.addView(meta);
            card.addView(details, new LinearLayout.LayoutParams(0, dp(54), 1));

            Button listen = button("▶ استمع", true);
            listen.setTextSize(11);
            listen.setOnClickListener(v -> playStation(station));
            LinearLayout.LayoutParams listenParams = new LinearLayout.LayoutParams(dp(88), dp(42));
            listenParams.rightMargin = dp(6);
            card.addView(listen, listenParams);
            LinearLayout.LayoutParams cardParams = matchWrap();
            cardParams.topMargin = dp(6);
            stationList.addView(card, cardParams);
        }
    }

    private void playStation(Station station) {
        if (station == null) return;
        selectedStation = station;
        currentStationText.setText(station.name);
        setPlayerStatus("جارٍ الاتصال بالمحطة...");
        playButton.setText("جارٍ التشغيل...");
        try {
            player.stop();
            player.clearMediaItems();
            player.setMediaItem(MediaItem.fromUri(Uri.parse(station.url)));
            player.prepare();
            player.play();
            playButton.setText("❚❚ إيقاف مؤقت");
        } catch (Exception e) {
            setPlayerStatus("تعذر بدء تشغيل المحطة");
            playButton.setText("▶ تشغيل");
            Toast.makeText(this, "تعذر تشغيل المحطة المختارة", Toast.LENGTH_LONG).show();
        }
    }

    private void togglePlayback() {
        if (player == null) return;
        if (player.isPlaying()) {
            player.pause();
            playButton.setText("▶ تشغيل");
        } else if (player.getMediaItemCount() > 0) {
            player.play();
        } else if (selectedStation != null) {
            playStation(selectedStation);
        } else {
            Toast.makeText(this, "اختر إذاعة من القائمة أولاً", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopPlayback() {
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
        playButton.setText("▶ تشغيل");
        setPlayerStatus("تم إيقاف البث");
    }

    private void setPlayerStatus(String value) {
        runOnUiThread(() -> {
            if (playerStatusText != null) playerStatusText.setText(value);
        });
    }

    private void showSettings() {
        new AlertDialog.Builder(this)
                .setTitle("إعدادات راديوني")
                .setMessage("الإذاعات المباشرة: تحتاج إلى Wi‑Fi أو بيانات الهاتف.\n\n"
                        + "التوافق: يدعم التطبيق أجهزة Android 6.0 فأحدث. قد لا يعمل كل بث على كل جهاز بسبب اختلاف صيغ البث أو توقف المحطة.\n\n"
                        + "FM: استقبال دون إنترنت، لكنه يحتاج مستقبلاً داخلياً يمكن للتطبيق التحكم به أو قطعة خارجية متوافقة.\n\n"
                        + "SW: يحتاج مستقبلاً خارجياً متوافقاً.\n\n"
                        + "التسجيل الحالي يستخدم ميكروفون الهاتف لالتقاط الصوت الذي يخرج من مكبر الجهاز.")
                .setPositiveButton("تم", null)
                .show();
    }

    private void receiverInfo(String title, String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setPositiveButton("حسناً", null).show();
    }

    private void toggleRecording() {
        if (recording) {
            stopRecording();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("تسجيل المقطع")
                .setMessage("سيستخدم التطبيق ميكروفون الهاتف لتسجيل الصوت الذي تسمعه من مكبر الجهاز. ارفع صوت المكبر وضع الهاتف في مكان مناسب لالتقاط الصوت.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("متابعة", (d, w) -> ensureRecordPermission())
                .show();
    }

    private void ensureRecordPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
        } else {
            startRecording();
        }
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
            if (saved) Toast.makeText(this, "تم حفظ التسجيل داخل مجلد راديوني", Toast.LENGTH_LONG).show();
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
            // The recording preview is handled by a fresh MediaPlayer to avoid replacing the live stream player state.
            android.media.MediaPlayer preview = new android.media.MediaPlayer();
            preview.setDataSource(files[0].getAbsolutePath());
            preview.setOnCompletionListener(android.media.MediaPlayer::release);
            preview.prepare();
            preview.start();
        } catch (Exception e) {
            Toast.makeText(this, "تعذر تشغيل التسجيل", Toast.LENGTH_LONG).show();
        }
    }

    private void saveFavorite() {
        if (selectedStation == null) {
            Toast.makeText(this, "اختر إذاعة أولاً", Toast.LENGTH_SHORT).show();
            return;
        }
        Set<String> values = new HashSet<>(preferences.getStringSet("favorite_stations", new HashSet<>()));
        values.add(selectedStation.savedValue());
        preferences.edit().putStringSet("favorite_stations", values).apply();
        Toast.makeText(this, "تم حفظ الإذاعة في المفضلة", Toast.LENGTH_SHORT).show();
    }

    private void showFavorites() {
        Set<String> raw = preferences.getStringSet("favorite_stations", new HashSet<>());
        ArrayList<Station> favs = new ArrayList<>();
        for (String value : raw) {
            Station station = Station.fromSaved(value);
            if (station != null) favs.add(station);
        }
        if (favs.isEmpty()) {
            receiverInfo("المفضلة", "لم تحفظ أي إذاعة بعد. اختر إذاعة واضغط حفظ في المفضلة.");
            return;
        }
        String[] names = new String[favs.size()];
        for (int i = 0; i < favs.size(); i++) names[i] = favs.get(i).name;
        new AlertDialog.Builder(this).setTitle("إذاعاتي المفضلة").setItems(names, (d, which) -> playStation(favs.get(which)))
                .setNegativeButton("إغلاق", null).show();
    }

    private TextView sectionTitle(String value) {
        TextView t = text(value, 16, WHITE, true);
        t.setPadding(2, dp(16), 2, dp(7));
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
        l.setPadding(dp(14), dp(13), dp(14), dp(13));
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
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        if (recording) stopRecording();
        if (player != null) {
            player.release();
            player = null;
        }
        network.shutdownNow();
        super.onDestroy();
    }
}
