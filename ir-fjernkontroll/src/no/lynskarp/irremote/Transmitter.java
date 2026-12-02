package no.lynskarp.irremote;

import android.content.Context;
import android.hardware.ConsumerIrManager;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** Sender IR enten via telefonens innebygde IR-sender eller via lyd til en USB-C/jack IR-dongel. */
public class Transmitter {
    public static final int OUT_AUTO = 0, OUT_BUILTIN = 1, OUT_AUDIO = 2;
    public static final int WAVE_OPPOSITE = 0, WAVE_SAME = 1, WAVE_LEFT = 2, WAVE_FULL = 3;

    private static final int SAMPLE_RATE = 48000;

    private final Context ctx;
    private final ConsumerIrManager ir;
    private final AudioManager audio;

    public int output = OUT_AUTO;
    public int wave = WAVE_OPPOSITE;
    public boolean maxVolume = true;

    public Transmitter(Context ctx) {
        this.ctx = ctx;
        this.ir = (ConsumerIrManager) ctx.getSystemService(Context.CONSUMER_IR_SERVICE);
        this.audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
    }

    public boolean hasBuiltinIr() {
        try { return ir != null && ir.hasIrEmitter(); } catch (Exception e) { return false; }
    }

    /** Finner USB-lydenhet (dongelen) hvis den er koblet til. */
    public AudioDeviceInfo findUsbAudio() {
        AudioDeviceInfo[] devs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        for (AudioDeviceInfo d : devs) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_USB_DEVICE || t == 22 /* TYPE_USB_HEADSET */
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                return d;
            }
        }
        return null;
    }

    /** Returnerer en kort beskrivelse av hvordan signalet ble sendt. */
    public synchronized String send(IrSignal s) {
        boolean useBuiltin = output == OUT_BUILTIN || (output == OUT_AUTO && hasBuiltinIr() && findUsbAudio() == null);
        if (useBuiltin) {
            if (!hasBuiltinIr()) return "Telefonen har ingen innebygd IR-sender";
            ir.transmit(s.carrierHz, s.pattern);
            return "Sendt via innebygd IR";
        }
        playAudio(s);
        AudioDeviceInfo d = findUsbAudio();
        return d != null ? "Sendt via dongel (" + d.getProductName() + ")" : "Sendt via lyd (ingen dongel funnet!)";
    }

    private void playAudio(IrSignal s) {
        if (maxVolume) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
            } catch (Exception ignored) { }
        }
        short[] pcm = render(s);
        int bytes = pcm.length * 2;
        AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT, bytes, AudioTrack.MODE_STATIC);
        try {
            track.write(pcm, 0, pcm.length);
            AudioDeviceInfo usb = findUsbAudio();
            if (usb != null) track.setPreferredDevice(usb);
            track.setVolume(AudioTrack.getMaxVolume());
            track.play();
            long ms = (long) pcm.length / 2 * 1000L / SAMPLE_RATE + 100;
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        } finally {
            try { track.stop(); } catch (Exception ignored) { }
            track.release();
        }
    }

    /** Lager stereo PCM. Standard: halv bærefrekvens i motfase på venstre/høyre, slik at to motsatt koblede IR-dioder gir full bærefrekvens. */
    short[] render(IrSignal s) {
        int lead = SAMPLE_RATE * 150 / 1000; // stillhet først så USB-lydkortet rekker å våkne
        int tail = SAMPLE_RATE * 50 / 1000;
        long total = lead + tail;
        for (int p : s.pattern) total += (long) p * SAMPLE_RATE / 1000000L + 1;
        short[] out = new short[(int) total * 2];
        double freq = (wave == WAVE_FULL) ? Math.min(s.carrierHz, SAMPLE_RATE / 2 - 1) : s.carrierHz / 2.0;
        double step = 2 * Math.PI * freq / SAMPLE_RATE;
        double phase = 0;
        int pos = lead;
        long elapsedUs = 0;
        for (int i = 0; i < s.pattern.length; i++) {
            elapsedUs += s.pattern[i];
            int end = lead + (int) (elapsedUs * SAMPLE_RATE / 1000000L);
            boolean mark = (i % 2) == 0;
            for (; pos < end && pos < total; pos++) {
                short l = 0, r = 0;
                if (mark) {
                    double v = Math.sin(phase);
                    phase += step;
                    short sv = (short) Math.round(v * 32767);
                    switch (wave) {
                        case WAVE_SAME: l = sv; r = sv; break;
                        case WAVE_LEFT: l = sv; r = 0; break;
                        case WAVE_FULL: l = sv; r = (short) -sv; break;
                        default: l = sv; r = (short) -sv; break;
                    }
                } else {
                    phase = 0;
                }
                out[pos * 2] = l;
                out[pos * 2 + 1] = r;
            }
        }
        return out;
    }
}
