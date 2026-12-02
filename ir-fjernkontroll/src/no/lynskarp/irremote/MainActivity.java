package no.lynskarp.irremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private Transmitter tx;
    private List<Brands.Brand> brands;
    private Brands.Brand current;
    private SharedPreferences prefs;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView status;
    private TextView usbInfo;
    private GridLayout grid;
    private Spinner brandSpinner;
    private LinearLayout savedList;
    private Button scanButton;
    private volatile boolean scanning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("ir", Context.MODE_PRIVATE);
        tx = new Transmitter(this);
        tx.output = prefs.getInt("output", Transmitter.OUT_AUTO);
        tx.wave = prefs.getInt("wave", Transmitter.WAVE_OPPOSITE);
        tx.maxVolume = prefs.getBoolean("maxVol", true);
        brands = Brands.all();

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(14);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);
        setContentView(scroll);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, 0, 0, dp(8));
        root.addView(status);

        // --- Merkevalg ---
        root.addView(header("TV-merke"));
        brandSpinner = new Spinner(this);
        String[] names = new String[brands.size()];
        for (int i = 0; i < names.length; i++) names[i] = brands.get(i).name;
        brandSpinner.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, names));
        brandSpinner.setSelection(Math.min(prefs.getInt("brand", 0), names.length - 1));
        brandSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                current = brands.get(pos);
                prefs.edit().putInt("brand", pos).apply();
                buildGrid();
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        root.addView(brandSpinner);

        grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setPadding(0, dp(8), 0, dp(8));
        root.addView(grid);

        scanButton = new Button(this);
        scanButton.setText("Finn merket mitt (sender Av/På for alle merker)");
        scanButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleScan(); }
        });
        root.addView(scanButton);

        // --- Egne koder ---
        root.addView(header("Egne koder (alt annet: aircondition, høyttaler, TV-boks …)"));
        TextView help = new TextView(this);
        help.setText("Lim inn en Pronto Hex-kode (starter med 0000 …), eller skriv NEC som «adresse kommando» i hex, f.eks. «04 08». Pronto-koder for nesten alle apparater finnes gratis på nettet (søk «<merke> <modell> pronto hex»).");
        help.setTextSize(13);
        root.addView(help);

        final Spinner typeSpinner = new Spinner(this);
        typeSpinner.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Pronto Hex", "NEC (adresse kommando)", "Samsung (adresse kommando)", "Sony 12-bit (enhet kommando)"}));
        root.addView(typeSpinner);

        final EditText nameEdit = new EditText(this);
        nameEdit.setHint("Navn på knapp (f.eks. «Varmepumpe på»)");
        nameEdit.setSingleLine(true);
        root.addView(nameEdit);

        final EditText codeEdit = new EditText(this);
        codeEdit.setHint("Kode");
        codeEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeEdit.setMinLines(2);
        root.addView(codeEdit);

        LinearLayout row = new LinearLayout(this);
        Button sendCustom = new Button(this);
        sendCustom.setText("Send");
        sendCustom.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    send(parseCustom(typeSpinner.getSelectedItemPosition(), codeEdit.getText().toString()), "egen kode");
                } catch (Exception e) {
                    toast("Feil i kode: " + e.getMessage());
                }
            }
        });
        Button saveCustom = new Button(this);
        saveCustom.setText("Lagre som knapp");
        saveCustom.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int type = typeSpinner.getSelectedItemPosition();
                String code = codeEdit.getText().toString();
                String name = nameEdit.getText().toString().trim();
                try {
                    parseCustom(type, code);
                } catch (Exception e) {
                    toast("Feil i kode: " + e.getMessage());
                    return;
                }
                if (name.isEmpty()) name = "Knapp";
                saveCode(name, type, code);
                nameEdit.setText("");
                codeEdit.setText("");
                buildSaved();
            }
        });
        row.addView(sendCustom, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(saveCustom, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);

        savedList = new LinearLayout(this);
        savedList.setOrientation(LinearLayout.VERTICAL);
        root.addView(savedList);
        buildSaved();

        // --- Innstillinger ---
        root.addView(header("Innstillinger"));
        root.addView(label("Send via:"));
        Spinner outSpinner = new Spinner(this);
        outSpinner.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Automatisk", "Innebygd IR i telefonen", "USB-C / lyd-dongel"}));
        outSpinner.setSelection(tx.output);
        outSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                tx.output = pos;
                prefs.edit().putInt("output", pos).apply();
                refreshStatus();
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        root.addView(outSpinner);

        root.addView(label("Signalform for dongel (prøv en annen hvis TV-en ikke reagerer):"));
        Spinner waveSpinner = new Spinner(this);
        waveSpinner.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"1: Stereo motfase (standard)", "2: Stereo samme fase", "3: Bare venstre kanal", "4: Full bærefrekvens"}));
        waveSpinner.setSelection(tx.wave);
        waveSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                tx.wave = pos;
                prefs.edit().putInt("wave", pos).apply();
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        root.addView(waveSpinner);

        CheckBox maxVol = new CheckBox(this);
        maxVol.setText("Sett mediavolum til maks ved sending (anbefalt for dongel)");
        maxVol.setChecked(tx.maxVolume);
        maxVol.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean c) {
                tx.maxVolume = c;
                prefs.edit().putBoolean("maxVol", c).apply();
            }
        });
        root.addView(maxVol);

        Button test = new Button(this);
        test.setText("Test: lys med dongelen i 2 sekunder");
        test.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toast("Se på dongelen gjennom telefonkameraet (f.eks. selfie-kamera på en annen telefon) – den skal blinke lilla/hvitt");
                send(new IrSignal(38000, new int[]{2000000}), "testsignal");
            }
        });
        root.addView(test);

        root.addView(header("Dongel-info"));
        usbInfo = new TextView(this);
        usbInfo.setTextSize(13);
        usbInfo.setTextIsSelectable(true);
        root.addView(usbInfo);
        Button refresh = new Button(this);
        refresh.setText("Oppdater");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshStatus(); }
        });
        root.addView(refresh);

        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override
    protected void onDestroy() {
        scanning = false;
        worker.shutdownNow();
        super.onDestroy();
    }

    // ---------------- UI-hjelpere ----------------

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView header(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(18), 0, dp(6));
        return t;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void buildGrid() {
        grid.removeAllViews();
        int width = getResources().getDisplayMetrics().widthPixels - dp(28);
        int cell = width / 3;
        for (final String key : Brands.LAYOUT) {
            Button b = new Button(this);
            b.setText(key);
            b.setAllCaps(false);
            b.setTextSize(16);
            boolean supported = !key.isEmpty() && current.keys.containsKey(key);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            if (key.equals(Brands.POWER)) {
                bg.setColor(Color.parseColor("#D32F2F"));
                b.setTextColor(Color.WHITE);
            } else {
                bg.setColor(Color.parseColor(supported ? "#E8E8EC" : "#F6F6F8"));
                b.setTextColor(supported ? Color.BLACK : Color.LTGRAY);
            }
            b.setBackground(bg);
            b.setEnabled(supported);
            if (key.isEmpty()) b.setVisibility(View.INVISIBLE);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { send(current.signal(key), current.name + " " + key); }
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell - dp(8);
            lp.height = dp(58);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            grid.addView(b, lp);
        }
    }

    private void refreshStatus() {
        if (status == null) return;
        StringBuilder sb = new StringBuilder();
        boolean builtin = tx.hasBuiltinIr();
        android.media.AudioDeviceInfo usbAudio = tx.findUsbAudio();
        sb.append("Innebygd IR: ").append(builtin ? "ja ✓" : "nei").append('\n');
        sb.append("Dongel (lyd): ").append(usbAudio != null ? usbAudio.getProductName() + " ✓" : "ikke funnet – sett i dongelen");
        status.setText(sb.toString());

        StringBuilder u = new StringBuilder();
        try {
            UsbManager um = (UsbManager) getSystemService(Context.USB_SERVICE);
            java.util.Map<String, UsbDevice> list = um.getDeviceList();
            if (list.isEmpty()) u.append("Ingen USB-enheter funnet.\n");
            for (UsbDevice d : list.values()) {
                u.append(d.getProductName() == null ? "USB-enhet" : d.getProductName());
                u.append(String.format("  VID=%04X PID=%04X\n", d.getVendorId(), d.getProductId()));
                boolean isAudio = false;
                for (int i = 0; i < d.getInterfaceCount(); i++) {
                    UsbInterface in = d.getInterface(i);
                    if (in.getInterfaceClass() == 1) isAudio = true;
                    u.append("   grensesnitt ").append(i).append(": klasse ").append(in.getInterfaceClass()).append('\n');
                }
                u.append(isAudio ? "   → Lydbasert dongel. Den skal virke med denne appen.\n"
                                 : "   → Ikke lydbasert. Send denne infoen til utvikleren.\n");
            }
        } catch (Exception e) {
            u.append("Kunne ikke lese USB: ").append(e.getMessage()).append('\n');
        }
        if (usbAudio != null) u.append("Lydutgang: ").append(usbAudio.getProductName()).append(" (type ").append(usbAudio.getType()).append(")\n");
        usbInfo.setText(u.toString());
    }

    // ---------------- Sending ----------------

    private void send(final IrSignal s, final String what) {
        if (s == null) return;
        worker.execute(new Runnable() {
            public void run() {
                String r;
                try {
                    r = tx.send(s);
                } catch (Exception e) {
                    r = "Feil: " + e.getMessage();
                }
                final String msg = what + ": " + r;
                ui.post(new Runnable() {
                    public void run() { status.setText(msg); }
                });
            }
        });
    }

    private void toggleScan() {
        if (scanning) {
            scanning = false;
            return;
        }
        scanning = true;
        scanButton.setText("STOPP – TV-en reagerte!");
        worker.execute(new Runnable() {
            public void run() {
                int found = -1;
                outer:
                for (int round = 0; round < 2; round++) {
                    for (int i = 0; i < brands.size(); i++) {
                        final Brands.Brand b = brands.get(i);
                        final int idx = i;
                        ui.post(new Runnable() {
                            public void run() { status.setText("Prøver " + b.name + " …  Trykk STOPP når TV-en slår seg av/på."); }
                        });
                        try { tx.send(b.signal(Brands.POWER)); } catch (Exception ignored) { }
                        try { Thread.sleep(2500); } catch (InterruptedException e) { return; }
                        if (!scanning) { found = idx; break outer; }
                    }
                }
                final int f = found;
                scanning = false;
                ui.post(new Runnable() {
                    public void run() {
                        scanButton.setText("Finn merket mitt (sender Av/På for alle merker)");
                        if (f >= 0) {
                            brandSpinner.setSelection(f);
                            status.setText("Valgte " + brands.get(f).name + ". Virker ikke knappene? Prøv merket før/etter.");
                        } else {
                            status.setText("Ingen treff. Prøv en annen signalform under Innstillinger, eller bruk egne koder.");
                        }
                    }
                });
            }
        });
    }

    // ---------------- Egne koder ----------------

    private static int hex(String s) { return Integer.parseInt(s.replace("0x", "").replace("0X", ""), 16); }

    private IrSignal parseCustom(int type, String code) {
        String c = code.trim();
        if (c.isEmpty()) throw new IllegalArgumentException("tom kode");
        if (type == 0) return IrProtocols.pronto(c);
        String[] p = c.split("[\\s,]+");
        if (p.length != 2) throw new IllegalArgumentException("skriv to tall: adresse og kommando");
        int a = hex(p[0]), k = hex(p[1]);
        if (type == 1) return IrProtocols.nec(a, k);
        if (type == 2) return IrProtocols.samsung(a, k);
        return IrProtocols.sony12(a, k);
    }

    private JSONArray loadCodes() {
        try { return new JSONArray(prefs.getString("codes", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private void saveCode(String name, int type, String code) {
        try {
            JSONArray arr = loadCodes();
            JSONObject o = new JSONObject();
            o.put("name", name);
            o.put("type", type);
            o.put("code", code);
            arr.put(o);
            prefs.edit().putString("codes", arr.toString()).apply();
        } catch (Exception e) {
            toast("Kunne ikke lagre");
        }
    }

    private void deleteCode(int index) {
        JSONArray arr = loadCodes();
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) if (i != index) out.put(arr.opt(i));
        prefs.edit().putString("codes", out.toString()).apply();
    }

    private void buildSaved() {
        savedList.removeAllViews();
        JSONArray arr = loadCodes();
        if (arr.length() > 0) {
            TextView t = label("Lagrede knapper (hold inne for å slette):");
            savedList.addView(t);
        }
        for (int i = 0; i < arr.length(); i++) {
            final JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final int index = i;
            final String name = o.optString("name");
            Button b = new Button(this);
            b.setText(name);
            b.setAllCaps(false);
            b.setGravity(Gravity.CENTER);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        send(parseCustom(o.optInt("type"), o.optString("code")), name);
                    } catch (Exception e) {
                        toast("Feil i kode: " + e.getMessage());
                    }
                }
            });
            b.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setMessage("Slette «" + name + "»?")
                            .setPositiveButton("Slett", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    deleteCode(index);
                                    buildSaved();
                                }
                            })
                            .setNegativeButton("Avbryt", null)
                            .show();
                    return true;
                }
            });
            savedList.addView(b);
        }
    }
}
