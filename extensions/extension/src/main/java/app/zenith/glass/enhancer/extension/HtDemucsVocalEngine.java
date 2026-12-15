package app.zenith.glass.enhancer.extension;

import android.content.Context;

import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.Map;

/**
 * Experimental, on-device HT-Demucs vocal separator.
 *
 * IMPORTANT: this model accepts fixed 7.8-second stereo chunks. Call downloadModel(),
 * open() and processChunk() from a worker thread, never from the audio callback.
 * Playback integration, chunk buffering and overlap-add are separate work.
 */
public final class HtDemucsVocalEngine implements AutoCloseable {
    public static final int SAMPLE_RATE = 44_100;
    public static final int CHUNK_SAMPLES = 343_980;
    public static final int CHANNELS = 2;

    private static final String MODEL_FILE = "htdemucs_fp16weights.onnx";
    private static final String MODEL_URL =
            "https://huggingface.co/ipsilondev/htdemucs-onnx/resolve/main/"
                    + MODEL_FILE + "?download=true";

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final String inputName;

    private HtDemucsVocalEngine(OrtEnvironment environment, OrtSession session,
                                String inputName) {
        this.environment = environment;
        this.session = session;
        this.inputName = inputName;
    }

    /** Downloads the approximately 166 MB model into app-private storage if absent. */
    public static File downloadModel(Context context) throws IOException {
        File directory = new File(context.getApplicationContext().getFilesDir(), "vocal-models");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create model directory");
        }

        File model = new File(directory, MODEL_FILE);
        if (model.isFile() && model.length() > 100_000_000L) {
            return model;
        }

        File temporary = new File(directory, MODEL_FILE + ".download");
        HttpURLConnection connection = (HttpURLConnection) new URL(MODEL_URL).openConnection();
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(60_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "Zenith-Glass-Enhancer/0.1");

        try {
            connection.connect();
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new IOException("Model download failed: HTTP " + status);
            }

            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                 FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[1024 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }

            if (temporary.length() < 100_000_000L) {
                throw new IOException("Downloaded model is incomplete");
            }
            if (model.exists() && !model.delete()) {
                throw new IOException("Could not replace previous model file");
            }
            if (!temporary.renameTo(model)) {
                throw new IOException("Could not finalize downloaded model");
            }
            return model;
        } finally {
            connection.disconnect();
            if (temporary.exists()) {
                // Keep no partial download after a failed request.
                // A successful rename makes this path no longer exist.
                //noinspection ResultOfMethodCallIgnored
                temporary.delete();
            }
        }
    }

    /** Loads ONNX Runtime and the downloaded model. Run on a background thread. */
    public static HtDemucsVocalEngine open(Context context) throws IOException, OrtException {
        File model = downloadModel(context);
        OrtEnvironment environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(Math.max(1,
                Math.min(4, Runtime.getRuntime().availableProcessors())));
        options.setInterOpNumThreads(1);
        options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);

        OrtSession session = environment.createSession(model.getAbsolutePath(), options);
        options.close();

        Map<String, NodeInfo> inputs = session.getInputInfo();
        if (inputs.isEmpty()) {
            session.close();
            throw new OrtException("HT-Demucs model has no input tensor");
        }
        String inputName = inputs.keySet().iterator().next();
        return new HtDemucsVocalEngine(environment, session, inputName);
    }

    /**
     * Separates one exact 7.8-second, 44.1 kHz stereo chunk.
     * Input/output are interleaved [L,R,L,R...].
     * 0% keeps the estimated vocal stem; 100% omits it and mixes drums+bass+other.
     */
    public float[] processChunk(float[] interleavedStereo, int vocalReductionPercent)
            throws OrtException {
        if (interleavedStereo == null || interleavedStereo.length != CHUNK_SAMPLES * CHANNELS) {
            throw new IllegalArgumentException("Expected exactly 343980 stereo frames");
        }

        int reduction = Math.max(0, Math.min(100, vocalReductionPercent));
        float[] planar = new float[CHUNK_SAMPLES * CHANNELS];
        for (int i = 0; i < CHUNK_SAMPLES; i++) {
            planar[i] = interleavedStereo[i * 2];
            planar[CHUNK_SAMPLES + i] = interleavedStereo[i * 2 + 1];
        }

        long[] shape = new long[]{1, CHANNELS, CHUNK_SAMPLES};
        try (OnnxTensor input = OnnxTensor.createTensor(
                    environment, FloatBuffer.wrap(planar), shape);
             OrtSession.Result result = session.run(Collections.singletonMap(inputName, input))) {

            Object raw = result.get(0).getValue();
            if (!(raw instanceof float[][][][])) {
                throw new OrtException("Unexpected HT-Demucs output tensor type");
            }
            float[][][][] stems = (float[][][][]) raw;
            if (stems.length == 0 || stems[0].length < 4
                    || stems[0][0].length != CHANNELS
                    || stems[0][0][0].length != CHUNK_SAMPLES) {
                throw new OrtException("Unexpected HT-Demucs output tensor shape");
            }

            float vocalGain = 1.0f - (reduction / 100.0f);
            float[] output = new float[CHUNK_SAMPLES * CHANNELS];
            for (int i = 0; i < CHUNK_SAMPLES; i++) {
                for (int channel = 0; channel < CHANNELS; channel++) {
                    float accompaniment = stems[0][0][channel][i]
                            + stems[0][1][channel][i]
                            + stems[0][2][channel][i];
                    float vocals = stems[0][3][channel][i] * vocalGain;
                    output[i * 2 + channel] = accompaniment + vocals;
                }
            }
            return output;
        }
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }
}
