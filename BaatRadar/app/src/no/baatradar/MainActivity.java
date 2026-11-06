package no.baatradar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements AisDemodulator.Listener, MapView.Listener {
    private static final int REQ_DRIVER = 1234, REQ_PERM = 77;
    private static final int DRIVER_PORT = 14423;
    private static final String DRIVER_PKG = "marto.rtl_tcp_andro";
    private static final int[] GAINS = {0, 9, 14, 27, 37, 77, 87, 125, 144, 157, 166, 197, 207, 229, 254, 280, 297, 328, 338, 364, 372, 386, 402, 421, 434, 439, 445, 480, 496};

    private static final int BG = 0xFF0B1A26, PANEL = 0xFF12293A, ACCENT = 0xFF2EE59D, TXT = 0xFFE8F1F5, DIM = 0xFF8FA6B2;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final VesselStore store = new VesselStore();
    private final ExecutorService udpExec = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private float dp;

    private RtlTcpClient client;
    private AisDemodulator ais;
    private NfmDemodulator nfm;
    private AudioTrack audio;
    private boolean connected, connecting;
    private String lastError = "";
    private int tunerType;

    private boolean radioMode;
    private int radioHz = MarineChannels.HZ[0];
    private boolean scanning;
    private int scanPos;
    private long lastActive, lastTune;

    private DatagramSocket udp;
    private volatile boolean udpOn;
    private volatile String udpHost = "127.0.0.1";
    private volatile int udpPort = 10110;

    private LocationManager lm;
    private boolean hasMe;
    private double myLat, myLon;

    // UI
    private TextView status;
    private Button startBtn;
    private final Button[] tabs = new Button[5];
    private final View[] pages = new View[5];
    private int currentTab;
    private MapView map;
    private RadarView radar;
    private ListView listView;
    private VesselAdapter adapter;
    private TextView listHeader;
    private String filter = "";
    private TextView radioFreq, radioState;
    private ProgressBar radioMeter;
    private Button scanBtn, listenBtn;
    private final List<Button> chanButtons = new ArrayList<Button>();

    // ---------------------------------------------------------------- livssyklus

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("baatradar", MODE_PRIVATE);
        store.importNames(prefs.getString("names", null));
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(BG);
        }
        buildUi();
        applyKeepScreen();
        loadUdpSettings();
        requestLocation();
        ui.post(tick);
        ui.post(fastTick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        startLocation();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveMapState();
        prefs.edit().putString("names", store.exportNames()).apply();
    }

    @Override
    protected void onDestroy() {
        stopAll();
        if (lm != null) try { lm.removeUpdates(locListener); } catch (SecurityException ignored) { }
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (currentTab != 0) {
            showTab(0);
            return;
        }
        if (connected) {
            moveTaskToBack(true); // fortsett å motta i bakgrunnen
            return;
        }
        super.onBackPressed();
    }

    // ---------------------------------------------------------------- UI-bygging

    private int px(float v) {
        return (int) (v * dp + 0.5f);
    }

    private TextView label(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private Button button(String s) {
        Button bt = new Button(this);
        bt.setText(s);
        bt.setAllCaps(false);
        bt.setTextColor(TXT);
        bt.setTextSize(14);
        GradientDrawable g = new GradientDrawable();
        g.setColor(PANEL);
        g.setCornerRadius(px(8));
        g.setStroke(px(1), 0xFF2A4A60);
        bt.setBackground(g);
        bt.setPadding(px(10), px(6), px(10), px(6));
        bt.setMinHeight(px(40));
        bt.setMinimumHeight(px(40));
        return bt;
    }

    private void setBtnColor(Button bt, int bg, int fg) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(px(8));
        g.setStroke(px(1), 0xFF2A4A60);
        bt.setBackground(g);
        bt.setTextColor(fg);
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        return p;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        // topplinje
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(10), px(6), px(8), px(4));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = label("BåtRadar", 20, ACCENT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(title);
        status = label("Ikke tilkoblet – trykk Start", 12, DIM);
        titles.addView(status);
        top.addView(titles, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        startBtn = button("▶ Start");
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (connected || connecting) stopAll(); else start();
            }
        });
        top.addView(startBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        root.addView(top);

        // faner
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setPadding(px(4), 0, px(4), px(4));
        String[] names = {"Kart", "Radar", "Liste", "Radio", "Innst."};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            Button t = button(names[i]);
            t.setTextSize(13);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showTab(idx);
                }
            });
            LinearLayout.LayoutParams p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            p.setMargins(px(2), 0, px(2), 0);
            tabRow.addView(t, p);
            tabs[i] = t;
        }
        root.addView(tabRow);

        FrameLayout content = new FrameLayout(this);
        root.addView(content, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        pages[0] = buildMapPage();
        pages[1] = buildRadarPage();
        pages[2] = buildListPage();
        pages[3] = buildRadioPage();
        pages[4] = buildSettingsPage();
        for (View p : pages) content.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        showTab(0);
        updateRadioUi();
    }

    private void showTab(int i) {
        currentTab = i;
        for (int k = 0; k < 5; k++) {
            pages[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
            setBtnColor(tabs[k], k == i ? ACCENT : PANEL, k == i ? 0xFF002014 : TXT);
        }
        if (i == 1) radar.invalidate();
        if (i == 2) refreshList();
    }

    private View buildMapPage() {
        FrameLayout f = new FrameLayout(this);
        map = new MapView(this);
        map.store = store;
        map.listener = this;
        map.lat = prefs.getFloat("mapLat", 63.0f);
        map.lon = prefs.getFloat("mapLon", 10.0f);
        map.zoom = prefs.getFloat("mapZoom", 5f);
        f.addView(map);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.TOP);
        p.setMargins(0, px(8), px(8), 0);
        String[] labels = {"+", "−", "◎"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            Button bt = button(labels[i]);
            bt.setTextSize(20);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (k == 0) map.zoomAt(map.getWidth() / 2f, map.getHeight() / 2f, 1);
                    else if (k == 1) map.zoomAt(map.getWidth() / 2f, map.getHeight() / 2f, -1);
                    else centerOnMeOrBoats();
                }
            });
            LinearLayout.LayoutParams bp = lp(px(48), px(48), 0);
            bp.setMargins(0, 0, 0, px(6));
            col.addView(bt, bp);
        }
        f.addView(col, p);
        return f;
    }

    private void centerOnMeOrBoats() {
        if (hasMe) {
            map.centerOn(myLat, myLon, Math.max(map.zoom, 11));
            return;
        }
        double sLat = 0, sLon = 0;
        int n = 0;
        for (Vessel v : store.snapshot()) if (v.hasPos() && v.kind != Vessel.KIND_BASE) { sLat += v.lat; sLon += v.lon; n++; }
        if (n > 0) map.centerOn(sLat / n, sLon / n, Math.max(map.zoom, 9));
        else toast("Ingen posisjon ennå – slå på GPS eller vent på første båt");
    }

    private View buildRadarPage() {
        radar = new RadarView(this);
        radar.store = store;
        radar.listener = this;
        radar.rangeIdx = prefs.getInt("radarRange", 4);
        return radar;
    }

    private View buildListPage() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(8), 0, px(8), 0);
        EditText search = new EditText(this);
        search.setHint("Søk etter navn, MMSI eller kallesignal");
        search.setHintTextColor(DIM);
        search.setTextColor(TXT);
        search.setSingleLine(true);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                filter = s.toString().trim().toUpperCase(Locale.ROOT);
                refreshList();
            }
        });
        l.addView(search);
        listHeader = label("", 12, DIM);
        l.addView(listHeader);
        listView = new ListView(this);
        listView.setDividerHeight(px(1));
        adapter = new VesselAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                onVesselTap(adapter.items.get(position));
            }
        });
        l.addView(listView, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return l;
    }

    private View buildRadioPage() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(12), px(4), px(12), px(16));
        sv.addView(l);

        radioFreq = label("Kanal 16", 26, ACCENT);
        radioFreq.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        l.addView(radioFreq);
        radioState = label("Radio er av. Velg kanal og trykk «Lytt».", 13, DIM);
        l.addView(radioState);
        radioMeter = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        radioMeter.setMax(100);
        l.addView(radioMeter, lp(ViewGroup.LayoutParams.MATCH_PARENT, px(18), 0));

        LinearLayout row = new LinearLayout(this);
        listenBtn = button("🔊 Lytt");
        listenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (radioMode) backToAis(); else startRadio(radioHz);
            }
        });
        scanBtn = button("Skann kanaler");
        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scanning = !scanning;
                if (scanning) {
                    if (nfmSquelchLevel() == 0) toast("Skanning trenger squelch – den er satt til 35");
                    if (nfmSquelchLevel() == 0) setSquelchLevel(35);
                    scanPos = 0;
                    if (!radioMode) startRadio(MarineChannels.HZ[MarineChannels.SCAN[0]]);
                    else tuneRadio(MarineChannels.HZ[MarineChannels.SCAN[0]]);
                }
                updateRadioUi();
            }
        });
        LinearLayout.LayoutParams rp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        rp.setMargins(0, px(8), px(4), px(8));
        row.addView(listenBtn, rp);
        LinearLayout.LayoutParams rp2 = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        rp2.setMargins(px(4), px(8), 0, px(8));
        row.addView(scanBtn, rp2);
        l.addView(row);

        TextView note = label("NB: Én SDR-pinne kan bare gjøre én ting om gangen. Når du lytter på radio, stopper AIS (båtene på kartet oppdateres ikke) til du trykker «Tilbake til AIS».", 12, DIM);
        l.addView(note);

        l.addView(label("\nKanaler", 15, TXT));
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        int screenW = getResources().getDisplayMetrics().widthPixels - px(24);
        for (int i = 0; i < MarineChannels.HZ.length; i++) {
            final int hz = MarineChannels.HZ[i];
            Button bt = button(MarineChannels.NAME[i] + "\n" + MarineChannels.DESC[i]);
            bt.setTextSize(11);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    scanning = false;
                    if (radioMode) tuneRadio(hz); else startRadio(hz);
                }
            });
            bt.setTag(hz);
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = screenW / 3 - px(6);
            gp.height = px(56);
            gp.setMargins(px(3), px(3), px(3), px(3));
            g.addView(bt, gp);
            chanButtons.add(bt);
        }
        l.addView(g);

        l.addView(label("\nEgen frekvens (MHz)", 15, TXT));
        LinearLayout fr = new LinearLayout(this);
        final EditText fEdit = new EditText(this);
        fEdit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        fEdit.setHint("f.eks. 156.800");
        fEdit.setTextColor(TXT);
        fEdit.setHintTextColor(DIM);
        fr.addView(fEdit, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button go = button("Lytt");
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    double mhz = Double.parseDouble(fEdit.getText().toString().replace(',', '.'));
                    if (mhz < 24 || mhz > 1766) { toast("Utenfor området til RTL-SDR (24–1766 MHz)"); return; }
                    int hz = (int) Math.round(mhz * 1e6);
                    scanning = false;
                    if (radioMode) tuneRadio(hz); else startRadio(hz);
                } catch (NumberFormatException e) {
                    toast("Ugyldig frekvens");
                }
            }
        });
        fr.addView(go);
        l.addView(fr);

        l.addView(label("\nSquelch (demper sus når ingen snakker)", 15, TXT));
        final TextView sqLabel = label("", 12, DIM);
        l.addView(sqLabel);
        SeekBar sq = new SeekBar(this);
        sq.setMax(100);
        sq.setProgress(prefs.getInt("squelch", 35));
        sqLabel.setText(squelchText(sq.getProgress()));
        sq.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                sqLabel.setText(squelchText(p));
                prefs.edit().putInt("squelch", p).apply();
                if (nfm != null) nfm.squelch = squelchThreshold(p);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        squelchBar = sq;
        l.addView(sq);

        l.addView(label("\nLydstyrke (i tillegg til mobilens volum)", 15, TXT));
        SeekBar vol = new SeekBar(this);
        vol.setMax(300);
        vol.setProgress(prefs.getInt("volume", 100));
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                prefs.edit().putInt("volume", p).apply();
                if (nfm != null) nfm.volume = p / 100f;
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        l.addView(vol);

        l.addView(label("\nDet er lov å lytte på maritim VHF, men innholdet i samtaler er underlagt taushetsplikt (ekomloven § 2-9). Ikke del det du hører videre.", 12, DIM));
        return sv;
    }

    private SeekBar squelchBar;

    private String squelchText(int p) {
        return p == 0 ? "Av (alltid åpen)" : ("Nivå " + p + (p < 25 ? " – åpner lett" : p > 70 ? " – bare sterke signaler" : ""));
    }

    private float squelchThreshold(int p) {
        return p == 0 ? 0f : 0.62f - p / 100f * 0.5f;
    }

    private int nfmSquelchLevel() {
        return prefs.getInt("squelch", 35);
    }

    private void setSquelchLevel(int p) {
        prefs.edit().putInt("squelch", p).apply();
        if (squelchBar != null) squelchBar.setProgress(p);
        if (nfm != null) nfm.squelch = squelchThreshold(p);
    }

    private View buildSettingsPage() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(12), px(4), px(12), px(24));
        sv.addView(l);

        l.addView(label("Kilde for SDR", 16, ACCENT));
        final RadioGroup src = new RadioGroup(this);
        final RadioButton usb = new RadioButton(this);
        usb.setText("USB-pinne i mobilen (via «Rtl-sdr driver»-appen)");
        usb.setTextColor(TXT);
        usb.setId(View.generateViewId());
        final RadioButton net = new RadioButton(this);
        net.setText("Nettverk: rtl_tcp på PC / Raspberry Pi");
        net.setTextColor(TXT);
        net.setId(View.generateViewId());
        src.addView(usb);
        src.addView(net);
        boolean isNet = "net".equals(prefs.getString("src", "usb"));
        src.check(isNet ? net.getId() : usb.getId());
        l.addView(src);
        final EditText host = edit(prefs.getString("host", "192.168.1.10"), "IP-adresse til rtl_tcp", false);
        final EditText port = edit(String.valueOf(prefs.getInt("port", 1234)), "Port", true);
        l.addView(host);
        l.addView(port);
        Button drv = button("Installer «Rtl-sdr driver» fra Google Play");
        drv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDriverStore();
            }
        });
        l.addView(drv);

        l.addView(label("\nForsterkning (gain)", 16, ACCENT));
        final CheckBox auto = check("Automatisk", prefs.getBoolean("autoGain", false));
        l.addView(auto);
        final TextView gl = label("", 13, TXT);
        l.addView(gl);
        final SeekBar gain = new SeekBar(this);
        gain.setMax(GAINS.length - 1);
        gain.setProgress(prefs.getInt("gainIdx", 22));
        gl.setText(String.format(Locale.US, "Manuell: %.1f dB", GAINS[gain.getProgress()] / 10f));
        gain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                gl.setText(String.format(Locale.US, "Manuell: %.1f dB", GAINS[p] / 10f));
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        l.addView(gain);

        l.addView(label("\nFrekvenskorreksjon (ppm) – RTL-SDR Blog V3: vanligvis 0–2", 13, TXT));
        final EditText ppm = edit(String.valueOf(prefs.getInt("ppm", 0)), "ppm", true);
        ppm.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        l.addView(ppm);
        final CheckBox bias = check("Bias-T (strøm til aktiv antenne/LNA – bare hvis du har en!)", prefs.getBoolean("biasT", false));
        l.addView(bias);

        l.addView(label("\nDel AIS til andre apper (NMEA over UDP)", 16, ACCENT));
        final CheckBox udpBox = check("Send !AIVDM til OpenCPN / Navionics / navigasjonsapp", prefs.getBoolean("udpOn", false));
        l.addView(udpBox);
        final EditText uHost = edit(prefs.getString("udpHost", "127.0.0.1"), "Mottaker-IP", false);
        final EditText uPort = edit(String.valueOf(prefs.getInt("udpPort", 10110)), "UDP-port", true);
        l.addView(uHost);
        l.addView(uPort);

        l.addView(label("\nAnnet", 16, ACCENT));
        l.addView(label("Fjern båter som ikke er hørt på (minutter):", 13, TXT));
        final EditText maxAge = edit(String.valueOf(prefs.getInt("maxAge", 30)), "minutter", true);
        l.addView(maxAge);
        final CheckBox keep = check("Hold skjermen på", prefs.getBoolean("keepOn", true));
        l.addView(keep);

        Button save = button("💾 Lagre innstillinger");
        setBtnColor(save, ACCENT, 0xFF002014);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SharedPreferences.Editor e = prefs.edit();
                e.putString("src", src.getCheckedRadioButtonId() == net.getId() ? "net" : "usb");
                e.putString("host", host.getText().toString().trim());
                e.putInt("port", parseInt(port, 1234));
                e.putBoolean("autoGain", auto.isChecked());
                e.putInt("gainIdx", gain.getProgress());
                e.putInt("ppm", parseInt(ppm, 0));
                e.putBoolean("biasT", bias.isChecked());
                e.putBoolean("udpOn", udpBox.isChecked());
                e.putString("udpHost", uHost.getText().toString().trim());
                e.putInt("udpPort", parseInt(uPort, 10110));
                e.putInt("maxAge", Math.max(1, parseInt(maxAge, 30)));
                e.putBoolean("keepOn", keep.isChecked());
                e.apply();
                loadUdpSettings();
                applyKeepScreen();
                if (connected) applyTunerSettings();
                toast("Lagret");
            }
        });
        LinearLayout.LayoutParams sp = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        sp.setMargins(0, px(16), 0, px(8));
        l.addView(save, sp);

        l.addView(label("\nSlik kommer du i gang:\n"
                + "1. Installer «Rtl-sdr driver» (knappen over).\n"
                + "2. Koble RTL-SDR V3 til mobilen med en USB OTG-adapter.\n"
                + "3. Trykk ▶ Start og godta USB-tilgang.\n"
                + "4. Sett antennen høyt, gjerne ute. For AIS/VHF: dipol med ca. 46 cm per arm, loddrett.\n\n"
                + "Fargekoder: blå = passasjer/ferje, grønn = last, rød = tank, oransje = fiske, rosa = fritid/seil, "
                + "gul = hurtigbåt, turkis = los/redning/slep, grå = annet. Blinkende rød = nødsignal (AIS-SART/MOB/EPIRB).\n\n"
                + "AIS: 161,975 og 162,025 MHz. Kartdata © OpenStreetMap-bidragsytere.", 12, DIM));
        return sv;
    }

    private EditText edit(String val, String hint, boolean number) {
        EditText e = new EditText(this);
        e.setText(val);
        e.setHint(hint);
        e.setTextColor(TXT);
        e.setHintTextColor(DIM);
        e.setSingleLine(true);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    private CheckBox check(String s, boolean v) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setTextColor(TXT);
        c.setChecked(v);
        return c;
    }

    private static int parseInt(EditText e, int def) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- SDR-tilkobling

    private void start() {
        lastError = "";
        if ("net".equals(prefs.getString("src", "usb"))) {
            connect(prefs.getString("host", "192.168.1.10"), prefs.getInt("port", 1234));
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setData(Uri.parse("iqsrc://-a 127.0.0.1 -p " + DRIVER_PORT + " -n 1"));
        try {
            startActivityForResult(i, REQ_DRIVER);
            connecting = true;
            updateStatus();
        } catch (ActivityNotFoundException e) {
            new AlertDialog.Builder(this)
                    .setTitle("Driver mangler")
                    .setMessage("For å bruke RTL-SDR-pinnen direkte i mobilen trengs den gratis appen «Rtl-sdr driver» (av Martin Marinov). Den håndterer USB-tilgangen.\n\nVil du installere den nå?")
                    .setPositiveButton("Installer", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            openDriverStore();
                        }
                    })
                    .setNegativeButton("Avbryt", null)
                    .show();
        }
    }

    private void openDriverStore() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + DRIVER_PKG)));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + DRIVER_PKG)));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_DRIVER) return;
        if (res == RESULT_OK) {
            connect("127.0.0.1", DRIVER_PORT);
        } else {
            connecting = false;
            String msg = "Fikk ikke kontakt med SDR-pinnen.";
            if (data != null && data.getStringExtra("detailed_exception_message") != null) {
                msg += "\n\n" + data.getStringExtra("detailed_exception_message");
            }
            msg += "\n\nSjekk at RTL-SDR er koblet til med OTG-adapter, og at du trykket «OK» på USB-tilgang.";
            lastError = "USB-feil";
            new AlertDialog.Builder(this).setTitle("Ingen SDR").setMessage(msg).setPositiveButton("OK", null).show();
            updateStatus();
        }
    }

    private void connect(String host, int port) {
        if (client != null) client.close();
        connecting = true;
        updateStatus();
        final RtlTcpClient c = new RtlTcpClient();
        client = c;
        ais = new AisDemodulator(this);
        c.connect(host, port, new RtlTcpClient.Callback() {
            @Override
            public void onConnected(final int tuner, int gains) {
                ui.post(new Runnable() {
                    public void run() {
                        if (client != c) return;
                        connected = true;
                        connecting = false;
                        tunerType = tuner;
                        applyTunerSettings();
                        if (radioMode) startRadio(radioHz); else startAisMode();
                        updateStatus();
                        toast("SDR tilkoblet – lytter etter AIS");
                    }
                });
            }

            @Override
            public void onError(final String msg) {
                ui.post(new Runnable() {
                    public void run() {
                        lastError = msg;
                        if (client == c) toast("SDR-feil: " + msg);
                    }
                });
            }

            @Override
            public void onClosed() {
                ui.post(new Runnable() {
                    public void run() {
                        if (client != c) return;
                        connected = false;
                        connecting = false;
                        stopAudio();
                        updateStatus();
                    }
                });
            }
        });
    }

    private void applyTunerSettings() {
        if (client == null) return;
        client.command(RtlTcpClient.CMD_PPM, prefs.getInt("ppm", 0));
        client.command(RtlTcpClient.CMD_AGC, 0);
        if (prefs.getBoolean("autoGain", false)) {
            client.command(RtlTcpClient.CMD_GAIN_MODE, 0);
        } else {
            client.command(RtlTcpClient.CMD_GAIN_MODE, 1);
            client.command(RtlTcpClient.CMD_GAIN, GAINS[Math.min(GAINS.length - 1, prefs.getInt("gainIdx", 22))]);
        }
        client.command(RtlTcpClient.CMD_BIAS_T, prefs.getBoolean("biasT", false) ? 1 : 0);
    }

    private void startAisMode() {
        if (client == null) return;
        radioMode = false;
        scanning = false;
        stopAudio();
        client.sink = null;
        client.command(RtlTcpClient.CMD_RATE, AisDemodulator.FS);
        client.command(RtlTcpClient.CMD_FREQ, AisDemodulator.CENTER_HZ);
        client.skipBytes = AisDemodulator.FS / 2; // forkast ~0,25 s mens tuneren stabiliserer seg
        ais = new AisDemodulator(this);
        client.sink = ais;
        updateRadioUi();
        updateStatus();
    }

    private void backToAis() {
        if (connected) startAisMode();
        else {
            radioMode = false;
            scanning = false;
            updateRadioUi();
        }
    }

    private void startRadio(int hz) {
        radioHz = hz;
        radioMode = true;
        if (!connected) {
            updateRadioUi();
            if (!connecting) {
                toast("Kobler til SDR …");
                start();
            }
            return;
        }
        startAudio();
        nfm = new NfmDemodulator(new NfmDemodulator.AudioOut() {
            @Override
            public void write(short[] pcm, int n) {
                AudioTrack a = audio;
                if (a != null) a.write(pcm, 0, n);
            }
        });
        nfm.squelch = squelchThreshold(nfmSquelchLevel());
        nfm.volume = prefs.getInt("volume", 100) / 100f;
        client.sink = null;
        client.command(RtlTcpClient.CMD_RATE, NfmDemodulator.FS);
        client.command(RtlTcpClient.CMD_FREQ, hz - NfmDemodulator.OFFSET);
        client.skipBytes = NfmDemodulator.FS / 3;
        nfm.retuned();
        client.sink = nfm;
        lastTune = System.currentTimeMillis();
        lastActive = 0;
        updateRadioUi();
        updateStatus();
    }

    private void tuneRadio(int hz) {
        radioHz = hz;
        if (client != null && connected && nfm != null) {
            client.command(RtlTcpClient.CMD_FREQ, hz - NfmDemodulator.OFFSET);
            nfm.retuned();
        }
        lastTune = System.currentTimeMillis();
        updateRadioUi();
        updateStatus();
    }

    private void startAudio() {
        if (audio != null) return;
        int min = AudioTrack.getMinBufferSize(NfmDemodulator.AUDIO_FS, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        audio = new AudioTrack(AudioManager.STREAM_MUSIC, NfmDemodulator.AUDIO_FS, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 4, 48000), AudioTrack.MODE_STREAM);
        audio.play();
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
    }

    private void stopAudio() {
        AudioTrack a = audio;
        audio = null;
        if (a != null) {
            try {
                a.pause();
                a.flush();
                a.release();
            } catch (Exception ignored) { }
        }
    }

    private void stopAll() {
        scanning = false;
        if (client != null) client.close();
        client = null;
        connected = false;
        connecting = false;
        stopAudio();
        updateStatus();
        updateRadioUi();
    }

    // ---------------------------------------------------------------- AIS-mottak (kalles fra SDR-tråden)

    @Override
    public void onAisMessage(byte[] bits, int nbits, char channel) {
        AisParser.parse(bits, nbits, channel, store, System.currentTimeMillis());
        if (udpOn) {
            final List<String> s = NmeaEncoder.encode(bits, nbits, channel);
            udpExec.execute(new Runnable() {
                public void run() {
                    sendUdp(s);
                }
            });
        }
    }

    private void loadUdpSettings() {
        udpOn = prefs.getBoolean("udpOn", false);
        udpHost = prefs.getString("udpHost", "127.0.0.1");
        udpPort = prefs.getInt("udpPort", 10110);
    }

    private void sendUdp(List<String> lines) {
        try {
            if (udp == null) {
                udp = new DatagramSocket();
                udp.setBroadcast(true);
            }
            InetAddress a = InetAddress.getByName(udpHost);
            for (String l : lines) {
                byte[] b = (l + "\r\n").getBytes("US-ASCII");
                udp.send(new DatagramPacket(b, b.length, a, udpPort));
            }
        } catch (Exception ignored) { }
    }

    // ---------------------------------------------------------------- periodisk oppdatering

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            store.prune(now, prefs.getInt("maxAge", 30) * 60000L);
            updateStatus();
            if (currentTab == 0) map.invalidate();
            if (currentTab == 2) refreshList();
            if (!hasMe) {
                radar.fbLat = map.lat;
                radar.fbLon = map.lon;
            }
            checkSart();
            ui.postDelayed(this, 1000);
        }
    };

    private final Runnable fastTick = new Runnable() {
        @Override
        public void run() {
            NfmDemodulator d = nfm;
            if (radioMode && d != null && connected) {
                long now = System.currentTimeMillis();
                boolean open = d.open;
                radioMeter.setProgress((int) (d.quality * 100));
                radioState.setText(open ? "● Mottar signal" + (scanning ? " (skanning pauset)" : "") : (scanning ? "Skanner …" : "Stille – venter på trafikk"));
                radioState.setTextColor(open ? ACCENT : DIM);
                if (open) lastActive = now;
                if (scanning && !open && now - lastTune > 350 && now - lastActive > 2500) {
                    scanPos = (scanPos + 1) % MarineChannels.SCAN.length;
                    tuneRadio(MarineChannels.HZ[MarineChannels.SCAN[scanPos]]);
                }
            }
            ui.postDelayed(this, 120);
        }
    };

    private final java.util.HashSet<Integer> sartWarned = new java.util.HashSet<Integer>();

    private void checkSart() {
        for (Vessel v : store.snapshot()) {
            if ((v.kind == Vessel.KIND_SART || v.navStatus == 14) && sartWarned.add(v.mmsi)) {
                final Vessel fv = v;
                new AlertDialog.Builder(this)
                        .setTitle("⚠ Nødsignal mottatt")
                        .setMessage(ShipInfo.type(v) + "\nMMSI " + v.mmsi + (v.hasPos() ? "\n" + ShipInfo.latLon(v.lat, v.lon) : "")
                                + "\n\nDette kan være en øvelse/test, men ved reell nød: ring Hovedredningssentralen på 120 eller kontakt Kystradio på VHF kanal 16.")
                        .setPositiveButton("Vis på kart", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                showOnMap(fv);
                            }
                        })
                        .setNegativeButton("Lukk", null)
                        .show();
            }
        }
    }

    private void updateStatus() {
        if (status == null) return;
        String s;
        int col;
        if (connected) {
            long now = System.currentTimeMillis();
            if (radioMode) {
                s = "● Radio: " + MarineChannels.label(radioHz) + (scanning ? " · skanner" : "");
            } else {
                s = String.format(Locale.US, "● AIS · %d båter · %d meld. (A %d / B %d) · %d/min",
                        store.size(), store.totalMsgs, store.msgsA, store.msgsB, store.messagesLastMinute(now));
            }
            col = ACCENT;
            startBtn.setText("■ Stopp");
            setBtnColor(startBtn, 0xFF5A1E1E, TXT);
        } else if (connecting) {
            s = "Kobler til SDR …";
            col = 0xFFFFD54F;
            startBtn.setText("■ Avbryt");
            setBtnColor(startBtn, PANEL, TXT);
        } else {
            s = "○ Ikke tilkoblet – trykk Start" + (lastError.isEmpty() ? "" : " (" + lastError + ")");
            col = DIM;
            startBtn.setText("▶ Start");
            setBtnColor(startBtn, 0xFF1B5E3F, TXT);
        }
        status.setText(s);
        status.setTextColor(col);
    }

    private void updateRadioUi() {
        if (radioFreq == null) return;
        radioFreq.setText(String.format(Locale.US, "%s\n%.4f MHz", MarineChannels.label(radioHz), radioHz / 1e6));
        listenBtn.setText(radioMode ? "⟲ Tilbake til AIS" : "🔊 Lytt");
        setBtnColor(listenBtn, radioMode ? 0xFF5A3A1E : 0xFF1B5E3F, TXT);
        scanBtn.setText(scanning ? "■ Stopp skanning" : "Skann kanaler");
        setBtnColor(scanBtn, scanning ? ACCENT : PANEL, scanning ? 0xFF002014 : TXT);
        for (Button b : chanButtons) {
            boolean sel = radioMode && ((Integer) b.getTag()) == radioHz;
            setBtnColor(b, sel ? ACCENT : PANEL, sel ? 0xFF002014 : TXT);
        }
        if (!radioMode) {
            radioState.setText(connected ? "Radio er av – SDR lytter etter AIS." : "Radio er av. Velg kanal og trykk «Lytt».");
            radioState.setTextColor(DIM);
            radioMeter.setProgress(0);
        }
    }

    // ---------------------------------------------------------------- båtdetaljer

    @Override
    public void onVesselTap(final Vessel v) {
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        sb.append(ShipInfo.type(v)).append('\n');
        String flag = ShipInfo.flag(v.mmsi);
        sb.append("MMSI: ").append(v.mmsi).append(flag.isEmpty() ? "" : "  (" + flag + ")").append('\n');
        if (!v.callsign.isEmpty()) sb.append("Kallesignal: ").append(v.callsign).append('\n');
        if (v.imo > 0) sb.append("IMO: ").append(v.imo).append('\n');
        String ns = ShipInfo.navStatus(v.navStatus);
        if (!ns.isEmpty() && v.kind == Vessel.KIND_SHIP_A) sb.append("Status: ").append(ns).append('\n');
        if (v.sog >= 0) sb.append(String.format(Locale.US, "Fart: %.1f knop\n", v.sog));
        if (v.cog >= 0) sb.append(String.format(Locale.US, "Kurs: %.0f°\n", v.cog));
        if (v.heading >= 0) sb.append("Styrekurs: ").append(v.heading).append("°\n");
        if (v.altitude >= 0) sb.append("Høyde: ").append(v.altitude).append(" m\n");
        if (v.length > 0) sb.append("Størrelse: ").append(v.length).append(" × ").append(v.width).append(" m\n");
        if (v.draught > 0) sb.append(String.format(Locale.US, "Dypgang: %.1f m\n", v.draught));
        if (!v.destination.isEmpty()) sb.append("Destinasjon: ").append(v.destination).append('\n');
        if (v.hasPos()) {
            sb.append("Posisjon: ").append(ShipInfo.latLon(v.lat, v.lon)).append('\n');
            if (hasMe) {
                double d = ShipInfo.distNm(myLat, myLon, v.lat, v.lon);
                double b = ShipInfo.bearing(myLat, myLon, v.lat, v.lon);
                sb.append(String.format(Locale.US, "Avstand: %.2f nm (%.1f km) i retning %.0f° %s\n", d, d * 1.852, b, ShipInfo.compass(b)));
            }
        } else {
            sb.append("Posisjon: ikke mottatt ennå\n");
        }
        sb.append("Sist hørt: ").append(ShipInfo.age(now - v.lastSeen)).append(" · ").append(v.msgs).append(" meldinger · kanal ").append(v.channel);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(v.displayName())
                .setMessage(sb.toString())
                .setNegativeButton("Lukk", null)
                .setNeutralButton("MarineTraffic", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.marinetraffic.com/en/ais/details/ships/mmsi:" + v.mmsi)));
                        } catch (ActivityNotFoundException ignored) { }
                    }
                });
        if (v.hasPos()) {
            b.setPositiveButton("Vis på kart", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    showOnMap(v);
                }
            });
        }
        b.show();
    }

    private void showOnMap(Vessel v) {
        if (!v.hasPos()) return;
        map.selected = v;
        map.centerOn(v.lat, v.lon, Math.max(map.zoom, 12));
        showTab(0);
    }

    // ---------------------------------------------------------------- liste

    private void refreshList() {
        if (adapter == null) return;
        List<Vessel> all = store.snapshot();
        List<Vessel> items = new ArrayList<Vessel>();
        for (Vessel v : all) {
            if (!filter.isEmpty()) {
                String hay = (v.name + " " + v.mmsi + " " + v.callsign).toUpperCase(Locale.ROOT);
                if (!hay.contains(filter)) continue;
            }
            items.add(v);
        }
        Collections.sort(items, new Comparator<Vessel>() {
            @Override
            public int compare(Vessel a, Vessel b) {
                if (a.kind == Vessel.KIND_SART && b.kind != Vessel.KIND_SART) return -1;
                if (b.kind == Vessel.KIND_SART && a.kind != Vessel.KIND_SART) return 1;
                if (hasMe && a.hasPos() && b.hasPos()) {
                    return Double.compare(ShipInfo.distNm(myLat, myLon, a.lat, a.lon), ShipInfo.distNm(myLat, myLon, b.lat, b.lon));
                }
                if (a.hasPos() != b.hasPos()) return a.hasPos() ? -1 : 1;
                return Long.compare(b.lastSeen, a.lastSeen);
            }
        });
        adapter.items = items;
        adapter.notifyDataSetChanged();
        listHeader.setText(items.size() + " stasjoner" + (hasMe ? " · sortert etter avstand" : " · sortert etter sist hørt") + " · trykk for detaljer");
    }

    private final class VesselAdapter extends BaseAdapter {
        List<Vessel> items = new ArrayList<Vessel>();

        public int getCount() { return items.size(); }
        public Object getItem(int p) { return items.get(p); }
        public long getItemId(int p) { return items.get(p).mmsi; }

        public View getView(int pos, View cv, ViewGroup parent) {
            LinearLayout row;
            TextView t1, t2;
            View dot;
            if (cv == null) {
                row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(px(4), px(8), px(4), px(8));
                dot = new View(MainActivity.this);
                row.addView(dot, new LinearLayout.LayoutParams(px(12), px(12)));
                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(px(10), 0, 0, 0);
                t1 = label("", 15, TXT);
                t1.setTypeface(Typeface.DEFAULT_BOLD);
                t2 = label("", 12, DIM);
                col.addView(t1);
                col.addView(t2);
                row.addView(col);
                row.setTag(new Object[]{dot, t1, t2});
            } else {
                row = (LinearLayout) cv;
            }
            Object[] h = (Object[]) row.getTag();
            dot = (View) h[0];
            t1 = (TextView) h[1];
            t2 = (TextView) h[2];
            Vessel v = items.get(pos);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(ShipInfo.color(v));
            dot.setBackground(g);
            t1.setText(v.displayName() + "  ·  " + ShipInfo.type(v));
            StringBuilder sb = new StringBuilder();
            if (v.sog >= 0) sb.append(String.format(Locale.US, "%.1f kn", v.sog));
            if (v.cog >= 0 && v.sog > 0.5f) sb.append(String.format(Locale.US, " · %.0f°", v.cog));
            if (hasMe && v.hasPos()) {
                double d = ShipInfo.distNm(myLat, myLon, v.lat, v.lon);
                double b = ShipInfo.bearing(myLat, myLon, v.lat, v.lon);
                if (sb.length() > 0) sb.append(" · ");
                sb.append(String.format(Locale.US, "%.1f nm %s", d, ShipInfo.compass(b)));
            }
            if (!v.destination.isEmpty()) sb.append(" · → ").append(v.destination);
            if (sb.length() > 0) sb.append(" · ");
            sb.append(ShipInfo.age(System.currentTimeMillis() - v.lastSeen));
            t2.setText(sb.toString());
            return row;
        }
    }

    // ---------------------------------------------------------------- posisjon

    private final LocationListener locListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            boolean first = !hasMe;
            hasMe = true;
            myLat = l.getLatitude();
            myLon = l.getLongitude();
            map.hasMe = true;
            map.myLat = myLat;
            map.myLon = myLon;
            map.myAcc = l.getAccuracy();
            radar.hasMe = true;
            radar.myLat = myLat;
            radar.myLon = myLon;
            if (first && !prefs.contains("mapLat")) map.centerOn(myLat, myLon, 10);
        }

        public void onStatusChanged(String p, int s, Bundle e) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { }
    };

    private void requestLocation() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        startLocation();
    }

    private void startLocation() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        if (lm == null) lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        try {
            for (String prov : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                if (lm.getAllProviders().contains(prov)) {
                    lm.requestLocationUpdates(prov, 3000, 5, locListener);
                    Location last = lm.getLastKnownLocation(prov);
                    if (last != null && !hasMe) locListener.onLocationChanged(last);
                }
            }
        } catch (SecurityException ignored) { }
    }

    // ---------------------------------------------------------------- diverse

    private void applyKeepScreen() {
        if (prefs.getBoolean("keepOn", true)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void saveMapState() {
        if (map == null) return;
        prefs.edit().putFloat("mapLat", (float) map.lat).putFloat("mapLon", (float) map.lon)
                .putFloat("mapZoom", (float) map.zoom).putInt("radarRange", radar.rangeIdx).apply();
    }

    @SuppressWarnings("unused")
    private static int rgb(int r, int g, int b) {
        return Color.rgb(r, g, b);
    }
}
