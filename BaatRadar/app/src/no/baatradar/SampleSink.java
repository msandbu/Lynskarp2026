package no.baatradar;

/** Mottar rå IQ-data (8-bit usignert, I/Q interleaved) fra rtl_tcp. */
interface SampleSink {
    void process(byte[] buf, int len);
}
