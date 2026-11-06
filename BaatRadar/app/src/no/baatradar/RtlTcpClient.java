package no.baatradar;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Klient for rtl_tcp-protokollen (brukes av «Rtl-sdr driver»-appen og rtl_tcp på PC/Raspberry Pi). */
final class RtlTcpClient {
    interface Callback {
        void onConnected(int tunerType, int gainCount);
        void onError(String msg);
        void onClosed();
    }

    static final int CMD_FREQ = 0x01, CMD_RATE = 0x02, CMD_GAIN_MODE = 0x03, CMD_GAIN = 0x04,
            CMD_PPM = 0x05, CMD_AGC = 0x08, CMD_BIAS_T = 0x0e;

    private final ExecutorService cmdExec = Executors.newSingleThreadExecutor();
    private volatile Socket sock;
    private volatile OutputStream os;
    private volatile boolean running;
    volatile SampleSink sink;
    volatile int skipBytes;
    volatile long bytesIn;

    boolean isRunning() {
        return running;
    }

    void connect(final String host, final int port, final Callback cb) {
        running = true;
        Thread t = new Thread("rtl_tcp") {
            @Override
            public void run() {
                try {
                    Socket s = null;
                    IOException last = null;
                    for (int i = 0; i < 15 && running; i++) {
                        try {
                            s = new Socket();
                            s.setReceiveBufferSize(1 << 20);
                            s.connect(new InetSocketAddress(host, port), 3000);
                            break;
                        } catch (IOException e) {
                            last = e;
                            s = null;
                            try { Thread.sleep(400); } catch (InterruptedException ie) { return; }
                        }
                    }
                    if (s == null) throw last != null ? last : new IOException("Avbrutt");
                    sock = s;
                    s.setTcpNoDelay(true);
                    DataInputStream in = new DataInputStream(s.getInputStream());
                    byte[] hdr = new byte[12];
                    in.readFully(hdr);
                    int tuner = ((hdr[4] & 0xff) << 24) | ((hdr[5] & 0xff) << 16) | ((hdr[6] & 0xff) << 8) | (hdr[7] & 0xff);
                    int gains = ((hdr[8] & 0xff) << 24) | ((hdr[9] & 0xff) << 16) | ((hdr[10] & 0xff) << 8) | (hdr[11] & 0xff);
                    os = s.getOutputStream();
                    cb.onConnected(tuner, gains);
                    byte[] buf = new byte[16384];
                    while (running) {
                        in.readFully(buf);
                        bytesIn += buf.length;
                        int sk = skipBytes;
                        if (sk > 0) {
                            skipBytes = sk - buf.length;
                            continue;
                        }
                        SampleSink k = sink;
                        if (k != null) k.process(buf, buf.length);
                    }
                } catch (Exception e) {
                    if (running) cb.onError(e.getMessage() != null ? e.getMessage() : e.toString());
                } finally {
                    running = false;
                    closeQuietly();
                    cb.onClosed();
                }
            }
        };
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
    }

    void command(final int cmd, final int value) {
        cmdExec.execute(new Runnable() {
            @Override
            public void run() {
                OutputStream o = os;
                if (o == null) return;
                byte[] b = {(byte) cmd, (byte) (value >> 24), (byte) (value >> 16), (byte) (value >> 8), (byte) value};
                try {
                    o.write(b);
                    o.flush();
                } catch (IOException ignored) { }
            }
        });
    }

    void close() {
        running = false;
        closeQuietly();
    }

    private void closeQuietly() {
        Socket s = sock;
        sock = null;
        os = null;
        if (s != null) try { s.close(); } catch (IOException ignored) { }
    }
}
